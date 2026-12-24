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

import org.silverpeas.components.discussion.DiscussionLimits;

import jakarta.inject.Inject;
import jakarta.persistence.OptimisticLockException;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.function.Supplier;
import org.silverpeas.components.discussion.DiscussionSettings;
import org.silverpeas.components.discussion.model.DiscussionMessage;
import org.silverpeas.components.discussion.search.DiscussionSearchService;
import org.silverpeas.components.discussion.service.ConversationService;
import org.silverpeas.components.discussion.service.DiscussionChannelService;
import org.silverpeas.components.discussion.service.DiscussionEventInput;
import org.silverpeas.components.discussion.service.DiscussionEventOptions;
import org.silverpeas.components.discussion.service.DiscussionEventService;
import org.silverpeas.components.discussion.service.DiscussionFile;
import org.silverpeas.components.discussion.service.DiscussionImage;
import org.silverpeas.components.discussion.service.DiscussionMentionService;
import org.silverpeas.components.discussion.service.DiscussionUploadSettings;
import org.silverpeas.components.discussion.service.DiscussionTypingService;
import org.silverpeas.components.discussion.service.DiscussionVisioService;
import org.silverpeas.components.discussion.service.DiscussionVoteService;
import org.silverpeas.components.discussion.service.DiscussionIdeaService;
import org.silverpeas.components.discussion.service.DiscussionNotificationSettings;
import org.silverpeas.core.notification.user.client.NotificationManagerSettings;
import org.silverpeas.core.web.rs.UserPrivilegeValidation;
import org.silverpeas.core.web.token.SilverpeasWebTokenService;
import org.silverpeas.components.discussion.service.LikeState;
import org.silverpeas.components.discussion.service.MentionCandidate;
import org.silverpeas.components.discussion.service.MessagePage;
import org.silverpeas.core.admin.user.model.SilverpeasRole;
import org.silverpeas.core.annotation.WebService;
import org.silverpeas.core.web.rs.RESTWebService;
import org.silverpeas.core.web.rs.annotation.Authorized;

@WebService
@Authorized
@Path(DiscussionResource.PATH + "/{componentId:discussion[0-9]+}")
@Produces(MediaType.APPLICATION_JSON)
public class DiscussionResource extends RESTWebService {
  static final String PATH = "discussion";

  @PathParam("componentId")
  private String componentId;
  @Inject
  private DiscussionChannelService channels;
  @Inject
  private ConversationService conversations;
  @Inject
  private DiscussionSearchService searchService;
  @Inject
  private DiscussionParticipantService participants;
  @Inject
  private DiscussionPublicationService publications;
  @Inject
  private DiscussionMentionService mentions;
  @Inject
  private DiscussionUploadSettings uploadSettings;
  @Inject
  private DiscussionTypingService typingService;
  @Inject
  private DiscussionVisioService visio;
  @Inject
  private DiscussionEventService events;
  @Inject
  private DiscussionVoteService votes;
  @Inject
  private DiscussionIdeaService ideas;
  @Inject
  private DiscussionNotificationSettings notifications;

  @Override
  public String getComponentId() {
    return componentId;
  }

  @Override
  protected String getResourceBasePath() {
    return PATH;
  }

  public record Channel(String id, String conversationId, String name, String description,
                        boolean archived, long unread, long mentions) { }

  public record Message(String id, String conversationId, String creatorId, long createdAt,
                        long version, long sequence, String body, boolean deleted,
                        String threadRootId, boolean pinned) {
    static Message from(DiscussionMessage message) {
      return new Message(message.getId(), message.getConversationId(), message.getCreatorId(),
          message.getCreationDate().getTime(), message.getVersion(), message.getSequenceNumber(),
          message.isDeleted() ? null : message.getBody(), message.isDeleted(),
          message.getThreadRootId(), message.isPinned());
    }
  }

  public record Entry(Message message, boolean unread, long replies, long unreadReplies,
                      LikeState likes, List<DiscussionFile> files, List<DiscussionImage> images) { }

  public record Page(List<Entry> messages, long nextBefore, boolean hasMore, long lastSequence,
                     long unreadCount, long syncSequence, boolean manager, int readVisibilityMs) { }

  public record Results(List<Message> messages, int total, int nextOffset, boolean hasMore) { }
  public record Text(String body) { }
  public record Edit(String body, Long version) { }
  public record Read(Long sequence) { }
  public record Reaction(Boolean liked) { }

  @GET
  @Path("channels")
  public List<Channel> listChannels() {
    return execute(() -> channels.list(componentId).stream().map(item -> {
      var channel = item.conversation();
      return new Channel(channel.getScopeKey(), channel.getId(), channel.getChannelName(),
          channel.getChannelDescription(), channel.isArchived(), item.unread(), item.mentions());
    }).toList());
  }

  @GET
  @Path("channels/{channel}/messages")
  public Page history(@PathParam("channel") String channel, @QueryParam("before") Long before,
      @QueryParam("limit") Integer limit) {
    return inChannel(channel, () -> page(conversations.history(componentId,
        before == null ? Long.MAX_VALUE : before,
        limit == null ? DiscussionSettings.HISTORY_PAGE_SIZE.value() : limit)));
  }

  public record Pin(String id, String author, String excerpt) { }

  @GET
  @Path("messages/{id}/channel")
  public Channel messageChannel(@PathParam("id") String id) {
    return execute(() -> {
      var channel = channels.selectMessage(componentId, id);
      return new Channel(channel.getScopeKey(), channel.getId(), channel.getChannelName(),
          channel.getChannelDescription(), channel.isArchived(), 0, 0);
    });
  }

  public record Preferences(String mode, Boolean desktop) { }

  @GET
  @Path("channels/{channel}/notifications")
  public Preferences preferences(@PathParam("channel") String channel) {
    return inChannel(channel, () -> new Preferences(channels.notificationMode(componentId),
        notifications.current(componentId).enabled()));
  }

  @PUT
  @Path("channels/{channel}/notifications")
  @Consumes(MediaType.APPLICATION_JSON)
  @jakarta.transaction.Transactional
  public void preferences(@PathParam("channel") String channel, Preferences preferences) {
    inChannel(channel, () -> {
      String mode = required(required(preferences).mode());
      if (!java.util.Set.of("ALL", "MENTIONS", "NONE").contains(mode)) {
        throw new BadRequestException();
      }
      channels.notifications(componentId, mode);
      if (preferences.desktop() != null) {
        notifications.save(componentId, preferences.desktop());
      }
      return null;
    });
  }

  @GET
  @Path("channels/{channel}/pins")
  public List<Pin> pins(@PathParam("channel") String channel) {
    return inChannel(channel, () -> conversations.pinnedMessages(componentId).stream()
        .map(pin -> new Pin(pin.id(), pin.author(), pin.excerpt())).toList());
  }

  @GET
  @Path("channels/{channel}/messages/{id}/context")
  public Page context(@PathParam("channel") String channel, @PathParam("id") String id) {
    return inChannel(channel, () -> {
      var history = conversations.historyAround(componentId, id);
      if (history.messages().isEmpty() || !id.equals(history.messages().getFirst().getId())
          || history.messages().getFirst().isDeleted()) {
        throw new jakarta.ws.rs.NotFoundException();
      }
      return page(history);
    });
  }

  @GET
  @Path("channels/{channel}/updates")
  public Page updates(@PathParam("channel") String channel, @QueryParam("after") long after,
      @QueryParam("id") List<String> ids) {
    return inChannel(channel, () -> page(conversations.updates(componentId, after, ids)));
  }

  @GET
  @Path("channels/{channel}/ideas")
  public List<DiscussionIdeaService.Choice> ideaOptions(@PathParam("channel") String channel) {
    return inChannel(channel, () -> ideas.options(componentId, null,
        getUserPreferences().getLanguage()).boxes());
  }

  @POST
  @Path("channels/{channel}/ideas")
  @Consumes(MediaType.APPLICATION_JSON)
  public DiscussionIdeaService.Created createIdea(@PathParam("channel") String channel,
      IdeaRequest idea) {
    return inChannel(channel, () -> ideas.create(componentId,
        required(idea).threadRootId(), idea.input()));
  }

  @GET
  @Path("channels/{channel}/votes")
  public List<DiscussionVoteService.Choice> voteOptions(@PathParam("channel") String channel) {
    return inChannel(channel, () -> votes.options(componentId, getUserPreferences().getLanguage()));
  }

  @POST
  @Path("channels/{channel}/votes")
  @Consumes(MediaType.APPLICATION_JSON)
  public DiscussionVoteService.Created createVote(@PathParam("channel") String channel, VoteRequest vote) {
    return inChannel(channel, () -> votes.create(componentId, required(vote).threadRootId(), vote.input()));
  }

  public record EventRequest(String calendarId, String title, String description,
      String start, String end, String threadRootId) { }

  @GET
  @Path("channels/{channel}/events")
  public DiscussionEventOptions eventOptions(@PathParam("channel") String channel) {
    return inChannel(channel, () -> events.options(componentId, getUserPreferences().getZoneId(),
        getUserPreferences().getLanguage()));
  }

  @POST
  @Path("channels/{channel}/events")
  @Consumes(MediaType.APPLICATION_JSON)
  public DiscussionEventService.CreatedEvent createEvent(@PathParam("channel") String channel,
      EventRequest event) {
    return inChannel(channel, () -> {
      required(event);
      var input = new DiscussionEventInput(event.calendarId(), event.title(), event.description(),
          new DiscussionEventInput.Timing(event.start(), event.end()));
      return events.create(componentId, event.threadRootId(), input, getUserPreferences().getZoneId());
    });
  }

  public record MeetingRequest(String title, String threadRootId) { }

  @GET
  @Path("channels/{channel}/visio")
  public DiscussionVisioService.Options visioOptions(@PathParam("channel") String channel) {
    return inChannel(channel, () -> visio.options(componentId));
  }

  @POST
  @Path("channels/{channel}/visio")
  @Consumes(MediaType.APPLICATION_JSON)
  public DiscussionVisioService.Meeting createVisio(@PathParam("channel") String channel,
      MeetingRequest meeting) {
    return inChannel(channel, () -> visio.create(componentId, required(meeting).threadRootId(),
        required(meeting.title())));
  }

  @POST
  @Path("channels/{channel}/messages")
  @Consumes(MediaType.APPLICATION_JSON)
  public void publish(@PathParam("channel") String channel, Text text) {
    inChannel(channel, () -> {
      conversations.publish(componentId, required(required(text).body()));
      return null;
    });
  }

  @POST
  @Path("channels/{channel}/messages")
  @Consumes(MediaType.MULTIPART_FORM_DATA)
  public void publishMultipart(@PathParam("channel") String channel) {
    inChannel(channel, () -> postMultipart(null));
  }

  @POST
  @Path("messages/{id}/replies")
  @Consumes(MediaType.MULTIPART_FORM_DATA)
  public void replyMultipart(@PathParam("id") String id) {
    forMessage(id, () -> postMultipart(id));
  }

  private Void postMultipart(String rootId) {
    var request = getHttpRequest();
    var parts = request.getFileItems();
    if (parts.stream().anyMatch(part -> !part.isFormField()
        && !"files".equals(part.getFieldName()) && !"images".equals(part.getFieldName()))) {
      throw new BadRequestException();
    }
    var uploads = MessageUploads.read(parts, uploadSettings.forInstance(componentId));
    var body = request.getParameter("body");
    if (body == null) {
      body = "";
    }
    if (body.isBlank() && uploads.images().isEmpty() && uploads.files().isEmpty()) {
      throw new BadRequestException();
    }
    if (rootId == null) {
      conversations.publish(componentId, body, uploads.images(), uploads.files());
    } else {
      conversations.reply(componentId, rootId, body, uploads.images(), uploads.files());
    }
    return null;
  }

  @PUT
  @Path("messages/{id}")
  @Consumes(MediaType.APPLICATION_JSON)
  public void edit(@PathParam("id") String id, Edit edit) {
    forMessage(id, () -> {
      conversations.edit(componentId, id, required(required(edit).version()), required(edit.body()));
      return null;
    });
  }

  @DELETE
  @Path("messages/{id}")
  public void delete(@PathParam("id") String id, @QueryParam("version") Long version) {
    forMessage(id, () -> {
      conversations.delete(componentId, id, required(version));
      return null;
    });
  }

  @GET
  @Path("messages/{id}/replies")
  public Page replies(@PathParam("id") String id, @QueryParam("before") Long before,
      @QueryParam("limit") Integer limit) {
    return forMessage(id, () -> page(conversations.threadHistory(componentId, id,
        before == null ? Long.MAX_VALUE : before,
        limit == null ? DiscussionSettings.HISTORY_PAGE_SIZE.value() : limit)));
  }

  @POST
  @Path("messages/{id}/replies")
  @Consumes(MediaType.APPLICATION_JSON)
  public void reply(@PathParam("id") String id, Text text) {
    forMessage(id, () -> {
      conversations.reply(componentId, id, required(required(text).body()), List.of(), List.of());
      return null;
    });
  }

  @POST
  @Path("messages/{id}/like")
  @Consumes(MediaType.APPLICATION_JSON)
  public LikeState like(@PathParam("id") String id, Reaction reaction) {
    return forMessage(id, () -> conversations.setLike(componentId, id,
        required(required(reaction).liked())));
  }

  @GET
  @Path("messages/{id}/updates")
  public Page threadUpdates(@PathParam("id") String id, @QueryParam("after") long after,
      @QueryParam("id") List<String> ids) {
    return forMessage(id, () -> page(conversations.threadUpdates(componentId, id, after, ids)));
  }

  // The mobile REST session may differ from the browser HTTP session.
  private String authenticatedSession() {
    String session = getSilverpeasContext().getResponse().getHeader(UserPrivilegeValidation.HTTP_SESSIONKEY);
    if (session == null || session.isBlank()) {
      throw new ForbiddenException();
    }
    return session;
  }

  @POST
  @Path("live-token")
  public Response liveToken() {
    return execute(() -> {
      if (!NotificationManagerSettings.isSseEnabled()) {
        throw new NotFoundException();
      }
      var token = SilverpeasWebTokenService.get().generateFor(authenticatedSession());
      return Response.ok(java.util.Map.of("token", token.getValue()))
          .header("Cache-Control", "no-store").build();
    });
  }

  @POST
  @Path("channels/{channel}/typing")
  public void typing(@PathParam("channel") String channel, @QueryParam("tab") String tab,
      @QueryParam("threadRootId") @DefaultValue("") String root, @QueryParam("active") String active) {
    inChannel(channel, () -> {
      if (tab == null || !tab.matches("[A-Za-z0-9_-]{1,64}") ||
          root == null || !root.matches("[a-zA-Z0-9-]{0,40}") ||
          !("true".equals(active) || "false".equals(active))) {
        throw new BadRequestException();
      }
      typingService.typing(componentId, authenticatedSession() + ":" + tab, Boolean.parseBoolean(active), root);
      return null;
    });
  }

  @POST
  @Path("channels/{channel}/visible")
  @Consumes(MediaType.APPLICATION_JSON)
  public void visible(@PathParam("channel") String channel, List<String> ids) {
    inChannel(channel, () -> {
      if (required(ids).isEmpty() || ids.size() > DiscussionLimits.MESSAGE_IDS || ids.stream().anyMatch(id -> id == null || id.isBlank())) {
        throw new BadRequestException();
      }
      conversations.markVisible(componentId, ids);
      return null;
    });
  }

  @POST
  @Path("channels/{channel}/read")
  @Consumes(MediaType.APPLICATION_JSON)
  public void read(@PathParam("channel") String channel, Read read) {
    inChannel(channel, () -> {
      long sequence = required(required(read).sequence());
      if (sequence < 0) {
        throw new BadRequestException();
      }
      conversations.markRead(componentId, sequence);
      return null;
    });
  }

  @GET
  @Path("channels/{channel}/publications")
  public List<DiscussionPublication> publications(@PathParam("channel") String channel) {
    return inChannel(channel, () -> publications.list(componentId, getLanguage()));
  }

  @GET
  @Path("channels/{channel}/files")
  public List<DiscussionFile> sharedFiles(@PathParam("channel") String channel) {
    return inChannel(channel, () -> conversations.sharedFiles(componentId));
  }

  @GET
  @Path("channels/{channel}/participants")
  public List<DiscussionParticipant> participants(@PathParam("channel") String channel) {
    return inChannel(channel, () -> participants.list(componentId));
  }

  @GET
  @Path("channels/{channel}/mentions")
  public List<MentionCandidate> mentions(@PathParam("channel") String channel) {
    return inChannel(channel, () -> mentions.candidates(componentId));
  }

  @GET
  @Path("search")
  public Results search(@QueryParam("q") String query, @QueryParam("offset") int offset,
      @QueryParam("channel") String channel) {
    return execute(() -> {
      if (channel != null) {
        channels.select(componentId, channel);
      }
      var results = searchService.search(componentId, query, offset, channel == null);
      return new Results(results.messages().stream().map(Message::from).toList(),
          results.total(), results.getNextOffset(), results.isHasMore());
    });
  }

  private Page page(MessagePage page) {
    boolean manager = getHighestUserRole() == SilverpeasRole.ADMIN;
    if (page.messages().isEmpty()) {
      return new Page(List.of(), page.nextBefore(), page.hasMore(), page.lastSequence(),
          page.unreadCount(), page.syncSequence(), manager, DiscussionSettings.READ_VISIBILITY_MS.value());
    }
    var ids = page.messages().stream().filter(m -> !m.isDeleted()).map(DiscussionMessage::getId)
        .toList();
    var likes = conversations.likeStates(componentId, ids);
    var files = conversations.files(componentId, ids);
    var images = conversations.images(componentId, ids);
    var entries = page.messages().stream().map(m -> new Entry(Message.from(m), m.isUnread(),
        m.getReplyCount(), m.getUnreadReplyCount(), likes.getOrDefault(m.getId(), new LikeState(0, false)),
        files.getOrDefault(m.getId(), List.of()), images.getOrDefault(m.getId(), List.of()))).toList();
    return new Page(entries, page.nextBefore(), page.hasMore(), page.lastSequence(),
        page.unreadCount(), page.syncSequence(), manager, DiscussionSettings.READ_VISIBILITY_MS.value());
  }

  private <T> T inChannel(String channel, Supplier<T> action) {
    return execute(() -> {
      channels.select(componentId, channel);
      return action.get();
    });
  }

  private <T> T forMessage(String id, Supplier<T> action) {
    return execute(() -> {
      channels.selectMessage(componentId, id);
      return action.get();
    });
  }

  private <T> T execute(Supplier<T> action) {
    return process(() -> {
      try {
        return action.get();
      } catch (SecurityException e) {
        throw new ForbiddenException(e);
      } catch (IllegalArgumentException e) {
        throw new BadRequestException(e);
      } catch (OptimisticLockException e) {
        throw new WebApplicationException(e, Response.Status.CONFLICT);
      }
    }).lowestAccessRole(SilverpeasRole.WRITER).execute();
  }

  private static <T> T required(T value) {
    if (value == null) {
      throw new BadRequestException();
    }
    return value;
  }
}
