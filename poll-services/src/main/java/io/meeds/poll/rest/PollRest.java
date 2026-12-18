/*
 * This file is part of the Meeds project (https://meeds.io/).
 * 
 * Copyright (C) 2022 Meeds Association contact@meeds.io
 * 
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 * 
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package io.meeds.poll.rest;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.annotation.Secured;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.common.http.HTTPStatus;
import org.exoplatform.container.ExoContainerContext;
import org.exoplatform.portal.localization.LocaleContextInfoUtils;
import org.exoplatform.services.resources.LocalePolicy;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;

import io.meeds.poll.model.Poll;
import io.meeds.poll.model.PollOption;
import io.meeds.poll.model.PollView;
import io.meeds.poll.model.PollVoteConflictException;
import io.meeds.poll.rest.model.PollRestEntity;
import io.meeds.poll.rest.model.PollVoteRestEntity;
import io.meeds.poll.service.PollService;
import io.meeds.poll.utils.PollVotersCsv;
import io.meeds.poll.utils.RestEntityBuilder;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/polls")
@Tag(name = "/polls", description = "Managing poll")
public class PollRest  {

  private static final Log          LOG      = ExoLogger.getLogger(PollRest.class);

  /** A response that depends on who asks must not be stored by a shared cache. */
  private static final CacheControl NO_STORE = CacheControl.noStore().cachePrivate();

  /** The server resource bundle of the poll, shared with the labels of the file. */
  private static final String       CSV_CONTENT_TYPE = "text/csv;charset=UTF-8";

  @Autowired
  private PollService      pollService;

  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
  @Secured("users")
  @Operation(summary = "Create a new poll", method = "POST", description = "Create a new poll")
  @ApiResponses(value = { @ApiResponse(responseCode = "400", description = "Invalid query input"),
                          @ApiResponse(responseCode = "403", description = "Forbidden operation"),
                          @ApiResponse(responseCode = "50", description = "Internal server error"), })
  public ResponseEntity<?> createPoll(
                                                   @Parameter(description = "space identifier")
                                                   @RequestParam("spaceId")
                                                   String spaceId,
                                                   @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "Poll object to create",
                                                                                                         required = true)
                                                   @RequestBody
                                                   PollRestEntity pollRestEntity) {
    if (pollRestEntity == null) {
      return ResponseEntity.badRequest().build();
    }
    if (!StringUtils.isNumeric(spaceId)) {
      return ResponseEntity.badRequest().body("poll.space.invalid");
    }
    Long publicationStartTime = pollRestEntity.getPublicationStartTime();
    if (publicationStartTime != null && publicationStartTime > 0 && publicationStartTime <= System.currentTimeMillis()) {
      return ResponseEntity.badRequest().body(null);
    }
    Identity currentIdentity = ConversationState.getCurrent().getIdentity();
    try {
      Poll poll = RestEntityBuilder.toPoll(pollRestEntity);
      List<PollOption> pollOptions = RestEntityBuilder.toPollOptions(pollRestEntity.getOptions());
      poll = pollService.createPoll(poll,
                                    pollOptions,
                                    spaceId,
                                    pollRestEntity.getMessage(),
                                    currentIdentity,
                                    pollRestEntity.getFiles(),
                                    publicationStartTime);
      return ResponseEntity.ok()
                           .cacheControl(NO_STORE)
                           .body(RestEntityBuilder.fromPollView(pollService.getPollView(poll.getId(), currentIdentity)));
    } catch (ObjectNotFoundException e) {
      LOG.warn("The poll just created by user '{}' cannot be read back", currentIdentity.getUserId(), e);
      return ResponseEntity.notFound().build();
    } catch (IllegalAccessException e) {
      LOG.debug("User '{}' attempts to create a non authorized poll", currentIdentity.getUserId(), e);
      return ResponseEntity.status(HTTPStatus.FORBIDDEN).build();
    } catch (IllegalArgumentException e) {
      LOG.debug("User '{}' attempts to create an invalid poll: {}", currentIdentity.getUserId(), e.getMessage());
      return ResponseEntity.badRequest().body(e.getMessage());
    }
  }

  @GetMapping(path = "{id}", produces = MediaType.APPLICATION_JSON_VALUE)
  @Secured("users")
  @Operation(summary = "Get a poll", method = "GET",
             description = "This gets the poll with the given id if the authenticated user is a member of the space.")
  @ApiResponses(value = { @ApiResponse(responseCode = "400", description = "Invalid query input"),
                          @ApiResponse(responseCode = "404", description = "Poll not found or not viewable by the user"),
                          @ApiResponse(responseCode = "500", description = "Internal server error"), })
  public ResponseEntity<PollRestEntity> getPollById(
                                                    @Parameter(description = "Poll id", required = true)
                                                    @PathVariable("id")
                                                    String pollId) {
    Identity currentIdentity = ConversationState.getCurrent().getIdentity();
    try {
      if (StringUtils.isBlank(pollId)) {
        return ResponseEntity.badRequest().cacheControl(NO_STORE).build();
      }
      PollView pollView = pollService.getPollView(Long.parseLong(pollId), currentIdentity);
      return ResponseEntity.ok().cacheControl(NO_STORE).body(RestEntityBuilder.fromPollView(pollView));
    } catch (ObjectNotFoundException e) {
      LOG.debug("User '{}' attempts to get a poll with id {} that is absent or that they cannot view",
                currentIdentity.getUserId(),
                pollId,
                e);
      return ResponseEntity.notFound().cacheControl(NO_STORE).build();
    } catch (NumberFormatException e) {
      LOG.debug("User '{}' attempts to get a poll with the non numeric id '{}'", currentIdentity.getUserId(), pollId);
      return ResponseEntity.badRequest().cacheControl(NO_STORE).build();
    }
  }

  @GetMapping(path = "{id}/options/{optionId}/voters", produces = MediaType.APPLICATION_JSON_VALUE)
  @Secured("users")
  @Operation(summary = "Get a page of the voters of an option", method = "GET",
             description = "This gets the people who chose an option, the most recent vote first, ten at most. It is refused on an anonymous poll and while the user may not see the results.")
  @ApiResponses(value = { @ApiResponse(responseCode = "200", description = "A page of voters, empty past the last one"),
                          @ApiResponse(responseCode = "400", description = "An id, an offset or a limit that is not a number"),
                          @ApiResponse(responseCode = "403", description = "An anonymous poll, or results the user may not see yet"),
                          @ApiResponse(responseCode = "404",
                                       description = "Poll or option not found, or poll not viewable by the user"),
                          @ApiResponse(responseCode = "500", description = "Internal server error"), })
  public ResponseEntity<?> getOptionVoters(
                                           @Parameter(description = "Poll id", required = true)
                                           @PathVariable("id")
                                           String pollId,
                                           @Parameter(description = "Option id, an option of this poll", required = true)
                                           @PathVariable("optionId")
                                           String optionId,
                                           @Parameter(description = "Number of voters to skip")
                                           @RequestParam(name = "offset", defaultValue = "0")
                                           String offset,
                                           @Parameter(description = "Number of voters wanted, ten at most")
                                           @RequestParam(name = "limit", defaultValue = "10")
                                           String limit) {
    Identity currentIdentity = ConversationState.getCurrent().getIdentity();
    // Parsed here rather than by Spring, whose 400 would carry no Cache-Control
    try {
      return ResponseEntity.ok()
                           .cacheControl(NO_STORE)
                           .body(RestEntityBuilder.fromVoters(pollService.getOptionVoters(Long.parseLong(pollId),
                                                                                          Long.parseLong(optionId),
                                                                                          Integer.parseInt(offset),
                                                                                          Integer.parseInt(limit),
                                                                                          currentIdentity)));
    } catch (ObjectNotFoundException e) {
      LOG.debug("User '{}' attempts to get the voters of option {} of poll {}, absent or not viewable by them",
                currentIdentity.getUserId(),
                optionId,
                pollId);
      return ResponseEntity.notFound().cacheControl(NO_STORE).build();
    } catch (IllegalAccessException e) {
      LOG.debug("User '{}' attempts to get the voters of poll {} that they may not see", currentIdentity.getUserId(), pollId);
      return ResponseEntity.status(HttpStatus.FORBIDDEN).cacheControl(NO_STORE).build();
    } catch (NumberFormatException e) {
      LOG.debug("User '{}' attempts to get the voters of a poll with the non numeric parameter {}/{}/{}/{}",
                currentIdentity.getUserId(),
                pollId,
                optionId,
                offset,
                limit);
      return ResponseEntity.badRequest().cacheControl(NO_STORE).build();
    }
  }

  @GetMapping(path = "{id}/voters/export")
  @Secured("users")
  @Operation(summary = "Export the voters of a poll", method = "GET",
             description = "This downloads the voters of a poll as a CSV file: first name, last name and the options chosen. It is for the creator of the poll and the managers of its space, and refused on an anonymous poll.")
  @ApiResponses(value = { @ApiResponse(responseCode = "200", description = "The CSV file, as an attachment"),
                          @ApiResponse(responseCode = "400", description = "An id that is not a number"),
                          @ApiResponse(responseCode = "403",
                                       description = "An anonymous poll, or a user who neither created the poll nor manages its space"),
                          @ApiResponse(responseCode = "404", description = "Poll not found, or not viewable by the user"),
                          @ApiResponse(responseCode = "500", description = "Internal server error"), })
  public void exportVoters(
                           @Parameter(description = "Poll id", required = true)
                           @PathVariable("id")
                           String pollId,
                           @Parameter(description = "Time zone of the user, which gives the day in the name of the file; UTC when absent or unknown")
                           @RequestParam(name = "timeZone", required = false)
                           String timeZone,
                           HttpServletResponse response) throws IOException {
    Identity currentIdentity = ConversationState.getCurrent().getIdentity();
    try {
      long id = Long.parseLong(pollId);
      Locale locale = getUserLocale(currentIdentity.getUserId());
      String fileName = pollService.getVotersFileName(id, locale, getZone(timeZone), currentIdentity);
      response.setHeader(HttpHeaders.CACHE_CONTROL, NO_STORE.getHeaderValue());
      response.setHeader(HttpHeaders.CONTENT_DISPOSITION, PollVotersCsv.contentDisposition(fileName));
      response.setContentType(CSV_CONTENT_TYPE);
      pollService.exportVoters(id, response.getOutputStream(), locale, currentIdentity);
    } catch (ObjectNotFoundException e) {
      LOG.debug("User '{}' attempts to export the voters of poll {}, absent or not viewable by them",
                currentIdentity.getUserId(),
                pollId);
      refuse(response, HttpStatus.NOT_FOUND);
    } catch (IllegalAccessException e) {
      LOG.debug("User '{}' attempts to export the voters of poll {} that they may not export",
                currentIdentity.getUserId(),
                pollId);
      refuse(response, HttpStatus.FORBIDDEN);
    } catch (NumberFormatException e) {
      LOG.debug("User '{}' attempts to export the voters of a poll with the non numeric id {}",
                currentIdentity.getUserId(),
                pollId);
      refuse(response, HttpStatus.BAD_REQUEST);
    } catch (IOException e) {
      // The file is already started: nothing can be answered but the end of the transfer
      LOG.warn("The voters of poll {} could not be written to user '{}'", pollId, currentIdentity.getUserId(), e);
    }
  }

  /** The service refuses before it writes: nothing is sent yet, so the answer starts again without the headers of a file. */
  private static void refuse(HttpServletResponse response, HttpStatus status) {
    response.reset();
    response.setStatus(status.value());
    response.setHeader(HttpHeaders.CACHE_CONTROL, NO_STORE.getHeaderValue());
  }

  /** The day of the file is the day of the user: UTC when the browser sent no zone, or one that does not exist. */
  private static ZoneId getZone(String timeZone) {
    try {
      return StringUtils.isBlank(timeZone) ? ZoneOffset.UTC : ZoneId.of(timeZone);
    } catch (DateTimeException e) {
      return ZoneOffset.UTC;
    }
  }

  /** The language of the user, the way the platform chooses it; English when it cannot be told. */
  private static Locale getUserLocale(String userId) {
    LocalePolicy localePolicy = ExoContainerContext.getCurrentContainer() == null ? null
                                                                                  : ExoContainerContext.getCurrentContainer()
                                                                                                       .getComponentInstanceOfType(LocalePolicy.class);
    return localePolicy == null ? Locale.ENGLISH : localePolicy.determineLocale(LocaleContextInfoUtils.buildLocaleContextInfo(userId));
  }

  @PutMapping(path = "{id}/vote", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
  @Secured("users")
  @Operation(summary = "Vote in a poll", method = "PUT",
             description = "This replaces the whole selection of the authenticated user on the poll: no option removes the vote.")
  @ApiResponses(value = { @ApiResponse(responseCode = "200", description = "The poll as the voter now sees it"),
                          @ApiResponse(responseCode = "400",
                                       description = "A poll id that is not a number, or poll.closed, poll.notPublished, poll.options.unknown, poll.vote.single"),
                          @ApiResponse(responseCode = "403", description = "Not a member of the space of the poll"),
                          @ApiResponse(responseCode = "404", description = "Poll not found or not viewable by the user"),
                          @ApiResponse(responseCode = "409", description = "poll.vote.conflict: the same vote was sent twice at once"),
                          @ApiResponse(responseCode = "500", description = "Internal server error"), })
  public ResponseEntity<?> updateVote(
                                      @Parameter(description = "Poll id", required = true)
                                      @PathVariable("id")
                                      String pollId,
                                      @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "The options the user now selects",
                                                                                            required = true)
                                      // Not required for Spring: a missing body is refused below, with no-store as any other answer
                                      @RequestBody(required = false)
                                      PollVoteRestEntity vote) {
    Identity currentIdentity = ConversationState.getCurrent().getIdentity();
    // Parsed here rather than by Spring, whose 400 would carry no Cache-Control
    try {
      PollView pollView = pollService.updateVote(Long.parseLong(pollId), vote == null ? null : vote.getOptionIds(), currentIdentity);
      return ResponseEntity.ok().cacheControl(NO_STORE).body(RestEntityBuilder.fromPollView(pollView));
    } catch (ObjectNotFoundException e) {
      LOG.debug("User '{}' attempts to vote in a poll with id {} that is absent or that they cannot view",
                currentIdentity.getUserId(),
                pollId);
      return ResponseEntity.notFound().cacheControl(NO_STORE).build();
    } catch (IllegalAccessException e) {
      LOG.debug("User '{}' attempts to vote in poll {} out of its space", currentIdentity.getUserId(), pollId);
      return ResponseEntity.status(HttpStatus.FORBIDDEN).cacheControl(NO_STORE).build();
    } catch (PollVoteConflictException e) {
      LOG.debug("The vote of user '{}' in poll {} crossed another of their requests", currentIdentity.getUserId(), pollId);
      return ResponseEntity.status(HttpStatus.CONFLICT).cacheControl(NO_STORE).body(e.getMessage());
    } catch (NumberFormatException e) {
      // Before IllegalArgumentException, whose subclass it is: its text is not a code
      LOG.debug("User '{}' attempts to vote in a poll with the non numeric id '{}'", currentIdentity.getUserId(), pollId);
      return ResponseEntity.badRequest().cacheControl(NO_STORE).build();
    } catch (IllegalArgumentException e) {
      LOG.debug("User '{}' sends an invalid vote in poll {}: {}", currentIdentity.getUserId(), pollId, e.getMessage());
      return ResponseEntity.badRequest().cacheControl(NO_STORE).body(e.getMessage());
    }
  }

}
