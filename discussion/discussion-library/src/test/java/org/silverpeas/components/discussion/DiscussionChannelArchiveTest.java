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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.silverpeas.components.discussion.model.Conversation;
import org.silverpeas.components.discussion.model.DiscussionMessage;
import org.silverpeas.components.discussion.repository.ConversationRepository;
import org.silverpeas.components.discussion.repository.DiscussionMessageRepository;
import org.silverpeas.components.discussion.service.DiscussionAccess;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.contribution.attachment.AttachmentService;
import org.silverpeas.core.contribution.attachment.model.SimpleDocument;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DiscussionChannelArchiveTest {
  @Mock private ConversationRepository conversations;
  @Mock private DiscussionAccess access;
  @Mock private DiscussionMessageRepository messages;
  @Mock private AttachmentService attachments;
  @InjectMocks private DiscussionChannelArchive archive;

  @Mock private org.silverpeas.components.discussion.service.DiscussionChannelService channels;
  @Mock private org.silverpeas.components.discussion.service.DiscussionUploadSettings settings;
  @InjectMocks private DiscussionChannelImport importer;

  @Test
  void importsExportedArchiveWithRestrictedAccessUnderANewName() throws Exception {
    var original = mock(Conversation.class);
    when(conversations.channel("discussion1", "scope", true)).thenReturn(original);
    when(original.getChannelName()).thenReturn("Source");
    when(original.getId()).thenReturn("c1");
    when(original.isArchived()).thenReturn(true);
    when(original.isRestricted()).thenReturn(true);
    var grants = java.util.Set.of("g:42");
    when(original.getWriterGrants()).thenReturn(grants);
    var bytes = new ByteArrayOutputStream();
    archive.export("discussion1", "scope", "General", bytes);
    var upload = mock(org.silverpeas.core.util.file.FileItem.class);
    when(upload.getSize()).thenReturn((long) bytes.size());
    doAnswer(call -> {
      java.nio.file.Files.write(call.<java.io.File>getArgument(0).toPath(), bytes.toByteArray());
      return null;
    }).when(upload).saveTo(any());
    var copy = mock(Conversation.class);
    when(channels.create("discussion1", "Copy", null, grants, true)).thenReturn(copy);
    assertSame(copy, importer.restore("discussion1", upload, "Copy"));
  }

  @Test
  void activeAndGeneralChannelsCannotBeDeleted() {
    var channel = mock(Conversation.class);
    when(conversations.channel("discussion1", "scope", true)).thenReturn(channel);
    assertThrows(IllegalArgumentException.class, () -> archive.delete("discussion1", "scope"));
    when(channel.isMain()).thenReturn(true);
    assertThrows(IllegalArgumentException.class, () -> archive.delete("discussion1", "scope"));
    verifyNoInteractions(messages, attachments);
  }

  @Test
  void writerCannotExportOrDelete() {
    doThrow(new SecurityException()).when(access).require("discussion1", SilverpeasRole.ADMIN);
    assertThrows(SecurityException.class, () -> archive.delete("discussion1", "scope"));
    assertThrows(SecurityException.class, () -> archive.export("discussion1", "scope", "General",
        new ByteArrayOutputStream()));
    verifyNoInteractions(conversations);
  }

  @Test
  void zipContainsOfflineThreadAndItsAttachment() throws Exception {
    var channel = mock(Conversation.class);
    when(conversations.channel("discussion1", "scope", true)).thenReturn(channel);
    when(channel.getId()).thenReturn("c1");
    var reply = mock(DiscussionMessage.class);
    when(reply.getId()).thenReturn("reply");
    when(reply.getThreadRootId()).thenReturn("root");
    when(reply.getCreationDate()).thenReturn(new Date(0));
    when(reply.getCreatorId()).thenReturn("writer");
    when(reply.getBody()).thenReturn("<script>");
    when(messages.chronological("c1")).thenReturn(List.of(reply));
    var file = mock(SimpleDocument.class);
    when(file.getFilename()).thenReturn("../note.txt");
    when(file.getId()).thenReturn("f1");
    when(attachments.listDocumentsByForeignKey(any(), isNull())).thenReturn(new org.silverpeas.core.contribution.attachment.util.SimpleDocumentList<>(List.of(file)));
    doAnswer(call -> {
      call.<java.io.OutputStream>getArgument(0).write(65);
      return null;
    }).when(attachments).getBinaryContent(any(java.io.OutputStream.class), any(), any());
    var bytes = new ByteArrayOutputStream();
    archive.export("discussion1", "scope", "General", bytes);
    var contents = new HashMap<String, String>();
    try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        contents.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
      }
    }
    assertEquals("A", contents.get("attachments/0/0-.._note.txt"));
    assertTrue(contents.get("index.html").contains("href='#mroot'"));
    assertFalse(contents.get("index.html").contains("<script>"));
    assertTrue(contents.get("canal.json").contains("threadRootId"));
  }
}
