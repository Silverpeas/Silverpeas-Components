/*
 * Copyright (C) 2000 - 2026 Silverpeas
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the
 * GNU Affero General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * As a special exception to the terms and conditions of version 3.0 of the GPL, you may
 * redistribute this Program in connection with Free/Libre Open Source Software ("FLOSS")
 * applications as described in Silverpeas's FLOSS exception. You should have received a copy of the
 * text describing the FLOSS exception, and it is also available here:
 * "http://www.silverpeas.org/docs/core/legal/floss_exception.html"
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without
 * even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package org.silverpeas.components.kmelia.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import jakarta.inject.Inject;
import org.silverpeas.components.kmelia.service.KmeliaService;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.admin.user.model.UserDetail;
import org.silverpeas.core.annotation.WebService;
import org.silverpeas.core.contribution.publication.model.PublicationDetail;
import org.silverpeas.core.contribution.publication.model.PublicationPK;
import org.silverpeas.core.contribution.publication.model.PublicationRuntimeException;
import org.silverpeas.core.node.model.NodePK;
import org.silverpeas.core.security.authorization.AccessControlContext;
import org.silverpeas.core.security.authorization.AccessControlOperation;
import org.silverpeas.core.security.authorization.PublicationAccessControl;
import org.silverpeas.core.web.rs.RESTWebService;
import org.silverpeas.core.web.rs.annotation.Authorized;
import org.silverpeas.core.rs.doc.Conflict;
import org.silverpeas.core.webapi.publication.PublicationEntity;
import org.silverpeas.kernel.util.StringUtil;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import java.net.URI;

/**
 * A REST Web resource allowing to update data related to a publication.
 */
@WebService
@Path(KmeliaResource.PATH + "/{componentId}")
@Authorized
public class KmeliaResource extends RESTWebService {

  static final String PATH = "publications";

  @PathParam("componentId")
  private String componentId;

  @Inject
  private KmeliaService kmeliaService;

  @Inject
  private PublicationAccessControl publicationAccessControl;

  @Override
  protected String getResourceBasePath() {
    return PATH;
  }

  @Override
  public String getComponentId() {
    return componentId;
  }

  /**
   * Creates a publication corresponding to the given publication entity and whose parent node
   * matches the specified node ID.
   *
   * @param nodeId The ID of the publication's parent node.
   * @param publicationEntity The description of the publication to create.
   * @return HTTP response
   */
  @Operation(summary = "Creates a publication into the folder with the given identifier.")
  @ApiResponse(responseCode = "201", description = "The newly created publication.",
      content = @Content(schema = @Schema(implementation = PublicationEntity.class)))
  @Conflict
  @Path("/{nodeId}")
  @POST
  @Produces(MediaType.APPLICATION_JSON)
  @Consumes(MediaType.APPLICATION_JSON)
  public Response savePublication(@PathParam("nodeId") String nodeId,
      PublicationEntity publicationEntity) {
    try {
      checkIsWriter();
      publicationEntity.setCreator(UserDetail.from(getUser()));
      PublicationDetail publication = publicationEntity.toPublicationDetail();

      NodePK nodePK = getNodePK(nodeId);

      String pubId = kmeliaService.createPublicationIntoTopic(publication, nodePK);
      publication.getPK().setId(pubId);

      URI publicationURI = getUri().getRequestUriBuilder().path(publication.getPK().getId())
          .build();
      return Response.created(publicationURI).
          entity(asWebEntity(publication, identifiedBy(publicationURI))).build();
    } catch (WebApplicationException ex) {
      throw ex;
    } catch (PublicationRuntimeException ex) {
      throw new WebApplicationException(ex, Status.CONFLICT);
    } catch (Exception ex) {
      throw new WebApplicationException(ex, Status.SERVICE_UNAVAILABLE);
    }
  }

  /**
   * Updates the publication described by the given publication entity.
   *
   * @param publicationEntity The description of the publication to update.
   * @return a response containing the entity describing the updated publication.
   */
  @Operation(summary = "Updates the publication passed in the request.",
      description = "The status of the publication isn't handled by this operation: it is kept " +
          "unchanged.")
  @ApiResponse(responseCode = "200", description = "The updated publication.",
      content = @Content(schema = @Schema(implementation = PublicationEntity.class)))
  @Conflict
  @POST
  @Produces(MediaType.APPLICATION_JSON)
  @Consumes(MediaType.APPLICATION_JSON)
  public Response updatePublication(final PublicationEntity publicationEntity) {
    try {
      final PublicationDetail publication = updateFrom(publicationEntity);
      URI publicationURI = getUri().getRequestUriBuilder().path(publication.getPK().getId())
          .build();
      return Response.ok(publicationURI).
          entity(asWebEntity(publication, identifiedBy(publicationURI))).build();
    } catch (WebApplicationException ex) {
      throw ex;
    } catch (PublicationRuntimeException ex) {
      throw new WebApplicationException(ex, Status.CONFLICT);
    } catch (Exception ex) {
      throw new WebApplicationException(ex, Status.SERVICE_UNAVAILABLE);
    }
  }

  /**
   * Updates the publication from the given entity sent by the client. Only the publication's
   * header is updated: its status and its authorship are kept as they are stored, the current
   * user being its last updater.
   * @param publicationEntity the entity describing the publication to update.
   * @return the updated publication.
   */
  PublicationDetail updateFrom(final PublicationEntity publicationEntity) {
    final PublicationDetail publication = publicationEntity.toPublicationDetail();
    final PublicationDetail stored = getUpdatablePublication(publication.getPK().getId());
    publication.setPk(stored.getPK());
    publication.setCreatorId(stored.getCreatorId());
    publication.setUpdaterId(getUser().getId());
    // Publication status is a mandatory data into the context of publication update.
    // As this data is not handled by this service, it is taken from the stored publication.
    publication.setStatus(stored.getStatus());
    kmeliaService.updatePublication(publication);
    return publication;
  }

  /**
   * Gets the stored publication with the specified identifier if the current user can update it.
   * The authorization performed by the REST framework validates the access of the user to the
   * component instance referred by the URL, whereas the publication to update is entirely defined
   * by the request body, including its component instance. So the publication is loaded by its
   * identifier and it must be in the component instance referred by the URL. Accessing a
   * component instance isn't either enough to modify a publication in it: the modification rules
   * of the publication apply (the role of the user on the publication's folder, the authorship of
   * the publication for a writer, the co-writing, ...).
   * @param publicationId the identifier of the publication the request asks to update.
   * @return the stored publication.
   * @throws WebApplicationException with the FORBIDDEN status if the publication doesn't exist,
   * isn't in the component instance referred by the URL, or cannot be modified by the user.
   */
  private PublicationDetail getUpdatablePublication(final String publicationId) {
    final PublicationDetail stored = StringUtil.isInteger(publicationId) ?
        kmeliaService.getPublicationDetail(new PublicationPK(publicationId, getComponentId())) :
        null;
    final AccessControlContext modification =
        AccessControlContext.init().onOperationsOf(AccessControlOperation.MODIFICATION);
    if (stored == null || !getComponentId().equals(stored.getPK().getInstanceId()) ||
        !publicationAccessControl.isUserAuthorized(getUser().getId(), stored, modification)) {
      throw new WebApplicationException(Status.FORBIDDEN);
    }
    return stored;
  }

  /**
   * Checks the current user is entitled to write publications into the component instance referred
   * by the URL. The authorization performed by the REST framework only validates the access to
   * that instance, whatever the role played in it, so it isn't enough to write into it.
   */
  void checkIsWriter() {
    final SilverpeasRole role = getHighestUserRole();
    if (role == null || !role.isGreaterThanOrEquals(SilverpeasRole.WRITER)) {
      throw new WebApplicationException(Status.FORBIDDEN);
    }
  }

  private NodePK getNodePK(String nodeId) {
    return new NodePK(nodeId, getComponentId());
  }

  private URI identifiedBy(URI uri) {
    return uri;
  }

  private PublicationEntity asWebEntity(final PublicationDetail publication, URI publicationURI) {
    return PublicationEntity.fromPublicationDetail(publication, publicationURI);
  }

}
