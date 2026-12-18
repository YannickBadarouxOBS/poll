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
package io.meeds.poll.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import org.exoplatform.social.core.identity.model.Identity;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import io.meeds.kernel.test.KernelExtension;
import io.meeds.poll.BasePollTest;
import io.meeds.poll.model.Poll;
import io.meeds.poll.model.PollOption;
import io.meeds.poll.model.PollOptionView;
import io.meeds.poll.model.PollView;
import io.meeds.poll.rest.model.PollOptionRestEntity;
import io.meeds.poll.rest.model.PollRestEntity;
import io.meeds.poll.rest.model.PollVoterRestEntity;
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
public class RestEntityBuilderTest extends BasePollTest { // NOSONAR

  private static final String POLL_OPTION_DESCRIPTION = "pollOption";

  private Date                createdDate             = new Date(1508484583259L);

  private Date                endDate                 = new Date(11508484583260L);

  @Test
  public void testFromPoll() {
    // Given
    Poll poll = new Poll();
    poll.setId(1);
    poll.setQuestion("q1");
    poll.setCreatedDate(createdDate);
    poll.setEndDate(endDate);
    poll.setCreatorId(Long.parseLong(user1Identity.getId()));
    poll.setSpaceId(1L);
    poll.setVotesVisible(true);
    poll.setMultipleAnswers(true);
    PollOptionRestEntity pollOptionRestEntity = new PollOptionRestEntity();
    pollOptionRestEntity.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOptionRestEntity> pollOptionRestEntities = new ArrayList<>();
    pollOptionRestEntities.add(pollOptionRestEntity);

    // When
    PollRestEntity pollRestEntity = RestEntityBuilder.fromPoll(poll, pollOptionRestEntities);

    // Then
    assertEquals(1, pollRestEntity.getId());
    // The activity payload carries the setting
    assertEquals(Boolean.TRUE, pollRestEntity.getVotesVisible());
    assertEquals(Boolean.TRUE, pollRestEntity.getMultipleAnswers());
  }
  
  @Test
  public void testFromPollView() {
    // Given
    PollView pollView = pollView("creator", true, true, true, List.of(new PollOptionView(2L, POLL_OPTION_DESCRIPTION, true, 3, null, null)));
    pollView.setResultsVisible(true);
    pollView.setTotalVoters(5);

    // When
    PollRestEntity pollRestEntity = RestEntityBuilder.fromPollView(pollView);

    // Then
    assertEquals(1L, pollRestEntity.getId());
    assertEquals("q1", pollRestEntity.getQuestion());
    assertEquals(endDate.getTime(), pollRestEntity.getEndDateTime());
    assertEquals("creator", pollRestEntity.getCreator());
    assertEquals(Boolean.TRUE, pollRestEntity.getClosed());
    assertEquals(Boolean.TRUE, pollRestEntity.getVotesVisible());
    assertEquals(Boolean.TRUE, pollRestEntity.getMultipleAnswers());
    assertEquals(Boolean.TRUE, pollRestEntity.getResultsVisible());
    assertEquals(5, pollRestEntity.getTotalVoters());
    assertEquals(1, pollRestEntity.getOptions().size());
    PollOptionRestEntity option = pollRestEntity.getOptions().get(0);
    assertEquals(2L, option.getId());
    assertEquals(POLL_OPTION_DESCRIPTION, option.getDescription());
    assertEquals(3, option.getVotes());
    assertEquals(Boolean.TRUE, option.getVoted());
  }

  @Test
  public void testFromPollViewTellsWhetherAVoterIsEnabledOrDeleted() {
    // Given: an enabled account, a disabled one and a deleted one, as social gives them
    Identity disabled = mock(Identity.class, RETURNS_DEEP_STUBS);
    when(disabled.isEnable()).thenReturn(false);
    Identity deleted = mock(Identity.class, RETURNS_DEEP_STUBS);
    when(deleted.isEnable()).thenReturn(false);
    when(deleted.isDeleted()).thenReturn(true);
    PollView pollView = pollView("creator",
                                 false,
                                 true,
                                 false,
                                 List.of(new PollOptionView(2L,
                                                            POLL_OPTION_DESCRIPTION,
                                                            true,
                                                            3,
                                                            List.of(user1Identity, disabled, deleted),
                                                            3)));

    // When
    List<PollVoterRestEntity> voters = RestEntityBuilder.fromPollView(pollView).getOptions().get(0).getVoters();

    // Then: the avatar needs no request to know it
    assertTrue(voters.get(0).isEnabled());
    assertFalse(voters.get(0).isDeleted());
    assertFalse(voters.get(1).isEnabled());
    assertFalse(voters.get(1).isDeleted());
    assertFalse(voters.get(2).isEnabled());
    assertTrue(voters.get(2).isDeleted());
  }

  @Test
  public void testFromPollViewMapsTheVotersOfAnOption() {
    // Given: two voters of an option, on a poll that shows them
    PollView pollView = pollView("creator",
                                 false,
                                 true,
                                 false,
                                 List.of(new PollOptionView(2L,
                                                            POLL_OPTION_DESCRIPTION,
                                                            true,
                                                            3,
                                                            List.of(user1Identity, user2Identity),
                                                            3)));

    // When
    PollOptionRestEntity option = RestEntityBuilder.fromPollView(pollView).getOptions().get(0);

    // Then: what the avatar of a voter needs, and the number of voters to tell how many more there are
    assertEquals(3, option.getVotersCount());
    assertEquals(2, option.getVoters().size());
    PollVoterRestEntity voter = option.getVoters().get(0);
    assertEquals(user1Identity.getId(), voter.getId());
    assertEquals(TESTUSER_1, voter.getUsername());
    assertEquals(user1Identity.getProfile().getFullName(), voter.getFullName());
    assertEquals(user1Identity.getProfile().getAvatarUrl(), voter.getAvatarUrl());
    assertEquals(TESTUSER_2, option.getVoters().get(1).getUsername());
  }

  @Test
  public void testFromPollViewHidesWhatTheViewerCannotSee() {
    // Given: a view where the votes are not visible to the viewer
    PollView pollView = pollView(null, false, false, false, List.of(new PollOptionView(2L, POLL_OPTION_DESCRIPTION, null, null, null, null)));

    // When
    JsonNode json = JsonMapper.builder().build().valueToTree(RestEntityBuilder.fromPollView(pollView));

    // Then: what is not visible is absent from the answer, not null
    JsonNode option = json.get("options").get(0);
    assertFalse(option.has("votes"));
    assertFalse(option.has("voted"));
    assertFalse(option.has("voters"), "no identity when the view carries none");
    assertFalse(option.has("votersCount"));
    assertFalse(json.has("creator"));
    assertEquals(false, json.get("closed").asBoolean());
    // An anonymous poll says so: the setting is always returned
    assertEquals(false, json.get("votesVisible").asBoolean());
    assertEquals(false, json.get("multipleAnswers").asBoolean());
    // Whether the results are visible is always said; the figures are absent, not 0
    assertEquals(false, json.get("resultsVisible").asBoolean());
    assertFalse(json.has("totalVoters"));
  }

  @Test
  public void testFromPollOption() {
    // Given
    PollOption pollOption = new PollOption();
    pollOption.setId(1);
    pollOption.setDescription(POLL_OPTION_DESCRIPTION);

    // When
    PollOptionRestEntity pollOptionRestEntity = RestEntityBuilder.fromPollOption(pollOption, 2, true);

    // Then
    assertEquals(1, pollOptionRestEntity.getId());
  }
  
  @Test
  public void testToPoll() {
    // Given
    PollRestEntity pollRestEntity = new PollRestEntity();
    pollRestEntity.setQuestion("q1");
    pollRestEntity.setDuration("1day");
    pollRestEntity.setVotesVisible(true);
    pollRestEntity.setMultipleAnswers(true);

    // When
    Poll poll = RestEntityBuilder.toPoll(pollRestEntity);

    // Then: the dates are left to the service, which knows the scheduled publication
    assertEquals("q1", poll.getQuestion());
    assertEquals("1day", poll.getDurationType());
    assertTrue(poll.isVotesVisible());
    // Not sent: anonymous
    assertFalse(RestEntityBuilder.toPoll(new PollRestEntity()).isVotesVisible());
    assertTrue(poll.isMultipleAnswers());
    // Not sent: single choice
    assertFalse(RestEntityBuilder.toPoll(new PollRestEntity()).isMultipleAnswers());
    assertNull(poll.getCreatedDate());
    assertNull(poll.getEndDate());
  }
  
  @Test
  public void testToPollKeepsTheEndDateOfACustomDurationOnly() {
    PollRestEntity custom = new PollRestEntity();
    custom.setDuration("custom");
    custom.setEndDateTime(1800000000000L);
    PollRestEntity relative = new PollRestEntity();
    relative.setDuration("1day");
    relative.setEndDateTime(1800000000000L);

    assertEquals(1800000000000L, RestEntityBuilder.toPoll(custom).getEndDate().getTime());
    // A relative duration is computed by the service from the publication: a sent end date is ignored
    assertNull(RestEntityBuilder.toPoll(relative).getEndDate());
  }

  @Test
  public void testToPollOptionsWithoutOptions() {
    // A request with no "options" is a poll with no option, which the service refuses with a 400
    assertEquals(0, RestEntityBuilder.toPollOptions(null).size());
  }

  @Test
  public void testToPollOptionsWithANullOption() {
    // A null option is an option without text, which the service refuses with a 400
    List<PollOptionRestEntity> pollOptionRestEntities = new ArrayList<>();
    pollOptionRestEntities.add(null);

    List<PollOption> options = RestEntityBuilder.toPollOptions(pollOptionRestEntities);

    assertEquals(1, options.size());
    assertNull(options.get(0).getDescription());
  }

  @Test
  public void testToPollOptions() {
    // Given
    PollOptionRestEntity pollOptionRestEntity = new PollOptionRestEntity();
    pollOptionRestEntity.setDescription(POLL_OPTION_DESCRIPTION);
    List<PollOptionRestEntity> pollOptionRestEntities = new ArrayList<>();
    pollOptionRestEntities.add(pollOptionRestEntity);

    // When
    List<PollOption> options = RestEntityBuilder.toPollOptions(pollOptionRestEntities);

    // Then
    assertEquals(1, options.size());
    assertEquals(POLL_OPTION_DESCRIPTION, options.get(0).getDescription());
  }

  @Test
  public void testFromPollViewShowsTheFiguresEvenWhenTheyAreZero() {
    // A viewer who may see the results of a poll nobody voted for: 0 is a figure, it is not hidden
    PollView pollView = pollView("creator", false, false, false, List.of(new PollOptionView(2L, POLL_OPTION_DESCRIPTION, false, 0, null, null)));
    pollView.setResultsVisible(true);
    pollView.setTotalVoters(0);

    JsonNode json = JsonMapper.builder().build().valueToTree(RestEntityBuilder.fromPollView(pollView));

    assertEquals(true, json.get("resultsVisible").asBoolean());
    assertTrue(json.has("totalVoters"));
    assertEquals(0, json.get("totalVoters").asInt());
    assertTrue(json.get("options").get(0).has("votes"));
    assertEquals(0, json.get("options").get(0).get("votes").asInt());
  }

  @Test
  public void testFromPollViewCarriesTheRightToExportAndFromPollNeverDoes() {
    PollView pollView = pollView("creator", false, true, false, List.of());
    pollView.setCanExport(true);
    Poll poll = new Poll();
    poll.setId(1L);
    poll.setEndDate(endDate);

    JsonNode viewJson = JsonMapper.builder().build().valueToTree(RestEntityBuilder.fromPollView(pollView));
    JsonNode activityJson = JsonMapper.builder().build().valueToTree(RestEntityBuilder.fromPoll(poll, List.of()));

    assertEquals(true, viewJson.get("canExport").asBoolean());
    // The poll of the activity is cached for every viewer: a right that depends on who asks is not in it
    assertFalse(activityJson.has("canExport"));
  }

  @Test
  public void testFromPollNeverCarriesTheResults() {
    // The poll of the activity is cached for every viewer: neither the verdict nor the figures are in it
    Poll poll = new Poll();
    poll.setId(1L);
    poll.setEndDate(endDate);

    JsonNode json = JsonMapper.builder().build().valueToTree(RestEntityBuilder.fromPoll(poll, List.of()));

    assertFalse(json.has("resultsVisible"));
    assertFalse(json.has("totalVoters"));
  }

  private PollView pollView(String creator,
                            boolean closed,
                            boolean votesVisible,
                            boolean multipleAnswers,
                            List<PollOptionView> options) {
    PollView pollView = new PollView();
    pollView.setId(1L);
    pollView.setQuestion("q1");
    pollView.setEndDate(endDate);
    pollView.setCreator(creator);
    pollView.setClosed(closed);
    pollView.setVotesVisible(votesVisible);
    pollView.setMultipleAnswers(multipleAnswers);
    pollView.setOptions(options);
    return pollView;
  }

}
