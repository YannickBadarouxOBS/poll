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

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.social.core.activity.model.ActivityFile;
import org.exoplatform.social.core.activity.model.ExoSocialActivity;
import org.exoplatform.social.core.activity.model.ExoSocialActivityImpl;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.provider.OrganizationIdentityProvider;
import org.exoplatform.social.core.identity.provider.SpaceIdentityProvider;
import org.exoplatform.social.core.manager.ActivityManager;
import org.exoplatform.social.core.manager.IdentityManager;
import org.exoplatform.social.core.space.model.Space;
import org.exoplatform.social.core.space.spi.SpaceService;

import io.meeds.common.ContainerTransactional;
import io.meeds.poll.model.Poll;
import io.meeds.poll.model.PollOption;
import io.meeds.poll.model.PollOptionView;
import io.meeds.poll.model.PollView;
import io.meeds.poll.model.PollVote;
import io.meeds.poll.model.PollVoteConflictException;
import io.meeds.poll.storage.PollStorage;
import io.meeds.poll.utils.PollUtils;

@Service
public class PollServiceImpl implements PollService {

  /** A poll has at least this many options, whatever the client. */
  private static final int MIN_OPTIONS = 2;

  /** A poll has at most this many options, whatever the client. */
  private static final int MAX_OPTIONS = 10;

  @Autowired
  private PollStorage     pollStorage;

  @Autowired
  private SpaceService    spaceService;

  @Autowired
  private IdentityManager identityManager;

  @Autowired
  private ActivityManager activityManager;
  
  @Autowired
  private UserACL userACL;

  @Override
  public Poll createPoll(Poll poll, // NOSONAR
                         List<PollOption> pollOptions,
                         String spaceId,
                         String message,
                         org.exoplatform.services.security.Identity currentIdentity,
                         List<ActivityFile> files,
                         Long publicationStartTime) throws IllegalAccessException {
    Space space = spaceService.getSpaceById(spaceId);
    if (!spaceService.canRedactOnSpace(space, currentIdentity)) {
      throw new IllegalAccessException(String.format("User %s is not allowed to create a poll with question %s in space %s",
                                                     currentIdentity.getUserId(),
                                                     poll.getQuestion(),
                                                     spaceId));
    }
    // An option without text is not an option: it is refused like a wrong count
    if (pollOptions == null || pollOptions.size() < MIN_OPTIONS || pollOptions.size() > MAX_OPTIONS
        || pollOptions.stream().anyMatch(option -> StringUtils.isBlank(option.getDescription()))) {
      throw new IllegalArgumentException("poll.options.count");
    }
    // Without a message the poll activity cannot be saved: refused before the poll is stored
    if (message == null) {
      throw new IllegalArgumentException("poll.message.required");
    }
    // A scheduled poll runs its duration from its scheduled publication, not from now
    Date start = publicationStartTime != null && publicationStartTime > 0 ? new Date(publicationStartTime) : new Date();
    poll.setCreatedDate(start);
    if (PollUtils.CUSTOM_DURATION.equals(poll.getDurationType())) {
      // A custom end date is kept as chosen: it must still be ahead, and after a scheduled publication
      Date endDate = poll.getEndDate();
      if (endDate == null || !endDate.after(new Date())) {
        throw new IllegalArgumentException("poll.endDate.past");
      }
      if (!endDate.after(start)) {
        throw new IllegalArgumentException("poll.endDate.beforePublication");
      }
      // At most a month after its start (decided with eXo), plus a day: the drawer offers whole days, which
      // end at 23:59:59 in the creator's time zone
      ZonedDateTime latestEnd = ZonedDateTime.ofInstant(start.toInstant(), ZoneOffset.UTC).plusMonths(1).plusDays(1);
      if (endDate.toInstant().isAfter(latestEnd.toInstant())) {
        throw new IllegalArgumentException("poll.endDate.tooLate");
      }
    } else {
      poll.setEndDate(PollUtils.computeEndDate(start, poll.getDurationType()));
    }
    long currentUserIdentityId = PollUtils.getUserIdentityId(identityManager, currentIdentity.getUserId());
    poll.setCreatorId(currentUserIdentityId);
    poll.setSpaceId(Long.parseLong(spaceId));
    Poll createdPoll = pollStorage.createPoll(poll, pollOptions);
    createdPoll =  postPollActivity(message, spaceId, currentIdentity, createdPoll, files, publicationStartTime);
    PollUtils.broadcastEvent(PollUtils.CREATE_POLL, currentIdentity.getUserId(), createdPoll);//Analytics
    return createdPoll;
  }

  @Override
  public Poll getPollById(long pollId, org.exoplatform.services.security.Identity currentIdentity) throws IllegalAccessException {
    Poll poll = pollStorage.getPollById(pollId);
    if (poll != null) {
      Space space = spaceService.getSpaceById(String.valueOf(poll.getSpaceId()));
      if (!canViewPoll(space, currentIdentity)) {
        throw new IllegalAccessException(String.format("User %s is not allowed to get a poll with id %s from space %s",
                                                       currentIdentity.getUserId(),
                                                       pollId,
                                                       poll.getSpaceId()));
      }
    }
    return poll;
  }
  
  @Override
  public PollView getPollView(long pollId, org.exoplatform.services.security.Identity currentIdentity) throws ObjectNotFoundException {
    Poll poll = pollStorage.getPollById(pollId);
    Space space = poll == null ? null : spaceService.getSpaceById(String.valueOf(poll.getSpaceId()));
    if (poll == null || !canViewPoll(space, currentIdentity)) {
      throw new ObjectNotFoundException(String.format("Poll %s not found for user %s", pollId, currentIdentity.getUserId()));
    }
    long currentUserIdentityId = PollUtils.getUserIdentityId(identityManager, currentIdentity.getUserId());
    List<PollOptionView> options = pollStorage.getPollOptionsByPollId(pollId)
                                              .stream()
                                              .map(option -> new PollOptionView(option.getId(),
                                                                                option.getDescription(),
                                                                                pollStorage.countPollOptionTotalVotesByUser(option.getId(),
                                                                                                                            currentUserIdentityId) > 0,
                                                                                pollStorage.countPollOptionTotalVotes(option.getId())))
                                              .toList();
    Identity creator = identityManager.getIdentity(String.valueOf(poll.getCreatorId()));
    return new PollView(poll.getId(),
                        poll.getQuestion(),
                        poll.getEndDate(),
                        creator == null ? null : creator.getRemoteId(),
                        !poll.getEndDate().after(new Date()),
                        poll.isVotesVisible(),
                        poll.isMultipleAnswers(),
                        options);
  }

  @Override
  public PollView updateVote(long pollId,
                             List<Long> optionIds,
                             org.exoplatform.services.security.Identity currentIdentity) throws ObjectNotFoundException,
                                                                                         IllegalAccessException {
    Poll poll = pollStorage.getPollById(pollId);
    Space space = poll == null ? null : spaceService.getSpaceById(String.valueOf(poll.getSpaceId()));
    if (poll == null || !canViewPoll(space, currentIdentity)) {
      throw new ObjectNotFoundException(String.format("Poll %s not found for user %s", pollId, currentIdentity.getUserId()));
    }
    // Voting takes a membership of the space of the poll, never of a space the client names
    if (!spaceService.isMember(space, currentIdentity.getUserId())) {
      throw new IllegalAccessException(String.format("User %s is not a member of the space of poll %s",
                                                     currentIdentity.getUserId(),
                                                     pollId));
    }
    if (!poll.getEndDate().after(new Date())) {
      throw new IllegalArgumentException("poll.closed");
    }
    if (optionIds == null || optionIds.stream().anyMatch(Objects::isNull)) {
      throw new IllegalArgumentException("poll.options.unknown");
    }
    Set<Long> selection = Set.copyOf(optionIds);
    Set<Long> pollOptionIds = pollStorage.getPollOptionsByPollId(pollId).stream().map(PollOption::getId).collect(Collectors.toSet());
    if (!pollOptionIds.containsAll(selection)) {
      throw new IllegalArgumentException("poll.options.unknown");
    }
    if (!poll.isMultipleAnswers() && selection.size() > 1) {
      throw new IllegalArgumentException("poll.vote.single");
    }
    long voterId = PollUtils.getUserIdentityId(identityManager, currentIdentity.getUserId());
    List<Long> previousSelection;
    try {
      previousSelection = replaceSelectionAtomically(pollId, voterId, selection);
    } catch (RuntimeException e) {
      // Another request of the voter inserted the same vote first: the unique key refused this one at commit
      ConstraintViolationException violation = ExceptionUtils.throwableOfType(e, ConstraintViolationException.class);
      if (violation != null && violation.getKind() == ConstraintViolationException.ConstraintKind.UNIQUE) {
        throw new PollVoteConflictException(e);
      }
      throw e;
    }
    // Committed: the events may now leave (points on the first vote only, spec 3.4 Vote transitions)
    if (previousSelection.isEmpty() && !selection.isEmpty()) {
      PollUtils.broadcastEvent(PollUtils.VOTE_POLL, currentIdentity.getUserId(), poll);
    } else if (!previousSelection.isEmpty() && selection.isEmpty()) {
      PollUtils.broadcastEvent(PollUtils.REMOVE_VOTE, currentIdentity.getUserId(), poll);
    }
    return getPollView(pollId, currentIdentity);
  }

  /**
   * Replaces the selection of the voter in one transaction: the deselected
   * options are deleted, then the newly selected ones inserted, so that they
   * never touch the same row. Package-private: the woven aspect advises it, and
   * it never broadcasts nor calls social.
   *
   * @return the options the voter selected before
   */
  @ContainerTransactional(atomic = true)
  List<Long> replaceSelectionAtomically(long pollId, long voterId, Set<Long> selection) {
    List<Long> previousSelection = pollStorage.getVotedOptionIds(pollId, voterId);
    List<Long> deselected = previousSelection.stream().filter(optionId -> !selection.contains(optionId)).toList();
    if (!deselected.isEmpty()) {
      pollStorage.deletePollVotes(deselected, voterId);
    }
    Date voteDate = new Date();
    selection.stream().filter(optionId -> !previousSelection.contains(optionId)).forEach(optionId -> {
      PollVote pollVote = new PollVote();
      pollVote.setPollOptionId(optionId);
      pollVote.setVoterId(voterId);
      pollVote.setVoteDate(voteDate);
      pollStorage.createPollVote(pollVote);
    });
    return previousSelection;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public long getPollSpaceId(long pollId) {
    Poll poll = pollStorage.getPollById(pollId);
    return poll == null ? 0L : poll.getSpaceId();
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public String getPollDurationType(long pollId) {
    Poll poll = pollStorage.getPollById(pollId);
    return poll == null ? null : poll.getDurationType();
  }

  @Override
  public PollOption getPollOptionById(long pollOptionId, org.exoplatform.services.security.Identity currentIdentity) throws IllegalAccessException {
    PollOption pollOption = pollStorage.getPollOptionById(pollOptionId);
    Poll poll = pollStorage.getPollById(pollOption.getPollId());
    if (poll != null) {
      Space space = spaceService.getSpaceById(String.valueOf(poll.getSpaceId()));
      if (!canViewPoll(space, currentIdentity)) {
        throw new IllegalAccessException(String.format("User %s is not allowed to get a poll option with id %s from space %s",
                                                       currentIdentity.getUserId(),
                                                       pollOptionId,
                                                       poll.getSpaceId()));
      }
    }
    return pollOption;
  }
  
  @Override
  public List<PollOption> getPollOptionsByPollId(long pollId, org.exoplatform.services.security.Identity currentIdentity) throws IllegalAccessException {
    Poll poll = pollStorage.getPollById(pollId);
    if (poll != null) {
      Space space = spaceService.getSpaceById(String.valueOf(poll.getSpaceId()));
      if (!canViewPoll(space, currentIdentity)) {
        throw new IllegalAccessException(String.format("User %s is not allowed to get poll options of poll with id %s from space %s",
                                                       currentIdentity.getUserId(),
                                                       pollId,
                                                       poll.getSpaceId()));
      }
    }
    return pollStorage.getPollOptionsByPollId(pollId);
  }
  
  @Override
  public PollVote vote(String pollOptionId, String spaceId, org.exoplatform.services.security.Identity currentIdentity) throws IllegalAccessException {
    Space space = spaceService.getSpaceById(spaceId);
    if (!spaceService.isMember(space, currentIdentity.getUserId())) {
      throw new IllegalAccessException("User " + currentIdentity.getUserId() + " is not allowed to vote a poll option with id " + pollOptionId + " in space " + spaceId);
    }
    PollVote pollVote = new PollVote();
    if (pollStorage.getPollOptionById(Long.parseLong(pollOptionId)) != null) {
      Poll poll = getPollById(pollStorage.getPollOptionById(Long.parseLong(pollOptionId)).getPollId(), currentIdentity);
      if (poll != null) {
        if (!poll.getEndDate().after(new Date())) {
          throw new IllegalAccessException("User " + currentIdentity.getUserId() + " is not allowed to vote in an expired poll with id " + poll.getId() );
        }
        long currentUserIdentityId = PollUtils.getUserIdentityId(identityManager, currentIdentity.getUserId());
        pollVote.setVoterId(currentUserIdentityId);
        pollVote.setPollOptionId(Long.parseLong(pollOptionId));
        pollVote.setVoteDate(new Date());
        pollVote = pollStorage.createPollVote(pollVote);
        PollUtils.broadcastEvent(PollUtils.VOTE_POLL, currentIdentity.getUserId(), poll);//Analytics
      }
    }
    return pollVote;
  }

  @Override
  public int getPollOptionTotalVotes(long pollOptionId, String spaceId, org.exoplatform.services.security.Identity currentIdentity) throws IllegalAccessException {
    Space pollSpace = spaceService.getSpaceById(spaceId);
    if (!canViewPoll(pollSpace, currentIdentity)) {
      throw new IllegalAccessException("User " + currentIdentity.getUserId() + " is not allowed to get total votes of poll option with id " + pollOptionId + " in space " + spaceId);
    }
    return pollStorage.countPollOptionTotalVotes(pollOptionId);
  }

  @Override
  public boolean isPollOptionVoted(long pollOptionId, String spaceId, org.exoplatform.services.security.Identity currentIdentity) throws IllegalAccessException {
    Space pollSpace = spaceService.getSpaceById(spaceId);
    if (!canViewPoll(pollSpace, currentIdentity)) {
      throw new IllegalAccessException("User " + currentIdentity.getUserId() + " is not allowed to check if poll option with id " + pollOptionId + " is voted in space " + pollSpace.getId());
    }
    long currentUserIdentityId = PollUtils.getUserIdentityId(identityManager, currentIdentity.getUserId());
    return pollStorage.countPollOptionTotalVotesByUser(pollOptionId, currentUserIdentityId) > 0;
  }

  @Override
  public int getPollOptionsNumber(long pollId, org.exoplatform.services.security.Identity currentIdentity) throws IllegalAccessException {
    Poll poll = pollStorage.getPollById(pollId);
    if (poll != null) {
      Space pollSpace = spaceService.getSpaceById(String.valueOf(poll.getSpaceId()));
      if (!canViewPoll(pollSpace, currentIdentity)) {
        throw new IllegalAccessException("User " + currentIdentity.getUserId() + " is not allowed to get options number of poll with id " + pollId + " in space " + pollSpace.getId());
      }
    }
    return pollStorage.countPollOptionsByPollId(pollId);
  }

  @Override
  public int getPollTotalVotes(long pollId, org.exoplatform.services.security.Identity currentIdentity) throws IllegalAccessException {
    Poll poll = pollStorage.getPollById(pollId);
    if (poll != null) {
      Space pollSpace = spaceService.getSpaceById(String.valueOf(poll.getSpaceId()));
      if (!canViewPoll(pollSpace, currentIdentity)) {
        throw new IllegalAccessException("User " + currentIdentity.getUserId() + " is not allowed to get total votes of poll with id " + pollId + " in space " + pollSpace.getId());
      }
    }
    return pollStorage.countPollTotalVotes(pollId);
  }

  @Override
  public boolean didVote(org.exoplatform.services.security.Identity currentIdentity, Long pollId) {
    long currentUserIdentityId = PollUtils.getUserIdentityId(identityManager, currentIdentity.getUserId());
    return pollStorage.didVote(currentUserIdentityId, pollId);
  }

  private Poll postPollActivity(String message,
                                String spaceId,
                                org.exoplatform.services.security.Identity currentIdentity,
                                Poll createdPoll,
                                List<ActivityFile> files,
                                Long publicationStartTime) {
    Space space = spaceService.getSpaceById(spaceId);
    Identity spaceIdentity = identityManager.getOrCreateIdentity(SpaceIdentityProvider.NAME, space.getPrettyName());
    Identity pollActivityCreatorIdentity = identityManager.getOrCreateIdentity(OrganizationIdentityProvider.NAME, currentIdentity.getUserId());

    ExoSocialActivity activity = new ExoSocialActivityImpl();
    activity.setTitle(message);
    activity.setType(PollUtils.POLL_ACTIVITY_TYPE);
    activity.setUserId(pollActivityCreatorIdentity.getId());
    activity.setFiles(files);
    Map<String, String> templateParams = new HashMap<>();
    templateParams.put(PollUtils.POLL_ID, String.valueOf(createdPoll.getId()));
    if (publicationStartTime != null && publicationStartTime > 0) {
      // The poll activity stays hidden from the streams, the search and the
      // notifications until its publication time
      activity.setPublicationStartTime(publicationStartTime);
      // The poll dates are computed again from the effective publication time,
      // so that the poll runs its whole duration once published, whatever it
      // has been rescheduled or published immediately meanwhile. A custom end
      // date never moves: no duration is kept for it
      if (!PollUtils.CUSTOM_DURATION.equals(createdPoll.getDurationType())) {
        templateParams.put(PollUtils.POLL_PUBLICATION_DURATION,
                           String.valueOf(createdPoll.getEndDate().getTime() - createdPoll.getCreatedDate().getTime()));
      }
    }
    activity.setTemplateParams(templateParams);

    activityManager.saveActivityNoReturn(spaceIdentity, activity);
    createdPoll.setActivityId(Long.parseLong(activity.getId()));
    return pollStorage.updatePoll(createdPoll);
  }

  @Override
  public boolean applyPublicationDates(long pollId, long activityId, long postedTime, long durationMillis) {
    return applyPublicationDatesAtomically(pollId, activityId, postedTime, durationMillis);
  }

  /**
   * Reads the scheduled dates and moves them in one transaction, with a
   * conditional update rather than a row lock: a close that came first
   * changed the end date, so nothing is written. Package-private: the woven
   * aspect advises it, and it is no write API of its own.
   */
  @ContainerTransactional(atomic = true)
  boolean applyPublicationDatesAtomically(long pollId, long activityId, long postedTime, long durationMillis) {
    Poll poll = pollStorage.getPollById(pollId);
    if (poll == null) {
      return false;
    }
    Date expectedEndDate = new Date(poll.getCreatedDate().getTime() + durationMillis);
    return pollStorage.updateDatesIfUnchanged(pollId,
                                              activityId,
                                              new Date(postedTime),
                                              new Date(postedTime + durationMillis),
                                              expectedEndDate);
  }

  private boolean canViewPoll(Space space, org.exoplatform.services.security.Identity currentIdentity) {
    return spaceService.isMember(space, currentIdentity.getUserId()) || currentIdentity.isMemberOf(userACL.getAdminGroups())
        || StringUtils.equals(userACL.getSuperUser(), currentIdentity.getUserId())
        || spaceService.isSuperManager(space, currentIdentity.getUserId());
  }
}
