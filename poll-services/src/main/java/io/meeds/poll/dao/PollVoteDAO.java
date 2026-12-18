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
package io.meeds.poll.dao;

import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import io.meeds.poll.entity.PollVoteEntity;

public interface PollVoteDAO extends JpaRepository<PollVoteEntity, Long> {

  int countByPollOptionId(long pollOptionId);

  @Query("""
          SELECT COUNT(pv) FROM PollVote pv
          WHERE pv.pollOption.id = ?1
          AND pv.voterId = ?2
      """)
  int countByPollOptionIdAndVoterId(long pollOptionId, long userId);

  @Query("""
          SELECT COUNT(pv) FROM PollVote pv
          INNER JOIN pv.pollOption po ON po.poll.id = ?1
      """)
  int countByPollId(long pollId);

  @Query("""
          SELECT COUNT(pv) FROM PollVote pv
          INNER JOIN pv.pollOption po ON po.poll.id = ?1
          WHERE pv.voterId = ?2
      """)
  long countByPollIdAndVoterId(Long pollId, long userId);

  /** The people who voted in the poll: one, whatever the number of options they chose. */
  @Query("""
          SELECT COUNT(DISTINCT pv.voterId) FROM PollVote pv
          INNER JOIN pv.pollOption po ON po.poll.id = ?1
      """)
  int countDistinctVotersByPollId(long pollId);

  /**
   * The votes of each option of the poll, in one query: pairs of option id and
   * number of votes. An option nobody chose has no row.
   */
  @Query("""
          SELECT po.id, COUNT(pv) FROM PollVote pv
          INNER JOIN pv.pollOption po ON po.poll.id = ?1
          GROUP BY po.id
      """)
  List<Object[]> countByPollIdGroupByOption(long pollId);

  @Query("""
          SELECT pv.pollOption.id FROM PollVote pv
          WHERE pv.pollOption.poll.id = :pollId
          AND pv.voterId = :voterId
      """)
  List<Long> findOptionIdsByPollIdAndVoterId(@Param("pollId") long pollId, @Param("voterId") long voterId);

  /**
   * The people who chose the option, the most recent vote first. Two votes at
   * the same instant (one voter on several options) are told apart by their
   * id, so that the order never changes between two reads.
   */
  @Query("""
          SELECT pv.voterId FROM PollVote pv
          WHERE pv.pollOption.id = :optionId
          ORDER BY pv.voteDate DESC, pv.id DESC
      """)
  List<Long> findVoterIdsByOptionId(@Param("optionId") long optionId, Pageable pageable);

  /**
   * The votes of the poll after a given one, as pairs of voter id and option
   * id, ordered by voter then option: a page of them, to read all the votes
   * without holding them (or a transaction) for the time the file is written.
   */
  @Query("""
          SELECT pv.voterId, pv.pollOption.id FROM PollVote pv
          WHERE pv.pollOption.poll.id = :pollId
          AND (pv.voterId > :afterVoterId OR (pv.voterId = :afterVoterId AND pv.pollOption.id > :afterOptionId))
          ORDER BY pv.voterId, pv.pollOption.id
      """)
  List<Object[]> findVotesAfter(@Param("pollId") long pollId,
                                @Param("afterVoterId") long afterVoterId,
                                @Param("afterOptionId") long afterOptionId,
                                Pageable pageable);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("""
          DELETE FROM PollVote pv
          WHERE pv.pollOption.id IN :optionIds
          AND pv.voterId = :voterId
      """)
  int deleteByPollOptionIdInAndVoterId(@Param("optionIds") Collection<Long> optionIds, @Param("voterId") long voterId);

}
