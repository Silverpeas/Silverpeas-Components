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
package org.silverpeas.components.discussion.web;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.silverpeas.components.discussion.DiscussionLimits;
import org.silverpeas.components.discussion.DiscussionSettings;

/** Exposes validated settings to other web modules in the assembled Silverpeas WAR. */
@WebListener
public class DiscussionClientSettings implements ServletContextListener {
  static final String ATTRIBUTE = "org.silverpeas.components.discussion.clientSettings";

  @Override
  public void contextInitialized(ServletContextEvent event) {
    event.getServletContext().setAttribute(ATTRIBUTE,
        (Supplier<Map<String, String>>) DiscussionClientSettings::parameters);
  }

  static Map<String, String> parameters() {
    Map<String, String> parameters = new HashMap<>();
    DiscussionSettings.forClient().forEach((key, value) ->
        parameters.put("discussion." + key, value.toString()));
    DiscussionLimits.forClient().forEach((key, value) ->
        parameters.put("discussion.limit." + key, value.toString()));
    return Map.copyOf(parameters);
  }
}
