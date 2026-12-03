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
package org.silverpeas.components.kmelia.control;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.silverpeas.components.kmelia.service.KmeliaHelper;
import org.silverpeas.components.kmelia.service.KmeliaService;
import org.silverpeas.core.node.model.NodeDetail;
import org.silverpeas.core.node.model.NodePK;
import org.silverpeas.core.security.authorization.ForbiddenRuntimeException;
import org.silverpeas.core.test.unit.extention.JEETestContext;
import org.silverpeas.kernel.test.extension.EnableSilverTestEnv;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests on the rights checked when managing the folders of a Kmelia instance: only an
 * administrator of a folder can create a sub-folder into it or change its visibility.
 * @author mmoquillon
 */
@EnableSilverTestEnv(context = JEETestContext.class)
class FolderManagementRightsTest {

  private static final String KMELIA_ID = "kmelia1";
  private static final String USER_ID = "8";
  private static final String FOLDER_ID = "4";
  private static final String VISIBLE = NodeDetail.STATUS_VISIBLE;
  private static final String INVISIBLE = NodeDetail.STATUS_INVISIBLE;

  private final KmeliaService kmeliaService = mock(KmeliaService.class);
  private final KmeliaSessionController controller = mock(KmeliaSessionController.class);

  @BeforeEach
  void setUp() {
    when(controller.getComponentId()).thenReturn(KMELIA_ID);
    when(controller.getUserId()).thenReturn(USER_ID);
    when(controller.getKmeliaService()).thenReturn(kmeliaService);
    doCallRealMethod().when(controller).addSubTopic(any(), anyString(), anyString());
    doCallRealMethod().when(controller).changeTopicStatus(anyString(), anyString(), anyBoolean());
    doCallRealMethod().when(controller).isTopicAdmin(anyString());
    when(kmeliaService.addSubTopic(any(), any(), anyString()))
        .thenAnswer(i -> withId(i.getArgument(1), "10"));
  }

  @Test
  void aReaderCannotCreateAFolder() {
    userHasProfileInFolder(FOLDER_ID, KmeliaHelper.ROLE_READER);
    final NodeDetail folder = aNewFolder();
    assertThrows(ForbiddenRuntimeException.class,
        () -> controller.addSubTopic(folder, "None", FOLDER_ID));
    verify(kmeliaService, never()).addSubTopic(any(), any(), anyString());
  }

  @Test
  void aPublisherCannotCreateAFolder() {
    userHasProfileInFolder(FOLDER_ID, KmeliaHelper.ROLE_PUBLISHER);
    final NodeDetail folder = aNewFolder();
    assertThrows(ForbiddenRuntimeException.class,
        () -> controller.addSubTopic(folder, "None", FOLDER_ID));
    verify(kmeliaService, never()).addSubTopic(any(), any(), anyString());
  }

  @Test
  void anAdministratorOfAnotherFolderCannotCreateAFolderIntoThisOne() {
    userHasProfileInFolder("5", KmeliaHelper.ROLE_ADMIN);
    userHasProfileInFolder(FOLDER_ID, KmeliaHelper.ROLE_PUBLISHER);
    final NodeDetail folder = aNewFolder();
    assertThrows(ForbiddenRuntimeException.class,
        () -> controller.addSubTopic(folder, "None", FOLDER_ID));
    verify(kmeliaService, never()).addSubTopic(any(), any(), anyString());
  }

  @Test
  void anAdministratorOfTheFolderCreatesASubFolder() {
    userHasProfileInFolder(FOLDER_ID, KmeliaHelper.ROLE_ADMIN);
    controller.addSubTopic(aNewFolder(), "None", FOLDER_ID);
    verify(kmeliaService).addSubTopic(eq(new NodePK(FOLDER_ID, KMELIA_ID)), any(), eq("None"));
  }

  @Test
  void aReaderCannotChangeTheVisibilityOfAFolder() {
    userHasProfileInFolder(FOLDER_ID, KmeliaHelper.ROLE_READER);
    assertThrows(ForbiddenRuntimeException.class,
        () -> controller.changeTopicStatus(INVISIBLE, FOLDER_ID, true));
    verify(kmeliaService, never()).changeTopicStatus(anyString(), any(), anyBoolean());
  }

  @Test
  void aPublisherCannotChangeTheVisibilityOfAFolder() {
    userHasProfileInFolder(FOLDER_ID, KmeliaHelper.ROLE_PUBLISHER);
    assertThrows(ForbiddenRuntimeException.class,
        () -> controller.changeTopicStatus(VISIBLE, FOLDER_ID, false));
    verify(kmeliaService, never()).changeTopicStatus(anyString(), any(), anyBoolean());
  }

  @Test
  void anAdministratorOfTheFolderChangesItsVisibility() {
    userHasProfileInFolder(FOLDER_ID, KmeliaHelper.ROLE_ADMIN);
    controller.changeTopicStatus(INVISIBLE, FOLDER_ID, true);
    verify(kmeliaService).changeTopicStatus(INVISIBLE, new NodePK(FOLDER_ID, KMELIA_ID), true);
  }

  private NodeDetail aNewFolder() {
    return new NodeDetail("-1", "Folder", "A folder", 0, "X");
  }

  private NodeDetail withId(final NodeDetail folder, final String id) {
    folder.getNodePK().setId(id);
    return folder;
  }

  private void userHasProfileInFolder(final String folderId, final String profile) {
    when(controller.getUserTopicProfile(folderId)).thenReturn(profile);
  }
}
