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

package org.silverpeas.components.almanach.services;

import org.silverpeas.core.annotation.WebService;
import org.silverpeas.core.web.rs.annotation.Authorized;
import org.silverpeas.core.webapi.calendar.CalendarResource;

import jakarta.enterprise.inject.Typed;
import jakarta.ws.rs.Path;

import static org.silverpeas.components.almanach.services.AlmanachCalendarResource.ALMANACH_CALENDAR_BASE_URI;

/**
 * A REST Web resource giving calendar data for almanach component.
 * @author Yohann Chastagnier
 */
@WebService
// restricts the bean types to this class: otherwise, as RESTEasy looks up each Web resource by
// its class in the bean container, the resource it extends would be ambiguously resolved
@Typed(AlmanachCalendarResource.class)
@Path(ALMANACH_CALENDAR_BASE_URI + "/{componentInstanceId}")
@Authorized
public class AlmanachCalendarResource extends CalendarResource {

  static final String ALMANACH_CALENDAR_BASE_URI = "almanach";
}
