/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

import io.github.carlos_emr.carlos.utility.AsciiStrings;

/**
 * View model for the BC Teleplan eligibility response fragment ({@code checkEligibility.jsp}).
 *
 * @param result      String Teleplan result code (empty string when absent)
 * @param msgs        String single-line Teleplan message when no response file was returned
 * @param hasMsgLines boolean {@code true} when Teleplan returned a response file (even if empty)
 * @param msgLines    List of parsed response lines with denial flags
 * @param error       String prefixed connection error message, or empty string when none
 * @since 2027-01-01
 */
public record CheckEligibilityViewModel(
        String result,
        String msgs,
        boolean hasMsgLines,
        List<Line> msgLines,
        String error) {

    private static final String ELIG_ON_DOS_PREFIX = "ELIG_ON_DOS:";
    private static final String ERROR_PREFIX = "Error in teleplan connection : ";

    /**
     * Normalizes nullable strings and copies the line list.
     */
    public CheckEligibilityViewModel {
        result = result == null ? "" : result;
        msgs = msgs == null ? "" : msgs;
        msgLines = msgLines == null ? List.of() : List.copyOf(msgLines);
        error = error == null ? "" : error;
    }

    /**
     * Builds the view model from raw Teleplan eligibility attributes.
     *
     * @param result   String result status from Teleplan, or {@code null}
     * @param msgs     String message text when no file was returned, or {@code null}
     * @param rawLines List of response lines when a file was returned, or {@code null}
     * @param error    String connection error message, or {@code null}
     * @return CheckEligibilityViewModel ready for fragment rendering
     */
    public static CheckEligibilityViewModel of(String result, String msgs, List<String> rawLines, String error) {
        String formattedError = (error == null || error.isEmpty()) ? "" : ERROR_PREFIX + error;
        boolean hasLines = rawLines != null;
        List<Line> lines = hasLines
                ? rawLines.stream().map(CheckEligibilityViewModel::toLine).toList()
                : List.of();
        return new CheckEligibilityViewModel(result, msgs, hasLines, lines, formattedError);
    }

    private static Line toLine(String rawLine) {
        String text = rawLine == null ? "" : rawLine;
        boolean failure = text.startsWith(ELIG_ON_DOS_PREFIX)
                && AsciiStrings.equalsIgnoreCase("no", text.substring(ELIG_ON_DOS_PREFIX.length()).trim());
        return new Line(text, failure);
    }

    /**
     * Single line of a Teleplan eligibility response file.
     *
     * @param text               String raw response text (encoded at render time)
     * @param eligibilityFailure boolean {@code true} when the line indicates {@code ELIG_ON_DOS: no}
     */
    public record Line(String text, boolean eligibilityFailure) {
    }
}
