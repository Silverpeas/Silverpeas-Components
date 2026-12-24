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
import jakarta.inject.Named;
import jakarta.transaction.Transactional;
import org.silverpeas.components.discussion.repository.ConversationRepository;
import org.silverpeas.core.admin.service.OrganizationController;
import org.silverpeas.core.annotation.Service;
import org.silverpeas.core.contribution.attachment.model.SimpleDocument;
import org.silverpeas.core.security.authorization.AccessControlContext;
import org.silverpeas.core.security.authorization.DefaultInstanceSimpleDocumentAccessControlExtension;

/** Applies the parent channel rights to native Silverpeas attachment URLs. */
@Named
@Service
@Transactional
public class DiscussionInstanceSimpleDocumentAccessControlExtension
    extends DefaultInstanceSimpleDocumentAccessControlExtension {
  @Inject
  private ConversationRepository conversations;
  @Inject
  private DiscussionAccess access;
  @Inject
  private OrganizationController organization;

  @Override
  public boolean allowsAccess(String userId, SimpleDocument document, AccessControlContext context) {
    try {
      var channel = conversations.forMessage(document.getInstanceId(), document.getForeignId());
      return access.canAccess(channel, organization.getUserDetail(userId));
    } catch (IllegalArgumentException e) {
      return false;
    }
  }
}
