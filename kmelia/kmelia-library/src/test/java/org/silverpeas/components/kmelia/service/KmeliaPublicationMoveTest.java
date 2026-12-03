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
package org.silverpeas.components.kmelia.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.silverpeas.components.kmelia.KmeliaContentManager;
import org.silverpeas.components.kmelia.KmeliaPasteDetail;
import org.silverpeas.core.admin.service.AdminController;
import org.silverpeas.core.admin.service.OrganizationController;
import org.silverpeas.core.admin.user.model.User;
import org.silverpeas.core.comment.service.CommentService;
import org.silverpeas.core.contribution.attachment.AttachmentService;
import org.silverpeas.core.contribution.publication.model.Location;
import org.silverpeas.core.contribution.publication.model.PublicationDetail;
import org.silverpeas.core.contribution.publication.model.PublicationPK;
import org.silverpeas.core.contribution.publication.service.PublicationService;
import org.silverpeas.core.node.coordinates.service.CoordinatesService;
import org.silverpeas.core.node.model.NodePK;
import org.silverpeas.core.node.service.NodeService;
import org.silverpeas.core.pdc.pdc.service.PdcClassificationService;
import org.silverpeas.core.pdc.pdc.service.PdcManager;
import org.silverpeas.core.personalorganizer.service.SilverpeasCalendar;
import org.silverpeas.core.security.authorization.ComponentAccessControl;
import org.silverpeas.core.security.authorization.ForbiddenRuntimeException;
import org.silverpeas.core.security.authorization.NodeAccessControl;
import org.silverpeas.core.security.authorization.PublicationAccessControl;
import org.silverpeas.core.silverstatistics.access.service.StatisticService;
import org.silverpeas.core.test.unit.extention.JEETestContext;
import org.silverpeas.kernel.test.annotations.TestManagedMock;
import org.silverpeas.kernel.test.annotations.TestedBean;
import org.silverpeas.kernel.test.extension.EnableSilverTestEnv;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests on the move of a publication from a folder to another one of the same Kmelia
 * instance, as requested by a drag and drop in the tree view: only a publication located in the
 * source folder of that instance can be moved, and only by a user allowed to cut it from that
 * folder and to paste it into the target one.
 * @author mmoquillon
 */
@EnableSilverTestEnv(context = JEETestContext.class)
class KmeliaPublicationMoveTest {

  private static final String INSTANCE_ID = "kmelia1";
  private static final String OTHER_INSTANCE_ID = "kmelia2";
  private static final String USER_ID = "8";
  private static final String OTHER_USER_ID = "9";
  private static final NodePK SOURCE_FOLDER = new NodePK("4", INSTANCE_ID);
  private static final NodePK TARGET_FOLDER = new NodePK(NodePK.BIN_NODE_ID, INSTANCE_ID);

  @TestManagedMock
  private OrganizationController organizationController;
  @TestManagedMock
  private NodeService nodeService;
  @TestManagedMock
  private PublicationService publicationService;
  @TestManagedMock
  private StatisticService statisticService;
  @TestManagedMock
  private PdcManager pdcManager;
  @TestManagedMock
  private CoordinatesService coordinatesService;
  @TestManagedMock
  private CommentService commentService;
  @TestManagedMock
  private AdminController adminController;
  @TestManagedMock
  private SilverpeasCalendar calendar;
  @TestManagedMock
  private PdcClassificationService pdcClassificationService;
  @TestManagedMock
  private KmeliaContentManager kmeliaContentManager;
  @TestManagedMock
  private PublicationAccessControl publicationAccessControl;
  @TestManagedMock
  private NodeAccessControl nodeAccessControl;
  @TestManagedMock
  private ComponentAccessControl componentAccessControl;
  @TestManagedMock
  private AttachmentService attachmentService;
  @TestedBean
  private DefaultKmeliaService testedService;

  private DefaultKmeliaService kmeliaService;
  private KmeliaPasteDetail pasteContext;

  @BeforeEach
  void setup() {
    // spying the tested bean to stub the computing of the user profiles on the folders; the target
    // folder is the bin of the instance: a moved publication is detached from its folders
    kmeliaService = spy(testedService);
    pasteContext = new KmeliaPasteDetail(TARGET_FOLDER);
    pasteContext.setFromPK(SOURCE_FOLDER);
    pasteContext.setUserId(USER_ID);
  }

  @Test
  void aPublicationOfAnotherInstanceCannotBeMovedIntoTheInstance() {
    final PublicationPK pubPK = new PublicationPK("4", INSTANCE_ID);
    // the publication is in fact in another instance, whatever the instance given in its key
    aPublication(pubPK, new PublicationPK("4", OTHER_INSTANCE_ID), OTHER_USER_ID,
        new Location("3", OTHER_INSTANCE_ID));
    userHasProfiles(KmeliaHelper.ROLE_PUBLISHER, KmeliaHelper.ROLE_PUBLISHER);

    assertThrows(ForbiddenRuntimeException.class,
        () -> kmeliaService.movePublicationInSameApplication(pubPK, SOURCE_FOLDER, pasteContext));

    verify(publicationService, never()).removeAllFathers(any(PublicationPK.class));
    verify(publicationService, never()).movePublication(any(), any(), anyBoolean());
  }

  @Test
  void aPublicationNotInTheSourceFolderCannotBeMoved() {
    final PublicationPK pubPK = new PublicationPK("4", INSTANCE_ID);
    // the publication is in a folder of the instance other than the given source folder
    aPublication(pubPK, pubPK, OTHER_USER_ID, new Location("5", INSTANCE_ID));
    userHasProfiles(KmeliaHelper.ROLE_PUBLISHER, KmeliaHelper.ROLE_PUBLISHER);

    assertThrows(ForbiddenRuntimeException.class,
        () -> kmeliaService.movePublicationInSameApplication(pubPK, SOURCE_FOLDER, pasteContext));

    verify(publicationService, never()).removeAllFathers(any(PublicationPK.class));
  }

  @Test
  void aPublicationAliasedInTheSourceFolderCannotBeMovedFromIt() {
    final PublicationPK pubPK = new PublicationPK("4", OTHER_INSTANCE_ID);
    final Location alias = spy(new Location(SOURCE_FOLDER.getId(), INSTANCE_ID));
    doReturn(true).when(alias).isAlias();
    aPublication(pubPK, pubPK, OTHER_USER_ID, new Location("3", OTHER_INSTANCE_ID), alias);
    userHasProfiles(KmeliaHelper.ROLE_PUBLISHER, KmeliaHelper.ROLE_PUBLISHER);

    assertThrows(ForbiddenRuntimeException.class,
        () -> kmeliaService.movePublicationInSameApplication(pubPK, SOURCE_FOLDER, pasteContext));

    verify(publicationService, never()).removeAllFathers(any(PublicationPK.class));
  }

  @Test
  void anUnknownPublicationCannotBeMoved() {
    final PublicationPK pubPK = new PublicationPK("404", INSTANCE_ID);
    userHasProfiles(KmeliaHelper.ROLE_PUBLISHER, KmeliaHelper.ROLE_PUBLISHER);

    assertThrows(ForbiddenRuntimeException.class,
        () -> kmeliaService.movePublicationInSameApplication(pubPK, SOURCE_FOLDER, pasteContext));

    verify(publicationService, never()).removeAllFathers(any(PublicationPK.class));
  }

  @Test
  void aPublisherMovesAPublicationOfTheSourceFolder() {
    final PublicationPK pubPK = new PublicationPK("4", INSTANCE_ID);
    aPublication(pubPK, pubPK, OTHER_USER_ID, new Location(SOURCE_FOLDER.getId(), INSTANCE_ID));
    userHasProfiles(KmeliaHelper.ROLE_PUBLISHER, KmeliaHelper.ROLE_PUBLISHER);

    kmeliaService.movePublicationInSameApplication(pubPK, SOURCE_FOLDER, pasteContext);

    verify(publicationService).removeAllFathers(pubPK);
  }

  @Test
  void aWriterMovesHisOwnPublicationOfTheSourceFolder() {
    final PublicationPK pubPK = new PublicationPK("4", INSTANCE_ID);
    aPublication(pubPK, pubPK, USER_ID, new Location(SOURCE_FOLDER.getId(), INSTANCE_ID));
    userHasProfiles(KmeliaHelper.ROLE_WRITER, KmeliaHelper.ROLE_WRITER);

    kmeliaService.movePublicationInSameApplication(pubPK, SOURCE_FOLDER, pasteContext);

    verify(publicationService).removeAllFathers(pubPK);
  }

  @Test
  void aWriterCannotMoveThePublicationOfAnotherUserWithoutCoWriting() {
    final PublicationPK pubPK = new PublicationPK("4", INSTANCE_ID);
    aPublication(pubPK, pubPK, OTHER_USER_ID, new Location(SOURCE_FOLDER.getId(), INSTANCE_ID));
    userHasProfiles(KmeliaHelper.ROLE_WRITER, KmeliaHelper.ROLE_WRITER);

    assertThrows(ForbiddenRuntimeException.class,
        () -> kmeliaService.movePublicationInSameApplication(pubPK, SOURCE_FOLDER, pasteContext));

    verify(publicationService, never()).removeAllFathers(any(PublicationPK.class));
  }

  @Test
  void aPublicationCannotBeMovedIntoAFolderTheUserHasNoRightOn() {
    final PublicationPK pubPK = new PublicationPK("4", INSTANCE_ID);
    aPublication(pubPK, pubPK, OTHER_USER_ID, new Location(SOURCE_FOLDER.getId(), INSTANCE_ID));
    userHasProfiles(KmeliaHelper.ROLE_PUBLISHER, null);

    assertThrows(ForbiddenRuntimeException.class,
        () -> kmeliaService.movePublicationInSameApplication(pubPK, SOURCE_FOLDER, pasteContext));

    verify(publicationService, never()).removeAllFathers(any(PublicationPK.class));
  }

  @Test
  void aPublicationCannotBeMovedIntoAFolderTheUserIsOnlyReaderOf() {
    final PublicationPK pubPK = new PublicationPK("4", INSTANCE_ID);
    aPublication(pubPK, pubPK, OTHER_USER_ID, new Location(SOURCE_FOLDER.getId(), INSTANCE_ID));
    userHasProfiles(KmeliaHelper.ROLE_PUBLISHER, KmeliaHelper.ROLE_READER);

    assertThrows(ForbiddenRuntimeException.class,
        () -> kmeliaService.movePublicationInSameApplication(pubPK, SOURCE_FOLDER, pasteContext));

    verify(publicationService, never()).removeAllFathers(any(PublicationPK.class));
  }

  private void aPublication(final PublicationPK requestedPK, final PublicationPK storedPK,
      final String creatorId, final Location... locations) {
    final User creator = mock(User.class);
    when(creator.getId()).thenReturn(creatorId);
    final PublicationDetail publication = mock(PublicationDetail.class);
    when(publication.getPK()).thenReturn(storedPK);
    when(publication.getId()).thenReturn(storedPK.getId());
    when(publication.getInstanceId()).thenReturn(storedPK.getInstanceId());
    when(publication.getCreator()).thenReturn(creator);
    when(publication.getCreatorId()).thenReturn(creatorId);
    when(publicationService.getDetail(requestedPK)).thenReturn(publication);
    when(publicationService.getAllLocations(storedPK)).thenReturn(List.of(locations));
    when(publicationService.getMainLocation(storedPK)).thenReturn(
        Arrays.stream(locations).filter(l -> !l.isAlias()).findFirst());
  }

  private void userHasProfiles(final String profileInSource, final String profileInTarget) {
    doReturn(profileInSource).when(kmeliaService).getUserTopicProfile(SOURCE_FOLDER, USER_ID);
    doReturn(profileInTarget).when(kmeliaService).getUserTopicProfile(TARGET_FOLDER, USER_ID);
  }
}
