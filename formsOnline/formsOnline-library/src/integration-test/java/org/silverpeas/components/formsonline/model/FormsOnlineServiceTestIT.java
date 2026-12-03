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

package org.silverpeas.components.formsonline.model;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit.Arquillian;
import org.jboss.shrinkwrap.api.Archive;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.silverpeas.core.admin.PaginationPage;
import org.silverpeas.core.admin.user.model.User;
import org.silverpeas.core.contribution.model.ContributionIdentifier;
import org.silverpeas.core.contribution.model.CoreContributionType;
import org.silverpeas.core.test.BasicWarBuilder;

import jakarta.inject.Inject;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.silverpeas.components.formsonline.model.FormInstance.*;
import static org.silverpeas.components.formsonline.model.FormInstanceValidationType.*;
import static org.silverpeas.core.contribution.ContributionStatus.REFUSED;
import static org.silverpeas.core.contribution.ContributionStatus.VALIDATED;

/**
 * @author silveryocha
 */
@RunWith(Arquillian.class)
public class FormsOnlineServiceTestIT extends AbstractFormsOnlineIT {

  @Deployment
  public static Archive<?> createTestArchive() {
    return BasicWarBuilder.onWarForTestClass(FormsOnlineDAOJdbcIT.class)
        .testFocusedOn(warBuilder -> {
          warBuilder.addMavenDependenciesWithPersistence("org.silverpeas.core:silverpeas-core");
          warBuilder.addMavenDependencies("org.silverpeas.core.services:silverpeas-core-tagcloud");
          warBuilder.addPackages(true, "org.silverpeas.components.formsonline");
          warBuilder.addAsResource("org/silverpeas");
        }).build();
  }

  @Inject
  private FormsOnlineService service;

  @Test
  public void getAllUserRequests() throws FormsOnlineException {
    createDynamicContextOfData(2, 90,
        new String[]{
        "1", "1", "1", "1", "1", "1", "1", "1", "1",
        "2", "2", "2", "2", "2", "2", "2", "2", "2"
        },
        new Integer[] {
            STATE_DRAFT,
            STATE_UNREAD,
            STATE_READ,
            STATE_READ,
            STATE_REFUSED,
            STATE_REFUSED,
            STATE_VALIDATED,
            STATE_VALIDATED,
            STATE_ARCHIVED
        },
        new Object[] {
            null,
            null,
            null,
            new Object[][] {
                {VALIDATOR_ID_29, HIERARCHICAL, VALIDATED, false, H_DATE, "OK"}
            },
            new Object[][] {
                {VALIDATOR_ID_29, HIERARCHICAL, REFUSED, false, H_DATE, "Ha non"}
            },
            new Object[][] {
                {VALIDATOR_ID_29, HIERARCHICAL, VALIDATED, false, H_DATE, "OK"},
                {VALIDATOR_ID_31, FINAL, REFUSED, false, F_DATE, "En fait non !"}
            },
            new Object[][] {
                {VALIDATOR_ID_30, INTERMEDIATE, VALIDATED, false, I_DATE, "OK"},
                {VALIDATOR_ID_31, FINAL, VALIDATED, false, F_DATE, "OK !"}
            },
            new Object[][] {
                {VALIDATOR_ID_29, HIERARCHICAL, VALIDATED, true, H_DATE, "OK"},
                {VALIDATOR_ID_30, INTERMEDIATE, VALIDATED, true, I_DATE, "OK aussi"},
                {VALIDATOR_ID_31, FINAL, VALIDATED, false, F_DATE, "Bon ben d'accord alors"}
            },
            new Object[][] {
                {VALIDATOR_ID_30, HIERARCHICAL, VALIDATED, false, H_DATE, "OK ARCH"},
                {VALIDATOR_ID_31, FINAL, VALIDATED, false, F_DATE, "OK ! ARCH"}
            }
          });
    RequestsByStatus requestsByStatus = service
        .getAllUserRequests(DYNAMIC_DATA_INSTANCE_ID, DEFAULT_CREATOR_IDS[0], null);
    assertThat(requestsByStatus, notNullValue());
    assertThat(requestsByStatus.getAll(), hasSize(90));
    assertThat(requestsByStatus.getDraft(), hasSize(10));
    assertThat(requestsByStatus.getToValidate(), hasSize(30));
    assertThat(requestsByStatus.getValidated(), hasSize(20));
    assertThat(requestsByStatus.getDenied(), hasSize(20));
    assertThat(requestsByStatus.getArchived(), hasSize(10));
    // with pagination
    requestsByStatus = service.getAllUserRequests(DYNAMIC_DATA_INSTANCE_ID, DEFAULT_CREATOR_IDS[0],
        new PaginationPage(2, 9));
    assertThat(requestsByStatus, notNullValue());
    assertThat(requestsByStatus.getAll(), hasSize(9));
    // unknown
    requestsByStatus = service.getAllUserRequests("unknownInstanceId", DEFAULT_CREATOR_IDS[0], null);
    assertThat(requestsByStatus, notNullValue());
    assertThat(requestsByStatus.isEmpty(), is(true));
  }

  /**
   * A request is a contribution that can be resolved by its identifier. This is required by the
   * transverse services of Silverpeas Core (for example the REST resource serving the form content
   * of a contribution) to apply the access rule of the request (only its creator and its validators
   * can access it) and not only the access to the component instance.
   */
  @Test
  public void getContributionById() throws FormsOnlineException {
    // request 20 in the static dataset: created by user 1 (a sender), form 1000 whose only
    // receiver (validator) is user 29.
    final Optional<FormInstance> contribution = service.getContributionById(
        ContributionIdentifier.from(DEFAULT_INSTANCE_ID, "20", CoreContributionType.UNKNOWN));
    assertThat(contribution.isPresent(), is(true));
    final FormInstance request = contribution.get();
    assertThat(request.getId(), is("20"));
    assertThat(request.getCreatorId(), is("1"));
    // the form has been loaded, so the access rule of the request can be evaluated
    assertThat(request.canBeAccessedBy(User.getById("1")), is(true));
    assertThat(request.canBeAccessedBy(User.getById("29")), is(true));
    // another sender, neither creator nor validator, cannot access the request
    assertThat(request.canBeAccessedBy(User.getById("2")), is(false));
    // an unknown request isn't resolved
    assertThat(service.getContributionById(
        ContributionIdentifier.from(DEFAULT_INSTANCE_ID, "9999", CoreContributionType.UNKNOWN))
        .isPresent(), is(false));
  }
}