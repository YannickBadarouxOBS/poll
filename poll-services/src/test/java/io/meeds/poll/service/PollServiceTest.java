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
package io.meeds.poll.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.social.core.activity.model.ExoSocialActivity;
import org.exoplatform.social.core.manager.ActivityManager;

import io.meeds.kernel.test.KernelExtension;
import io.meeds.poll.BasePollTest;
import io.meeds.poll.dao.PollDAO;
import io.meeds.poll.entity.PollEntity;
import io.meeds.poll.dao.PollOptionDAO;
import io.meeds.poll.dao.PollVoteDAO;
import io.meeds.poll.model.Poll;
import io.meeds.poll.model.PollOption;
import io.meeds.poll.model.PollOptionView;
import io.meeds.poll.model.PollView;
import io.meeds.poll.model.PollVote;
import io.meeds.poll.utils.PollUtils;
import io.meeds.spring.AvailableIntegration;

@ExtendWith({ SpringExtension.class, KernelExtension.class })
@SpringBootApplication(scanBasePackages = {
  BasePollTest.MODULE_NAME,
  AvailableIntegration.KERNEL_TEST_MODULE,
  AvailableIntegration.JPA_MODULE,
  AvailableIntegration.LIQUIBASE_MODULE,
})
@EnableJpaRepositories(basePackages = BasePollTest.MODULE_NAME)
@TestPropertySource(properties = {
  "spring.liquibase.change-log=" + BasePollTest.CHANGELOG_PATH,
})
public class PollServiceTest extends BasePollTest { // NOSONAR

  private static final String MESSAGE                 = "Activity title";

  private static final String POLL_OPTION_DESCRIPTION = "pollOption";

  @Autowired
  private PollService         pollService;

  @Autowired
  private PollDAO             pollDAO;

  @Autowired
  private PollOptionDAO       pollOptionDAO;

  @Autowired
  private PollVoteDAO         pollVoteDAO;

  @Autowired
  private ActivityManager     activityManager;

  private static final String ONE_WEEK                = "1week";

  private static final String CUSTOM                  = "custom";

  private static final long   ONE_WEEK_MILLIS         = 7 * 24 * 3600 * 1000L;

  @AfterEach
  @Override
  public void afterEach() {
    pollVoteDAO.deleteAll();
    pollOptionDAO.deleteAll();
    pollDAO.deleteAll();
    super.afterEach();
  }

  @Test
  public void createPoll() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    PollOption pollOption = new PollOption();
    pollOption.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> options = new ArrayList<>();
    options.add(pollOption);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption);
    pollOptionList.add(secondOption());
    spaceService.addRedactor(space, user1Identity.getRemoteId());
    // When
    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());

    // Then
    assertNotNull(createdPoll);
    assertEquals(Long.parseLong(user1Identity.getId()), createdPoll.getCreatorId());
    assertEquals("q1", createdPoll.getQuestion());
    assertNotEquals(poll.getActivityId(), createdPoll.getActivityId());

    // Given
    org.exoplatform.services.security.Identity testuser2Identity = new org.exoplatform.services.security.Identity(TESTUSER_2);
    Poll poll1 = new Poll();
    poll1.setQuestion("q1");
    poll1.setDurationType(ONE_WEEK);
    poll1.setCreatorId(Long.parseLong(user2Identity.getId()));
    poll1.setSpaceId(1L);

    // When
    assertThrows(IllegalAccessException.class, () -> pollService.createPoll(poll1, pollOptionList, space.getId(), MESSAGE, testuser2Identity, new ArrayList<>()));
  }

  @Test
  public void createScheduledPoll() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("scheduled poll");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    PollOption pollOption = new PollOption();
    pollOption.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption);
    pollOptionList.add(secondOption());
    spaceService.addRedactor(space, user1Identity.getRemoteId());
    long creationTime = System.currentTimeMillis();
    long publicationStartTime = creationTime + 3600000l;

    // When
    Poll createdPoll = pollService.createPoll(poll,
                                              pollOptionList,
                                              space.getId(),
                                              MESSAGE,
                                              testUser1Identity,
                                              new ArrayList<>(),
                                              publicationStartTime);

    // Then
    assertNotNull(createdPoll);
    ExoSocialActivity activity = activityManager.getActivity(String.valueOf(createdPoll.getActivityId()));
    assertNotNull(activity);
    assertEquals(Long.valueOf(publicationStartTime),
                 activity.getPublicationStartTime(),
                 "The poll activity must be scheduled");
    assertTrue(activity.isHidden(), "The poll activity must stay hidden until its publication");
    assertEquals(publicationStartTime,
                 createdPoll.getCreatedDate().getTime(),
                 "A scheduled poll starts at its scheduled publication");
    assertEquals(publicationStartTime + ONE_WEEK_MILLIS,
                 createdPoll.getEndDate().getTime(),
                 "A scheduled poll ends its duration after its scheduled publication");
    assertEquals(String.valueOf(ONE_WEEK_MILLIS),
                 activity.getTemplateParams().get(PollUtils.POLL_PUBLICATION_DURATION),
                 "The chosen duration must be kept to compute the poll dates at publication");

    // When the scheduled poll activity is published
    ExoSocialActivity publishedActivity = activityManager.publishScheduledActivity(activity.getId());

    // Then
    assertNotNull(publishedActivity);
    Poll publishedPoll = pollService.getPollById(createdPoll.getId(), testUser1Identity);
    // Published now, an hour before the scheduled time: only the listener moves the start back
    assertTrue(publishedPoll.getCreatedDate().getTime() < publicationStartTime,
               "The published poll must start at its publication instead of its scheduled time");
    assertTrue(publishedPoll.getCreatedDate().getTime() >= creationTime,
               "The published poll must start at its publication instead of its creation");
    assertEquals("",
                 activityManager.getActivity(publishedActivity.getId()).getTemplateParams().get(PollUtils.POLL_PUBLICATION_DURATION),
                 "The duration is used once: a later save must not move the dates again");
    assertEquals(ONE_WEEK_MILLIS,
                 publishedPoll.getEndDate().getTime() - publishedPoll.getCreatedDate().getTime(),
                 "The poll must run its whole chosen duration from its publication");
    assertTrue(publishedPoll.getEndDate().getTime() > System.currentTimeMillis(),
               "The poll must not be closed once published");
  }

  @Test
  public void getPollById() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption = new PollOption();
    pollOption.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> options = new ArrayList<>();
    options.add(pollOption);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption);
    pollOptionList.add(secondOption());
    long creationTime = System.currentTimeMillis();
    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());

    // When
    Poll retrievedPoll = pollService.getPollById(createdPoll.getId(), testUser1Identity);

    // Then
    assertNotNull(poll);
    assertEquals("q1", retrievedPoll.getQuestion());
    // Not scheduled: the poll starts now and runs its duration
    assertTrue(retrievedPoll.getCreatedDate().getTime() >= creationTime);
    assertEquals(ONE_WEEK_MILLIS, retrievedPoll.getEndDate().getTime() - retrievedPoll.getCreatedDate().getTime());

    // When
    org.exoplatform.services.security.Identity testUser3Identity = new org.exoplatform.services.security.Identity(TESTUSER_3);
    assertThrows(IllegalAccessException.class, () -> pollService.getPollById(retrievedPoll.getId(), testUser3Identity));
  }

  /**
   * The space of a poll is the space it was created in, read without any
   * access check, and a missing poll has none (0). Mutant: the space id not
   * read.
   */
  @Test
  public void getPollSpaceId() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    PollOption pollOption = new PollOption();
    pollOption.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption);
    pollOptionList.add(secondOption());
    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());

    assertEquals(Long.parseLong(space.getId()), pollService.getPollSpaceId(createdPoll.getId()));
    assertEquals(0L, pollService.getPollSpaceId(createdPoll.getId() + 1000L));
  }

  @Test
  public void getPollOptionById() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption = new PollOption();
    pollOption.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption);
    pollOptionList.add(secondOption());
    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());
    List<PollOption> createdPollOptions = pollService.getPollOptionsByPollId(createdPoll.getId(), testUser1Identity);

    // When
    PollOption retrievedPollOption = pollService.getPollOptionById(createdPollOptions.get(0).getId(), testUser1Identity);

    // Then
    assertNotNull(retrievedPollOption);
    assertEquals(POLL_OPTION_DESCRIPTION, retrievedPollOption.getDescription());

    // When
    org.exoplatform.services.security.Identity testUser3Identity = new org.exoplatform.services.security.Identity(TESTUSER_3);
    assertThrows(IllegalAccessException.class, () -> pollService.getPollOptionById(createdPollOptions.get(0).getId(), testUser3Identity));
  }

  @Test
  public void getPollOptionsByPollId() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption = new PollOption();
    pollOption.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption);
    pollOptionList.add(secondOption());
    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());

    // When
    List<PollOption> retrievedPollOptions = pollService.getPollOptionsByPollId(createdPoll.getId(), testUser1Identity);

    // Then
    assertNotNull(retrievedPollOptions);
    assertEquals(2, retrievedPollOptions.size());

    // When
    org.exoplatform.services.security.Identity testUser3Identity = new org.exoplatform.services.security.Identity(TESTUSER_3);
    assertThrows(IllegalAccessException.class, () -> pollService.getPollOptionsByPollId(createdPoll.getId(), testUser3Identity));
  }

  @Test
  public void voteOnPoll() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption = new PollOption();
    pollOption.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption);
    pollOptionList.add(secondOption());

    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());
    List<PollOption> createdPollOptions = pollService.getPollOptionsByPollId(createdPoll.getId(), testUser1Identity);

    // When
    PollVote voteAdded = pollService.vote(String.valueOf(createdPollOptions.get(0).getId()), space.getId(), testUser1Identity);

    // Then
    assertNotNull(voteAdded);
    assertEquals(createdPollOptions.get(0).getId(), voteAdded.getPollOptionId());
    assertEquals(Long.parseLong(user1Identity.getId()), voteAdded.getVoterId());

    // When
    org.exoplatform.services.security.Identity testUser3Identity = new org.exoplatform.services.security.Identity(TESTUSER_3);
    assertThrows(IllegalAccessException.class, () -> pollService.vote(String.valueOf(createdPollOptions.get(0).getId()), space.getId(), testUser3Identity));
  }

  @Test
  public void voteOnExpiredPoll() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption = new PollOption();
    pollOption.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption);
    pollOptionList.add(secondOption());

    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());
    endPoll(createdPoll);
    List<PollOption> createdPollOptions = pollService.getPollOptionsByPollId(createdPoll.getId(), testUser1Identity);

    // When
    assertThrows(IllegalAccessException.class, () -> pollService.vote(String.valueOf(createdPollOptions.get(0).getId()), space.getId(), testUser1Identity));
  }

  @Test
  public void getPollOptionTotalVotes() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    org.exoplatform.services.security.Identity testUser2Identity = new org.exoplatform.services.security.Identity(TESTUSER_2);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption1 = new PollOption();
    pollOption1.setDescription("pollOption1");
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption1);
    PollOption pollOption2 = new PollOption();
    pollOption2.setDescription("pollOption2");
    pollOptionList.add(pollOption2);

    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());
    List<PollOption> createdPollOptions = pollService.getPollOptionsByPollId(createdPoll.getId(), testUser1Identity);
    pollService.vote(String.valueOf(createdPollOptions.get(0).getId()), space.getId(), testUser1Identity);
    pollService.vote(String.valueOf(createdPollOptions.get(0).getId()), space.getId(), testUser2Identity);
    pollService.vote(String.valueOf(createdPollOptions.get(1).getId()), space.getId(), testUser2Identity);

    // When
    int pollOption1Votes =
                         pollService.getPollOptionTotalVotes(createdPollOptions.get(0).getId(), space.getId(), testUser1Identity);
    int pollOption2Votes =
                         pollService.getPollOptionTotalVotes(createdPollOptions.get(1).getId(), space.getId(), testUser1Identity);

    // Then
    assertEquals(2, pollOption1Votes);
    assertEquals(1, pollOption2Votes);

    // When
    org.exoplatform.services.security.Identity testUser3Identity = new org.exoplatform.services.security.Identity(TESTUSER_3);
    assertThrows(IllegalAccessException.class, () -> pollService.getPollOptionTotalVotes(createdPollOptions.get(0).getId(), space.getId(), testUser3Identity));
  }

  @Test
  public void isPollOptionVoted() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    org.exoplatform.services.security.Identity testUser2Identity = new org.exoplatform.services.security.Identity(TESTUSER_2);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption1 = new PollOption();
    pollOption1.setDescription("pollOption1");
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption1);
    PollOption pollOption2 = new PollOption();
    pollOption2.setDescription("pollOption2");
    pollOptionList.add(pollOption2);

    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());
    List<PollOption> createdPollOptions = pollService.getPollOptionsByPollId(createdPoll.getId(), testUser1Identity);
    pollService.vote(String.valueOf(createdPollOptions.get(0).getId()), space.getId(), testUser1Identity);
    pollService.vote(String.valueOf(createdPollOptions.get(0).getId()), space.getId(), testUser2Identity);
    pollService.vote(String.valueOf(createdPollOptions.get(1).getId()), space.getId(), testUser2Identity);

    // When
    boolean isPollOption1VotedByUser1 = pollService.isPollOptionVoted(createdPollOptions.get(0).getId(),
                                                                      space.getId(),
                                                                      testUser1Identity);
    boolean isPollOption2VotedByUser1 = pollService.isPollOptionVoted(createdPollOptions.get(1).getId(),
                                                                      space.getId(),
                                                                      testUser1Identity);
    boolean isPollOption1VotedByUser2 = pollService.isPollOptionVoted(createdPollOptions.get(0).getId(),
                                                                      space.getId(),
                                                                      testUser2Identity);
    boolean isPollOption2VotedByUser2 = pollService.isPollOptionVoted(createdPollOptions.get(1).getId(),
                                                                      space.getId(),
                                                                      testUser2Identity);

    // Then
    assertEquals(true, isPollOption1VotedByUser1);
    assertEquals(false, isPollOption2VotedByUser1);
    assertEquals(true, isPollOption1VotedByUser2);
    assertEquals(true, isPollOption2VotedByUser2);

    // When
    org.exoplatform.services.security.Identity testUser3Identity = new org.exoplatform.services.security.Identity(TESTUSER_3);
    assertThrows(IllegalAccessException.class, () -> pollService.isPollOptionVoted(createdPollOptions.get(0).getId(), space.getId(), testUser3Identity));
  }

  @Test
  public void getPollOptionsNumber() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption1 = new PollOption();
    pollOption1.setDescription(POLL_OPTION_DESCRIPTION);
    PollOption pollOption2 = new PollOption();
    pollOption2.setDescription(POLL_OPTION_DESCRIPTION);
    PollOption pollOption3 = new PollOption();
    pollOption3.setDescription(POLL_OPTION_DESCRIPTION);
    PollOption pollOption4 = new PollOption();
    pollOption4.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption1);
    pollOptionList.add(pollOption2);
    pollOptionList.add(pollOption3);
    pollOptionList.add(pollOption4);

    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());

    // When
    int pollOptionsNumber = pollService.getPollOptionsNumber(createdPoll.getId(), testUser1Identity);

    // Then
    assertEquals(4, pollOptionsNumber);
  }

  @Test
  public void getPollTotalVotes() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    org.exoplatform.services.security.Identity testUser2Identity = new org.exoplatform.services.security.Identity(TESTUSER_2);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption1 = new PollOption();
    pollOption1.setDescription(POLL_OPTION_DESCRIPTION);
    PollOption pollOption2 = new PollOption();
    pollOption2.setDescription(POLL_OPTION_DESCRIPTION);
    PollOption pollOption3 = new PollOption();
    pollOption3.setDescription(POLL_OPTION_DESCRIPTION);
    PollOption pollOption4 = new PollOption();
    pollOption4.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption1);
    pollOptionList.add(pollOption2);
    pollOptionList.add(pollOption3);
    pollOptionList.add(pollOption4);
    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());
    List<PollOption> createdPollOptions = pollService.getPollOptionsByPollId(createdPoll.getId(), testUser1Identity);
    pollService.vote(String.valueOf(createdPollOptions.get(0).getId()), space.getId(), testUser1Identity);
    pollService.vote(String.valueOf(createdPollOptions.get(0).getId()), space.getId(), testUser2Identity);
    pollService.vote(String.valueOf(createdPollOptions.get(1).getId()), space.getId(), testUser2Identity);

    // When
    int pollTotalVotes = pollService.getPollTotalVotes(createdPoll.getId(), testUser1Identity);

    // Then
    assertEquals(3, pollTotalVotes);
  }

  @Test
  public void didVote() throws IllegalAccessException {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption1 = new PollOption();
    pollOption1.setDescription(POLL_OPTION_DESCRIPTION);
    PollOption pollOption2 = new PollOption();
    pollOption2.setDescription(POLL_OPTION_DESCRIPTION);
    PollOption pollOption3 = new PollOption();
    pollOption3.setDescription(POLL_OPTION_DESCRIPTION);
    PollOption pollOption4 = new PollOption();
    pollOption4.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOption> pollOptionList = new ArrayList<>();
    pollOptionList.add(pollOption1);
    pollOptionList.add(pollOption2);
    pollOptionList.add(pollOption3);
    pollOptionList.add(pollOption4);
    Poll createdPoll = pollService.createPoll(poll, pollOptionList, space.getId(), MESSAGE, testUser1Identity, new ArrayList<>());
    List<PollOption> createdPollOptions = pollService.getPollOptionsByPollId(createdPoll.getId(), testUser1Identity);
    // When
    boolean didVote = pollService.didVote(testUser1Identity, createdPoll.getId());

    // Then
    assertFalse(didVote);

    pollService.vote(String.valueOf(createdPollOptions.get(0).getId()), space.getId(), testUser1Identity);
    // When
    didVote = pollService.didVote(testUser1Identity, createdPoll.getId());

    // Then
    assertTrue(didVote);
  }

  @Test
  public void getPollViewOfAnAbsentPoll() {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);

    assertThrows(ObjectNotFoundException.class, () -> pollService.getPollView(0L, testUser1Identity));
  }

  @Test
  public void getPollViewOfAPollTheUserCannotView() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    org.exoplatform.services.security.Identity testUser3Identity = new org.exoplatform.services.security.Identity(TESTUSER_3);
    Poll createdPoll = createPollWithTwoOptions(testUser1Identity);

    // TESTUSER_3 is not a member of the space: same answer as an absent poll
    assertThrows(ObjectNotFoundException.class, () -> pollService.getPollView(createdPoll.getId(), testUser3Identity));
  }

  @Test
  public void getPollViewOfAPollWhoseSpaceWasDeleted() throws Exception {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll createdPoll = createPollWithTwoOptions(testUser1Identity);
    spaceService.deleteSpace(space);
    assertNull(spaceService.getSpaceById(space.getId()));

    // The poll row stays but its space is gone: same answer as an absent poll, not a server error.
    // This holds for a space member only: canViewPoll admits admin-group members and the super user
    // without looking at the space, so for them getPollView still returns the view.
    assertThrows(ObjectNotFoundException.class, () -> pollService.getPollView(createdPoll.getId(), testUser1Identity));
  }

  @Test
  public void getPollViewOfAPollNobodyVotedFor() throws Exception {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll createdPoll = createPollWithTwoOptions(testUser1Identity);

    PollView view = pollService.getPollView(createdPoll.getId(), testUser1Identity);

    // A count of 0 and "not voted" are values, never null: the card needs them to draw 0 %
    for (PollOptionView option : view.getOptions()) {
      assertEquals(0, option.getVotes());
      assertEquals(false, option.getVoted());
    }
  }

  @Test
  public void getPollViewOfAPollWhoseCreatorHasNoIdentity() throws Exception {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll createdPoll = createPollWithTwoOptions(testUser1Identity);
    PollEntity entity = pollDAO.findById(createdPoll.getId()).orElseThrow();
    entity.setCreatorId(Long.MAX_VALUE);
    pollDAO.save(entity);

    PollView view = pollService.getPollView(createdPoll.getId(), testUser1Identity);

    assertNull(view.getCreator());
    assertEquals(2, view.getOptions().size());
  }

  @Test
  public void getPollViewIsPerViewer() throws Exception {
    // Given
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    org.exoplatform.services.security.Identity testUser2Identity = new org.exoplatform.services.security.Identity(TESTUSER_2);
    Poll createdPoll = createPollWithTwoOptions(testUser1Identity);
    List<PollOption> options = pollService.getPollOptionsByPollId(createdPoll.getId(), testUser1Identity);
    pollService.vote(String.valueOf(options.get(0).getId()), space.getId(), testUser1Identity);
    pollService.vote(String.valueOf(options.get(0).getId()), space.getId(), testUser2Identity);
    pollService.vote(String.valueOf(options.get(1).getId()), space.getId(), testUser2Identity);

    // When
    PollView viewOfUser1 = pollService.getPollView(createdPoll.getId(), testUser1Identity);
    PollView viewOfUser2 = pollService.getPollView(createdPoll.getId(), testUser2Identity);

    // Then
    assertEquals(createdPoll.getId(), viewOfUser1.getId());
    assertEquals("q1", viewOfUser1.getQuestion());
    assertEquals(createdPoll.getEndDate(), viewOfUser1.getEndDate());
    assertEquals(user1Identity.getRemoteId(), viewOfUser1.getCreator());
    assertFalse(viewOfUser1.isClosed());
    assertEquals(2, viewOfUser1.getOptions().size());
    assertEquals(options.get(0).getId(), viewOfUser1.getOptions().get(0).getId());
    assertEquals("pollOption1", viewOfUser1.getOptions().get(0).getDescription());
    // Votes are the same for every viewer, "voted" depends on the viewer
    assertEquals(2, viewOfUser1.getOptions().get(0).getVotes());
    assertEquals(1, viewOfUser1.getOptions().get(1).getVotes());
    assertEquals(true, viewOfUser1.getOptions().get(0).getVoted());
    assertEquals(false, viewOfUser1.getOptions().get(1).getVoted());
    assertEquals(2, viewOfUser2.getOptions().get(0).getVotes());
    assertEquals(true, viewOfUser2.getOptions().get(0).getVoted());
    assertEquals(true, viewOfUser2.getOptions().get(1).getVoted());
  }

  @Test
  public void getPollViewOfAClosedPoll() throws Exception {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll createdPoll = createPollWithTwoOptions(testUser1Identity);
    endPoll(createdPoll);

    assertTrue(pollService.getPollView(createdPoll.getId(), testUser1Identity).isClosed());
  }

  @Test
  public void createPollRefusesAnOptionCountOutsideTwoToTen() {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);

    for (int count : new int[] { 0, 1, 11 }) {
      IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                                                      () -> createPollWithOptions(testUser1Identity, count));
      assertEquals("poll.options.count", refusal.getMessage(), count + " options");
    }
    IllegalArgumentException noOptions = assertThrows(IllegalArgumentException.class,
                                                      () -> createPoll(testUser1Identity, null));
    assertEquals("poll.options.count", noOptions.getMessage());
    // A refused poll is not saved
    assertEquals(0, pollDAO.count());
  }

  @Test
  public void createPollAcceptsTwoAndTenOptions() throws Exception {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);

    Poll withTwo = createPollWithOptions(testUser1Identity, 2);
    Poll withTen = createPollWithOptions(testUser1Identity, 10);

    assertEquals(2, pollService.getPollView(withTwo.getId(), testUser1Identity).getOptions().size());
    assertEquals(10, pollService.getPollView(withTen.getId(), testUser1Identity).getOptions().size());
  }

  @Test
  public void applyPublicationDatesMovesUntouchedDatesToThePostedTime() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = createScheduledOneWeekPoll(testUser1Identity);
    // A posted time with milliseconds: the dates must keep them
    long postedTime = System.currentTimeMillis() + 1234L;

    assertTrue(pollService.applyPublicationDates(poll.getId(), poll.getActivityId(), postedTime, ONE_WEEK_MILLIS));

    // Within a second: MySQL TIMESTAMP keeps no fractional seconds
    PollEntity stored = pollDAO.findById(poll.getId()).orElseThrow();
    assertEquals(postedTime, stored.getCreatedDate().getTime(), 1000L);
    assertEquals(postedTime + ONE_WEEK_MILLIS, stored.getEndDate().getTime(), 1000L);
  }

  @Test
  public void applyPublicationDatesToleratesOneSecondOnTheEndDate() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = createScheduledOneWeekPoll(testUser1Identity);
    long now = System.currentTimeMillis();

    // The expected end date is the start plus the duration: another duration shifts it either way
    // Over a second away, on either side, the end date was changed by someone else
    assertFalse(pollService.applyPublicationDates(poll.getId(), poll.getActivityId(), now, ONE_WEEK_MILLIS - 1500L));
    assertFalse(pollService.applyPublicationDates(poll.getId(), poll.getActivityId(), now, ONE_WEEK_MILLIS + 1500L));
    // Within a second, on either side, it is the scheduled one read back without its milliseconds
    assertTrue(pollService.applyPublicationDates(poll.getId(), poll.getActivityId(), now, ONE_WEEK_MILLIS - 500L));
    // Another poll: the update above moved the dates of the first one
    Poll otherPoll = createScheduledOneWeekPoll(testUser1Identity);
    assertTrue(pollService.applyPublicationDates(otherPoll.getId(), otherPoll.getActivityId(), now, ONE_WEEK_MILLIS + 500L));
  }

  @Test
  public void applyPublicationDatesWritesNothingOnceTheDatesChanged() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = createScheduledOneWeekPoll(testUser1Identity);
    // A close came first: the end date is no longer the scheduled one
    endPoll(poll);
    PollEntity closed = pollDAO.findById(poll.getId()).orElseThrow();

    assertFalse(pollService.applyPublicationDates(poll.getId(), poll.getActivityId(), System.currentTimeMillis(), ONE_WEEK_MILLIS));

    PollEntity stored = pollDAO.findById(poll.getId()).orElseThrow();
    assertEquals(closed.getCreatedDate().getTime(), stored.getCreatedDate().getTime());
    assertEquals(closed.getEndDate().getTime(), stored.getEndDate().getTime());
  }

  @Test
  public void applyPublicationDatesIgnoresAnotherActivity() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = createScheduledOneWeekPoll(testUser1Identity);
    PollEntity before = pollDAO.findById(poll.getId()).orElseThrow();

    // Only the activity the poll was posted with may move its dates
    assertFalse(pollService.applyPublicationDates(poll.getId(), poll.getActivityId() + 1, System.currentTimeMillis(), ONE_WEEK_MILLIS));
    assertFalse(pollService.applyPublicationDates(poll.getId() + 1000, poll.getActivityId(), System.currentTimeMillis(), ONE_WEEK_MILLIS));

    PollEntity stored = pollDAO.findById(poll.getId()).orElseThrow();
    assertEquals(before.getCreatedDate().getTime(), stored.getCreatedDate().getTime());
    assertEquals(before.getEndDate().getTime(), stored.getEndDate().getTime());
  }

  @Test
  public void createPollKeepsACustomEndDate() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Date end = new Date(System.currentTimeMillis() + 3 * 86400000L);

    Poll createdPoll = createCustomPoll(testUser1Identity, end, null);

    Poll storedPoll = pollService.getPollById(createdPoll.getId(), testUser1Identity);
    assertEquals(end.getTime(), storedPoll.getEndDate().getTime());
    assertEquals(CUSTOM, storedPoll.getDurationType());
  }

  @Test
  public void createScheduledPollKeepsItsCustomEndDateAtPublication() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    long publicationStartTime = System.currentTimeMillis() + 3600000L;
    Date end = new Date(publicationStartTime + 3 * 86400000L);

    Poll createdPoll = createCustomPoll(testUser1Identity, end, publicationStartTime);

    // A custom end date never moves: no duration is kept for the publication listener
    ExoSocialActivity activity = activityManager.getActivity(String.valueOf(createdPoll.getActivityId()));
    assertNull(activity.getTemplateParams().get(PollUtils.POLL_PUBLICATION_DURATION));
    assertEquals(publicationStartTime, createdPoll.getCreatedDate().getTime());
    activityManager.publishScheduledActivity(activity.getId());
    assertEquals(end.getTime(), pollService.getPollById(createdPoll.getId(), testUser1Identity).getEndDate().getTime());
  }

  @Test
  public void createPollRefusesAMissingOrPastCustomEndDate() {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);

    for (Date end : new Date[] { null, new Date(System.currentTimeMillis() - 60000L) }) {
      IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                                                      () -> createCustomPoll(testUser1Identity, end, null));
      assertEquals("poll.endDate.past", refusal.getMessage(), "end date " + end);
    }
    assertEquals(0, pollDAO.count());
  }

  @Test
  public void createScheduledPollRefusesACustomEndDateBeforeItsPublication() {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    long publicationStartTime = System.currentTimeMillis() + 2 * 3600000L;
    Date end = new Date(publicationStartTime - 3600000L);

    IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                                                    () -> createCustomPoll(testUser1Identity, end, publicationStartTime));
    assertEquals("poll.endDate.beforePublication", refusal.getMessage());
    assertEquals(0, pollDAO.count());
  }

  @Test
  public void createPollRefusesAMissingMessage() {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    PollOption pollOption = new PollOption();
    pollOption.setDescription(POLL_OPTION_DESCRIPTION);
    spaceService.addRedactor(space, user1Identity.getRemoteId());

    // Without a message the activity cannot be saved: refused before the poll is stored
    IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                                                    () -> pollService.createPoll(poll,
                                                                                 List.of(pollOption, secondOption()),
                                                                                 space.getId(),
                                                                                 null,
                                                                                 testUser1Identity,
                                                                                 new ArrayList<>()));
    assertEquals("poll.message.required", refusal.getMessage());
    assertEquals(0, pollDAO.count());
  }

  @Test
  public void createPollStoresItsDurationType() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);

    Poll createdPoll = pollService.createPoll(poll,
                                              List.of(secondOption(), secondOption()),
                                              space.getId(),
                                              MESSAGE,
                                              testUser1Identity,
                                              new ArrayList<>());

    // Read back from the database
    assertEquals("1week", pollService.getPollById(createdPoll.getId(), testUser1Identity).getDurationType());
  }

  @Test
  public void createPollRefusesACustomEndDateMoreThanAMonthAfterItsStart() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);

    // Past a month and the one day margin for the end of the chosen day
    Date tooLate = Date.from(now.plusMonths(1).plusDays(2).toInstant());
    IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                                                    () -> createCustomPoll(testUser1Identity, tooLate, null));
    assertEquals("poll.endDate.tooLate", refusal.getMessage());
    assertEquals(0, pollDAO.count());

    // The last day the drawer offers ends within the margin
    assertNotNull(createCustomPoll(testUser1Identity, Date.from(now.plusMonths(1).plusHours(12).toInstant()), null));
    // A scheduled poll counts its month from its publication
    long publicationStartTime = now.plusDays(10).toInstant().toEpochMilli();
    Date endAfterPublication = Date.from(now.plusDays(10).plusMonths(1).toInstant());
    assertNotNull(createCustomPoll(testUser1Identity, endAfterPublication, publicationStartTime));
  }

  @Test
  public void createPollRefusesAMissingDuration() {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll poll = new Poll();
    poll.setQuestion("q1");

    // The dates are computed from the duration: without it there is nothing to compute them from
    IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                                                    () -> pollService.createPoll(poll,
                                                                                 List.of(secondOption(), secondOption()),
                                                                                 space.getId(),
                                                                                 MESSAGE,
                                                                                 testUser1Identity,
                                                                                 new ArrayList<>()));
    assertEquals("poll.duration.invalid", refusal.getMessage());
    assertEquals(0, pollDAO.count());
  }

  @Test
  public void createPollStoresWhetherItsVotesAreVisible() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll visible = new Poll();
    visible.setQuestion("q1");
    visible.setDurationType(ONE_WEEK);
    visible.setVotesVisible(true);

    Poll visiblePoll = pollService.createPoll(visible,
                                              List.of(secondOption(), secondOption()),
                                              space.getId(),
                                              MESSAGE,
                                              testUser1Identity,
                                              new ArrayList<>());
    // Not chosen: anonymous
    Poll anonymousPoll = createPoll(testUser1Identity, List.of(secondOption(), secondOption()));

    // Read back from the database
    assertTrue(pollService.getPollById(visiblePoll.getId(), testUser1Identity).isVotesVisible());
    assertFalse(pollService.getPollById(anonymousPoll.getId(), testUser1Identity).isVotesVisible());
  }

  @Test
  public void createPollStoresWhetherItAllowsMultipleAnswers() throws IllegalAccessException {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll multiple = new Poll();
    multiple.setQuestion("q1");
    multiple.setDurationType(ONE_WEEK);
    multiple.setMultipleAnswers(true);

    Poll multiplePoll = pollService.createPoll(multiple,
                                               List.of(secondOption(), secondOption()),
                                               space.getId(),
                                               MESSAGE,
                                               testUser1Identity,
                                               new ArrayList<>());
    // Not chosen: single choice
    Poll singlePoll = createPoll(testUser1Identity, List.of(secondOption(), secondOption()));

    // Read back from the database
    assertTrue(pollService.getPollById(multiplePoll.getId(), testUser1Identity).isMultipleAnswers());
    assertFalse(pollService.getPollById(singlePoll.getId(), testUser1Identity).isMultipleAnswers());
  }

  @Test
  public void getPollViewTellsWhetherItAllowsMultipleAnswers() throws Exception {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll multiple = new Poll();
    multiple.setQuestion("q1");
    multiple.setDurationType(ONE_WEEK);
    multiple.setMultipleAnswers(true);
    Poll multiplePoll = pollService.createPoll(multiple,
                                               List.of(secondOption(), secondOption()),
                                               space.getId(),
                                               MESSAGE,
                                               testUser1Identity,
                                               new ArrayList<>());
    Poll singlePoll = createPoll(testUser1Identity, List.of(secondOption(), secondOption()));

    assertTrue(pollService.getPollView(multiplePoll.getId(), testUser1Identity).isMultipleAnswers());
    assertFalse(pollService.getPollView(singlePoll.getId(), testUser1Identity).isMultipleAnswers());
  }

  @Test
  public void getPollViewTellsWhetherTheVotesAreVisible() throws Exception {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);
    Poll visible = new Poll();
    visible.setQuestion("q1");
    visible.setDurationType(ONE_WEEK);
    visible.setVotesVisible(true);
    Poll visiblePoll = pollService.createPoll(visible,
                                              List.of(secondOption(), secondOption()),
                                              space.getId(),
                                              MESSAGE,
                                              testUser1Identity,
                                              new ArrayList<>());
    Poll anonymousPoll = createPoll(testUser1Identity, List.of(secondOption(), secondOption()));

    assertTrue(pollService.getPollView(visiblePoll.getId(), testUser1Identity).isVotesVisible());
    assertFalse(pollService.getPollView(anonymousPoll.getId(), testUser1Identity).isVotesVisible());
  }

  @Test
  public void createPollRefusesABlankOption() {
    org.exoplatform.services.security.Identity testUser1Identity = new org.exoplatform.services.security.Identity(TESTUSER_1);

    // A client other than the drawer may send an option without text: it is not an option
    for (String description : new String[] { null, "", "  " }) {
      PollOption blank = new PollOption();
      blank.setDescription(description);
      IllegalArgumentException refusal = assertThrows(IllegalArgumentException.class,
                                                      () -> createPoll(testUser1Identity, List.of(secondOption(), blank)));
      assertEquals("poll.options.count", refusal.getMessage(), "description [" + description + "]");
    }
    assertEquals(0, pollDAO.count());
  }

  @Test
  public void createPollNotAllowedAnswersForbiddenBeforeTheOptionCount() {
    org.exoplatform.services.security.Identity testUser3Identity = new org.exoplatform.services.security.Identity(TESTUSER_3);

    // Whoever may not create in the space learns nothing about the rule: access is checked first
    assertThrows(IllegalAccessException.class, () -> createPollWithOptions(testUser3Identity, 1));
  }

  /** Ends a poll: the dates of a new poll are computed, an ended poll is made afterwards. */
  private void endPoll(Poll poll) {
    PollEntity entity = pollDAO.findById(poll.getId()).orElseThrow();
    entity.setEndDate(new Date(System.currentTimeMillis() - 1000L));
    pollDAO.save(entity);
  }

  /** A poll has at least two options: the tests that need only one add this one. */
  private static PollOption secondOption() {
    PollOption option = new PollOption();
    option.setDescription("secondPollOption");
    return option;
  }

  private Poll createPollWithOptions(org.exoplatform.services.security.Identity creator, int count) throws IllegalAccessException {
    List<PollOption> options = new ArrayList<>();
    for (int i = 1; i <= count; i++) {
      PollOption option = new PollOption();
      option.setDescription("pollOption" + i);
      options.add(option);
    }
    return createPoll(creator, options);
  }

  /** A one-week poll scheduled in one hour, whose dates run from that scheduled time. */
  private Poll createScheduledOneWeekPoll(org.exoplatform.services.security.Identity creator) throws IllegalAccessException {
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    spaceService.addRedactor(space, user1Identity.getRemoteId());
    return pollService.createPoll(poll,
                                  List.of(secondOption(), secondOption()),
                                  space.getId(),
                                  MESSAGE,
                                  creator,
                                  new ArrayList<>(),
                                  System.currentTimeMillis() + 3600000L);
  }

  private Poll createCustomPoll(org.exoplatform.services.security.Identity creator,
                                Date endDate,
                                Long publicationStartTime) throws IllegalAccessException {
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(CUSTOM);
    poll.setEndDate(endDate);
    spaceService.addRedactor(space, user1Identity.getRemoteId());
    return pollService.createPoll(poll,
                                  List.of(secondOption(), secondOption()),
                                  space.getId(),
                                  MESSAGE,
                                  creator,
                                  new ArrayList<>(),
                                  publicationStartTime);
  }

  private Poll createPoll(org.exoplatform.services.security.Identity creator, List<PollOption> options) throws IllegalAccessException {
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    return pollService.createPoll(poll, options, space.getId(), MESSAGE, creator, new ArrayList<>());
  }

  private Poll createPollWithTwoOptions(org.exoplatform.services.security.Identity creator) throws IllegalAccessException {
    Poll poll = new Poll();
    poll.setQuestion("q1");
    poll.setDurationType(ONE_WEEK);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    PollOption pollOption1 = new PollOption();
    pollOption1.setDescription("pollOption1");
    PollOption pollOption2 = new PollOption();
    pollOption2.setDescription("pollOption2");
    return pollService.createPoll(poll, new ArrayList<>(List.of(pollOption1, pollOption2)), space.getId(), MESSAGE, creator, new ArrayList<>());
  }
}
