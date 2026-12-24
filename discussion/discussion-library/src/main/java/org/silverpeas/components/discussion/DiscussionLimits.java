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
package org.silverpeas.components.discussion;

import java.util.Map;

/** Input and request limits shared by validation and client forms. */
public final class DiscussionLimits {
  public static final int TITLE = 160;
  public static final int DESCRIPTION = 2000;
  public static final int VOTE_MIN_ANSWERS = 2;
  public static final int VOTE_MAX_ANSWERS = 10;
  public static final int VOTE_ANSWER = 200;
  public static final int SEARCH = 200;
  public static final int MESSAGE_IDS = 100;

  private DiscussionLimits() { }

  public static Map<String, Integer> forClient() {
    return Map.of("title", TITLE, "description", DESCRIPTION, "voteMinAnswers", VOTE_MIN_ANSWERS,
        "voteMaxAnswers", VOTE_MAX_ANSWERS, "voteAnswer", VOTE_ANSWER, "search", SEARCH,
        "messageIds", MESSAGE_IDS);
  }
}
