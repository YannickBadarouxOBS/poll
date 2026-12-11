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
package io.meeds.poll.model;

import java.util.Date;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class Poll {
  
  private long   id;

  private String question;

  private Date   createdDate;

  private Date   endDate;

  private long   creatorId;

  private long   activityId;

  private long   spaceId;

  /** The duration chosen at creation (1day, 1week...), null for a poll created before it was stored. */
  private String durationType;

  /** Whether voters see who voted, chosen at creation; false (anonymous) for a poll created before. */
  private boolean votesVisible;

  /** Whether a voter may choose several options, chosen at creation; false (single choice) for a poll created before. */
  private boolean multipleAnswers;
}
