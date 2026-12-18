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
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import org.exoplatform.commons.exception.ObjectNotFoundException;
import org.exoplatform.portal.config.UserACL;
import org.exoplatform.services.resources.ResourceBundleService;
import org.exoplatform.social.core.activity.model.ActivityFile;
import org.exoplatform.social.core.activity.model.ExoSocialActivity;
import org.exoplatform.social.core.activity.model.ExoSocialActivityImpl;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.identity.model.Profile;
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
import io.meeds.poll.utils.PollVotersCsv;

@Service
public class PollServiceImpl implements PollService {

  /** A poll has at least this many options, whatever the client. */
  private static final int MIN_OPTIONS = 2;

  /** A poll has at most this many options, whatever the client. */
  private static final int MAX_OPTIONS = 10;

  /** How many voters of an option the answer carries: the whole list is a page of its own. */
  private static final int FIRST_VOTERS_COUNT = 3;

  /** The server resource bundle of the poll: the labels of the columns of the export. */
  private static final String EXPORT_BUNDLE = "locale.portlet.Poll";

  /** How many votes are read at a time to write the export. */
  private static final int EXPORT_PAGE_SIZE = 500;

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

  @Autowired
  private ResourceBundleService resourceBundleService;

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
    // One instant for the whole view: a poll that is closed always shows its results
    boolean ended = isEnded(poll, new Date());
    // What the viewer chose is read once: it is the "voted" of every option and the right of a voter to see the results
    List<Long> votedOptionIds = pollStorage.getVotedOptionIds(pollId,
                                                              PollUtils.getUserIdentityId(identityManager,
                                                                                          currentIdentity.getUserId()));
    boolean resultsVisible = canSeeResults(poll, currentIdentity, ended, !votedOptionIds.isEmpty());
    // The figures come from two aggregate queries, only for who may see them
    Map<Long, Integer> votesByOption = resultsVisible ? pollStorage.countPollVotesByOption(pollId) : null;
    Integer totalVoters = resultsVisible ? pollStorage.countPollVoters(pollId) : null;
    // The identities leave the server only on a poll that shows who voted, to who sees the results
    boolean votersVisible = resultsVisible && poll.isVotesVisible();
    List<PollOptionView> options = pollStorage.getPollOptionsByPollId(pollId)
                                              .stream()
                                              .map(option -> {
                                                // An option nobody chose has no row: 0 votes
                                                Integer votes = votesByOption == null ? null
                                                                                      : votesByOption.getOrDefault(option.getId(), 0);
                                                return new PollOptionView(option.getId(),
                                                                          option.getDescription(),
                                                                          votedOptionIds.contains(option.getId()),
                                                                          votes,
                                                                          votersVisible ? getFirstVoters(option.getId(), votes) : null,
                                                                          votersVisible ? votes : null);
                                              })
                                              .toList();
    Identity creator = identityManager.getIdentity(String.valueOf(poll.getCreatorId()));
    return new PollView(poll.getId(),
                        poll.getQuestion(),
                        poll.getEndDate(),
                        creator == null ? null : creator.getRemoteId(),
                        ended,
                        poll.isVotesVisible(),
                        poll.isMultipleAnswers(),
                        options,
                        resultsVisible,
                        totalVoters,
                        poll.isVotesVisible() && canManagePoll(poll, currentIdentity));
  }

  @Override
  public List<Identity> getOptionVoters(long pollId,
                                        long optionId,
                                        int offset,
                                        int limit,
                                        org.exoplatform.services.security.Identity currentIdentity) throws ObjectNotFoundException,
                                                                                                    IllegalAccessException {
    Poll poll = pollStorage.getPollById(pollId);
    Space space = poll == null ? null : spaceService.getSpaceById(String.valueOf(poll.getSpaceId()));
    PollOption option = pollStorage.getPollOptionById(optionId);
    // The poll, the option and the right to read are told apart by nothing: a poll or an option is never revealed
    if (poll == null || !canViewPoll(space, currentIdentity) || option == null || option.getPollId() != pollId) {
      throw new ObjectNotFoundException(String.format("Option %s of poll %s not found for user %s",
                                                      optionId,
                                                      pollId,
                                                      currentIdentity.getUserId()));
    }
    // Who voted is never given on an anonymous poll, and only to who sees the results
    if (!poll.isVotesVisible() || !canSeeResults(poll, currentIdentity)) {
      throw new IllegalAccessException(String.format("User %s may not see the voters of poll %s",
                                                     currentIdentity.getUserId(),
                                                     pollId));
    }
    int pageSize = Math.min(limit, MAX_VOTERS_PAGE);
    if (pageSize <= 0) {
      return List.of();
    }
    return pollStorage.getMostRecentVoterIds(optionId, Math.max(offset, 0), pageSize)
                      .stream()
                      .map(voterId -> identityManager.getIdentity(String.valueOf(voterId)))
                      .filter(Objects::nonNull)
                      .toList();
  }

  @Override
  public void exportVoters(long pollId,
                           OutputStream out,
                           Locale locale,
                           org.exoplatform.services.security.Identity currentIdentity) throws ObjectNotFoundException,
                                                                                       IllegalAccessException,
                                                                                       IOException {
    exportVoters(pollId, out, locale, currentIdentity, EXPORT_PAGE_SIZE);
  }

  @Override
  public String getVotersFileName(long pollId,
                                  Locale locale,
                                  ZoneId zone,
                                  org.exoplatform.services.security.Identity currentIdentity) throws ObjectNotFoundException,
                                                                                              IllegalAccessException {
    Poll poll = getExportablePoll(pollId, currentIdentity);
    String suffix = resourceBundleService.getResourceBundle(EXPORT_BUNDLE, locale).getString("poll.export.fileSuffix");
    return PollVotersCsv.fileName(LocalDate.now(zone), poll.getQuestion(), suffix);
  }

  /** The export, reading the votes {@code pageSize} at a time. */
  void exportVoters(long pollId,
                    OutputStream out,
                    Locale locale,
                    org.exoplatform.services.security.Identity currentIdentity,
                    int pageSize) throws ObjectNotFoundException, IllegalAccessException, IOException {
    getExportablePoll(pollId, currentIdentity);
    ResourceBundle labels = resourceBundleService.getResourceBundle(EXPORT_BUNDLE, locale);
    Map<Long, String> optionTexts = pollStorage.getPollOptionsByPollId(pollId)
                                               .stream()
                                               .collect(Collectors.toMap(PollOption::getId,
                                                                         option -> PollVotersCsv.plainText(option.getDescription())));
    Writer writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
    writer.write(PollVotersCsv.BYTE_ORDER_MARK);
    writer.write(PollVotersCsv.line(List.of(labels.getString("poll.export.firstName"),
                                            labels.getString("poll.export.lastName"),
                                            labels.getString("poll.export.vote"))));
    // The votes come ordered by voter: a voter is complete when the next vote is another voter's, which can be on the next page
    long voterId = -1;
    List<String> votes = new ArrayList<>();
    long afterVoterId = -1;
    long afterOptionId = -1;
    List<long[]> page;
    do {
      page = pollStorage.getVotesAfter(pollId, afterVoterId, afterOptionId, pageSize);
      for (long[] vote : page) {
        if (vote[0] != voterId) {
          writeVoterRow(writer, voterId, votes);
          voterId = vote[0];
          votes = new ArrayList<>();
        }
        votes.add(optionTexts.getOrDefault(vote[1], ""));
      }
      if (!page.isEmpty()) {
        afterVoterId = page.get(page.size() - 1)[0];
        afterOptionId = page.get(page.size() - 1)[1];
      }
    } while (page.size() == pageSize);
    writeVoterRow(writer, voterId, votes);
    writer.flush();
  }

  /** The poll to export: not revealed to who cannot read it, and never exported when anonymous, whoever asks. */
  private Poll getExportablePoll(long pollId,
                                 org.exoplatform.services.security.Identity currentIdentity) throws ObjectNotFoundException,
                                                                                             IllegalAccessException {
    Poll poll = pollStorage.getPollById(pollId);
    Space space = poll == null ? null : spaceService.getSpaceById(String.valueOf(poll.getSpaceId()));
    // The poll and the right to read it are told apart by nothing: a poll is never revealed
    if (poll == null || !canViewPoll(space, currentIdentity)) {
      throw new ObjectNotFoundException(String.format("Poll %s not found for user %s", pollId, currentIdentity.getUserId()));
    }
    if (!poll.isVotesVisible() || !canManagePoll(poll, currentIdentity)) {
      throw new IllegalAccessException(String.format("User %s may not export the voters of poll %s",
                                                     currentIdentity.getUserId(),
                                                     pollId));
    }
    return poll;
  }

  /** One row for a voter; none for a voter whose account is gone or disabled, nor before the first voter. */
  private void writeVoterRow(Writer writer, long voterId, List<String> optionTexts) throws IOException {
    if (voterId < 0) {
      return;
    }
    Identity voter = identityManager.getIdentity(String.valueOf(voterId));
    if (voter == null || voter.isDeleted() || !voter.isEnable()) {
      return;
    }
    Profile profile = voter.getProfile();
    writer.write(PollVotersCsv.line(List.of(propertyOf(profile, Profile.FIRST_NAME),
                                            propertyOf(profile, Profile.LAST_NAME),
                                            String.join(",", optionTexts))));
  }

  private static String propertyOf(Profile profile, String name) {
    Object value = profile == null ? null : profile.getProperty(name);
    return value == null ? "" : value.toString();
  }

  /** The identities of the most recent voters of an option: one query, and none for an option nobody chose. */
  private List<Identity> getFirstVoters(long optionId, int votes) {
    if (votes == 0) {
      return List.of();
    }
    return pollStorage.getMostRecentVoterIds(optionId, FIRST_VOTERS_COUNT)
                      .stream()
                      .map(voterId -> identityManager.getIdentity(String.valueOf(voterId)))
                      // A voter id with no identity is left out, the count stays the one of the votes. The identity of a deleted account
                      // exists: it is sent with its deleted state
                      .filter(Objects::nonNull)
                      .toList();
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
    if (isEnded(poll, new Date())) {
      throw new IllegalArgumentException("poll.closed");
    }
    // Read before the transaction, never inside it: a stale read can only refuse, as a published post is never scheduled again.
    // A poll whose activity is gone has no scheduled post: the vote goes through
    ExoSocialActivity activity = activityManager.getActivity(String.valueOf(poll.getActivityId()));
    if (activity != null && activity.getPublicationStartTime() != null) {
      throw new IllegalArgumentException("poll.notPublished");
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
    // Committed: the events may now leave. votePoll when the voter had no vote and now has one, removeVote when the vote is
    // gone, nothing for a change of options
    if (previousSelection.isEmpty() && !selection.isEmpty()) {
      PollUtils.broadcastEvent(PollUtils.VOTE_POLL, currentIdentity.getUserId(), poll);
    } else if (!previousSelection.isEmpty() && selection.isEmpty()) {
      PollUtils.broadcastEvent(PollUtils.REMOVE_VOTE, currentIdentity.getUserId(), poll);
    }
    return getPollView(pollId, currentIdentity);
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
        // Same refusal as updateVote: no vote, and no points, while the post is scheduled
        ExoSocialActivity activity = activityManager.getActivity(String.valueOf(poll.getActivityId()));
        if (activity != null && activity.getPublicationStartTime() != null) {
          throw new IllegalAccessException("User " + currentIdentity.getUserId() + " is not allowed to vote in the poll with id " + poll.getId() + " before its post is published");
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

  @Override
  public boolean canManagePoll(Poll poll, org.exoplatform.services.security.Identity currentIdentity) {
    String userId = currentIdentity.getUserId();
    // The space is the one of the poll: a manager of another space manages nothing here
    Space pollSpace = spaceService.getSpaceById(String.valueOf(poll.getSpaceId()));
    return PollUtils.getUserIdentityId(identityManager, userId) == poll.getCreatorId()
        || spaceService.canManageSpace(pollSpace, userId);
  }

  @Override
  public boolean canSeeResults(Poll poll, org.exoplatform.services.security.Identity currentIdentity) {
    boolean voted = !pollStorage.getVotedOptionIds(poll.getId(),
                                                   PollUtils.getUserIdentityId(identityManager, currentIdentity.getUserId()))
                                .isEmpty();
    return canSeeResults(poll, currentIdentity, isEnded(poll, new Date()), voted);
  }

  /** The rule itself, on what the caller already knows: the poll has ended, the user has a vote in it. */
  private boolean canSeeResults(Poll poll, org.exoplatform.services.security.Identity currentIdentity, boolean ended, boolean voted) {
    return ended || voted || canManagePoll(poll, currentIdentity);
  }

  /** A poll has ended once its end date is reached: the same test as the closed state of a poll. */
  private boolean isEnded(Poll poll, Date now) {
    return !poll.getEndDate().after(now);
  }

  private boolean canViewPoll(Space space, org.exoplatform.services.security.Identity currentIdentity) {
    return spaceService.isMember(space, currentIdentity.getUserId()) || currentIdentity.isMemberOf(userACL.getAdminGroups())
        || StringUtils.equals(userACL.getSuperUser(), currentIdentity.getUserId())
        || spaceService.isSuperManager(space, currentIdentity.getUserId());
  }
}
