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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.services.security.ConversationState;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.core.identity.model.Profile;

import io.meeds.poll.model.Poll;
import io.meeds.poll.model.PollView;
import io.meeds.poll.model.PollVoteConflictException;
import io.meeds.poll.rest.model.PollOptionRestEntity;
import io.meeds.poll.rest.model.PollRestEntity;
import io.meeds.poll.rest.model.PollVoteRestEntity;
import io.meeds.poll.rest.model.PollVoterRestEntity;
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
    // The creator reads the results in this answer: no shared cache may keep it
    assertNoStore(response);
    assertEquals(POLL_ID, ((PollRestEntity) response.getBody()).getId());
  }

  @Test
  void updateVoteAnswersThePollAsTheVoterNowSeesItWithNoStore() throws Exception {
    when(pollService.updateVote(POLL_ID, List.of(7L, 8L), viewer)).thenReturn(pollView());

    ResponseEntity<?> response = pollRest.updateVote(String.valueOf(POLL_ID), new PollVoteRestEntity(List.of(7L, 8L)));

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

    assertRefusal(pollRest.updateVote(String.valueOf(POLL_ID), vote), 404, null);
    assertRefusal(pollRest.updateVote(String.valueOf(POLL_ID), vote), 403, null);
    assertRefusal(pollRest.updateVote(String.valueOf(POLL_ID), vote), 400, "poll.vote.single");
    assertRefusal(pollRest.updateVote(String.valueOf(POLL_ID), vote), 409, "poll.vote.conflict");
  }

  @Test
  void updateVoteWithNoBodyLeavesTheRefusalToTheService() throws Exception {
    when(pollService.updateVote(POLL_ID, null, viewer)).thenThrow(new IllegalArgumentException("poll.options.unknown"));

    assertRefusal(pollRest.updateVote(String.valueOf(POLL_ID), null), 400, "poll.options.unknown");
  }

  @Test
  void updateVoteWithANonNumericIdAnswers400WithNoStore() throws Exception {
    assertRefusal(pollRest.updateVote("abc", new PollVoteRestEntity(List.of(7L))), 400, null);
    assertRefusal(pollRest.updateVote(" ", new PollVoteRestEntity(List.of(7L))), 400, null);
    // Digits only, but beyond a long: refused the same way, never with the text of the parsing error
    assertRefusal(pollRest.updateVote("99999999999999999999", new PollVoteRestEntity(List.of(7L))), 400, null);
    verify(pollService, never()).updateVote(anyLong(), any(), any());
  }

  @Test
  void getOptionVotersAnswers200WithThePageAndNoStore() throws Exception {
    org.exoplatform.social.core.identity.model.Identity voter = mock(org.exoplatform.social.core.identity.model.Identity.class);
    Profile profile = mock(Profile.class);
    when(voter.getId()).thenReturn("12");
    when(voter.getRemoteId()).thenReturn("ann");
    when(voter.getProfile()).thenReturn(profile);
    when(profile.getFullName()).thenReturn("Ann Example");
    when(profile.getAvatarUrl()).thenReturn("/avatar/ann");
    when(pollService.getOptionVoters(POLL_ID, 7L, 10, 10, viewer)).thenReturn(List.of(voter));

    ResponseEntity<?> response = pollRest.getOptionVoters(String.valueOf(POLL_ID), "7", "10", "10");

    assertEquals(200, response.getStatusCode().value());
    assertNoStore(response);
    List<?> body = (List<?>) response.getBody();
    assertEquals(1, body.size());
    PollVoterRestEntity entity = (PollVoterRestEntity) body.get(0);
    assertEquals("12", entity.getId());
    assertEquals("ann", entity.getUsername());
    assertEquals("Ann Example", entity.getFullName());
    assertEquals("/avatar/ann", entity.getAvatarUrl());
  }

  @Test
  void getOptionVotersNotFoundAnswers404WithNoStore() throws Exception {
    when(pollService.getOptionVoters(POLL_ID, 7L, 0, 10, viewer)).thenThrow(new ObjectNotFoundException("not found"));

    assertRefusal(pollRest.getOptionVoters(String.valueOf(POLL_ID), "7", "0", "10"), 404, null);
  }

  @Test
  void getOptionVotersOfAnAnonymousPollOrHiddenResultsAnswers403WithNoStore() throws Exception {
    when(pollService.getOptionVoters(POLL_ID, 7L, 0, 10, viewer)).thenThrow(new IllegalAccessException("anonymous"));

    assertRefusal(pollRest.getOptionVoters(String.valueOf(POLL_ID), "7", "0", "10"), 403, null);
  }

  @Test
  void getOptionVotersWithANonNumericParameterAnswers400WithNoStore() throws Exception {
    assertRefusal(pollRest.getOptionVoters("abc", "7", "0", "10"), 400, null);
    assertRefusal(pollRest.getOptionVoters(String.valueOf(POLL_ID), "abc", "0", "10"), 400, null);
    assertRefusal(pollRest.getOptionVoters(String.valueOf(POLL_ID), "7", "abc", "10"), 400, null);
    assertRefusal(pollRest.getOptionVoters(String.valueOf(POLL_ID), "7", "0", "abc"), 400, null);
    verify(pollService, never()).getOptionVoters(anyLong(), anyLong(), anyInt(), anyInt(), any());
  }

  private static void assertNothingDownloadable(MockHttpServletResponse response, int status) throws Exception {
    assertEquals(status, response.getStatus());
    assertEquals("no-store, private", response.getHeader("Cache-Control"));
    assertNull(response.getHeader("Content-Disposition"), "a refusal is not a file");
    assertEquals(0, response.getContentAsByteArray().length);
  }

  private static final String EXPORT_FILE_NAME = "20261205_Which topic_voters list.csv";

  private void stubFileName() throws Exception {
    when(pollService.getVotersFileName(eq(POLL_ID), any(), any(), eq(viewer))).thenReturn(EXPORT_FILE_NAME);
  }

  @Test
  void exportVotersAnswersAnAttachmentThatNoCacheKeeps() throws Exception {
    stubFileName();
    doAnswer(call -> {
      ((OutputStream) call.getArgument(1)).write("\uFEFFrows".getBytes(StandardCharsets.UTF_8));
      return null;
    }).when(pollService).exportVoters(eq(POLL_ID), any(), eq(Locale.ENGLISH), eq(viewer));
    MockHttpServletResponse response = new MockHttpServletResponse();

    pollRest.exportVoters(String.valueOf(POLL_ID), "Europe/Paris", response);

    assertEquals(200, response.getStatus());
    assertEquals("no-store, private", response.getHeader("Cache-Control"));
    assertEquals("text/csv;charset=UTF-8", response.getContentType());
    assertEquals("attachment; filename=\"20261205_Which topic_voters list.csv\"; "
        + "filename*=UTF-8''20261205_Which%20topic_voters%20list.csv", response.getHeader("Content-Disposition"));
    assertEquals("\uFEFFrows", response.getContentAsString(StandardCharsets.UTF_8));
  }

  @Test
  void exportVotersGivesTheZoneOfTheRequesterToNameTheFile() throws Exception {
    stubFileName();

    pollRest.exportVoters(String.valueOf(POLL_ID), "Pacific/Kiritimati", new MockHttpServletResponse());

    verify(pollService).getVotersFileName(eq(POLL_ID), any(), eq(ZoneId.of("Pacific/Kiritimati")), eq(viewer));
  }

  @Test
  void exportVotersWithAMissingOrUnknownZoneUsesUtcAndStillAnswers200() throws Exception {
    stubFileName();
    for (String zone : new String[] { null, "", "Nowhere/Zone", "../../etc" }) {
      MockHttpServletResponse response = new MockHttpServletResponse();
      pollRest.exportVoters(String.valueOf(POLL_ID), zone, response);
      assertEquals(200, response.getStatus(), "zone " + zone);
    }
    verify(pollService, times(4)).getVotersFileName(eq(POLL_ID), any(), eq(ZoneOffset.UTC), eq(viewer));
  }

  @Test
  void exportVotersOfAPollThatCannotBeReadAnswers404WithNoStore() throws Exception {
    when(pollService.getVotersFileName(eq(POLL_ID), any(), any(), eq(viewer))).thenThrow(new ObjectNotFoundException("not found"));
    MockHttpServletResponse response = new MockHttpServletResponse();

    pollRest.exportVoters(String.valueOf(POLL_ID), null, response);

    assertNothingDownloadable(response, 404);
    verify(pollService, never()).exportVoters(anyLong(), any(), any(), any());
  }

  @Test
  void exportVotersRefusedByTheServiceAnswers403WithNoStoreAndNoFile() throws Exception {
    when(pollService.getVotersFileName(eq(POLL_ID), any(), any(), eq(viewer))).thenThrow(new IllegalAccessException("anonymous"));
    MockHttpServletResponse response = new MockHttpServletResponse();

    pollRest.exportVoters(String.valueOf(POLL_ID), null, response);

    assertNothingDownloadable(response, 403);
    verify(pollService, never()).exportVoters(anyLong(), any(), any(), any());
  }

  @Test
  void exportVotersRefusedAfterTheHeadersAreSetStillAnswersNoFile() throws Exception {
    stubFileName();
    doThrow(new IllegalAccessException("anonymous")).when(pollService).exportVoters(eq(POLL_ID), any(), any(), eq(viewer));
    MockHttpServletResponse response = new MockHttpServletResponse();

    pollRest.exportVoters(String.valueOf(POLL_ID), null, response);

    assertNothingDownloadable(response, 403);
  }

  @Test
  void exportVotersWithANonNumericIdAnswers400WithNoStore() throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();

    pollRest.exportVoters("abc", null, response);

    assertNothingDownloadable(response, 400);
    verify(pollService, never()).getVotersFileName(anyLong(), any(), any(), any());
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
    PollView pollView = new PollView();
    pollView.setId(POLL_ID);
    pollView.setQuestion("Lunch?");
    pollView.setEndDate(new Date(11508484583260L));
    pollView.setCreator("creator");
    pollView.setOptions(List.of());
    return pollView;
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
