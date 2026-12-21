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
import org.silverpeas.components.discussion.DiscussionLimits;
import org.silverpeas.components.discussion.DiscussionSettings;
import org.silverpeas.components.discussion.service.ConversationService;
import org.silverpeas.components.discussion.service.DiscussionChannelService;
import org.silverpeas.components.discussion.service.MessagePage;
import org.silverpeas.components.discussion.service.DiscussionEventService;
import org.silverpeas.components.discussion.service.DiscussionVoteService;
import org.silverpeas.components.discussion.service.DiscussionVotePlanner;
import org.silverpeas.core.admin.service.OrganizationController;
import org.silverpeas.core.admin.component.model.ComponentInstLight;
import org.silverpeas.core.personalization.UserPreferences;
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
    inject(resource, name, value);
  }

  private void inject(DiscussionResource target, String name, Object value) throws Exception {
    var field = DiscussionResource.class.getDeclaredField(name);
    field.setAccessible(true);
    field.set(target, value);
  }

  @Test
  void mobileUsesTheSameLimitsAndValidatedSettingsAsDiscussion() {
    var values = DiscussionClientSettings.parameters();
    DiscussionLimits.forClient().forEach((key, value) ->
        assertEquals(value.toString(), values.get("discussion.limit." + key)));
    DiscussionSettings.forClient().forEach((key, value) ->
        assertEquals(value.toString(), values.get("discussion." + key)));
    assertThrows(UnsupportedOperationException.class, () -> values.put("test", "1"));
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
    assertStatus(403, () -> resource.ideaOptions("private"));
    assertStatus(403, () -> resource.createIdea("private", null));
    assertStatus(403, () -> resource.voteOptions("private"));
    assertStatus(403, () -> resource.createVote("private", null));
    assertStatus(403, () -> resource.eventOptions("private"));
    assertStatus(403, () -> resource.createEvent("private", null));
    assertStatus(403, () -> resource.visioOptions("private"));
    assertStatus(403, () -> resource.createVisio("private", new DiscussionResource.MeetingRequest("Test", null)));
    assertStatus(403, () -> resource.preferences("private"));
    assertStatus(403, () -> resource.preferences("private", new DiscussionResource.Preferences("ALL", true)));
    assertStatus(403, () -> resource.typing("private", "mobile", "", "true"));
    assertStatus(403, () -> resource.visible("private", List.of("m")));
    assertStatus(403, () -> resource.sharedFiles("private"));
    assertStatus(403, () -> resource.publications("private"));
    assertStatus(403, () -> resource.pins("private"));
    assertStatus(403, () -> resource.context("private", "m"));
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
    assertStatus(403, () -> resource.threadUpdates("m", 1, List.of()));
    assertStatus(403, () -> resource.replies("m", null, 30));
    verifyNoInteractions(conversations);
  }

  @Test
  void ideasValidateTheInputAndKeepTheSelectedThread() throws Exception {
    var ideas = mock(org.silverpeas.components.discussion.service.DiscussionIdeaService.class);
    inject("ideas", ideas);
    assertStatus(400, () -> resource.createIdea("team",
        new IdeaRequest("suggestionBox1", " ", "Description", null)));
    verifyNoInteractions(ideas);
    var idea = new IdeaRequest("suggestionBox1", "Titre", "Description", "root");
    resource.createIdea("team", idea);
    verify(ideas).create(INSTANCE, "root", idea.input());
  }

  @Test
  void standaloneIdeasRequireWriterAndMatchingBox() {
    var api = spy(new IdeaResource() {
      @Override public String getComponentId() { return "suggestionBox1"; }
    });
    doReturn(request).when(api).getHttpRequest();
    doReturn(SilverpeasRole.READER).when(api).getHighestUserRole();
    assertStatus(403, () -> api.create(new IdeaRequest("suggestionBox1", "A", "B", null)));
    doReturn(SilverpeasRole.WRITER).when(api).getHighestUserRole();
    assertStatus(400, () -> api.create(new IdeaRequest("suggestionBox2", "A", "B", null)));
    assertStatus(400, () -> api.create(new IdeaRequest("suggestionBox1", "A", "B", "root")));
  }

  @Test
  void votesCheckChoicesAndRouteTheAnnouncementToTheSelectedThread() throws Exception {
    var votes = mock(DiscussionVoteService.class);
    inject("votes", votes);
    assertStatus(400, () -> resource.createVote("team",
        new VoteRequest("pollingStation1", "Quand ?", List.of("Oui", "oui"), false, false, null)));
    verifyNoInteractions(votes);
    var vote = new VoteRequest("pollingStation1", "Quand ?", List.of("Lundi", "Mardi"), true, false, "root");
    resource.createVote("team", vote);
    verify(channels, times(2)).select(INSTANCE, "team");
    verify(votes).create(INSTANCE, "root", vote.input());
  }

  @Test
  void standaloneVotesRequirePublisherAndRespectInstanceAnonymity() throws Exception {
    var organization = mock(OrganizationController.class);
    var target = mock(ComponentInstLight.class);
    when(target.getSpaceId()).thenReturn("space1");
    when(organization.getComponentInstLight("pollingStation1")).thenReturn(target);
    when(organization.getComponentParameterValue("pollingStation1", "useAnonymousMode")).thenReturn("yes");
    var api = spy(new VoteResource() {
      @Override public String getComponentId() { return "pollingStation1"; }
      @Override protected OrganizationController getOrganisationController() { return organization; }
      @Override protected String getLanguage() { return "fr"; }
    });
    var planner = mock(DiscussionVotePlanner.class);
    var field = VoteResource.class.getDeclaredField("planner");
    field.setAccessible(true);
    field.set(api, planner);
    doReturn(request).when(api).getHttpRequest();
    doReturn(SilverpeasRole.WRITER).when(api).getHighestUserRole();
    var vote = new VoteRequest("pollingStation1", "Quand ?", List.of("Lundi", "Mardi"), true, false, null);
    assertTrue(api.options().isEmpty());
    assertStatus(403, () -> api.create(vote));
    doReturn(SilverpeasRole.PUBLISHER).when(api).getHighestUserRole();
    assertTrue(api.options().getFirst().forcedAnonymous());
    assertStatus(400, () -> api.create(new VoteRequest("pollingStation2", "Quand ?", vote.answers(), true, false, null)));
    verifyNoInteractions(planner);
    api.create(vote);
    verify(planner).create(vote.input(), "space1", true);
  }

  @Test
  void eventsUseTheSelectedChannelThreadAndUserTimeZone() throws Exception {
    var preferences = mock(UserPreferences.class);
    var zone = java.time.ZoneId.of("Europe/Paris");
    when(preferences.getZoneId()).thenReturn(zone);
    when(preferences.getLanguage()).thenReturn("fr");
    var api = spy(new DiscussionResource() {
      @Override protected UserPreferences getUserPreferences() { return preferences; }
    });
    doReturn(request).when(api).getHttpRequest();
    doReturn(SilverpeasRole.WRITER).when(api).getHighestUserRole();
    var events = mock(DiscussionEventService.class);
    inject(api, "componentId", INSTANCE);
    inject(api, "channels", channels);
    inject(api, "events", events);
    api.eventOptions("team");
    verify(events).options(INSTANCE, zone, "fr");
    assertStatus(400, () -> api.createEvent("team", null));
    api.createEvent("team", new DiscussionResource.EventRequest("cal", "Réunion", "Ordre du jour",
        "2026-12-22T09:00", "2026-12-22T10:00", "root"));
    verify(channels, times(3)).select(INSTANCE, "team");
    verify(events).create(eq(INSTANCE), eq("root"), argThat(input ->
        input.calendarId().equals("cal") && input.title().equals("Réunion") &&
        input.timing().start().equals("2026-12-22T09:00")), eq(zone));
  }

  @Test
  void meetingsUseTheSelectedChannelAndOptionalThread() throws Exception {
    var visio = mock(org.silverpeas.components.discussion.service.DiscussionVisioService.class);
    inject("visio", visio);
    resource.visioOptions("main");
    verify(visio).options(INSTANCE);
    assertStatus(400, () -> resource.createVisio("main", null));
    resource.createVisio("main", new DiscussionResource.MeetingRequest("Point", null));
    verify(visio).create(INSTANCE, null, "Point");
    resource.createVisio("team", new DiscussionResource.MeetingRequest("Suivi", "root"));
    verify(channels).select(INSTANCE, "team");
    verify(visio).create(INSTANCE, "root", "Suivi");
  }

  @Test
  void notificationModeIsValidatedAndSharedWithDesktop() throws Exception {
    var settings = mock(org.silverpeas.components.discussion.service.DiscussionNotificationSettings.class);
    inject("notifications", settings);
    when(channels.notificationMode(INSTANCE)).thenReturn("MENTIONS");
    when(settings.current(INSTANCE)).thenReturn(new org.silverpeas.components.discussion.service.DesktopPreference(true, 1));
    assertEquals(new DiscussionResource.Preferences("MENTIONS", true), resource.preferences("main"));
    assertStatus(400, () -> resource.preferences("main", new DiscussionResource.Preferences("BAD", true)));
    resource.preferences("main", new DiscussionResource.Preferences("NONE", null));
    verify(channels).notifications(INSTANCE, "NONE");
    verify(settings, never()).save(anyString(), anyBoolean());
    resource.preferences("main", new DiscussionResource.Preferences("ALL", false));
    verify(settings).save(INSTANCE, false);
  }

  @Test
  void channelResourcesUseTheSelectedConversation() {
    resource.sharedFiles("main");
    var order = inOrder(channels, conversations);
    order.verify(channels).select(INSTANCE, "main");
    order.verify(conversations).sharedFiles(INSTANCE);
  }

  @Test
  void typingValidatesScopeAndState() {
    assertStatus(400, () -> resource.typing("main", "", "", "true"));
    assertStatus(400, () -> resource.typing("main", "mobile", "../", "true"));
    assertStatus(400, () -> resource.typing("main", "mobile", "", "yes"));
  }

  @Test
  void visibleMessagesAreReadIndividually() {
    assertStatus(400, () -> resource.visible("main", List.of()));
    assertStatus(400, () -> resource.visible("main", java.util.Collections.nCopies(101, "m")));
    resource.visible("main", List.of("m", "reply"));
    verify(conversations).markVisible(INSTANCE, List.of("m", "reply"));
    verifyNoMoreInteractions(conversations);
  }

  @Test
  void threadUpdatesSelectTheRootChannel() {
    when(conversations.threadUpdates(INSTANCE, "m", 3, List.of("reply")))
        .thenReturn(new MessagePage(List.of(), 0, false, 5, 1));
    var page = resource.threadUpdates("m", 3, List.of("reply"));
    assertEquals(5, page.syncSequence());
    assertTrue(page.readVisibilityMs() > 0);
    verify(channels).selectMessage(INSTANCE, "m");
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
  void pinsExposeOnlyTheExcerptAndOpenTheOriginalReply() {
    var pin = new org.silverpeas.components.discussion.service.PinnedMessage("m", "Alice", "A…", "ABC");
    when(conversations.pinnedMessages(INSTANCE)).thenReturn(List.of(pin));
    assertEquals(List.of(new DiscussionResource.Pin("m", "Alice", "A…")), resource.pins("main"));
    var reply = mock(DiscussionMessage.class);
    when(reply.getId()).thenReturn("m");
    when(reply.getThreadRootId()).thenReturn("root");
    when(reply.getCreationDate()).thenReturn(new Date());
    when(conversations.historyAround(INSTANCE, "m"))
        .thenReturn(new MessagePage(List.of(reply), 20, true, 300, 2));
    var page = resource.context("main", "m");
    assertEquals("root", page.messages().getFirst().message().threadRootId());
    assertEquals(20, page.nextBefore());
    when(reply.isDeleted()).thenReturn(true);
    assertStatus(404, () -> resource.context("main", "m"));
    verify(channels, times(3)).select(INSTANCE, "main");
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
