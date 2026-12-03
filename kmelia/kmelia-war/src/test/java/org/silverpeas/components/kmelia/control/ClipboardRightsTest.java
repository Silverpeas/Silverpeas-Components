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
import org.silverpeas.core.admin.service.OrganizationController;
import org.silverpeas.core.admin.user.model.User;
import org.silverpeas.core.clipboard.ClipboardException;
import org.silverpeas.core.clipboard.ClipboardSelection;
import org.silverpeas.core.contribution.publication.model.Location;
import org.silverpeas.core.contribution.publication.model.PublicationDetail;
import org.silverpeas.core.contribution.publication.model.PublicationPK;
import org.silverpeas.core.contribution.publication.model.PublicationSelection;
import org.silverpeas.core.contribution.publication.service.PublicationService;
import org.silverpeas.core.node.model.NodeDetail;
import org.silverpeas.core.node.model.NodePK;
import org.silverpeas.core.node.model.NodeSelection;
import org.silverpeas.core.security.authorization.PublicationAccessControl;
import org.silverpeas.core.test.unit.extention.JEETestContext;
import org.silverpeas.kernel.test.annotations.TestManagedMock;
import org.silverpeas.kernel.test.extension.EnableSilverTestEnv;

import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests on the rights checked by the clipboard of a Kmelia instance: a publication can be cut
 * only from the current folder in which it is, by a user allowed to remove it from that folder; the
 * publications in the clipboard can be pasted only into a folder in which the user can create
 * publications, and the folders only into a folder the user administrates.
 * @author mmoquillon
 */
@EnableSilverTestEnv(context = JEETestContext.class)
class ClipboardRightsTest {

  private static final String KMELIA_ID = "kmelia1";
  private static final String OTHER_KMELIA_ID = "kmelia2";
  private static final String USER_ID = "8";
  private static final String OTHER_USER_ID = "9";
  private static final String PUBLICATION_ID = "4";
  private static final NodePK CURRENT_FOLDER = new NodePK("4", KMELIA_ID);

  @TestManagedMock
  private PublicationAccessControl publicationAccessControl;
  @TestManagedMock
  private OrganizationController organizationController;

  private final PublicationService publicationService = mock(PublicationService.class);
  private final KmeliaSessionController controller = mock(KmeliaSessionController.class);

  @BeforeEach
  void setUp() throws ClipboardException {
    when(controller.getComponentId()).thenReturn(KMELIA_ID);
    when(controller.getUserId()).thenReturn(USER_ID);
    when(controller.getCurrentFolderPK()).thenReturn(CURRENT_FOLDER);
    when(controller.getPublicationService()).thenReturn(publicationService);
    doCallRealMethod().when(controller).cutPublication(anyString());
    doCallRealMethod().when(controller).canBeCutFrom(any(), any());
    doCallRealMethod().when(controller).canPastePublicationsInto(any());
    doCallRealMethod().when(controller).isPublicationAllowed(anyBoolean());
    when(controller.isTreeStructure()).thenReturn(true);
    doCallRealMethod().when(controller).canPasteFoldersInto(any());
    doCallRealMethod().when(controller).getPastableSelections(any());
    doCallRealMethod().when(controller).isTopicAdmin(anyString());
    when(publicationAccessControl.isUserAuthorized(eq(USER_ID), any(PublicationPK.class)))
        .thenReturn(true);
  }

  @Test
  void aReaderCannotCutAPublication() {
    aPublication(OTHER_USER_ID, KMELIA_ID, location(CURRENT_FOLDER, false));
    userHasProfileInFolder(CURRENT_FOLDER, KmeliaHelper.ROLE_READER);

    assertThrows(ClipboardException.class, () -> controller.cutPublication(PUBLICATION_ID));
    verifyNothingCut();
  }

  @Test
  void aPublicationOfAnotherInstanceCannotBeCutFromTheCurrentFolder() {
    aPublication(OTHER_USER_ID, OTHER_KMELIA_ID, location(new NodePK("3", OTHER_KMELIA_ID), false));
    userHasProfileInFolder(CURRENT_FOLDER, KmeliaHelper.ROLE_PUBLISHER);

    assertThrows(ClipboardException.class, () -> controller.cutPublication(PUBLICATION_ID));
    verifyNothingCut();
  }

  @Test
  void aPublicationOfAnotherFolderCannotBeCutFromTheCurrentFolder() {
    aPublication(OTHER_USER_ID, KMELIA_ID, location(new NodePK("5", KMELIA_ID), false));
    userHasProfileInFolder(CURRENT_FOLDER, KmeliaHelper.ROLE_PUBLISHER);

    assertThrows(ClipboardException.class, () -> controller.cutPublication(PUBLICATION_ID));
    verifyNothingCut();
  }

  @Test
  void aPublicationTheUserCannotAccessCannotBeCut() {
    aPublication(OTHER_USER_ID, KMELIA_ID, location(CURRENT_FOLDER, false));
    userHasProfileInFolder(CURRENT_FOLDER, KmeliaHelper.ROLE_PUBLISHER);
    when(publicationAccessControl.isUserAuthorized(eq(USER_ID), any(PublicationPK.class)))
        .thenReturn(false);

    assertThrows(ClipboardException.class, () -> controller.cutPublication(PUBLICATION_ID));
    verifyNothingCut();
  }

  @Test
  void aWriterCannotCutThePublicationOfAnotherUserWithoutCoWriting() {
    aPublication(OTHER_USER_ID, KMELIA_ID, location(CURRENT_FOLDER, false));
    userHasProfileInFolder(CURRENT_FOLDER, KmeliaHelper.ROLE_WRITER);

    assertThrows(ClipboardException.class, () -> controller.cutPublication(PUBLICATION_ID));
    verifyNothingCut();
  }

  @Test
  void aWriterCutsHisOwnPublication() throws ClipboardException {
    aPublication(USER_ID, KMELIA_ID, location(CURRENT_FOLDER, false));
    userHasProfileInFolder(CURRENT_FOLDER, KmeliaHelper.ROLE_WRITER);

    controller.cutPublication(PUBLICATION_ID);
    verify(controller).addClipboardSelection(any(ClipboardSelection.class));
  }

  @Test
  void aPublisherCutsAPublicationOfTheCurrentFolder() throws ClipboardException {
    aPublication(OTHER_USER_ID, KMELIA_ID, location(CURRENT_FOLDER, false));
    userHasProfileInFolder(CURRENT_FOLDER, KmeliaHelper.ROLE_PUBLISHER);

    controller.cutPublication(PUBLICATION_ID);
    verify(controller).addClipboardSelection(any(ClipboardSelection.class));
  }

  @Test
  void aPublisherCutsTheAliasOfAPublicationInTheCurrentFolder() throws ClipboardException {
    aPublication(OTHER_USER_ID, OTHER_KMELIA_ID, location(new NodePK("3", OTHER_KMELIA_ID), false),
        location(CURRENT_FOLDER, true));
    userHasProfileInFolder(CURRENT_FOLDER, KmeliaHelper.ROLE_PUBLISHER);

    controller.cutPublication(PUBLICATION_ID);
    verify(controller).addClipboardSelection(any(ClipboardSelection.class));
  }

  @Test
  void noPublicationCanBePastedIntoAFolderTheUserIsOnlyReaderOf() {
    final NodeDetail target = aFolder("6");
    userHasProfileInFolder(target.getNodePK(), KmeliaHelper.ROLE_READER);
    assertThat(controller.canPastePublicationsInto(target), is(false));
  }

  @Test
  void noPublicationCanBePastedIntoAFolderTheUserHasNoRightOn() {
    final NodeDetail target = aFolder("6");
    userHasProfileInFolder(target.getNodePK(), null);
    assertThat(controller.canPastePublicationsInto(target), is(false));
  }

  @Test
  void publicationsCanBePastedIntoAFolderInWhichTheUserCanCreatePublications() {
    final NodeDetail target = aFolder("6");
    userHasProfileInFolder(target.getNodePK(), KmeliaHelper.ROLE_WRITER);
    assertThat(controller.canPastePublicationsInto(target), is(true));
  }

  @Test
  void noPublicationCanBePastedIntoTheRootFolderWhenItCannotHoldAny() {
    final NodeDetail target = aFolder(NodePK.ROOT_NODE_ID);
    userHasProfileInFolder(target.getNodePK(), KmeliaHelper.ROLE_ADMIN);
    when(controller.getNbPublicationsOnRoot()).thenReturn(5);
    assertThat(controller.canPastePublicationsInto(target), is(false));
  }

  @Test
  void foldersCanBePastedIntoAFolderTheUserAdministrates() {
    final NodeDetail target = aFolder("6");
    userHasProfileInFolder(target.getNodePK(), KmeliaHelper.ROLE_ADMIN);
    assertThat(controller.canPasteFoldersInto(target), is(true));
  }

  @Test
  void noFolderCanBePastedIntoAFolderTheUserDoesNotAdministrate() {
    final NodeDetail target = aFolder("6");
    userHasProfileInFolder(target.getNodePK(), KmeliaHelper.ROLE_PUBLISHER);
    assertThat(controller.canPasteFoldersInto(target), is(false));
  }

  @Test
  void noFolderCanBePastedIntoAFolderTheUserHasNoRightOn() {
    final NodeDetail target = aFolder("6");
    userHasProfileInFolder(target.getNodePK(), null);
    assertThat(controller.canPasteFoldersInto(target), is(false));
  }

  @Test
  void aReaderCanPasteNothing() throws ClipboardException {
    final NodeDetail target = aFolder("6");
    userHasProfileInFolder(target.getNodePK(), KmeliaHelper.ROLE_READER);
    clipboardHolds(aPublicationSelection(), aFolderSelection());
    assertThat(controller.getPastableSelections(target).isEmpty(), is(true));
  }

  @Test
  void aPublisherPastesOnlyThePublicationsOfTheClipboard() throws ClipboardException {
    final NodeDetail target = aFolder("6");
    userHasProfileInFolder(target.getNodePK(), KmeliaHelper.ROLE_PUBLISHER);
    final ClipboardSelection publication = aPublicationSelection();
    clipboardHolds(publication, aFolderSelection());
    assertThat(controller.getPastableSelections(target), is(List.of(publication)));
  }

  @Test
  void anAdministratorPastesTheWholeClipboard() throws ClipboardException {
    final NodeDetail target = aFolder("6");
    userHasProfileInFolder(target.getNodePK(), KmeliaHelper.ROLE_ADMIN);
    final ClipboardSelection publication = aPublicationSelection();
    final ClipboardSelection folder = aFolderSelection();
    clipboardHolds(publication, folder);
    assertThat(controller.getPastableSelections(target), is(List.of(publication, folder)));
  }

  private ClipboardSelection aPublicationSelection() {
    final ClipboardSelection selection = mock(ClipboardSelection.class);
    when(selection.isDataFlavorSupported(PublicationSelection.PublicationDetailFlavor))
        .thenReturn(true);
    return selection;
  }

  private ClipboardSelection aFolderSelection() {
    final ClipboardSelection selection = mock(ClipboardSelection.class);
    when(selection.isDataFlavorSupported(NodeSelection.NodeDetailFlavor)).thenReturn(true);
    return selection;
  }

  private void clipboardHolds(final ClipboardSelection... selections) throws ClipboardException {
    when(controller.getClipboardSelectedObjects()).thenReturn(List.of(selections));
  }

  private void aPublication(final String creatorId, final String instanceId,
      final Location... locations) {
    final User creator = mock(User.class);
    when(creator.getId()).thenReturn(creatorId);
    final PublicationPK pk = new PublicationPK(PUBLICATION_ID, instanceId);
    final PublicationDetail publication = mock(PublicationDetail.class);
    when(publication.getPK()).thenReturn(pk);
    when(publication.getId()).thenReturn(PUBLICATION_ID);
    when(publication.getInstanceId()).thenReturn(instanceId);
    when(publication.getCreator()).thenReturn(creator);
    when(publication.getCreatorId()).thenReturn(creatorId);
    when(controller.getPublicationDetail(PUBLICATION_ID)).thenReturn(publication);
    when(publicationService.getAllLocations(pk)).thenReturn(List.of(locations));
  }

  private Location location(final NodePK folder, final boolean alias) {
    final Location location = spy(new Location(folder.getId(), folder.getInstanceId()));
    doReturn(alias).when(location).isAlias();
    return location;
  }

  private NodeDetail aFolder(final String id) {
    final NodeDetail folder = new NodeDetail();
    folder.setNodePK(new NodePK(id, KMELIA_ID));
    return folder;
  }

  private void userHasProfileInFolder(final NodePK folder, final String profile) {
    when(controller.getUserTopicProfile(folder.getId())).thenReturn(profile);
  }

  private void verifyNothingCut() {
    try {
      verify(controller, never()).addClipboardSelection(any(ClipboardSelection.class));
    } catch (ClipboardException e) {
      throw new AssertionError(e);
    }
  }
}
