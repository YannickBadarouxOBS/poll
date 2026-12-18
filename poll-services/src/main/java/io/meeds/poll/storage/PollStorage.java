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
package io.meeds.poll.storage;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import io.meeds.poll.dao.PollDAO;
import io.meeds.poll.dao.PollOptionDAO;
import io.meeds.poll.dao.PollVoteDAO;
import io.meeds.poll.entity.PollEntity;
import io.meeds.poll.entity.PollOptionEntity;
import io.meeds.poll.entity.PollVoteEntity;
import io.meeds.poll.model.Poll;
import io.meeds.poll.model.PollOption;
import io.meeds.poll.model.PollVote;
import io.meeds.poll.utils.EntityMapper;

@Repository
public class PollStorage {

  private PollDAO       pollDAO;

  private PollOptionDAO pollOptionDAO;

  private PollVoteDAO   pollVoteDAO;

  public PollStorage(PollDAO pollDAO, PollOptionDAO pollOptionDAO, PollVoteDAO pollVoteDAO) {
    this.pollDAO = pollDAO;
    this.pollOptionDAO = pollOptionDAO;
    this.pollVoteDAO = pollVoteDAO;
  }

  public Poll createPoll(Poll poll, List<PollOption> pollOptions) {
    PollEntity pollEntity = EntityMapper.toPollEntity(poll);
    pollEntity = pollDAO.save(pollEntity);
    for (PollOption pollOption : pollOptions) {
      PollOptionEntity pollOptionEntity = EntityMapper.toPollOptionEntity(pollOption, pollEntity);
      pollOptionDAO.save(pollOptionEntity);
    }
    return EntityMapper.fromPollEntity(pollEntity);
  }

  public Poll getPollById(long pollId) {
    PollEntity pollEntity = pollDAO.findById(pollId).orElse(null);
    return EntityMapper.fromPollEntity(pollEntity);
  }

  public List<PollOption> getPollOptionsByPollId(long pollId) {
    List<PollOptionEntity> pollOptionEntities = pollOptionDAO.findByPollId(pollId);
    return pollOptionEntities.stream().map(po -> EntityMapper.fromPollOptionEntity(po, pollId)).toList();
  }

  public Poll updatePoll(Poll poll) {
    PollEntity pollEntity = EntityMapper.toPollEntity(poll);
    pollEntity = pollDAO.save(pollEntity);
    return EntityMapper.fromPollEntity(pollEntity);
  }

  /**
   * Sets the dates of a poll only when it was posted with the given activity
   * and its end date is still the expected one. The one second tolerance
   * covers a database keeping no fractional seconds (MySQL TIMESTAMP).
   *
   * @return true when the dates were updated
   */
  public boolean updateDatesIfUnchanged(long pollId, long activityId, Date createdDate, Date endDate, Date expectedEndDate) {
    return pollDAO.updateDatesIfUnchanged(pollId,
                                          activityId,
                                          createdDate,
                                          endDate,
                                          new Date(expectedEndDate.getTime() - 1000L),
                                          new Date(expectedEndDate.getTime() + 1000L)) > 0;
  }

  public PollVote createPollVote(PollVote pollVote) {
    PollOptionEntity pollOptionEntity = pollOptionDAO.findById(pollVote.getPollOptionId()).orElseThrow();
    PollVoteEntity pollVoteEntity = EntityMapper.toPollVoteEntity(pollVote, pollOptionEntity);
    pollVoteEntity = pollVoteDAO.save(pollVoteEntity);
    return EntityMapper.fromPollVoteEntity(pollVoteEntity, pollVote.getPollOptionId());
  }

  public int countPollOptionTotalVotes(long pollOptionId) {
    return pollVoteDAO.countByPollOptionId(pollOptionId);
  }

  public int countPollOptionTotalVotesByUser(long pollOptionId, long userId) {
    return pollVoteDAO.countByPollOptionIdAndVoterId(pollOptionId, userId);
  }

  public PollOption getPollOptionById(long pollOptionId) {
    PollOptionEntity pollOptionEntity = pollOptionDAO.findById(pollOptionId).orElse(null);
    return EntityMapper.fromPollOptionEntity(pollOptionEntity);
  }

  public int countPollOptionsByPollId(long pollId) {
    return pollOptionDAO.countByPollId(pollId);
  }

  public int countPollTotalVotes(long pollId) {
    return pollVoteDAO.countByPollId(pollId);
  }

  /** The people who voted in the poll, each counted once. */
  public int countPollVoters(long pollId) {
    return pollVoteDAO.countDistinctVotersByPollId(pollId);
  }

  /** The votes of each option of the poll; an option nobody chose is not in the map. */
  public Map<Long, Integer> countPollVotesByOption(long pollId) {
    return pollVoteDAO.countByPollIdGroupByOption(pollId)
                      .stream()
                      .collect(Collectors.toMap(row -> ((Number) row[0]).longValue(), row -> ((Number) row[1]).intValue()));
  }

  /** The identity ids of the last people who chose the option, the most recent vote first. */
  public List<Long> getMostRecentVoterIds(long pollOptionId, int limit) {
    return getMostRecentVoterIds(pollOptionId, 0, limit);
  }

  /** A page of the identity ids of the people who chose the option, the most recent vote first, from the offset-th. */
  public List<Long> getMostRecentVoterIds(long pollOptionId, int offset, int limit) {
    return pollVoteDAO.findVoterIdsByOptionId(pollOptionId, new OffsetPageRequest(offset, limit));
  }

  /**
   * A page of the votes of the poll, as pairs of voter id and option id,
   * ordered by voter then option, after the given pair ({@code -1, -1} for the
   * first page).
   */
  public List<long[]> getVotesAfter(long pollId, long afterVoterId, long afterOptionId, int limit) {
    return pollVoteDAO.findVotesAfter(pollId, afterVoterId, afterOptionId, new OffsetPageRequest(0, limit))
                      .stream()
                      .map(row -> new long[] { ((Number) row[0]).longValue(), ((Number) row[1]).longValue() })
                      .toList();
  }

  public boolean didVote(long currentUserIdentityId, Long pollId) {
    return pollVoteDAO.countByPollIdAndVoterId(pollId, currentUserIdentityId) > 0;
  }

  public List<Long> getVotedOptionIds(long pollId, long voterId) {
    return pollVoteDAO.findOptionIdsByPollIdAndVoterId(pollId, voterId);
  }

  public void deletePollVotes(Collection<Long> pollOptionIds, long voterId) {
    pollVoteDAO.deleteByPollOptionIdInAndVoterId(pollOptionIds, voterId);
  }

}
