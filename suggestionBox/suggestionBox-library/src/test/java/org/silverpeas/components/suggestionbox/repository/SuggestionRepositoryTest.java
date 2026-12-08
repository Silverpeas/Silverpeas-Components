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
package org.silverpeas.components.suggestionbox.repository;

import org.junit.jupiter.api.Test;
import org.silverpeas.components.suggestionbox.model.Suggestion;
import org.silverpeas.components.suggestionbox.model.SuggestionBox;
import org.silverpeas.core.ResourceReference;
import org.silverpeas.core.comment.service.CommentService;
import org.silverpeas.core.contribution.content.wysiwyg.service.WysiwygManager;
import org.silverpeas.core.contribution.model.SilverpeasContent;
import org.silverpeas.core.contribution.model.WysiwygContent;
import org.silverpeas.core.contribution.rating.model.ContributionRating;
import org.silverpeas.core.contribution.rating.service.RatingService;
import org.silverpeas.core.test.unit.extention.JEETestContext;
import org.silverpeas.kernel.test.annotations.TestManagedMock;
import org.silverpeas.kernel.test.annotations.TestedBean;
import org.silverpeas.kernel.test.extension.EnableSilverTestEnv;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests on the getting of a suggestion by its identifier: an identifier mapping no
 * suggestion has to give nothing (NONE for {@link Suggestion#getById(String)}) instead of
 * failing while decorating the missing suggestion with its content, its comment count and its
 * rating.
 *
 * @author mmoquillon
 */
@EnableSilverTestEnv(context = JEETestContext.class)
class SuggestionRepositoryTest {

  private static final String INSTANCE_ID = "suggestionBox5";
  private static final String SUGGESTION_ID = "ee5d3062-d164-491a-8291-97dd7a28a790";
  private static final String UNKNOWN_ID = "00000000-0000-0000-0000-000000000000";

  @TestManagedMock
  private SuggestionJPARepository suggestionManager;
  @TestManagedMock
  private CommentService commentService;
  @TestManagedMock
  private RatingService ratingService;
  @TestManagedMock
  private WysiwygManager wysiwygManager;
  @TestedBean
  private SuggestionRepository repository;

  @Test
  void anUnknownIdGivesNothingWithoutDecoratingIt() {
    when(suggestionManager.getById(UNKNOWN_ID)).thenReturn(null);

    Suggestion suggestion = repository.getById(UNKNOWN_ID);

    assertThat(suggestion, nullValue());
    verify(ratingService, never()).getRating(any(SilverpeasContent.class));
    verifyNoInteractions(commentService, wysiwygManager);
  }

  @Test
  void anUnknownIdGivesTheNoneSuggestion() {
    when(suggestionManager.getById(UNKNOWN_ID)).thenReturn(null);

    Suggestion suggestion = Suggestion.getById(UNKNOWN_ID);

    assertThat(suggestion, sameInstance(Suggestion.NONE));
  }

  @Test
  void aKnownIdGivesTheSuggestionDecoratedWithItsContentCommentsAndRating() {
    Suggestion expected = aSuggestion();
    ContributionRating rating = mock(ContributionRating.class);
    WysiwygContent content = mock(WysiwygContent.class, RETURNS_DEEP_STUBS);
    when(suggestionManager.getById(SUGGESTION_ID)).thenReturn(expected);
    when(ratingService.getRating(expected)).thenReturn(rating);
    when(commentService.getCommentsCountOnResource(anyString(),
        any(ResourceReference.class))).thenReturn(3);
    when(wysiwygManager.getByContribution(any())).thenReturn(content);
    when(content.getRenderer().renderEdition()).thenReturn("<p>content</p>");

    Suggestion suggestion = repository.getById(SUGGESTION_ID);

    assertThat(suggestion, sameInstance(expected));
    verify(expected).setRating(rating);
    verify(expected).setCommentCount(3);
    verify(expected).setContent("<p>content</p>");
  }

  private static Suggestion aSuggestion() {
    Suggestion suggestion = mock(Suggestion.class);
    SuggestionBox box = mock(SuggestionBox.class);
    when(box.getComponentInstanceId()).thenReturn(INSTANCE_ID);
    when(suggestion.getSuggestionBox()).thenReturn(box);
    when(suggestion.getId()).thenReturn(SUGGESTION_ID);
    when(suggestion.getComponentInstanceId()).thenReturn(INSTANCE_ID);
    when(suggestion.getContributionType()).thenReturn(Suggestion.TYPE);
    return suggestion;
  }
}
