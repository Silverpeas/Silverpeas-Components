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
package org.silverpeas.components.discussion.web;

import jakarta.persistence.OptimisticLockException;
import jakarta.ws.rs.WebApplicationException;
import java.util.Date;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.silverpeas.components.discussion.service.DiscussionUploadSettings;
import org.silverpeas.core.util.file.FileItem;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.silverpeas.components.discussion.model.Conversation;
import org.silverpeas.components.discussion.model.DiscussionMessage;
import org.silverpeas.components.discussion.search.DiscussionSearchPage;
import org.silverpeas.components.discussion.search.DiscussionSearchService;
import org.silverpeas.components.discussion.service.ConversationService;
import org.silverpeas.components.discussion.service.DiscussionChannelService;
import org.silverpeas.components.discussion.service.MessagePage;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.test.unit.extention.JEETestContext;
import org.silverpeas.core.util.JSONCodec;
import org.silverpeas.core.web.http.HttpRequest;
import org.silverpeas.core.web.rs.annotation.Authorized;
import org.silverpeas.kernel.test.extension.EnableSilverTestEnv;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnableSilverTestEnv(context = JEETestContext.class)
class DiscussionResourceTest {
  private static final String INSTANCE = "discussion42";
  private final DiscussionChannelService channels = mock(DiscussionChannelService.class);
  private final ConversationService conversations = mock(ConversationService.class);
  private final DiscussionSearchService search = mock(DiscussionSearchService.class);
  private final HttpRequest request = mock(HttpRequest.class);
  private final DiscussionUploadSettings settings = mock(DiscussionUploadSettings.class);
  private final DiscussionResource resource = spy(new DiscussionResource());

  @BeforeEach
  void setUp() throws Exception {
    inject("componentId", INSTANCE);
    inject("channels", channels);
    inject("conversations", conversations);
    inject("searchService", search);
    inject("uploadSettings", settings);
    when(settings.forInstance(INSTANCE)).thenReturn(DiscussionUploadSettings.Limits.defaults());
    when(request.getMethod()).thenReturn("GET");
    doReturn(request).when(resource).getHttpRequest();
    doReturn(SilverpeasRole.WRITER).when(resource).getHighestUserRole();
  }

  private void inject(String name, Object value) throws Exception {
    var field = DiscussionResource.class.getDeclaredField(name);
    field.setAccessible(true);
    field.set(resource, value);
  }

  @Test
  void requiresAuthorizationAndWriterEvenForReading() {
    assertTrue(DiscussionResource.class.isAnnotationPresent(Authorized.class));
    doReturn(SilverpeasRole.READER).when(resource).getHighestUserRole();
    assertStatus(403, resource::listChannels);
    verifyNoInteractions(channels);
  }

  @Test
  void revokedChannelBlocksReadsWritesAndSearch() {
    when(channels.select(INSTANCE, "private")).thenThrow(new SecurityException());
    assertStatus(403, () -> resource.history("private", null, 30));
    assertStatus(403, () -> resource.publish("private", new DiscussionResource.Text("hello")));
    assertStatus(403, () -> resource.search("text", 0, "private"));
    verifyNoInteractions(conversations, search);
  }

  @Test
  void messageOperationsCannotBypassChannelRights() {
    when(channels.selectMessage(INSTANCE, "m")).thenThrow(new SecurityException());
    assertStatus(403, () -> resource.delete("m", 0L));
    assertStatus(403, () -> resource.like("m", new DiscussionResource.Reaction(true)));
    assertStatus(403, () -> resource.replies("m", null, 30));
    verifyNoInteractions(conversations);
  }

  @Test
  void channelJsonOmitsGrants() throws Exception {
    var channel = Conversation.channel(INSTANCE, "RH", "description");
    channel.setWriterGrants(Set.of("u:secret"));
    when(channels.list(INSTANCE)).thenReturn(List.of(
        new DiscussionChannelService.Channel(channel, 5, 2)));
    var json = JSONCodec.newObjectMapper().writeValueAsString(resource.listChannels());
    assertFalse(json.contains("secret"));
    assertTrue(json.contains(channel.getScopeKey()));
    assertTrue(json.contains("\"unread\":5"));
  }

  @Test
  void updatesPreserveSyncCursorAndHideDeletedText() {
    var message = mock(DiscussionMessage.class);
    when(message.getCreationDate()).thenReturn(new Date());
    when(message.getId()).thenReturn("m");
    when(message.isDeleted()).thenReturn(true);
    when(message.getBody()).thenReturn("secret");
    when(conversations.updates(INSTANCE, 1, List.of("m")))
        .thenReturn(new MessagePage(List.of(message), 0, false, 300, 2, 101));
    var page = resource.updates("main", 1, List.of("m"));
    assertEquals(101, page.syncSequence());
    assertNull(page.messages().getFirst().message().body());
    verify(channels).select(INSTANCE, "main");
  }

  @Test
  void globalSearchUsesFilteredService() {
    when(search.search(INSTANCE, "text", 0, true))
        .thenReturn(new DiscussionSearchPage(List.of(), 0, 0));
    assertEquals(0, resource.search("text", 0, null).total());
    verifyNoInteractions(channels);
  }

  @Test
  void editsRequireVersionAndReportConflicts() throws Exception {
    assertStatus(400, () -> resource.delete("m", null));
    verifyNoInteractions(conversations);
    var edit = JSONCodec.newObjectMapper().readValue("{\"body\":\"abc\",\"version\":2}",
        DiscussionResource.Edit.class);
    doThrow(new OptimisticLockException()).when(conversations).edit(INSTANCE, "m", 2L, "abc");
    assertStatus(409, () -> resource.edit("m", edit));
  }

  private FileItem part(String field, String name, byte[] bytes) throws Exception {
    var part = mock(FileItem.class);
    when(part.getFieldName()).thenReturn(field);
    when(part.getFileName()).thenReturn(name);
    when(part.getSize()).thenReturn((long) bytes.length);
    when(part.getInputStream()).thenAnswer(call -> new ByteArrayInputStream(bytes));
    return part;
  }

  @Test
  void publishesTextWithImagesAndDocuments() throws Exception {
    var png = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", png);
    var image = part("images", "photo.png", png.toByteArray());
    var file = part("files", "../notes.txt", new byte[]{1, 2});
    when(request.getFileItems()).thenReturn(List.of(image, file));
    when(request.getParameter("body")).thenReturn("Bonjour");
    resource.publishMultipart("main");
    verify(channels).select(INSTANCE, "main");
    verify(conversations).publish(eq(INSTANCE), eq("Bonjour"), argThat(images -> images.size() == 1),
        argThat(files -> files.size() == 1 && files.getFirst().filename().equals("notes.txt")));
  }

  @Test
  void repliesWithDocumentsAndNoText() throws Exception {
    var file = part("files", "one.txt", new byte[]{1});
    var other = part("files", "two.txt", new byte[]{2});
    when(request.getFileItems()).thenReturn(List.of(file, other));
    resource.replyMultipart("root");
    verify(channels).selectMessage(INSTANCE, "root");
    verify(conversations).reply(eq(INSTANCE), eq("root"), eq(""), eq(List.of()),
        argThat(files -> files.size() == 2));
  }

  @Test
  void rejectsInvalidMultipartBeforePublishing() throws Exception {
    var file = part("files", "one.txt", new byte[]{1});
    var image = part("images", "bad.png", new byte[]{1});
    when(settings.forInstance(INSTANCE)).thenReturn(new DiscussionUploadSettings.Limits(1, 1, 1, 1));
    when(request.getFileItems()).thenReturn(List.of(file, file));
    assertStatus(400, () -> resource.publishMultipart("main"));
    verify(file, never()).getInputStream();
    when(request.getFileItems()).thenReturn(List.of(file, image));
    assertStatus(400, () -> resource.replyMultipart("root"));
    when(request.getFileItems()).thenReturn(List.of());
    assertStatus(400, () -> resource.publishMultipart("main"));
    verifyNoInteractions(conversations);
  }

  @Test
  void checksAccessBeforeReadingMultipart() {
    when(channels.select(INSTANCE, "private")).thenThrow(new SecurityException());
    when(channels.selectMessage(INSTANCE, "root")).thenThrow(new SecurityException());
    assertStatus(403, () -> resource.publishMultipart("private"));
    assertStatus(403, () -> resource.replyMultipart("root"));
    verify(request, never()).getFileItems();
    verifyNoInteractions(conversations);
  }

  private static void assertStatus(int expected, Runnable action) {
    var failure = assertThrows(WebApplicationException.class, action::run);
    assertEquals(expected, failure.getResponse().getStatus());
  }
}
