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

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.core.activity.model.ActivityFile;

import io.meeds.poll.model.Poll;
import io.meeds.poll.model.PollOption;
import io.meeds.poll.model.PollView;
import io.meeds.poll.model.PollVote;
import org.exoplatform.social.core.space.model.Space;

import java.util.List;

public interface PollService {
  /**
   * Creates a new poll
   *
   * @param poll {@link Poll} object to create
   * @param pollOptions {@link Poll} options objects to create
   * @param spaceId {@link Space} id related to the {@link Poll} to be created
   * @param message Message of {@link Poll} activity to be created
   * @param currentIdentity User identity creating the {@link Poll}
   * @return created {@link Poll} with generated technical identifier
   * @throws IllegalAccessException when the current user is not authorized to create a {@link Poll}
   */
  default Poll createPoll(Poll poll, List<PollOption> pollOptions, String spaceId, String message, Identity currentIdentity, List<ActivityFile> files) throws IllegalAccessException {
    return createPoll(poll, pollOptions, spaceId, message, currentIdentity, files, null);
  }

  /**
   * Creates a new poll, which activity can be scheduled. The dates of the poll
   * are computed: it starts at the scheduled publication, else now, and ends
   * after its duration type (1day, 1week, or the legacy 3days and 2weeks), or
   * at its own end date when the duration type is custom, at most a month
   * after its start.
   *
   * @param poll {@link Poll} object to create, with its duration type, and its
   *          end date for a custom one
   * @param pollOptions {@link Poll} options objects to create
   * @param spaceId {@link Space} id related to the {@link Poll} to be created
   * @param message Message of {@link Poll} activity to be created
   * @param currentIdentity User identity creating the {@link Poll}
   * @param files Files attached to the {@link Poll} activity to be created
   * @param publicationStartTime publication start time in milliseconds of the
   *          {@link Poll} activity to schedule, else null to post it
   *          immediately
   * @return created {@link Poll} with generated technical identifier
   * @throws IllegalAccessException when the current user is not authorized to create a {@link Poll}
   * @throws IllegalArgumentException with the code of the refusal as message:
   *           poll.options.count, poll.message.required,
   *           poll.duration.invalid, poll.endDate.past,
   *           poll.endDate.beforePublication or poll.endDate.tooLate
   */
  Poll createPoll(Poll poll, // NOSONAR
                  List<PollOption> pollOptions,
                  String spaceId,
                  String message,
                  Identity currentIdentity,
                  List<ActivityFile> files,
                  Long publicationStartTime) throws IllegalAccessException;

  /**
   * Retrieves a poll identified by its technical identifier.
   * 
   * @param pollId technical identifier of a {@link Poll}
   * @param currentIdentity User identity getting the {@link Poll}
   * @return A {@link Poll} object
   * @throws IllegalAccessException when the current user is not authorized to get a {@link Poll}
   */
  Poll getPollById(long pollId, Identity currentIdentity) throws IllegalAccessException;

  /**
   * Retrieves a poll as seen by a user: what the user did (voted options) and
   * what the user may see (votes of the options).
   *
   * @param pollId technical identifier of a {@link Poll}
   * @param currentIdentity User identity getting the {@link Poll}
   * @return the {@link PollView} of the poll for this user
   * @throws ObjectNotFoundException when the poll doesn't exist or when the
   *           user is not allowed to view it, so that the existence of a poll
   *           is not revealed
   */
  PollView getPollView(long pollId, Identity currentIdentity) throws ObjectNotFoundException;

  /**
   * Replaces the selection of the user on a poll by the given options, in one
   * transaction: an empty list removes the vote. Points are earned on the
   * first vote only ({@code meeds.poll.votePoll}); removing the whole vote
   * broadcasts {@code meeds.poll.removeVote}; a change of options broadcasts
   * nothing. Events leave once the selection is committed.
   *
   * @param pollId technical identifier of a {@link Poll}
   * @param optionIds the options the user now selects, none to remove the vote
   * @param currentIdentity User identity voting
   * @return the {@link PollView} of the poll for this user, after the vote
   * @throws ObjectNotFoundException when the poll doesn't exist or when the
   *           user is not allowed to view it
   * @throws IllegalAccessException when the user is not a member of the space
   *           of the poll
   * @throws IllegalArgumentException {@code poll.closed} when the poll ended,
   *           {@code poll.options.unknown} for an option of another poll,
   *           {@code poll.vote.single} for several options on a single choice
   *           poll
   * @throws io.meeds.poll.model.PollVoteConflictException when another request
   *           of the user inserted the same vote first
   */
  PollView updateVote(long pollId, List<Long> optionIds, Identity currentIdentity) throws ObjectNotFoundException,
                                                                                    IllegalAccessException;

  /**
   * Retrieves the identifier of the space a poll was posted in. No access
   * check is applied and nothing but the space identifier is returned: this
   * exists for the space scope decision, not to read a poll.
   *
   * @param pollId technical identifier of a {@link Poll}
   * @return the identifier of the space of the poll, or 0 when the poll doesn't
   *         exist
   */
  long getPollSpaceId(long pollId);

  /**
   * Retrieves the duration type of a poll. No access check is applied and
   * nothing else is returned: this exists for the edit rule of its scheduled
   * post, which only ever refuses.
   *
   * @param pollId technical identifier of a {@link Poll}
   * @return the duration type of the poll, or null when the poll doesn't exist
   */
  String getPollDurationType(long pollId);

  /**
   * Moves the dates of a scheduled poll to its effective publication, only
   * when the activity is the one the poll was posted with and when its dates
   * are still the scheduled ones: a close that came first is never undone.
   *
   * @param pollId technical identifier of the {@link Poll}
   * @param activityId identifier of the published activity
   * @param postedTime effective publication time, in milliseconds
   * @param durationMillis chosen duration of the poll, in milliseconds
   * @return true when the dates were moved, false when nothing was written
   */
  boolean applyPublicationDates(long pollId, long activityId, long postedTime, long durationMillis);
  
  /**
   * Retrieves a poll option identified by its technical identifier.
   * 
   * @param pollOptionId technical identifier of a {@link Poll}
   * @param currentIdentity User identity getting the {@link Poll} option
   * @return A {@link Poll} option object
   * @throws IllegalAccessException when the current user is not authorized to get a {@link Poll} option
   */
  PollOption getPollOptionById(long pollOptionId, Identity currentIdentity) throws IllegalAccessException;
  
  /**
   * Retrieves options of a poll identified by its technical identifier.
   * 
   * @param pollId technical identifier of a {@link Poll}
   * @param currentIdentity User identity getting the {@link Poll} options
   * @return A {@link Poll} object
   * @throws IllegalAccessException when the current user is not authorized to get poll options of a {@link Poll}
   */
  List<PollOption> getPollOptionsByPollId(long pollId, Identity currentIdentity) throws IllegalAccessException;

  /**
   * Votes a poll option
   *
   * @param pollOptionId {@link Poll} option id to be voted
   * @param spaceId {@link Space} id related to the voted {@link Poll}
   * @param currentIdentity User identity voting in the {@link Poll}
   * @return created {@link Poll} vote with generated technical identifier
   * @throws IllegalAccessException when the current user is not authorized to vote
   * @deprecated since 7.3.0, for removal: the vote will move to a method
   *             that also takes several answers
   */
  @Deprecated(since = "7.3.0", forRemoval = true)
  PollVote vote(String pollOptionId, String spaceId, Identity currentIdentity) throws IllegalAccessException;

  /**
   * Retrieves total votes of a poll option identified by its technical identifier
   *
   * @param pollOptionId {@link Poll} option technical identifier
   * @param spaceId {@link Space} id related to the {@link Poll} option
   * @param currentIdentity User identity
   * @return The {@link Poll} option total votes
   * @throws IllegalAccessException when the current user is not authorized to get the {@link Poll} option total votes
   * @deprecated use {@link #getPollView}, since 7.3.0, for removal
   */
  @Deprecated(since = "7.3.0", forRemoval = true)
  int getPollOptionTotalVotes(long pollOptionId, String spaceId, Identity currentIdentity) throws IllegalAccessException;

  /**
   * Checks if a the current user has voted a poll option identified by its technical identifier.
   *
   * @param pollOptionId {@link Poll} option technical identifier to be checked if it is voted
   * @param spaceId {@link Space} id related to the {@link Poll} option
   * @param currentIdentity User identity to be checked if he has voted the {@link Poll} option
   * @return A {@code boolean} which indicates if the current identity has voted the {@link Poll} option
   * @throws IllegalAccessException when the current user is not authorized to check if the {@link Poll} option is voted
   * @deprecated use {@link #getPollView}, since 7.3.0, for removal
   */
  @Deprecated(since = "7.3.0", forRemoval = true)
  boolean isPollOptionVoted(long pollOptionId, String spaceId, Identity currentIdentity) throws IllegalAccessException;

  /**
   * Retrieves the number of poll options identified by its technical identifier
   *
   * @param pollId technical identifier of a {@link Poll}
   * @param currentIdentity User identifier getting the {@link Poll} options number
   * @return The {@link Poll} options number
   * @throws IllegalAccessException when the current user is not authorized to get {@link Poll} options number
   */
  int getPollOptionsNumber(long pollId, Identity currentIdentity) throws IllegalAccessException;

  /**
   * Retrieves total votes of a poll identified by its technical identifier
   *
   * @param pollId technical identifier of a {@link Poll}
   * @param currentIdentity User identifier getting the {@link Poll} total votes
   * @return The {@link Poll} total votes
   * @throws IllegalAccessException when the current user is not authorized to get {@link Poll} total votes
   */
  int getPollTotalVotes(long pollId, Identity currentIdentity) throws IllegalAccessException;

  /**
   * Checks if the user voted in the poll
   * @param currentIdentity User identifier representing The Voter
   * @param pollId technical identifier of the poll
   * @return boolean true if the user did already vote this Poll
   * @deprecated use {@link #getPollView}, since 7.3.0, for removal
   */
  @Deprecated(since = "7.3.0", forRemoval = true)
  boolean didVote(Identity currentIdentity, Long pollId);
}
