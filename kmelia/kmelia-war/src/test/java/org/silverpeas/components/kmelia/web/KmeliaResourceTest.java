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
 * "https://www.silverpeas.org/legal/floss_exception.html"
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.silverpeas.components.kmelia.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.silverpeas.components.kmelia.service.KmeliaService;
import org.silverpeas.core.admin.service.OrganizationController;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.admin.user.model.User;
import org.silverpeas.core.contribution.publication.model.PublicationDetail;
import org.silverpeas.core.contribution.publication.model.PublicationPK;
import org.silverpeas.core.security.authorization.AccessControlContext;
import org.silverpeas.core.security.authorization.AccessControlOperation;
import org.silverpeas.core.security.authorization.PublicationAccessControl;
import org.silverpeas.core.test.unit.extention.JEETestContext;
import org.silverpeas.core.web.rs.RESTRequestContext;
import org.silverpeas.core.webapi.publication.PublicationEntity;
import org.silverpeas.kernel.test.annotations.TestManagedMock;
import org.silverpeas.kernel.test.annotations.TestedBean;
import org.silverpeas.kernel.test.extension.EnableSilverTestEnv;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response.Status;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests on the writing of the publications through the REST publication resource of Kmelia.
 * The authorization performed by the REST framework only validates the access of the user to the
 * component instance referred by the URL, whatever the role played in it, whereas the publication
 * to update is entirely defined by the request body: its identifier, its component instance and
 * its authorship are all given by the client. They guard the resource against the update of a
 * publication of another component instance, against the update of a publication the user isn't
 * allowed to modify, and against the usurpation of the authorship of the publication.
 * @author mmoquillon
 */
@EnableSilverTestEnv(context = JEETestContext.class)
class KmeliaResourceTest {

  private static final String THE_INSTANCE = "kmelia1";
  private static final String ANOTHER_INSTANCE = "kmelia21";
  private static final String PUBLICATION_ID = "27";
  private static final String REQUESTER_ID = "2008";
  private static final String AUTHOR_ID = "2021";

  @TestManagedMock
  private OrganizationController organizationController;
  @TestManagedMock
  private KmeliaService kmeliaService;
  @TestManagedMock
  private PublicationAccessControl publicationAccessControl;
  @TestedBean
  private KmeliaResource testedResource;

  private KmeliaResource resource;
  private User requester;

  @BeforeEach
  void setUpResourceOnBehalfOfTheRequester() {
    requester = mock(User.class);
    when(requester.getId()).thenReturn(REQUESTER_ID);
    resource = onBehalfOfTheRequester(testedResource);
  }

  /**
   * The attack of the advisory GHSA-hg79-r7q4-9g79: the body refers the component instance of the
   * URL whereas the publication with the given identifier is in another one.
   */
  @Test
  void aPublicationOfAnotherInstanceCannotBeUpdatedEvenIfTheBodyClaimsTheOpposite() {
    givenTheStoredPublication(storedPublicationIn(ANOTHER_INSTANCE));
    when(publicationAccessControl.isUserAuthorized(eq(REQUESTER_ID), any(PublicationDetail.class),
        any(AccessControlContext.class))).thenReturn(true);

    assertThat(statusOf(() -> resource.updatePublication(anEntityFor(THE_INSTANCE))),
        is(Status.FORBIDDEN.getStatusCode()));
    verify(kmeliaService, never()).updatePublication(any(PublicationDetail.class));
  }

  @Test
  void aPublicationOfAnotherInstanceReferredAsSuchCannotBeUpdated() {
    givenTheStoredPublication(storedPublicationIn(ANOTHER_INSTANCE));

    assertThat(statusOf(() -> resource.updatePublication(anEntityFor(ANOTHER_INSTANCE))),
        is(Status.FORBIDDEN.getStatusCode()));
    verify(kmeliaService, never()).updatePublication(any(PublicationDetail.class));
  }

  @Test
  void anUnknownPublicationCannotBeUpdated() {
    givenTheStoredPublication(null);

    assertThat(statusOf(() -> resource.updatePublication(anEntityFor(THE_INSTANCE))),
        is(Status.FORBIDDEN.getStatusCode()));
    verify(kmeliaService, never()).updatePublication(any(PublicationDetail.class));
  }

  /**
   * A writer cannot modify the publications of the other authors, unless co-writing is enabled: a
   * rule the access control on the publications enforces.
   */
  @Test
  void aPublicationTheUserIsNotAllowedToModifyCannotBeUpdated() {
    final PublicationDetail stored = storedPublicationIn(THE_INSTANCE);
    givenTheStoredPublication(stored);
    when(publicationAccessControl.isUserAuthorized(eq(REQUESTER_ID), eq(stored),
        any(AccessControlContext.class))).thenReturn(false);

    assertThat(statusOf(() -> resource.updatePublication(anEntityFor(THE_INSTANCE))),
        is(Status.FORBIDDEN.getStatusCode()));
    verify(kmeliaService, never()).updatePublication(any(PublicationDetail.class));
  }

  @Test
  void theRightToModifyThePublicationIsChecked() {
    final PublicationDetail stored = storedPublicationIn(THE_INSTANCE);
    givenTheStoredPublication(stored);
    when(publicationAccessControl.isUserAuthorized(eq(REQUESTER_ID), eq(stored),
        any(AccessControlContext.class))).thenReturn(true);

    resource.updateFrom(anEntityFor(THE_INSTANCE));

    verify(publicationAccessControl).isUserAuthorized(eq(REQUESTER_ID), eq(stored),
        argThat(c -> c.getOperations().contains(AccessControlOperation.MODIFICATION)));
  }

  @Test
  void aPublicationTheUserCanModifyIsUpdatedWithItsStoredAuthorshipAndStatus() {
    final PublicationDetail stored = storedPublicationIn(THE_INSTANCE);
    givenTheStoredPublication(stored);
    when(publicationAccessControl.isUserAuthorized(eq(REQUESTER_ID), eq(stored),
        any(AccessControlContext.class))).thenReturn(true);

    resource.updateFrom(anEntityFor(THE_INSTANCE));

    final ArgumentCaptor<PublicationDetail> updated =
        ArgumentCaptor.forClass(PublicationDetail.class);
    verify(kmeliaService).updatePublication(updated.capture());
    assertThat(updated.getValue().getPK(), is(stored.getPK()));
    assertThat(updated.getValue().getName(), is("Overwritten"));
    assertThat(updated.getValue().getCreatorId(), is(AUTHOR_ID));
    assertThat(updated.getValue().getUpdaterId(), is(REQUESTER_ID));
    assertThat(updated.getValue().getStatus(), is(PublicationDetail.VALID_STATUS));
  }

  /**
   * Accessing a component instance, which is all the REST framework validates, doesn't entitle to
   * write into it. The refusal must be reported as such and not as an unavailability of the
   * service.
   */
  @Test
  void aPublicationCannotBeCreatedByAUserWithoutTheWriterRole() {
    for (final SilverpeasRole role : new SilverpeasRole[]{SilverpeasRole.READER,
        SilverpeasRole.USER}) {
      givenTheRequesterPlays(role);
      assertThat("the role " + role + " should be denied",
          statusOf(() -> resource.savePublication("0", anEntityFor(THE_INSTANCE))),
          is(Status.FORBIDDEN.getStatusCode()));
    }
    verify(kmeliaService, never()).createPublicationIntoTopic(any(), any());
  }

  private void givenTheRequesterPlays(final SilverpeasRole role) {
    when(organizationController.getUserSilverpeasRolesOn(requester, THE_INSTANCE))
        .thenReturn(List.of(role));
    // the highest role of the user is computed once per resource instance (per request)
    resource = onBehalfOfTheRequester(testedResource);
  }

  /**
   * The component instance and the requester are the ones the REST framework resolves from the
   * URL and from the authentication, which are out of the scope of the checks verified here.
   */
  private KmeliaResource onBehalfOfTheRequester(final KmeliaResource bean) {
    final KmeliaResource requested = spy(bean);
    doReturn(THE_INSTANCE).when(requested).getComponentId();
    final RESTRequestContext context = mock(RESTRequestContext.class);
    when(context.getUser()).thenReturn(requester);
    doReturn(context).when(requested).getSilverpeasContext();
    return requested;
  }

  private void givenTheStoredPublication(final PublicationDetail stored) {
    when(kmeliaService.getPublicationDetail(new PublicationPK(PUBLICATION_ID, THE_INSTANCE)))
        .thenReturn(stored);
  }

  private PublicationDetail storedPublicationIn(final String instanceId) {
    final PublicationDetail stored = PublicationDetail.builder()
        .setPk(new PublicationPK(PUBLICATION_ID, instanceId))
        .setNameAndDescription("Original", "The original publication")
        .build();
    stored.setCreatorId(AUTHOR_ID);
    stored.setUpdaterId(AUTHOR_ID);
    stored.setStatus(PublicationDetail.VALID_STATUS);
    return stored;
  }

  /**
   * The body of the request as sent by the client: the publication is said to be in the given
   * component instance and to be authored by the requester.
   */
  private PublicationEntity anEntityFor(final String instanceId) {
    final PublicationDetail sent = PublicationDetail.builder()
        .setPk(new PublicationPK(PUBLICATION_ID, instanceId))
        .setNameAndDescription("Overwritten", "the requester was here")
        .build();
    sent.setCreatorId(REQUESTER_ID);
    sent.setUpdaterId(REQUESTER_ID);
    final PublicationEntity entity = mock(PublicationEntity.class);
    when(entity.toPublicationDetail()).thenReturn(sent);
    return entity;
  }

  private int statusOf(final Runnable request) {
    final WebApplicationException error = assertThrows(WebApplicationException.class, request::run);
    return error.getResponse().getStatus();
  }
}
