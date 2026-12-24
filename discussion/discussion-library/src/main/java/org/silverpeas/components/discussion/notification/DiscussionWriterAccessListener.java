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
package org.silverpeas.components.discussion.notification;

import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.silverpeas.components.discussion.model.Conversation;
import org.silverpeas.components.discussion.repository.ConversationRepository;
import org.silverpeas.components.discussion.service.DiscussionAccess;
import org.silverpeas.core.admin.service.OrganizationController;
import org.silverpeas.core.admin.user.model.ProfileInst;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.admin.user.model.User;
import org.silverpeas.core.admin.user.notification.GroupUserLinkEvent;
import org.silverpeas.core.admin.user.notification.ProfileInstEvent;
import org.silverpeas.core.annotation.Service;
import org.silverpeas.core.notification.user.builder.helper.UserNotificationHelper;

/** Compares the writer's effective access before and after administration changes. */
@Service
public class DiscussionWriterAccessListener {
  @Inject private OrganizationController organization;
  @Inject private ConversationRepository conversations;
  @Inject private DiscussionAccess access;

  @Transactional(Transactional.TxType.REQUIRES_NEW)
  public void onGroupLink(@Observes(during = TransactionPhase.AFTER_SUCCESS) GroupUserLinkEvent event) {
    if (!event.isOnCreation()) {
      return;
    }
    var link = event.getTransition().getAfter();
    var user = organization.getUserDetail(link.getUserId());
    if (user == null) {
      return;
    }
    var previousGroups = groupsWithoutLink(user.getId(), link.getGroupId());
    for (String instanceId : organization.getComponentIdsForUser(user.getId(), "discussion")) {
      if (access.role(instanceId, user) != SilverpeasRole.WRITER) {
        continue;
      }
      var instance = organization.getComponentInst(instanceId);
      if (instance == null) {
        continue;
      }
      var direct = instance.getProfileInst("writer");
      var inherited = instance.getInheritedProfileInst("writer");
      boolean wasWriter = applies(direct, user.getId(), previousGroups)
          || applies(inherited, user.getId(), previousGroups);
      if (!wasWriter) {
        notifyInstance(instanceId, Set.of(user.getId()));
      } else {
        var applicableGroups = access.writerGroupIds(instanceId);
        conversations.channels(instanceId).stream()
            .filter(channel -> channel.isRestricted() && !channel.isArchived())
            .filter(channel -> access.canAccess(channel, user))
            .filter(channel -> !channel.getWriterGrants().contains("u:" + user.getId()))
            .filter(channel -> previousGroups.stream().filter(applicableGroups::contains)
                .noneMatch(group -> channel.getWriterGrants().contains("g:" + group)))
            .forEach(channel -> UserNotificationHelper.buildAndSend(
                new DiscussionChannelGrantNotification(channel, sender(), Set.of(user.getId()))));
      }
    }
  }

  private Set<String> groupsWithoutLink(String userId, String linkedGroup) {
    var previous = new HashSet<String>();
    organization.getDirectGroupsOfUser(userId).stream()
        .filter(group -> !linkedGroup.equals(group.getId())).forEach(group -> {
          org.silverpeas.core.admin.user.model.Group ancestor = group;
          while (ancestor != null && previous.add(ancestor.getId())) {
            String parent = ancestor.getSuperGroupId();
            ancestor = parent == null || parent.isBlank() || "-1".equals(parent)
                ? null : organization.getGroup(parent);
          }
        });
    return previous;
  }

  @Transactional(Transactional.TxType.REQUIRES_NEW)
  public void onProfile(@Observes(during = TransactionPhase.AFTER_SUCCESS) ProfileInstEvent event) {
    var after = event.getTransition().getAfter();
    if (after == null || !"writer".equals(after.getName()) || !after.getObjectId().isNotDefined()) {
      return;
    }
    var instance = organization.getComponentInst(String.valueOf(after.getComponentFatherId()));
    if (instance == null || !instance.getId().startsWith("discussion")) {
      return;
    }
    String instanceId = instance.getId();
    var before = event.getTransition().getBefore();
    var other = after.isInherited() ? instance.getProfileInst("writer")
        : instance.getInheritedProfileInst("writer");
    var recipients = Arrays.stream(organization.<User>getAllUsers(instanceId))
        .filter(user -> access.role(instanceId, user) == SilverpeasRole.WRITER)
        .filter(user -> {
          var groups = Arrays.asList(organization.getAllGroupIdsOfUser(user.getId()));
          return applies(after, user.getId(), groups)
              && !applies(before, user.getId(), groups) && !applies(other, user.getId(), groups);
        }).map(User::getId).collect(Collectors.toSet());
    notifyInstance(instanceId, recipients);
  }

  private boolean applies(ProfileInst profile, String id, java.util.Collection<String> groups) {
    return profile != null && (profile.getAllUsers().contains(id)
        || profile.getAllGroups().stream().anyMatch(groups::contains));
  }

  private void notifyInstance(String instanceId, Set<String> recipients) {
    if (!recipients.isEmpty()) {
      UserNotificationHelper.buildAndSend(new DiscussionChannelGrantNotification(
          new Conversation(instanceId), sender(), recipients));
    }
  }

  private String sender() {
    var user = User.getCurrentRequester();
    return user == null ? null : user.getId();
  }
}
