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

import java.io.IOException;
import java.io.OutputStream;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.services.security.Identity;
import org.exoplatform.social.core.activity.model.ActivityFile;

import io.meeds.poll.model.Poll;
import io.meeds.poll.model.PollOption;
import io.meeds.poll.model.PollView;
import io.meeds.poll.model.PollVote;
import org.exoplatform.social.core.space.model.Space;


public interface PollService {

  /** A page of the voters of an option is this many voters at most. */
  int MAX_VOTERS_PAGE = 10;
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
   * Gets a page of the people who chose an option of a poll, the most recent
   * vote first. A page is {@value #MAX_VOTERS_PAGE} voters at most, whatever
   * the limit asked. A voter whose identity is gone is left out of the page.
   *
   * @param pollId technical identifier of a {@link Poll}
   * @param optionId technical identifier of an option of this poll
   * @param offset number of voters to skip, 0 when negative
   * @param limit number of voters wanted, capped at {@value #MAX_VOTERS_PAGE}
   * @param currentIdentity User identity getting the voters
   * @return the identities of the voters of the page
   * @throws ObjectNotFoundException when the poll doesn't exist, when the
   *           user is not allowed to view it, or when the option is not an
   *           option of this poll
   * @throws IllegalAccessException when the poll is anonymous, or when the
   *           user may not see the results of the poll yet
   */
  List<org.exoplatform.social.core.identity.model.Identity> getOptionVoters(long pollId,
                                                                           long optionId,
                                                                           int offset,
                                                                           int limit,
                                                                           Identity currentIdentity) throws ObjectNotFoundException,
                                                                                                     IllegalAccessException;

  /**
   * Writes the voters of a poll as a CSV file: a header, then one row per
   * voter (first name, last name, the options chosen, joined by a comma in one
   * cell). The votes are read page by page, so the voters of a large poll are
   * never all in memory. A voter whose account is gone or disabled has no row.
   * Nothing is written when the user is refused.
   *
   * @param pollId technical identifier of a {@link Poll}
   * @param out where the file is written, in UTF-8
   * @param locale language of the header, the one of the user
   * @param currentIdentity User identity exporting the voters
   * @throws ObjectNotFoundException when the poll doesn't exist or when the
   *           user is not allowed to view it
   * @throws IllegalAccessException when the poll is anonymous, whoever asks,
   *           or when the user neither created the poll nor manages its space
   * @throws IOException when the file cannot be written
   */
  void exportVoters(long pollId, OutputStream out, Locale locale, Identity currentIdentity) throws ObjectNotFoundException,
                                                                                            IllegalAccessException,
                                                                                            IOException;

  /**
   * Gives the name of the file of the export of the voters of a {@link Poll}:
   * the day, the question and a label of the language of the user. It is
   * refused to who cannot export, like the export itself.
   *
   * @param pollId technical identifier of a {@link Poll}
   * @param locale language of the user
   * @param zone time zone of the user, which gives the day
   * @param currentIdentity User identity exporting the voters
   * @return the name of the file, without any path
   * @throws ObjectNotFoundException when the poll doesn't exist or when the
   *           user is not allowed to view it
   * @throws IllegalAccessException when the poll is anonymous, whoever asks,
   *           or when the user neither created the poll nor manages its space
   */
  String getVotersFileName(long pollId, Locale locale, ZoneId zone, Identity currentIdentity) throws ObjectNotFoundException,
                                                                                              IllegalAccessException;

  /**
   * Whether a user manages a poll: the user created it, or manages the space
   * it was posted in (a manager of that space, or a super manager of it: a
   * platform administrator, or a user with the administration permissions of
   * its space template, who needs not be a member). Only the space of the
   * poll counts, never another one. It does not check that the user may read
   * the poll: the caller does, first.
   *
   * @param poll the {@link Poll}
   * @param currentIdentity User identity
   * @return true when the user created the poll or manages its space
   */
  boolean canManagePoll(Poll poll, Identity currentIdentity);

  /**
   * Whether a user may see the results of a poll, that is the number of votes
   * of its options and of its voters: the poll has ended (its end date is
   * reached), or the user has a vote in it, or the user manages it (see
   * {@link #canManagePoll(Poll, Identity)}). Removing the vote of a user who
   * does not manage the poll hides the results of an open poll again. It does
   * not check that the user may read the poll: the caller does, first.
   *
   * @param poll the {@link Poll}
   * @param currentIdentity User identity
   * @return true when the user may see the results of the poll
   */
  boolean canSeeResults(Poll poll, Identity currentIdentity);

  /**
   * Replaces the selection of the user on a poll by the given options, in one
   * transaction: an empty list removes the vote. {@code meeds.poll.votePoll} is
   * broadcast when the user goes from no vote to a vote, again after removing
   * it; {@code meeds.poll.removeVote} when the whole vote is removed; a change
   * of options broadcasts nothing. Events leave once the selection is
   * committed.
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
   *           {@code poll.notPublished} while its post is still scheduled,
   *           {@code poll.options.unknown} for a missing selection, a missing
   *           option or an option of another poll,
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
   * @deprecated use {@link #updateVote(long, List, Identity)}, which replaces
   *             the whole selection of the user, since 7.3.0, for removal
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
