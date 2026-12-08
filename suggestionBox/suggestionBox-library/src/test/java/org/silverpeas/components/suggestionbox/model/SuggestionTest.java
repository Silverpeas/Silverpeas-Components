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
package org.silverpeas.components.suggestionbox.model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.silverpeas.core.admin.service.OrganizationController;
import org.silverpeas.core.admin.user.constant.UserAccessLevel;
import org.silverpeas.core.admin.user.model.UserDetail;
import org.silverpeas.core.contribution.ContributionStatus;
import org.silverpeas.core.persistence.datasource.model.jpa.JpaEntityReflection;
import org.silverpeas.core.security.authorization.ComponentAccessControl;
import org.silverpeas.core.test.unit.extention.JEETestContext;
import org.silverpeas.kernel.test.annotations.TestManagedMock;
import org.silverpeas.kernel.test.extension.EnableSilverTestEnv;

import java.util.Date;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Unit tests on the access rule of a suggestion: a validated suggestion is accessible to any user
 * accessing the suggestion box, whereas a suggestion not yet validated (in draft, refused or
 * pending validation) is only accessible to its author, to the administrators of the platform
 * and, while it is pending validation, to the moderators of the suggestion box. Otherwise a reader
 * could, by its id, rate the draft of another user.
 *
 * @author mmoquillon
 */
@EnableSilverTestEnv(context = JEETestContext.class)
class SuggestionTest {

  private static final String INSTANCE_ID = "suggestionBox1";

  @TestManagedMock
  private ComponentAccessControl componentAccessControl;
  @TestManagedMock
  private OrganizationController organizationController;

  private final UserDetail author = aUser("2005", UserAccessLevel.USER);
  private final UserDetail reader = aUser("2009", UserAccessLevel.USER);
  private final UserDetail moderator = aUser("2004", UserAccessLevel.USER);
  private final UserDetail platformAdmin = aUser("0", UserAccessLevel.ADMINISTRATOR);
  private final UserDetail outsider = aUser("2021", UserAccessLevel.USER);

  @BeforeEach
  void setUp() {
    when(componentAccessControl.isUserAuthorized(anyString(), anyString())).thenReturn(true);
    when(componentAccessControl.isUserAuthorized(outsider.getId(), INSTANCE_ID)).thenReturn(false);
    when(organizationController.getUserProfiles(anyString(), anyString())).thenReturn(
        new String[0]);
    when(organizationController.getUserProfiles(author.getId(), INSTANCE_ID)).thenReturn(
        new String[]{"writer"});
    when(organizationController.getUserProfiles(reader.getId(), INSTANCE_ID)).thenReturn(
        new String[]{"user"});
    when(organizationController.getUserProfiles(moderator.getId(), INSTANCE_ID)).thenReturn(
        new String[]{"publisher"});
  }

  @Test
  void aValidatedSuggestionIsAccessibleToAnyUserAccessingTheSuggestionBox() {
    Suggestion suggestion = aSuggestionIn(ContributionStatus.VALIDATED);

    assertThat(suggestion.canBeAccessedBy(author), is(true));
    assertThat(suggestion.canBeAccessedBy(reader), is(true));
    assertThat(suggestion.canBeAccessedBy(moderator), is(true));
    assertThat(suggestion.canBeAccessedBy(platformAdmin), is(true));
  }

  @Test
  void aValidatedSuggestionIsNotAccessibleToAUserNotAccessingTheSuggestionBox() {
    Suggestion suggestion = aSuggestionIn(ContributionStatus.VALIDATED);

    assertThat(suggestion.canBeAccessedBy(outsider), is(false));
  }

  @Test
  void aDraftSuggestionIsOnlyAccessibleToItsAuthorAndToThePlatformAdministrators() {
    Suggestion suggestion = aSuggestionIn(ContributionStatus.DRAFT);

    assertThat(suggestion.canBeAccessedBy(author), is(true));
    assertThat(suggestion.canBeAccessedBy(platformAdmin), is(true));
    assertThat(suggestion.canBeAccessedBy(reader), is(false));
    assertThat(suggestion.canBeAccessedBy(moderator), is(false));
  }

  @Test
  void aRefusedSuggestionIsOnlyAccessibleToItsAuthorAndToThePlatformAdministrators() {
    Suggestion suggestion = aSuggestionIn(ContributionStatus.REFUSED);

    assertThat(suggestion.canBeAccessedBy(author), is(true));
    assertThat(suggestion.canBeAccessedBy(platformAdmin), is(true));
    assertThat(suggestion.canBeAccessedBy(reader), is(false));
    assertThat(suggestion.canBeAccessedBy(moderator), is(false));
  }

  @Test
  void aSuggestionPendingValidationIsAccessibleToItsAuthorAndToTheModerators() {
    Suggestion suggestion = aSuggestionIn(ContributionStatus.PENDING_VALIDATION);

    assertThat(suggestion.canBeAccessedBy(author), is(true));
    assertThat(suggestion.canBeAccessedBy(moderator), is(true));
    assertThat(suggestion.canBeAccessedBy(platformAdmin), is(true));
    assertThat(suggestion.canBeAccessedBy(reader), is(false));
  }

  @Test
  void theNoneSuggestionIsAccessibleToNobody() {
    assertThat(Suggestion.NONE.canBeAccessedBy(author), is(false));
    assertThat(Suggestion.NONE.canBeAccessedBy(platformAdmin), is(false));
  }

  private Suggestion aSuggestionIn(final ContributionStatus status) {
    Suggestion suggestion = new Suggestion("A suggestion");
    suggestion.setSuggestionBox(new SuggestionBox(INSTANCE_ID));
    suggestion.getValidation().setStatus(status);
    return JpaEntityReflection.setCreationData(suggestion, author, new Date());
  }

  private static UserDetail aUser(final String id, final UserAccessLevel accessLevel) {
    UserDetail user = new UserDetail();
    user.setId(id);
    user.setAccessLevel(accessLevel);
    return user;
  }
}
