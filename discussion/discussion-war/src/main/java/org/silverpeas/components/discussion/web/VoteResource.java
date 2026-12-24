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

import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import org.silverpeas.components.discussion.service.DiscussionVotePlanner;
import org.silverpeas.components.discussion.service.DiscussionVoteService.Choice;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.annotation.WebService;
import org.silverpeas.core.web.rs.RESTWebService;
import org.silverpeas.core.web.rs.annotation.Authorized;

/** Direct creation in a polling station, without a Discussion announcement. */
@WebService
@Authorized
@Path(VoteResource.PATH + "/{componentId:pollingStation[0-9]+}")
@Produces(MediaType.APPLICATION_JSON)
public class VoteResource extends RESTWebService {
  static final String PATH = "votes";

  @PathParam("componentId")
  private String componentId;
  @Inject
  private DiscussionVotePlanner planner;

  @Override public String getComponentId() { return componentId; }
  @Override protected String getResourceBasePath() { return PATH; }

  private boolean forcedAnonymous() {
    return "yes".equalsIgnoreCase(getOrganisationController()
        .getComponentParameterValue(getComponentId(), "useAnonymousMode"));
  }

  @GET
  public List<Choice> options() {
    var role = getHighestUserRole();
    if (role == null || !role.isGreaterThanOrEquals(SilverpeasRole.PUBLISHER)) {
      return List.of();
    }
    var target = getOrganisationController().getComponentInstLight(getComponentId());
    return List.of(new Choice(getComponentId(), target.getLabel(getLanguage()), forcedAnonymous()));
  }

  @POST
  @Consumes(MediaType.APPLICATION_JSON)
  public void create(VoteRequest request) {
    process(() -> {
      if (request == null || !getComponentId().equals(request.instanceId())
          || request.threadRootId() != null) {
        throw new BadRequestException();
      }
      var target = getOrganisationController().getComponentInstLight(getComponentId());
      try {
        planner.create(request.input(), target.getSpaceId(), forcedAnonymous());
      } catch (IllegalArgumentException invalid) {
        throw new BadRequestException(invalid);
      }
      return null;
    }).lowestAccessRole(SilverpeasRole.PUBLISHER).execute();
  }
}
