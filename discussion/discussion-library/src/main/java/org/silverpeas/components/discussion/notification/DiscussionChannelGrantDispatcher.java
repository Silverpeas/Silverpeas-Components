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

import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.Set;
import java.util.stream.Collectors;
import org.silverpeas.components.discussion.model.Conversation;
import org.silverpeas.components.discussion.repository.ConversationRepository;
import org.silverpeas.components.discussion.service.DiscussionAccess;
import org.silverpeas.core.admin.service.OrganizationController;
import org.silverpeas.core.admin.user.model.User;
import org.silverpeas.core.annotation.Service;
import org.silverpeas.core.notification.user.builder.helper.UserNotificationHelper;

/** Notifies newly authorized writers once the channel transaction succeeds. */
@Service
public class DiscussionChannelGrantDispatcher {
  public record Grant(String instanceId, String scope, String senderId, Set<String> recipients) { }

  @Inject private Event<Grant> grants;
  @Inject private ConversationRepository conversations;
  @Inject private DiscussionAccess access;
  @Inject private OrganizationController organization;

  public void schedule(Conversation channel, User actor, Set<String> recipients) {
    if (!recipients.isEmpty()) {
      grants.fire(new Grant(channel.getComponentInstanceId(), channel.getScopeKey(), actor.getId(),
          Set.copyOf(recipients)));
    }
  }

  @Transactional(Transactional.TxType.REQUIRES_NEW)
  public void afterCommit(@Observes(during = TransactionPhase.AFTER_SUCCESS) Grant grant) {
    var channel = conversations.channel(grant.instanceId(), grant.scope(), false);
    if (!channel.isArchived()) {
      var recipients = grant.recipients().stream().filter(id -> !id.equals(grant.senderId()))
          .filter(id -> access.canAccess(channel, organization.getUserDetail(id)))
          .collect(Collectors.toSet());
      if (!recipients.isEmpty()) {
        UserNotificationHelper.buildAndSend(
            new DiscussionChannelGrantNotification(channel, grant.senderId(), recipients));
      }
    }
  }
}
