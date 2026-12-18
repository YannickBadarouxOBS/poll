/*
 * This file is part of the Meeds project (https://meeds.io/).
 * 
 * Copyright (C) 2026 Meeds Association contact@meeds.io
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
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A poll as seen by one user. A null value means that the data is not visible
 * to this user.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class PollView {

  private long                 id;

  private String               question;

  private Date                 endDate;

  /** The username of the creator of the poll. */
  private String               creator;

  private boolean              closed;

  /** Whether the creator chose to show who voted, set at creation. */
  private boolean              votesVisible;

  /** Whether a voter may choose several options, set at creation. */
  private boolean              multipleAnswers;

  private List<PollOptionView> options;

  /**
   * Whether this user may see the results of the poll. When false, the number
   * of voters and the votes of the options are null.
   */
  private boolean              resultsVisible;

  /** The people who voted in the poll, each counted once. Null when the results are not visible to this user. */
  private Integer              totalVoters;

  /**
   * Whether this user may export the voters: the creator and the managers of
   * the space, on a poll that shows who voted.
   */
  private boolean              canExport;
}
