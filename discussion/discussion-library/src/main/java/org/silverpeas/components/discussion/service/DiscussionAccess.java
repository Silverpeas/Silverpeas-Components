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

import jakarta.inject.Inject;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.silverpeas.components.discussion.model.Conversation;
import org.silverpeas.core.admin.service.OrganizationController;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.admin.user.model.User;
import org.silverpeas.core.annotation.Service;
import org.silverpeas.core.security.authorization.AccessControlContext;
import org.silverpeas.core.security.authorization.ComponentAccessController;

/** Resolves rights from the authenticated Silverpeas requester, never from submitted user IDs. */
@Service
public class DiscussionAccess {
  @Inject
  private ComponentAccessController accessController;

  public SilverpeasRole require(String instanceId, SilverpeasRole minimum) {
    SilverpeasRole requiredRole = minimum == SilverpeasRole.READER ? SilverpeasRole.WRITER : minimum;
    SilverpeasRole role = role(instanceId, User.getCurrentRequester());
    if (role == null || !role.isGreaterThanOrEquals(requiredRole)) {
      throw new SecurityException("Discussion operation denied");
    }
    return role;
  }

  @Inject
  private OrganizationController organization;

  public SilverpeasRole role(String instanceId, User user) {
    if (user == null || user.isAnonymous() || user.isAccessGuest() || user.isRemovedState()
        || user.isDeletedState() || user.isDeactivatedState()
        || !accessController.isUserAuthorized(user.getId(), instanceId)) {
      return null;
    }
    return SilverpeasRole.getHighestFrom(accessController.getUserRoles(user.getId(), instanceId,
        AccessControlContext.init()));
  }

  public boolean canAccess(Conversation channel, User user) {
    var role = role(channel.getComponentInstanceId(), user);
    return role == SilverpeasRole.ADMIN || role == SilverpeasRole.WRITER
        && (!channel.isRestricted() || hasGrant(channel, user.getId()));
  }

  public void require(Conversation channel) {
    if (channel.isRestricted() && !canAccess(channel, User.getCurrentRequester())) {
      throw new SecurityException("Discussion channel access denied");
    }
  }

  private boolean hasGrant(Conversation channel, String userId) {
    var grants = channel.getWriterGrants();
    if (grants.contains("u:" + userId)) {
      return true;
    }
    var writerGroups = writerGroupIds(channel.getComponentInstanceId());
    return Arrays.stream(organization.getAllGroupIdsOfUser(userId))
        .anyMatch(id -> writerGroups.contains(id) && grants.contains("g:" + id));
  }

  public Set<String> writerGroupIds(String instanceId) {
    var instance = organization.getComponentInst(instanceId);
    if (instance == null) {
      return Set.of();
    }
    return Stream.of(instance.getProfileInst("writer"), instance.getInheritedProfileInst("writer"))
        .filter(Objects::nonNull).flatMap(profile -> profile.getAllGroups().stream())
        .collect(Collectors.toSet());
  }
}
