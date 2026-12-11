/*
 * This file is part of the Meeds project (https://meeds.io/).
 * Copyright (C) 2026 Meeds Association contact@meeds.io
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 */
package io.meeds.poll.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;

import io.meeds.poll.model.Poll;
import io.meeds.poll.model.PollView;
import io.meeds.poll.model.PollVoteConflictException;
import io.meeds.poll.rest.model.PollOptionRestEntity;
import io.meeds.poll.rest.model.PollRestEntity;
import io.meeds.poll.rest.model.PollVoteRestEntity;
import io.meeds.poll.service.PollService;

/**
 * Pins the answer of the poll REST API to the exception raised by the
 * service: a refusal is not an authentication failure (401).
 */
@ExtendWith(MockitoExtension.class)
class PollRestTest {

  /** The space the poll is created in. */
  private static final String SPACE_ID = "3";

  /** The id of the poll that is read. */
  private static final long   POLL_ID  = 5L;

  /** The service the REST endpoints delegate to. */
  @Mock
  private PollService         pollService;

  /** The endpoints under test. */
  @InjectMocks
  private PollRest            pollRest;

  /** The authenticated user of the request. */
  private Identity            viewer   = new Identity("viewer");

  @BeforeEach
  void setConversationState() {
    ConversationState.setCurrent(new ConversationState(viewer));
  }

  @AfterEach
  void clearConversationState() {
    ConversationState.setCurrent(null);
  }

  @Test
  void createPollNotAllowedAnswers403() throws Exception {
    when(pollService.createPoll(any(), anyList(), eq(SPACE_ID), any(), eq(viewer), any(), any()))
        .thenThrow(new IllegalAccessException("not allowed"));

    ResponseEntity<?> response = pollRest.createPoll(SPACE_ID, pollRequest());

    assertEquals(403, response.getStatusCode().value());
  }

  @Test
  void createPollInvalidAnswers400WithTheCode() throws Exception {
    when(pollService.createPoll(any(), anyList(), eq(SPACE_ID), any(), eq(viewer), any(), any()))
        .thenThrow(new IllegalArgumentException("poll.test.code"));

    ResponseEntity<?> response = pollRest.createPoll(SPACE_ID, pollRequest());

    assertEquals(400, response.getStatusCode().value());
    assertEquals("poll.test.code", response.getBody());
  }

  @Test
  void createPollWithANonNumericSpaceIdAnswers400WithTheCode() throws Exception {
    ResponseEntity<?> response = pollRest.createPoll("abc", pollRequest());

    assertEquals(400, response.getStatusCode().value());
    assertEquals("poll.space.invalid", response.getBody());
    verify(pollService, never()).createPoll(any(), anyList(), any(), any(), any(), any(), any());
  }

  @Test
  void getPollNotViewableAnswers404WithNoStore() throws Exception {
    when(pollService.getPollView(POLL_ID, viewer)).thenThrow(new ObjectNotFoundException("not viewable"));

    ResponseEntity<?> response = pollRest.getPollById(String.valueOf(POLL_ID));

    assertEquals(404, response.getStatusCode().value());
    assertNoStore(response);
  }

  @Test
  void getPollViewableAnswers200WithNoStore() throws Exception {
    when(pollService.getPollView(POLL_ID, viewer)).thenReturn(pollView());

    ResponseEntity<?> response = pollRest.getPollById(String.valueOf(POLL_ID));

    assertEquals(200, response.getStatusCode().value());
    assertNoStore(response);
    assertEquals(POLL_ID, ((PollRestEntity) response.getBody()).getId());
  }

  @Test
  void getPollWithANonNumericIdAnswers400WithNoStore() {
    ResponseEntity<?> response = pollRest.getPollById("abc");

    assertEquals(400, response.getStatusCode().value());
    assertNoStore(response);
  }

  @Test
  void getPollWithABlankIdAnswers400WithNoStore() {
    ResponseEntity<?> response = pollRest.getPollById(" ");

    assertEquals(400, response.getStatusCode().value());
    assertNoStore(response);
  }

  @Test
  void createPollAnswersThePollAsTheCreatorSeesIt() throws Exception {
    Poll created = new Poll();
    created.setId(POLL_ID);
    when(pollService.createPoll(any(), anyList(), eq(SPACE_ID), any(), eq(viewer), any(), any())).thenReturn(created);
    when(pollService.getPollView(POLL_ID, viewer)).thenReturn(pollView());

    ResponseEntity<?> response = pollRest.createPoll(SPACE_ID, pollRequest());

    assertEquals(200, response.getStatusCode().value());
    assertEquals(POLL_ID, ((PollRestEntity) response.getBody()).getId());
  }

  @Test
  void updateVoteAnswersThePollAsTheVoterNowSeesItWithNoStore() throws Exception {
    when(pollService.updateVote(POLL_ID, List.of(7L, 8L), viewer)).thenReturn(pollView());

    ResponseEntity<?> response = pollRest.updateVote(POLL_ID, new PollVoteRestEntity(List.of(7L, 8L)));

    assertEquals(200, response.getStatusCode().value());
    assertNoStore(response);
    assertEquals(POLL_ID, ((PollRestEntity) response.getBody()).getId());
  }

  @Test
  void updateVoteAnswersEachRefusalWithNoStore() throws Exception {
    PollVoteRestEntity vote = new PollVoteRestEntity(List.of(7L));
    when(pollService.updateVote(POLL_ID, List.of(7L), viewer)).thenThrow(new ObjectNotFoundException("absent"))
                                                              .thenThrow(new IllegalAccessException("not a member"))
                                                              .thenThrow(new IllegalArgumentException("poll.vote.single"))
                                                              .thenThrow(new PollVoteConflictException(null));

    assertRefusal(pollRest.updateVote(POLL_ID, vote), 404, null);
    assertRefusal(pollRest.updateVote(POLL_ID, vote), 403, null);
    assertRefusal(pollRest.updateVote(POLL_ID, vote), 400, "poll.vote.single");
    assertRefusal(pollRest.updateVote(POLL_ID, vote), 409, "poll.vote.conflict");
  }

  @Test
  void updateVoteWithNoBodyLeavesTheRefusalToTheService() throws Exception {
    when(pollService.updateVote(POLL_ID, null, viewer)).thenThrow(new IllegalArgumentException("poll.options.unknown"));

    assertRefusal(pollRest.updateVote(POLL_ID, null), 400, "poll.options.unknown");
  }

  private static void assertRefusal(ResponseEntity<?> response, int status, String code) {
    assertEquals(status, response.getStatusCode().value());
    assertEquals(code, response.getBody());
    assertNoStore(response);
  }

  /** The answer depends on who asks, so no shared cache may store it. */
  private static void assertNoStore(ResponseEntity<?> response) {
    String cacheControl = response.getHeaders().getCacheControl();
    assertTrue(cacheControl != null && cacheControl.contains("no-store") && cacheControl.contains("private"),
               "Cache-Control must be private and no-store but was: " + cacheControl);
  }

  private static PollView pollView() {
    return new PollView(POLL_ID, "Lunch?", new Date(11508484583260L), "creator", false, false, false, List.of());
  }

  private static PollRestEntity pollRequest() {
    PollOptionRestEntity option = new PollOptionRestEntity();
    option.setDescription("Pizza");
    PollRestEntity request = new PollRestEntity();
    request.setQuestion("Lunch?");
    request.setDuration("1day");
    request.setOptions(List.of(option));
    return request;
  }

}
