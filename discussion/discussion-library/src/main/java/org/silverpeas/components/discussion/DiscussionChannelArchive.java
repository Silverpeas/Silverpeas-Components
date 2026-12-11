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

import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.owasp.encoder.Encode;
import org.silverpeas.components.discussion.notification.DiscussionChangeDispatcher;
import org.silverpeas.components.discussion.repository.ConversationRepository;
import org.silverpeas.components.discussion.repository.DiscussionMessageRepository;
import org.silverpeas.components.discussion.search.DiscussionMessageIndex.Removed;
import org.silverpeas.components.discussion.service.DiscussionAccess;
import org.silverpeas.components.discussion.service.DiscussionAttachmentService;
import org.silverpeas.components.discussion.service.DiscussionMentionService;
import org.silverpeas.core.ResourceReference;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.annotation.Service;
import org.silverpeas.core.contribution.attachment.AttachmentService;
import org.silverpeas.core.util.JSONCodec;

@Service
@Transactional
public class DiscussionChannelArchive {
  @Inject private DiscussionAccess access;
  @Inject private ConversationRepository conversations;
  @Inject private DiscussionMessageRepository messages;
  @Inject private AttachmentService attachments;
  @Inject private DiscussionAttachmentService attachmentCleanup;
  @Inject private DiscussionInstancePreDestruction cleanup;
  @Inject private Event<Removed> indexRemovals;
  @Inject private DiscussionChangeDispatcher changes;

  public void delete(String instance, String scope) {
    access.require(instance, SilverpeasRole.ADMIN);
    var channel = conversations.channel(instance, scope, true);
    if (channel.isMain() || !channel.isArchived()) {
      throw new IllegalArgumentException("Only an archived secondary channel can be deleted");
    }
    for (var message : messages.chronological(channel.getId())) {
      attachmentCleanup.removeAfterCommit(instance, message.getId());
      indexRemovals.fire(new Removed(instance, message.getId()));
    }
    cleanup.destroyConversation(channel);
    changes.changed(instance);
  }

  public void export(String instance, String scope, String generalName, OutputStream output)
      throws IOException {
    access.require(instance, SilverpeasRole.ADMIN);
    var channel = conversations.channel(instance, scope, true);
    var name = Objects.toString(channel.getChannelName(), generalName);
    var manifest = new LinkedHashMap<String, Object>();
    manifest.put("version", 1);
    manifest.put("scope", scope);
    manifest.put("name", name);
    manifest.put("description", channel.getChannelDescription());
    manifest.put("archived", channel.isArchived());
    manifest.put("writerGrants", channel.isRestricted() ? channel.getWriterGrants() : null);
    var entries = new ArrayList<Map<String, Object>>();
    manifest.put("messages", entries);
    var html = new StringBuilder("<!doctype html><meta charset=utf-8><title>")
        .append(Encode.forHtml(name)).append("</title><h1>").append(Encode.forHtml(name))
        .append("</h1><p>").append(Encode.forHtml(Objects.toString(channel.getChannelDescription(), "")))
        .append("</p>");
    try (var zip = new ZipOutputStream(output)) {
      for (var message : messages.chronological(channel.getId())) {
        var entry = new LinkedHashMap<String, Object>();
        entries.add(entry);
        entry.put("id", message.getId());
        entry.put("threadRootId", message.getThreadRootId());
        entry.put("sequence", message.getSequenceNumber());
        entry.put("deleted", message.isDeleted());
        html.append("<article id='m").append(Encode.forHtmlAttribute(message.getId())).append("'>");
        if (message.isDeleted()) {
          html.append("—</article>");
          continue;
        }
        var creator = message.getCreator();
        var author = creator == null ? message.getCreatorId() : creator.getDisplayedName();
        var date = message.getCreationDate().toInstant().toString();
        entry.put("authorId", message.getCreatorId());
        entry.put("author", author);
        entry.put("date", date);
        entry.put("body", message.getBody());
        entry.put("pinned", message.isPinned());
        if (message.getThreadRootId() != null) {
          html.append("<a href='#m").append(Encode.forHtmlAttribute(message.getThreadRootId()))
              .append("'>↩</a> ");
        }
        html.append("<b>").append(Encode.forHtml(author)).append("</b> <time>").append(date)
            .append("</time><p style='white-space:pre-wrap'>")
            .append(Encode.forHtml(DiscussionMentionService.displayText(message.getBody()))).append("</p>");
        var files = new ArrayList<Map<String, String>>();
        entry.put("attachments", files);
        var reference = new ResourceReference(message.getId(), instance);
        for (var document : attachments.listDocumentsByForeignKey(reference, null)) {
          String filename = document.getFilename();
          String path = "attachments/" + message.getSequenceNumber() + "/" + files.size() + "-"
              + filename.replaceAll("[^a-zA-Z0-9._-]", "_");
          zip.putNextEntry(new ZipEntry(path));
          attachments.getBinaryContent(zip, document.getPk(), document.getLanguage());
          zip.closeEntry();
          files.add(Map.of("name", filename, "path", path, "id", document.getId(),
              "contentType", Objects.toString(document.getContentType(), "application/octet-stream")));
          html.append("<p><a href='").append(path).append("'>").append(Encode.forHtml(filename))
              .append("</a></p>");
        }
        html.append("</article><hr>");
      }
      writeText(zip, "index.html", html.toString());
      writeText(zip, "canal.json", JSONCodec.encode(manifest));
    }
  }

  private void writeText(ZipOutputStream zip, String path, String content) throws IOException {
    zip.putNextEntry(new ZipEntry(path));
    zip.write(content.getBytes(StandardCharsets.UTF_8));
    zip.closeEntry();
  }
}
