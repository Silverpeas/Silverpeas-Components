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
import jakarta.transaction.Transactional;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import org.silverpeas.components.discussion.service.DiscussionIdeaPublisher;
import org.silverpeas.components.suggestionbox.model.Suggestion;
import org.silverpeas.components.suggestionbox.model.SuggestionBox;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.admin.user.model.User;
import org.silverpeas.core.annotation.WebService;
import org.silverpeas.core.web.rs.RESTWebService;
import org.silverpeas.core.web.rs.annotation.Authorized;

@WebService
@Authorized
@Path(IdeaResource.PATH + "/{componentId:suggestionBox[0-9]+}")
@Produces(MediaType.APPLICATION_JSON)
public class IdeaResource extends RESTWebService {
  static final String PATH = "ideas";

  @PathParam("componentId")
  private String componentId;
  @Inject
  private DiscussionIdeaPublisher publisher;

  @Override public String getComponentId() { return componentId; }
  @Override protected String getResourceBasePath() { return PATH; }

  public record Idea(String id, String title, String author, String content, boolean pending,
      boolean validated, boolean canParticipate, int commentCount, float ratingAverage) {
    public float getRatingAverage() { return ratingAverage; }
    public int getCommentCount() { return commentCount; }
    public String getId() { return id; }
    public String getTitle() { return title; }
    public String getAuthor() { return author; }
    public String getContent() { return content; }
    public boolean isPending() { return pending; }
    public boolean isValidated() { return validated; }
    public boolean getCanParticipate() { return canParticipate; }
  }

  public record Listing(String label, boolean writable, List<Idea> items) {
    public String getLabel() { return label; }
    public boolean isWritable() { return writable; }
    public List<Idea> getItems() { return items; }
  }

  private SuggestionBox box() {
    var box = SuggestionBox.getByComponentInstanceId(getComponentId());
    if (box == null) { throw new NotFoundException(); }
    return box;
  }

  private Idea idea(Suggestion suggestion, boolean detail) {
    boolean validated = suggestion.getValidation().isValidated();
    var user = User.getCurrentRequester();
    return new Idea(suggestion.getId(), suggestion.getTitle(),
        suggestion.getCreator().getDisplayedName(), detail ? suggestion.getContent() : null,
        suggestion.getValidation().isPendingValidation(), validated,
        validated && !user.isAnonymous() && !user.isAccessGuest(), validated ? suggestion.getCommentCount() : 0,
        validated && suggestion.getRating() != null ? suggestion.getRating().getRatingAverage() : 0);
  }

  @GET
  public Listing list() {
    return process(() -> {
      var role = getHighestUserRole();
      var box = box();
      return new Listing(box.getTitle(getLanguage()),
          role != null && role.isGreaterThanOrEquals(SilverpeasRole.WRITER),
          box.getSuggestions().findPublished().stream().map(s -> idea(s, false)).toList());
    }).execute();
  }

  @GET
  @Path("{id}")
  public Idea read(@PathParam("id") String id) {
    return process(() -> {
      var suggestion = box().getSuggestions().get(id);
      if (!suggestion.canBeAccessedBy(User.getCurrentRequester())) {
        throw new NotFoundException();
      }
      return idea(suggestion, true);
    }).execute();
  }

  @POST
  @Transactional
  @Consumes(MediaType.APPLICATION_JSON)
  public Idea create(IdeaRequest request) {
    return process(() -> {
      if (request == null || !getComponentId().equals(request.boxId())
          || request.threadRootId() != null) {
        throw new BadRequestException();
      }
      try {
        return idea(publisher.publish(request.input()), false);
      } catch (IllegalArgumentException invalid) {
        throw new BadRequestException(invalid);
      }
    }).lowestAccessRole(SilverpeasRole.WRITER).execute();
  }
}
