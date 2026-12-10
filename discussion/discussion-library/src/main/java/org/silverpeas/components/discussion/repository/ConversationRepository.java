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
package org.silverpeas.components.discussion.repository;

import jakarta.persistence.LockModeType;
import java.util.HashSet;
import org.silverpeas.core.admin.ProfiledObjectId;
import org.silverpeas.core.admin.ProfiledObjectType;
import org.silverpeas.core.admin.service.Administration;
import org.silverpeas.core.admin.service.AdminException;
import org.silverpeas.core.admin.user.model.ProfileInst;
import org.silverpeas.core.persistence.jdbc.DBUtil;
import org.silverpeas.components.discussion.model.Conversation;
import org.silverpeas.core.annotation.Repository;
import org.silverpeas.core.persistence.datasource.repository.jpa.SilverpeasJpaEntityRepository;

@Repository
public class ConversationRepository extends SilverpeasJpaEntityRepository<Conversation> {
  @jakarta.inject.Inject
  private org.silverpeas.components.discussion.service.DiscussionChannelContext context;

  @jakarta.inject.Inject
  private org.silverpeas.components.discussion.service.DiscussionAccess access;

  public Conversation current(String instanceId, boolean lock) {
    String scope = context.getScope();
    var conversation = scope == null || "main".equals(scope)
        ? main(instanceId, lock) : channel(instanceId, scope, lock);
    access.require(conversation);
    return conversation;
  }

  public java.util.List<Conversation> channels(String instanceId) {
    return getEntityManager().createQuery(
        "select c from Conversation c where c.componentInstanceId = :instance order by c.scopeKey",
        Conversation.class).setParameter("instance", instanceId).getResultList().stream().map(this::loadProfile).toList();
  }

  public Conversation forMessage(String instanceId, String messageId) {
    return getEntityManager().createQuery("""
        select c from Conversation c, DiscussionMessage m where m.id.id = :message
        and m.conversationId = c.id.id and c.componentInstanceId = :instance
        """, Conversation.class).setParameter("message", messageId).setParameter("instance", instanceId)
        .getResultStream().findFirst().map(this::loadProfile).orElseThrow(() -> new IllegalArgumentException("Unknown discussion message"));
  }

  public Conversation main(String instanceId, boolean lock) {
    return channel(instanceId, "main", lock);
  }

  public Conversation channel(String instanceId, String scope, boolean lock) {
    var query = getEntityManager().createQuery(
        "select c from Conversation c where c.componentInstanceId = :instance and c.scopeKey = :scope",
        Conversation.class).setParameter("instance", instanceId).setParameter("scope", scope);
    if (lock) {
      query.setLockMode(LockModeType.PESSIMISTIC_WRITE);
    }
    return query.getResultStream().findFirst().map(this::loadProfile).orElseThrow(
        () -> new IllegalArgumentException("Discussion instance not initialized"));
  }

  private int instanceNumber(Conversation channel) {
    return Integer.parseInt(channel.getComponentInstanceId().substring("discussion".length()));
  }

  private ProfileInst profile(Conversation channel) throws AdminException {
    var ids = getEntityManager().createNativeQuery("""
        select objectId from ST_UserRole where instanceId = :instance and objectType = :type
        and roleName = 'writer' and name = :scope
        """, Integer.class).setParameter("instance", instanceNumber(channel))
        .setParameter("type", ProfiledObjectType.DISCUSSION_CHANNEL.getCode())
        .setParameter("scope", channel.getScopeKey()).getResultList();
    if (ids.size() > 1) {
      throw new IllegalStateException("Duplicate discussion channel profile");
    }
    if (ids.isEmpty()) {
      return null;
    }
    var objectId = new ProfiledObjectId(ProfiledObjectType.DISCUSSION_CHANNEL, ids.get(0).toString());
    return Administration.get().getProfilesByObject(objectId, channel.getComponentInstanceId())
        .stream().filter(p -> "writer".equals(p.getName()) && channel.getScopeKey().equals(p.getLabel()))
        .findFirst().orElseThrow(() -> new IllegalStateException("Missing channel writer profile"));
  }

  private Conversation loadProfile(Conversation channel) {
    if (channel.isMain()) {
      return channel;
    }
    try {
      var profile = profile(channel);
      if (profile == null) {
        channel.setWriterGrants(null);
      } else {
        var grants = new HashSet<String>();
        profile.getAllUsers().forEach(id -> grants.add("u:" + id));
        profile.getAllGroups().forEach(id -> grants.add("g:" + id));
        channel.setWriterGrants(grants);
      }
      return channel;
    } catch (AdminException e) {
      throw new IllegalStateException("Cannot read discussion channel profile", e);
    }
  }

  /** Channel management holds the general channel lock while changing native profiles. */
  public void saveProfile(Conversation channel) {
    if (channel.isMain()) {
      return;
    }
    try {
      var profile = profile(channel);
      if (!channel.isRestricted()) {
        if (profile != null) {
          Administration.get().deleteProfileInst(profile.getId(), null);
        }
        return;
      }
      boolean create = profile == null;
      if (create) {
        profile = new ProfileInst();
        profile.setComponentFatherId(instanceNumber(channel));
        profile.setName("writer");
        profile.setLabel(channel.getScopeKey());
        profile.setObjectId(new ProfiledObjectId(ProfiledObjectType.DISCUSSION_CHANNEL,
            Integer.toString(DBUtil.getNextId("discussionChannelProfile"))));
      }
      profile.removeAllUsers();
      profile.removeAllGroups();
      for (String grant : channel.getWriterGrants()) {
        if (grant.startsWith("u:")) {
          profile.addUser(grant.substring(2));
        } else {
          profile.addGroup(grant.substring(2));
        }
      }
      if (create) {
        Administration.get().addProfileInst(profile);
      } else {
        Administration.get().updateProfileInst(profile);
      }
    } catch (AdminException e) {
      throw new IllegalStateException("Cannot update discussion channel profile", e);
    }
  }
}
