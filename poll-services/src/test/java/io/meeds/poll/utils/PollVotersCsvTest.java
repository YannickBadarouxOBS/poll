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
package io.meeds.poll.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class PollVotersCsvTest {

  private static final LocalDate DAY    = LocalDate.of(2026, 12, 5);

  private static final String    SUFFIX = "voters list";

  @Test
  void aLineQuotesEveryCellAndEndsWithCrlf() {
    assertEquals("\"Ann\",\"Lee\",\"A\"\r\n", PollVotersCsv.line(List.of("Ann", "Lee", "A")));
  }

  @Test
  void aCellWithCommasStaysOneCellAndItsQuotesAreDoubled() {
    // The options of a voter who chose several are joined by a comma in one cell
    assertEquals("\"Ann\",\"Lee\",\"Yes, No\"\r\n", PollVotersCsv.line(List.of("Ann", "Lee", "Yes, No")));
    assertEquals("\"say \"\"hi\"\"\"", PollVotersCsv.cell("say \"hi\""));
  }

  @Test
  void aCellThatWouldStartAFormulaIsNeutralised() {
    for (char start : "=+-@\t\r".toCharArray()) {
      assertEquals("\"'" + start + "1\"", PollVotersCsv.cell(start + "1"), "starts with code " + (int) start);
    }
    assertEquals("\"'=HYPERLINK(\"\"http://x\"\")\"", PollVotersCsv.cell("=HYPERLINK(\"http://x\")"));
  }

  @Test
  void aCellIsNotNeutralisedWhenTheFormulaCharacterIsNotTheFirst() {
    assertEquals("\"a=1\"", PollVotersCsv.cell("a=1"));
    assertEquals("\"Yes, -1\"", PollVotersCsv.cell("Yes, -1"));
  }

  @Test
  void anEmptyOrAbsentCellIsAnEmptyQuotedCell() {
    assertEquals("\"\"", PollVotersCsv.cell(null));
    assertEquals("\"\"", PollVotersCsv.cell(""));
    assertEquals("\"\",\"x\"\r\n", PollVotersCsv.line(Arrays.asList(null, "x")));
  }

  @Test
  void theFileStartsWithAByteOrderMarkForSpreadsheets() {
    assertEquals("\uFEFF", PollVotersCsv.BYTE_ORDER_MARK);
  }

  @Test
  void plainTextDropsTheHtmlAndKeepsTheText() {
    assertEquals("Which topic?", PollVotersCsv.plainText("<p>Which <b>topic</b>?</p>"));
    assertEquals("A & B", PollVotersCsv.plainText("A &amp; B"));
    assertEquals("x", PollVotersCsv.plainText("<script>alert(1)</script>x"));
    assertEquals("", PollVotersCsv.plainText(null));
  }

  @Test
  void theFileNameIsTheDayTheCleanedQuestionAndTheSuffix() {
    assertEquals("20261205_Which topics_voters list.csv",
                 PollVotersCsv.fileName(DAY, "<p>Which <b>topics</b>?</p>", SUFFIX));
    assertEquals("20261205__voters list.csv", PollVotersCsv.fileName(DAY, null, SUFFIX));
  }

  @Test
  void theFileNameHoldsNoSymbolThatCouldBreakTheDownloadHeader() {
    String name = PollVotersCsv.fileName(DAY, "a/b\\c:d*e?f\"g&lt;h&gt;i|j;k=l,m\r\nSet-Cookie: x=y", SUFFIX);
    assertEquals("20261205_abcdefghijklm Set-Cookie xy_voters list.csv", name);
    for (char c : "/\\:*?\"<>|;=,\r\n".toCharArray()) {
      assertFalse(name.indexOf(c) >= 0, "holds " + (int) c);
    }
  }

  @Test
  void theFileNameKeepsTheLettersOfEveryScriptAndDropsTheDirectionMarks() {
    assertEquals("20261205_\u0645\u0631\u062D\u0628\u0627 \u05E9\u05DC\u05D5\u05DD_voters list.csv",
                 PollVotersCsv.fileName(DAY, "\u200F\u0645\u0631\u062D\u0628\u0627 \u05E9\u05DC\u05D5\u05DD\u200F", SUFFIX));
    // A word with combining marks is not cut into pieces
    assertEquals("20261205_\u0928\u092E\u0938\u094D\u0924\u0947 2026_voters list.csv",
                 PollVotersCsv.fileName(DAY, "\u0928\u092E\u0938\u094D\u0924\u0947 2026", SUFFIX));
    assertEquals("20261205_\u4F60\u597D_voters list.csv", PollVotersCsv.fileName(DAY, "\u4F60\u597D!", SUFFIX));
  }

  @Test
  void theDownloadHeaderGivesAnAsciiNameAndTheEncodedName() {
    assertEquals("attachment; filename=\"20261205_Which topic_voters list.csv\"; "
        + "filename*=UTF-8''20261205_Which%20topic_voters%20list.csv",
                 PollVotersCsv.contentDisposition("20261205_Which topic_voters list.csv"));
    // A letter that is not ASCII is one "_" in the plain name and its UTF-8 bytes in the encoded one
    assertEquals("attachment; filename=\"20261205__ __voters list.csv\"; "
        + "filename*=UTF-8''20261205_%D9%85%20%C3%A9_voters%20list.csv",
                 PollVotersCsv.contentDisposition("20261205_\u0645 \u00E9_voters list.csv"));
  }

  @Test
  void theDownloadHeaderCannotBeEndedByTheName() {
    String header = PollVotersCsv.contentDisposition("a\"b\\c\r\nSet-Cookie: x'y(z)*.csv");
    assertFalse(header.contains("\r") || header.contains("\n"));
    assertEquals("attachment; filename=\"a_b_c__Set-Cookie: x'y(z)*.csv\"; "
        + "filename*=UTF-8''a%22b%5Cc%0D%0ASet-Cookie%3A%20x%27y%28z%29%2A.csv", header);
  }

  @Test
  void theQuestionIsCutAtOneHundredCharactersWithoutSplittingACharacter() {
    String name = PollVotersCsv.fileName(DAY, "a".repeat(150), SUFFIX);
    assertEquals("20261205_" + "a".repeat(100) + "_voters list.csv", name);
    // U+1D49C is a letter written on two UTF-16 units
    String wide = "\uD835\uDC9C".repeat(150);
    String cut = PollVotersCsv.fileName(DAY, wide, SUFFIX);
    String question = cut.substring("20261205_".length(), cut.length() - "_voters list.csv".length());
    assertEquals("\uD835\uDC9C".repeat(100), question);
  }
}
