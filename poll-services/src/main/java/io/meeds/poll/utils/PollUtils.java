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

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;

import org.exoplatform.commons.utils.CommonsUtils;
import org.exoplatform.services.listener.ListenerService;
import org.exoplatform.services.log.ExoLogger;
import org.exoplatform.services.log.Log;
import org.exoplatform.social.core.identity.model.Identity;
import org.exoplatform.social.core.manager.IdentityManager;

import io.meeds.poll.model.Poll;

public class PollUtils {

  private static final Log   LOG                               = ExoLogger.getLogger(PollUtils.class);

  public static final String ONE_DAY_DURATION                 = "1day";

  public static final String THREE_DAYS_DURATION              = "3days";

  public static final String ONE_WEEK_DURATION                = "1week";

  public static final String TWO_WEEKS_DURATION               = "2weeks";

  /** The poll ends on the date chosen by its creator, which never moves */
  public static final String CUSTOM_DURATION                  = "custom";

  public static final String POLL_ACTIVITY_TYPE                = "poll";

  public static final String POLL_ID                           = "pollId";

  public static final String CREATE_POLL                       = "meeds.poll.createPoll";

  public static final String VOTE_POLL                         = "meeds.poll.votePoll";

  public static final String REMOVE_VOTE                       = "meeds.poll.removeVote";

  public static final String CREATE_POLL_OPERATION_NAME        = "createPoll";

  public static final String VOTE_POLL_OPERATION_NAME          = "votePoll";

  public static final String RECEIVE_POLL_VOTE_OPERATION_NAME  = "receivePollVote";

  public static final String POLL_MODULE                       = "Poll";

  public static final String POLL_ACTIVITY_ID                  = "PollActivityId";

  public static final String POLL_OPTIONS_NUMBER               = "PollOptionsNumber";

  public static final String POLL_DURATION                     = "PollDuration";

  /**
   * Activity template param holding the duration in milliseconds of a poll
   * which activity is scheduled, used to compute the poll dates from its
   * effective publication time
   */
  public static final String POLL_PUBLICATION_DURATION         = "pollPublicationDuration";

  public static final String POLL_TOTAL_VOTES                  = "PollTotalVotes";

  public static final String POLL_SPACE_MEMBERS_COUNT          = "PollSpaceMembersCount";

  public static final String GAMIFICATION_TRIGGER_NAME         = "eventId";

  public static final String GAMIFICATION_SENDER_ID            = "senderId";

  public static final String GAMIFICATION_SENDER_TYPE          = "senderType";

  public static final String GAMIFICATION_RECEIVER_ID          = "receiverId";

  public static final String GAMIFICATION_RECEIVER_TYPE        = "receiverType";

  public static final String GAMIFICATION_OBJECT_ID            = "objectId";

  public static final String GAMIFICATION_OBJECT_TYPE          = "objectType";

  public static final String GAMIFICATION_ACTIVITY_OBJECT_TYPE = "activity";
  
  public static final String GAMIFICATION_EVENT_DETAILS        = "eventDetails";

  public static final String GAMIFICATION_GENERIC_EVENT_NAME   = "exo.gamification.generic.action";

  public static final String GAMIFICATION_CANCEL_EVENT_NAME    = "gamification.cancel.event.action";

  public static final String GAMIFICATION_DELETE_EVENT_NAME    = "gamification.delete.event.action";

  private PollUtils() {
  }

  public static final long getUserIdentityId(IdentityManager identityManager, String currentUser) {
    Identity identity = identityManager.getOrCreateUserIdentity(currentUser);
    return identity == null ? 0 : Long.parseLong(identity.getId());
  }

  public static Date toDate(ZonedDateTime datetime) {
    if (datetime == null) {
      return null;
    }
    return Date.from(datetime.toInstant());
  }

  public static void broadcastEvent(String eventName, Object source, Object data) {
    try {
      ListenerService listenerService = CommonsUtils.getService(ListenerService.class);
      listenerService.broadcast(eventName, source, data);
    } catch (Exception e) {
      LOG.warn("Error when broadcasting event '" + eventName + "' using source '" + source + "' and data " + data, e);
    }
  }

  public static long getPollDuration(Poll poll) {
    long duration = Math.abs(poll.getEndDate().getTime() - poll.getCreatedDate().getTime());
    return TimeUnit.DAYS.convert(duration, TimeUnit.MILLISECONDS);
  }

  public static Date computeEndDate(Date fromDate, String duration) {
    ZonedDateTime start = ZonedDateTime.ofInstant(fromDate.toInstant(), ZoneOffset.UTC);
    ZonedDateTime end;
    // Exact values only: the duration is stored as received
    switch (StringUtils.defaultString(duration)) {
    case ONE_DAY_DURATION:
      end = start.plusDays(1);
      break;
    case THREE_DAYS_DURATION:
      end = start.plusDays(3);
      break;
    case ONE_WEEK_DURATION:
      end = start.plusDays(7);
      break;
    case TWO_WEEKS_DURATION:
      end = start.plusDays(14);
      break;
    default:
      // The code is answered as is by the REST API (400), for the client to translate
      throw new IllegalArgumentException("poll.duration.invalid");
    }
    return toDate(end);
  }
}
