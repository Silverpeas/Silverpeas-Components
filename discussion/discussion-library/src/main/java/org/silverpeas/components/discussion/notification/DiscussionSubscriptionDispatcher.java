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
import org.silverpeas.core.annotation.Service;
import org.silverpeas.core.notification.user.builder.helper.UserNotificationHelper;

/** Sends subscription notifications only for committed message changes. */
@Service
public class DiscussionSubscriptionDispatcher {
  @Inject
  private org.silverpeas.components.discussion.repository.DiscussionReadStateRepository preferences;
  @Inject
  private org.silverpeas.components.discussion.service.DiscussionNotificationSettings authorization;
  @Inject
  private Event<DiscussionSubscriptionEvent> events;

  public DiscussionSubscriptionDispatcher() {
    // CDI constructor.
  }

  DiscussionSubscriptionDispatcher(Event<DiscussionSubscriptionEvent> events,
      org.silverpeas.components.discussion.repository.DiscussionReadStateRepository preferences,
      org.silverpeas.components.discussion.service.DiscussionNotificationSettings authorization) {
    this.events = events;
    this.preferences = preferences;
    this.authorization = authorization;
  }

  public void schedule(DiscussionSubscriptionEvent event) {
    events.fire(event);
  }

  @Transactional(Transactional.TxType.REQUIRES_NEW)
  public void afterCommit(
      @Observes(during = TransactionPhase.AFTER_SUCCESS) DiscussionSubscriptionEvent event) {
    var notification = new DiscussionSubscriptionNotification(event);
    notification.filterRecipients(id -> authorization.canReceiveMessage(event.instanceId(), event.message().getId(), id));
    notification.excludeUsers(preferences.excludedFromNotifications(event.message().getConversationId(), false));
    UserNotificationHelper.buildAndSend(notification);
  }
}
