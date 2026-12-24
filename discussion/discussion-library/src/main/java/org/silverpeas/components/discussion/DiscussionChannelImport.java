/*
 * Copyright (C) 2000 - 2026 Silverpeas
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * As a special exception to the terms and conditions of version 3.0 of
 * the GPL, you may redistribute this Program in connection with Free/Libre
 * Open Source Software ("FLOSS") applications as described in Silverpeas's
 * FLOSS exception. You should have received a copy of the text describing
 * the FLOSS exception, and it is also available here:
 * "http://www.silverpeas.org/docs/core/legal/floss_exception.html"
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.silverpeas.components.discussion;

import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipFile;
import org.silverpeas.components.discussion.model.Conversation;
import org.silverpeas.components.discussion.model.DiscussionMessage;
import org.silverpeas.components.discussion.repository.DiscussionMessageRepository;
import org.silverpeas.components.discussion.search.DiscussionMessageIndex;
import org.silverpeas.components.discussion.service.DiscussionAccess;
import org.silverpeas.components.discussion.service.DiscussionAttachmentService;
import org.silverpeas.components.discussion.service.DiscussionChannelService;
import org.silverpeas.components.discussion.service.DiscussionFileUpload;
import org.silverpeas.components.discussion.service.DiscussionImageUpload;
import org.silverpeas.components.discussion.service.DiscussionUploadSettings;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.admin.user.model.User;
import org.silverpeas.core.annotation.Service;
import org.silverpeas.core.util.JSONCodec;
import org.silverpeas.core.util.file.FileItem;

@Service
@Transactional
public class DiscussionChannelImport {
  private static final int MAX_ARCHIVE = 256 * 1024 * 1024;
  private static final int MAX_MANIFEST = 16 * 1024 * 1024;

  public record Manifest(int version, String name, String description, boolean archived,
                         Set<String> writerGrants, List<Message> messages) { }
  public record Message(String id, String threadRootId, boolean deleted, String body,
                        String authorId, String date, boolean pinned, List<Attachment> attachments) { }
  public record Attachment(String name, String path, String contentType) { }

  @Inject private DiscussionAccess access;
  @Inject private DiscussionChannelService channels;
  @Inject private DiscussionMessageRepository messages;
  @Inject private DiscussionAttachmentService attachments;
  @Inject private DiscussionUploadSettings settings;
  @Inject private DiscussionMessageIndex index;

  public Conversation restore(String instance, FileItem upload, String name) {
    access.require(instance, SilverpeasRole.ADMIN);
    if (upload.getSize() <= 0 || upload.getSize() > MAX_ARCHIVE) {
      throw new IllegalArgumentException("Invalid channel archive size");
    }
    try {
      var temporary = Files.createTempFile("discussion-import-", ".zip");
      try {
        upload.saveTo(temporary.toFile());
        try (var zip = new ZipFile(temporary.toFile())) {
          return restore(instance, zip, name);
        }
      } finally {
        Files.deleteIfExists(temporary);
      }
    } catch (IOException error) {
      throw new IllegalArgumentException("Cannot read channel archive", error);
    }
  }

  private Conversation restore(String instance, ZipFile zip, String name) throws IOException {
    long total = 0;
    var paths = new HashSet<String>();
    for (var entry : java.util.Collections.list(zip.entries())) {
      if (!paths.add(entry.getName()) || entry.getSize() < 0 || entry.getSize() > MAX_ARCHIVE - total) {
        throw new IllegalArgumentException("Invalid channel archive entries");
      }
      total += entry.getSize();
    }
    Manifest manifest;
    try {
      var json = read(zip, "canal.json", MAX_MANIFEST);
      manifest = JSONCodec.decode(new java.io.ByteArrayInputStream(json), Manifest.class);
    } catch (org.silverpeas.core.exception.DecodingException invalid) {
      throw new IllegalArgumentException("Invalid channel manifest", invalid);
    }
    if (manifest == null || manifest.version() != 1 || manifest.messages() == null) {
      throw new IllegalArgumentException("Unsupported channel archive");
    }
    var channel = channels.create(instance, name == null || name.isBlank() ? manifest.name() : name,
        manifest.description(), manifest.writerGrants(), manifest.archived());
    var restored = new HashMap<String, DiscussionMessage>();
    var limits = settings.forInstance(instance);
    for (var source : manifest.messages()) {
      if (source == null || source.id() == null || restored.containsKey(source.id())) {
        throw new IllegalArgumentException("Invalid message identifier");
      }
      var images = new ArrayList<DiscussionImageUpload>();
      var files = new ArrayList<DiscussionFileUpload>();
      if (!source.deleted()) {
        if (source.attachments() == null || source.authorId() == null || source.date() == null) {
          throw new IllegalArgumentException("Incomplete exported message");
        }
        for (var file : source.attachments()) {
          if (file == null || file.path() == null || file.name() == null || !file.path().startsWith("attachments/") || !paths.remove(file.path())) {
            throw new IllegalArgumentException("Invalid attachment reference");
          }
          boolean image = file.contentType() == null
              ? file.name().matches("image-[0-9a-fA-F-]{36}\\.(png|jpeg|gif)")
              : file.contentType().startsWith("image/");
          if (image) {
            images.add(DiscussionImageUpload.restored(read(zip, file.path(), limits.getImageBytes())));
          } else {
            files.add(DiscussionFileUpload.restored(read(zip, file.path(), limits.getFileBytes()), file.name()));
          }
        }
        limits.validate(images, files);
      }
      var message = new DiscussionMessage(channel.getId(), channel.nextSequence(),
          source.deleted() ? " " : source.body(), source.deleted() || !images.isEmpty() || !files.isEmpty());
      if (source.threadRootId() != null) {
        message.attachToThread(restored.get(source.threadRootId()));
      }
      if (source.deleted()) {
        message.delete();
        message.createdBy(User.getCurrentRequester());
      } else {
        message.createdBy(User.getById(source.authorId()), Date.from(Instant.parse(source.date())));
        message.setPinned(source.pinned());
        message.setFilesAttached(!files.isEmpty());
      }
      messages.save(message);
      messages.flush();
      restored.put(source.id(), message);
      attachments.store(instance, message.getId(), images);
      attachments.storeFiles(instance, message.getId(), files);
      if (!source.deleted()) {
        index.schedule(instance, message.getId());
      }
    }
    return channel;
  }

  private static byte[] read(ZipFile zip, String path, int maximum) throws IOException {
    var entry = zip.getEntry(path);
    if (entry == null || entry.isDirectory() || entry.getSize() > maximum) {
      throw new IllegalArgumentException("Missing or oversized archive entry");
    }
    try (var input = zip.getInputStream(entry)) {
      var bytes = input.readNBytes((int) entry.getSize() + 1);
      if (bytes.length != entry.getSize()) {
        throw new IllegalArgumentException("Invalid archive entry size");
      }
      var crc = new java.util.zip.CRC32();
      crc.update(bytes);
      if (crc.getValue() != entry.getCrc()) {
        throw new IllegalArgumentException("Damaged archive entry");
      }
      return bytes;
    }
  }
}
