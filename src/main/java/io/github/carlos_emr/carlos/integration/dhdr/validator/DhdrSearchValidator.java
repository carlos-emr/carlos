/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.validator;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchMode;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads and checks the period of a DHDR search (DHDR02.02). Pure: it looks at the posted values
 * and today's date and nothing else.
 *
 * <p>A period is a number of days back (1 to {@value #MAX_DAYS_BACK}), a first and a last day
 * (the first no later than the last, neither before {@link #EARLIEST_DATE}, the last no later
 * than tomorrow), or "all available events". The last day may be tomorrow so that a browser
 * whose clock is a little ahead of the server's around midnight is not refused.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrSearchValidator {

    /** The most days back a search may ask for: a hundred years. */
    public static final int MAX_DAYS_BACK = 36_500;

    /** No date before this is accepted: no record the repository can hold is older. */
    public static final LocalDate EARLIEST_DATE = LocalDate.of(1900, 1, 1);

    /** No search mode, or one that is not known. */
    public static final String MODE_INVALID = "MODE_INVALID";
    /** No number of days, or text that is not a whole number. */
    public static final String DAYS_INVALID = "DAYS_INVALID";
    /** A number of days outside 1 to {@value #MAX_DAYS_BACK}. */
    public static final String DAYS_OUT_OF_RANGE = "DAYS_OUT_OF_RANGE";
    /** No first day, or text that is not a {@code yyyy-MM-dd} date. */
    public static final String FROM_INVALID = "FROM_INVALID";
    /** No last day, or text that is not a {@code yyyy-MM-dd} date. */
    public static final String TO_INVALID = "TO_INVALID";
    /** The first day is after the last. */
    public static final String FROM_AFTER_TO = "FROM_AFTER_TO";
    /** The first day is before {@link #EARLIEST_DATE}. */
    public static final String FROM_TOO_EARLY = "FROM_TOO_EARLY";
    /** The last day is after tomorrow. */
    public static final String TO_IN_FUTURE = "TO_IN_FUTURE";

    private static final DateTimeFormatter ISO_DAY =
            DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    /**
     * A period read from a request, or the reasons it could not be.
     *
     * @param period DhdrSearchPeriod the period, or {@code null} when there are errors
     * @param errors List&lt;String&gt; the error codes, empty when the period is acceptable
     */
    public record Result(DhdrSearchPeriod period, List<String> errors) {

        /** Copies the list. */
        public Result {
            errors = errors == null ? List.of() : List.copyOf(errors);
        }

        /**
         * @return boolean whether the period can be searched
         */
        public boolean isValid() {
            return errors.isEmpty() && period != null;
        }
    }

    /**
     * Reads the period a page posted.
     *
     * @param mode  String the posted search mode
     * @param days  String the posted number of days, for a days-back search
     * @param from  String the posted first day as {@code yyyy-MM-dd}, for a date range
     * @param to    String the posted last day as {@code yyyy-MM-dd}, for a date range
     * @param today LocalDate today's date at the clinic
     * @return Result the period, or the error codes
     */
    public Result parse(String mode, String days, String from, String to, LocalDate today) {
        DhdrSearchMode searchMode = DhdrSearchMode.fromCode(mode).orElse(null);
        if (searchMode == null) {
            return new Result(null, List.of(MODE_INVALID));
        }
        List<String> errors = new ArrayList<>();
        DhdrSearchPeriod period;
        switch (searchMode) {
            case DAYS_BACK -> {
                Integer number = wholeNumber(days);
                if (number == null) {
                    errors.add(DAYS_INVALID);
                }
                period = new DhdrSearchPeriod(DhdrSearchMode.DAYS_BACK, number, null, null);
            }
            case DATE_RANGE -> {
                LocalDate first = day(from);
                LocalDate last = day(to);
                if (first == null) {
                    errors.add(FROM_INVALID);
                }
                if (last == null) {
                    errors.add(TO_INVALID);
                }
                period = new DhdrSearchPeriod(DhdrSearchMode.DATE_RANGE, null, first, last);
            }
            default -> period = DhdrSearchPeriod.allEvents();
        }
        if (errors.isEmpty()) {
            errors.addAll(validate(period, today));
        }
        return errors.isEmpty() ? new Result(period, List.of()) : new Result(null, errors);
    }

    /**
     * Checks a period, however it was built.
     *
     * @param period DhdrSearchPeriod the period, or {@code null}
     * @param today  LocalDate today's date at the clinic
     * @return List&lt;String&gt; the error codes, empty when the period is acceptable
     */
    public List<String> validate(DhdrSearchPeriod period, LocalDate today) {
        List<String> errors = new ArrayList<>();
        if (period == null) {
            errors.add(MODE_INVALID);
            return errors;
        }
        switch (period.mode()) {
            case DAYS_BACK -> {
                if (period.days() == null) {
                    errors.add(DAYS_INVALID);
                } else if (period.days() < 1 || period.days() > MAX_DAYS_BACK) {
                    errors.add(DAYS_OUT_OF_RANGE);
                }
            }
            case DATE_RANGE -> {
                if (period.from() == null) {
                    errors.add(FROM_INVALID);
                }
                if (period.to() == null) {
                    errors.add(TO_INVALID);
                }
                if (period.from() != null && period.to() != null) {
                    if (period.from().isAfter(period.to())) {
                        errors.add(FROM_AFTER_TO);
                    }
                    if (period.from().isBefore(EARLIEST_DATE)) {
                        errors.add(FROM_TOO_EARLY);
                    }
                    if (period.to().isAfter(today.plusDays(1))) {
                        errors.add(TO_IN_FUTURE);
                    }
                }
            }
            default -> {
                // "All available events" carries no values to check.
            }
        }
        return errors;
    }

    private static Integer wholeNumber(String text) {
        if (text == null || text.isBlank() || text.trim().length() > 6) {
            return null;
        }
        String trimmed = text.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        return Integer.valueOf(trimmed);
    }

    private static LocalDate day(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(text.trim(), ISO_DAY);
        } catch (DateTimeParseException notADate) {
            return null;
        }
    }
}
