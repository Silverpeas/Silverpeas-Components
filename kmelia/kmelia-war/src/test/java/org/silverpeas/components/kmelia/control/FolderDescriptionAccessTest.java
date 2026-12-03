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
 * FLOSS exception.  You should have received a copy of the text describing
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
package org.silverpeas.components.kmelia.control;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.silverpeas.core.node.model.NodePK;
import org.silverpeas.core.security.authorization.NodeAccessControl;
import org.silverpeas.core.test.unit.extention.JEETestContext;
import org.silverpeas.kernel.test.annotations.TestManagedMock;
import org.silverpeas.kernel.test.extension.EnableSilverTestEnv;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests on the access to the rich description of a folder from the user session of a Kmelia
 * instance: with the rights on folders enabled, the description of a folder must never be served
 * to a user who cannot access that folder.
 * @author mmoquillon
 */
@EnableSilverTestEnv(context = JEETestContext.class)
class FolderDescriptionAccessTest {

  private static final String KMELIA_ID = "kmelia1";
  private static final String USER_ID = "8";
  private static final String RESTRICTED_FOLDER_ID = "26";
  private static final String OPEN_FOLDER_ID = "4";
  private static final String DESCRIPTION = "<p>The description of the folder</p>";

  @TestManagedMock
  private NodeAccessControl nodeAccessControl;

  private final KmeliaSessionController controller = mock(KmeliaSessionController.class);

  @BeforeEach
  void setUp() {
    when(controller.getComponentId()).thenReturn(KMELIA_ID);
    when(controller.getUserId()).thenReturn(USER_ID);
    when(controller.isWysiwygOnTopicsEnabled()).thenReturn(true);
    when(controller.isRightsOnTopicsEnabled()).thenReturn(true);
    when(controller.loadFolderDescription(anyString())).thenReturn(DESCRIPTION);
    doCallRealMethod().when(controller).getWysiwygOnTopic(any());
    doCallRealMethod().when(controller).getWysiwygOnTopic();
    doCallRealMethod().when(controller).isTopicAvailable(anyString());
    when(nodeAccessControl.isUserAuthorized(eq(USER_ID), any(NodePK.class))).thenAnswer(
        i -> OPEN_FOLDER_ID.equals(i.getArgument(1, NodePK.class).getId()));
  }

  @Test
  void theDescriptionOfAFolderTheUserCannotAccessIsNotServed() {
    assertThat(controller.getWysiwygOnTopic(RESTRICTED_FOLDER_ID), is(emptyString()));
    verify(nodeAccessControl).isUserAuthorized(USER_ID, new NodePK(RESTRICTED_FOLDER_ID, KMELIA_ID));
    verify(controller, never()).loadFolderDescription(anyString());
  }

  @Test
  void theDescriptionOfAFolderTheUserCanAccessIsServed() {
    assertThat(controller.getWysiwygOnTopic(OPEN_FOLDER_ID), is(DESCRIPTION));
    verify(controller).loadFolderDescription(OPEN_FOLDER_ID);
  }

  @Test
  void theDescriptionOfTheCurrentFolderTheUserCannotAccessIsNotServed() {
    when(controller.getCurrentFolderId()).thenReturn(RESTRICTED_FOLDER_ID);
    assertThat(controller.getWysiwygOnTopic(), is(emptyString()));
    verify(controller, never()).loadFolderDescription(anyString());
  }

  @Test
  void theDescriptionOfTheCurrentFolderTheUserCanAccessIsServed() {
    when(controller.getCurrentFolderId()).thenReturn(OPEN_FOLDER_ID);
    assertThat(controller.getWysiwygOnTopic(), is(DESCRIPTION));
    verify(controller).loadFolderDescription(OPEN_FOLDER_ID);
  }

  @Test
  void theDescriptionOfAnyFolderIsServedWhenTheRightsOnFoldersAreDisabled() {
    when(controller.isRightsOnTopicsEnabled()).thenReturn(false);
    assertThat(controller.getWysiwygOnTopic(RESTRICTED_FOLDER_ID), is(DESCRIPTION));
    verifyNoInteractions(nodeAccessControl);
  }

  @Test
  void noDescriptionIsServedWhenTheDescriptionOfFoldersIsDisabled() {
    when(controller.isWysiwygOnTopicsEnabled()).thenReturn(false);
    assertThat(controller.getWysiwygOnTopic(OPEN_FOLDER_ID), is(emptyString()));
    verify(controller, never()).loadFolderDescription(anyString());
  }
}
