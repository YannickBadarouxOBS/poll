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
package io.meeds.poll.rest.model;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import org.exoplatform.social.core.activity.model.ActivityFile;

@Data
@JsonInclude(Include.NON_NULL)
@AllArgsConstructor
@NoArgsConstructor
public class PollRestEntity {

  private long                       id;

  private String                     question;

  private List<PollOptionRestEntity> options;

  private long                       endDateTime;

  private String                     creator;

  /** Null when the poll is not read for a viewer, e.g. in the activity. */
  private Boolean                    closed;

  private String                     duration;

  private String                     message;

  private List<ActivityFile>         files;

  /**
   * Publication start time in milliseconds when the poll activity has to be
   * scheduled, else null to post it immediately
   */
  private Long                       publicationStartTime;

  /** Whether voters see who voted, chosen at creation; absent on a creation means anonymous. */
  private Boolean                    votesVisible;

  /** Whether a voter may choose several options, chosen at creation; absent on a creation means single choice. */
  private Boolean                    multipleAnswers;

  /** Whether the viewer may see the results; absent in the activity, which is the same for every viewer. */
  private Boolean                    resultsVisible;

  /** The people who voted, each counted once; absent when the viewer may not see the results. */
  private Integer                    totalVoters;

  /** Whether the viewer may export the voters; absent in the activity, which is the same for every viewer. */
  private Boolean                    canExport;
}
