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
package org.silverpeas.components.discussion.service;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.silverpeas.components.discussion.model.Conversation;
import org.silverpeas.components.discussion.model.DiscussionReadState;
import org.silverpeas.components.discussion.repository.ConversationRepository;
import org.silverpeas.components.discussion.repository.DiscussionReadStateRepository;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.admin.user.model.User;
import org.silverpeas.core.test.unit.extention.JEETestContext;
import org.silverpeas.kernel.test.annotations.TestManagedMock;
import org.silverpeas.kernel.test.annotations.TestedBean;
import org.silverpeas.kernel.test.extension.EnableSilverTestEnv;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnableSilverTestEnv(context = JEETestContext.class)
class DiscussionChannelServiceTest {
  @TestManagedMock
  private DiscussionAccess access;
  @TestManagedMock
  private ConversationRepository conversations;
  @TestManagedMock
  private DiscussionReadStateRepository states;
  @TestManagedMock
  private DiscussionChannelContext context;
  @TestManagedMock
  private org.silverpeas.core.admin.service.OrganizationController organization;
  @TestManagedMock
  private org.silverpeas.components.discussion.notification.DiscussionChannelGrantDispatcher grantsDispatcher;

  @org.junit.jupiter.api.BeforeEach
  void stubAvailableWriters() {
    when(organization.<User>getAllUsers("discussion1")).thenReturn(new User[0]);
  }
  @org.silverpeas.core.persistence.datasource.PersistOperation
  @TestManagedMock
  private org.silverpeas.core.persistence.datasource.model.jpa.JpaPersistOperation persistOperation;
  @TestedBean
  private DiscussionChannelService service;

  @Test
  void managersCanReactivateAnArchivedChannelWithoutReplacingItsHistoryContainer() {
    var channel = Conversation.channel("discussion1", "Projet", "Description");
    channel.setArchived(true);
    String scope = channel.getScopeKey();
    when(conversations.channel("discussion1", scope, true)).thenReturn(channel);
    when(conversations.channels("discussion1")).thenReturn(List.of(channel));
    var user = mock(User.class);
    when(user.getId()).thenReturn("manager");
    try (var current = mockStatic(User.class)) {
      current.when(User::getCurrentRequester).thenReturn(user);
      service.update("discussion1", scope, "Projet", "Description", false);
      assertFalse(channel.isArchived());
      assertEquals(scope, channel.getScopeKey());
      verify(conversations).save(channel);
      verify(access).require("discussion1", SilverpeasRole.ADMIN);
    }
  }

  @Test
  void channelUniquenessIsReadBeforeChangingTheManagedEntity() {
    var channel = Conversation.channel("discussion1", "Ancien nom", "Ancienne description");
    String scope = channel.getScopeKey();
    when(conversations.channel("discussion1", scope, true)).thenReturn(channel);
    when(conversations.channels("discussion1")).thenAnswer(invocation -> {
      // A real JPA query can flush changes before returning its results.
      assertEquals("Ancien nom", channel.getChannelName());
      assertEquals("Ancienne description", channel.getChannelDescription());
      assertFalse(channel.isArchived());
      return List.of(channel);
    });
    var user = mock(User.class);
    when(user.getId()).thenReturn("manager");
    try (var current = mockStatic(User.class)) {
      current.when(User::getCurrentRequester).thenReturn(user);
      service.update("discussion1", scope, "Nouveau nom", "Nouvelle description", true);
      assertEquals("Nouveau nom", channel.getChannelName());
      assertEquals("Nouvelle description", channel.getChannelDescription());
      assertTrue(channel.isArchived());
      verify(conversations).save(channel);
    }
  }

  @Test
  void channelMetadataValidatesInputAndGeneralCannotBeArchived() {
    var general = new Conversation("discussion1");
    assertTrue(general.isMain());
    assertThrows(IllegalArgumentException.class, () -> general.setArchived(true));
    var channel = Conversation.channel("discussion1", "  Projets  ", " Une description ");
    assertEquals("Projets", channel.getChannelName());
    assertEquals("Une description", channel.getChannelDescription());
    assertNotEquals("main", channel.getScopeKey());
    channel.setArchived(true);
    assertTrue(channel.isArchived());
    assertThrows(IllegalArgumentException.class, () -> channel.rename(" ", ""));
    assertThrows(IllegalArgumentException.class, () -> channel.rename("x".repeat(81), ""));
    assertThrows(IllegalArgumentException.class, () -> channel.rename("Nom", "x".repeat(256)));
  }

  @Test
  void inaccessibleChannelIsHiddenAndItsDirectLinksAreDenied() {
    var channel = Conversation.channel("discussion1", "Projet privé", null);
    channel.setWriterGrants(java.util.Set.of("u:42"));
    when(conversations.channels("discussion1")).thenReturn(List.of(channel));
    when(conversations.channel("discussion1", "scope", false)).thenReturn(channel);
    when(conversations.forMessage("discussion1", "message")).thenReturn(channel);
    when(access.require("discussion1", SilverpeasRole.WRITER)).thenReturn(SilverpeasRole.WRITER);
    doThrow(SecurityException.class).when(access).require(channel);
    var writer = mock(User.class);
    when(writer.getId()).thenReturn("43");
    try (var current = mockStatic(User.class)) {
      current.when(User::getCurrentRequester).thenReturn(writer);
      assertTrue(service.list("discussion1").isEmpty());
      assertThrows(SecurityException.class, () -> service.select("discussion1", "scope"));
      assertThrows(SecurityException.class, () -> service.selectMessage("discussion1", "message"));
      verifyNoInteractions(context);
    }
  }

  @Test
  void selectionIsBoundToTheInstanceAndCanonicalMessageChannel() {
    var channel = Conversation.channel("discussion1", "Projets", "");
    when(conversations.channel("discussion1", "scope", false)).thenReturn(channel);
    when(conversations.forMessage("discussion1", "message")).thenReturn(channel);
    assertSame(channel, service.select("discussion1", "scope"));
    assertSame(channel, service.selectMessage("discussion1", "message"));
    verify(context, times(2)).select(channel.getScopeKey());
    verify(access, times(2)).require("discussion1", SilverpeasRole.WRITER);
    when(conversations.channel("discussion2", "scope", false)).thenThrow(IllegalArgumentException.class);
    assertThrows(IllegalArgumentException.class, () -> service.select("discussion2", "scope"));
    verify(context, times(2)).select(anyString());
  }

  @Test
  void creatingAndArchivingChannelsRequireAnInstanceManager() {
    when(access.require("discussion1", SilverpeasRole.ADMIN)).thenThrow(SecurityException.class);
    assertThrows(SecurityException.class, () -> service.create("discussion1", "Projet", ""));
    assertThrows(SecurityException.class, () -> service.update("discussion1", "scope", "Projet", "", true));
    verifyNoInteractions(conversations);
  }

  @Test
  void duplicateNamesAreRejectedWithoutSaving() {
    var channel = Conversation.channel("discussion1", "Projets", "");
    when(conversations.channels("discussion1")).thenReturn(List.of(channel));
    assertThrows(IllegalArgumentException.class, () -> service.create("discussion1", "projets", ""));
    verify(conversations, never()).save(any(Conversation.class));
  }

  @Test
  void notificationPreferenceOnlyChangesTheCurrentUsersChannelState() {
    var channel = mock(Conversation.class);
    when(channel.getId()).thenReturn("channel1");
    when(conversations.current("discussion1", true)).thenReturn(channel);
    var user = mock(User.class);
    when(user.getId()).thenReturn("user1");
    var state = new DiscussionReadState("channel1", "user1");
    when(states.find("channel1", "user1")).thenReturn(Optional.of(state));
    try (var current = mockStatic(User.class)) {
      current.when(User::getCurrentRequester).thenReturn(user);
      service.notifications("discussion1", "MENTIONS");
      assertEquals("MENTIONS", state.getNotificationMode());
      verify(states).save(state);
      assertThrows(IllegalArgumentException.class, () -> service.notifications("discussion1", "invalid"));
    }
  }
  @Test
  void creatingAChannelNotifiesTheNewlyAuthorizedWriters() {
    var manager = mock(User.class);
    when(manager.getId()).thenReturn("1");
    var writer = mock(User.class);
    when(writer.getId()).thenReturn("2");
    when(organization.<User>getAllUsers("discussion1")).thenReturn(new User[]{manager, writer});
    when(access.role("discussion1", manager)).thenReturn(SilverpeasRole.ADMIN);
    when(access.role("discussion1", writer)).thenReturn(SilverpeasRole.WRITER);
    when(access.canAccess(any(Conversation.class), eq(writer))).thenReturn(true);
    try (var current = mockStatic(User.class)) {
      current.when(User::getCurrentRequester).thenReturn(manager);
      var channel = service.create("discussion1", "Projet", "");
      verify(grantsDispatcher).schedule(channel, manager, java.util.Set.of("2"));
      verifyNoInteractions(context);
    }
  }

  @Test
  void updatingChannelRightsNotifiesOnlyNewlyAuthorizedWriters() {
    var channel = Conversation.channel("discussion1", "Projet", null);
    channel.setWriterGrants(java.util.Set.of("u:2", "u:3"));
    when(conversations.channel("discussion1", channel.getScopeKey(), true)).thenReturn(channel);
    when(conversations.channels("discussion1")).thenReturn(List.of(channel));

    var manager = mock(User.class);
    var removed = mock(User.class);
    var retained = mock(User.class);
    var added = mock(User.class);
    when(manager.getId()).thenReturn("1");
    when(removed.getId()).thenReturn("2");
    when(retained.getId()).thenReturn("3");
    when(added.getId()).thenReturn("4");
    when(organization.<User>getAllUsers("discussion1"))
        .thenReturn(new User[]{manager, removed, retained, added});
    when(access.role("discussion1", manager)).thenReturn(SilverpeasRole.ADMIN);
    for (User writer : List.of(removed, retained, added)) {
      String writerName = "Rédacteur " + writer.getId();
      when(writer.getDisplayedName()).thenReturn(writerName);
      when(access.role("discussion1", writer)).thenReturn(SilverpeasRole.WRITER);
      when(access.canAccess(channel, writer)).thenAnswer(
          call -> channel.getWriterGrants().contains("u:" + writer.getId()));
    }

    var grants = java.util.Set.of("u:3", "u:4");
    try (var current = mockStatic(User.class)) {
      current.when(User::getCurrentRequester).thenReturn(manager);
      service.update("discussion1", channel.getScopeKey(),
          new DiscussionChannelService.ChannelSettings("Projet", null, false, grants));
      assertEquals(grants, channel.getWriterGrants());
      verify(grantsDispatcher).schedule(channel, manager, java.util.Set.of("4"));
    }
  }
}
