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

import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

import org.exoplatform.commons.utils.CommonsUtils;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.manager.IdentityManager;

import io.meeds.poll.model.Poll;
import io.meeds.poll.model.PollOption;
import io.meeds.poll.model.PollView;
import io.meeds.poll.rest.model.PollOptionRestEntity;
import io.meeds.poll.rest.model.PollRestEntity;
import io.meeds.poll.rest.model.PollVoterRestEntity;

public class RestEntityBuilder {

  private RestEntityBuilder() {
  }

  public static final PollRestEntity fromPollView(PollView pollView) {
    PollRestEntity pollRestEntity = new PollRestEntity();
    pollRestEntity.setId(pollView.getId());
    pollRestEntity.setQuestion(pollView.getQuestion());
    pollRestEntity.setEndDateTime(pollView.getEndDate().getTime());
    pollRestEntity.setCreator(pollView.getCreator());
    pollRestEntity.setClosed(pollView.isClosed());
    pollRestEntity.setVotesVisible(pollView.isVotesVisible());
    pollRestEntity.setMultipleAnswers(pollView.isMultipleAnswers());
    pollRestEntity.setResultsVisible(pollView.isResultsVisible());
    pollRestEntity.setTotalVoters(pollView.getTotalVoters());
    pollRestEntity.setCanExport(pollView.isCanExport());
    pollRestEntity.setOptions(pollView.getOptions()
                                      .stream()
                                      .map(option -> new PollOptionRestEntity(option.getId(),
                                                                              option.getDescription(),
                                                                              option.getVotes(),
                                                                              option.getVoted(),
                                                                              fromVoters(option.getVoters()),
                                                                              option.getVotersCount()))
                                      .toList());
    return pollRestEntity;
  }

  public static List<PollVoterRestEntity> fromVoters(List<Identity> voters) {
    return voters == null ? null
                          : voters.stream()
                                  .map(voter -> new PollVoterRestEntity(voter.getId(),
                                                                        voter.getRemoteId(),
                                                                        voter.getProfile().getFullName(),
                                                                        voter.getProfile().getAvatarUrl(),
                                                                        voter.isEnable(),
                                                                        voter.isDeleted()))
                                  .toList();
  }

  public static final PollRestEntity fromPoll(Poll poll,
                                              List<PollOptionRestEntity> pollOptionRestEntities) {
    PollRestEntity pollRestEntity = new PollRestEntity();
    pollRestEntity.setId(poll.getId());
    pollRestEntity.setQuestion(poll.getQuestion());
    pollRestEntity.setOptions(pollOptionRestEntities);
    pollRestEntity.setEndDateTime(poll.getEndDate().getTime());
    pollRestEntity.setVotesVisible(poll.isVotesVisible());
    pollRestEntity.setMultipleAnswers(poll.isMultipleAnswers());
    IdentityManager identityManager = CommonsUtils.getService(IdentityManager.class);
    if (identityManager.getIdentity(String.valueOf(poll.getCreatorId())) != null) {
      pollRestEntity.setCreator(identityManager.getIdentity(String.valueOf(poll.getCreatorId())).getRemoteId());
    }
    return pollRestEntity;
  }

  /**
   * Builds an option without any data depending on the viewer (votes, voted).
   */
  public static final PollOptionRestEntity fromPollOption(PollOption pollOption) {
    PollOptionRestEntity pollOptionRestEntity = new PollOptionRestEntity();
    pollOptionRestEntity.setId(pollOption.getId());
    pollOptionRestEntity.setDescription(pollOption.getDescription());
    return pollOptionRestEntity;
  }

  public static final PollOptionRestEntity fromPollOption(PollOption pollOption, int votes, boolean voted) {
    PollOptionRestEntity pollOptionRestEntity = new PollOptionRestEntity();
    pollOptionRestEntity.setId(pollOption.getId());
    pollOptionRestEntity.setDescription(pollOption.getDescription());
    pollOptionRestEntity.setVotes(votes);
    pollOptionRestEntity.setVoted(voted);
    return pollOptionRestEntity;
  }

  public static final Poll toPoll(PollRestEntity pollRestEntity) {
    Poll poll = new Poll();
    poll.setQuestion(pollRestEntity.getQuestion());
    // The dates are computed by the service, which knows the scheduled publication
    poll.setDurationType(pollRestEntity.getDuration());
    poll.setVotesVisible(Boolean.TRUE.equals(pollRestEntity.getVotesVisible()));
    poll.setMultipleAnswers(Boolean.TRUE.equals(pollRestEntity.getMultipleAnswers()));
    if (PollUtils.CUSTOM_DURATION.equals(pollRestEntity.getDuration()) && pollRestEntity.getEndDateTime() > 0) {
      poll.setEndDate(new Date(pollRestEntity.getEndDateTime()));
    }
    return poll;
  }

  public static final List<PollOption> toPollOptions(List<PollOptionRestEntity> pollOptionEntities) {
    if (pollOptionEntities == null) {
      return List.of();
    }
    return pollOptionEntities.stream().map(pollOptionEntity -> {
      PollOption pollOption = new PollOption();
      // A null option is an option without text: the service refuses it like a blank one
      pollOption.setDescription(pollOptionEntity == null ? null : pollOptionEntity.getDescription());
      return pollOption;
    }).toList();
  }
}
