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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;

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
    PollView pollView = new PollView(1L,
                                     "q1",
                                     endDate,
                                     "creator",
                                     true,
                                     true,
                                     true,
                                     List.of(new PollOptionView(2L, POLL_OPTION_DESCRIPTION, true, 3)));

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
    assertEquals(1, pollRestEntity.getOptions().size());
    PollOptionRestEntity option = pollRestEntity.getOptions().get(0);
    assertEquals(2L, option.getId());
    assertEquals(POLL_OPTION_DESCRIPTION, option.getDescription());
    assertEquals(3, option.getVotes());
    assertEquals(Boolean.TRUE, option.getVoted());
  }

  @Test
  public void testFromPollViewHidesWhatTheViewerCannotSee() {
    // Given: a view where the votes are not visible to the viewer
    PollView pollView = new PollView(1L,
                                     "q1",
                                     endDate,
                                     null,
                                     false,
                                     false,
                                     false,
                                     List.of(new PollOptionView(2L, POLL_OPTION_DESCRIPTION, null, null)));

    // When
    JsonNode json = JsonMapper.builder().build().valueToTree(RestEntityBuilder.fromPollView(pollView));

    // Then: what is not visible is absent from the answer, not null
    JsonNode option = json.get("options").get(0);
    assertFalse(option.has("votes"));
    assertFalse(option.has("voted"));
    assertFalse(json.has("creator"));
    assertEquals(false, json.get("closed").asBoolean());
    // An anonymous poll says so: the setting is always returned
    assertEquals(false, json.get("votesVisible").asBoolean());
    assertEquals(false, json.get("multipleAnswers").asBoolean());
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
}
