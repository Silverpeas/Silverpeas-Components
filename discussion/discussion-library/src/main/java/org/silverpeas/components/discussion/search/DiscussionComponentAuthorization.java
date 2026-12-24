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
package org.silverpeas.components.discussion.search;

import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.Collection;
import java.util.function.Function;
import java.util.stream.Stream;
import org.silverpeas.components.discussion.repository.ConversationRepository;
import org.silverpeas.components.discussion.service.DiscussionAccess;
import org.silverpeas.core.admin.service.OrganizationController;
import jakarta.inject.Named;
import org.silverpeas.core.annotation.Service;
import org.silverpeas.core.security.authorization.AccessControlOperation;
import org.silverpeas.core.security.authorization.ComponentAuthorization;

/** Enforces channel visibility in the global Silverpeas search. */
@Named
@Service
@Transactional
public class DiscussionComponentAuthorization implements ComponentAuthorization {
  @Inject
  private ConversationRepository conversations;
  @Inject
  private DiscussionAccess access;
  @Inject
  private OrganizationController organization;

  @Override
  public boolean isRelatedTo(String instanceId) {
    return instanceId.startsWith("discussion");
  }

  @Override
  public <T> Stream<T> filter(Collection<T> resources, Function<T, ComponentResourceReference> converter,
      String userId, AccessControlOperation... operations) {
    var user = organization.getUserDetail(userId);
    // Materialize the result while the transactional repository is available.
    return resources.stream().filter(resource -> {
      var reference = converter.apply(resource);
      if (!DiscussionMessageIndex.TYPE.equals(reference.getType())) {
        var role = access.role(reference.getInstanceId(), user);
        return role == org.silverpeas.core.admin.user.model.SilverpeasRole.ADMIN
            || role == org.silverpeas.core.admin.user.model.SilverpeasRole.WRITER;
      }
      try {
        return access.canAccess(conversations.forMessage(reference.getInstanceId(),
            reference.getLocalId()), user);
      } catch (IllegalArgumentException e) {
        return false;
      }
    }).toList().stream();
  }
}
