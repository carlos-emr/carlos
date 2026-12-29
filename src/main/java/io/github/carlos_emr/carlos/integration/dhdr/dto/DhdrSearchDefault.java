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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Optional;

/**
 * A default search period, the clinic's or a user's. A range is kept as "from N days ago to M
 * days ago", so it never goes stale, and is turned into dates on the day it is used.
 *
 * @param mode             DhdrSearchMode how the period is given
 * @param days             Integer days back, for {@link DhdrSearchMode#DAYS_BACK}
 * @param rangeFromDaysAgo Integer how many days ago the range starts, for {@link DhdrSearchMode#DATE_RANGE}
 * @param rangeToDaysAgo   Integer how many days ago the range ends, for {@link DhdrSearchMode#DATE_RANGE}
 * @since 2026-12-08
 */
public record DhdrSearchDefault(DhdrSearchMode mode, Integer days, Integer rangeFromDaysAgo, Integer rangeToDaysAgo) {

    /** The default when neither the user nor the clinic has a usable one: 120 days back. */
    public static final DhdrSearchDefault STANDARD = new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 120, null, null);

    /** The longest stored number of days read back; longer text is not a default CARLOS wrote. */
    private static final int MAX_STORED_DIGITS = 6;

    /** Separates the parts of the stored form. */
    private static final char SEPARATOR = ':';

    /**
     * Refuses a default that could not be turned into a period.
     *
     * @throws IllegalArgumentException when the values the mode needs are missing or out of order
     */
    public DhdrSearchDefault {
        Objects.requireNonNull(mode, "mode");
        if (mode == DhdrSearchMode.DAYS_BACK && (days == null || days < 1)) {
            throw new IllegalArgumentException("a days-back default needs at least one day");
        }
        if (mode == DhdrSearchMode.DATE_RANGE
                && (rangeFromDaysAgo == null || rangeToDaysAgo == null
                        || rangeToDaysAgo < 0 || rangeFromDaysAgo < rangeToDaysAgo)) {
            throw new IllegalArgumentException("a range default needs a start no later than its end");
        }
    }

    /**
     * @param today LocalDate today's date at the clinic
     * @return DhdrSearchPeriod this default as the period of a search made today
     */
    public DhdrSearchPeriod toPeriod(LocalDate today) {
        return switch (mode) {
            case DAYS_BACK -> DhdrSearchPeriod.daysBack(days);
            case DATE_RANGE -> DhdrSearchPeriod.dateRange(
                    today.minusDays(rangeFromDaysAgo), today.minusDays(rangeToDaysAgo));
            case ALL_EVENTS -> DhdrSearchPeriod.allEvents();
        };
    }

    /**
     * The default a user saves from a period on the page. A range is kept as how many days ago
     * its two dates were on the day it was saved; a range that ends tomorrow is kept as ending
     * today, since a stored default cannot end in the future.
     *
     * @param period DhdrSearchPeriod an accepted period
     * @param today  LocalDate today's date at the clinic
     * @return DhdrSearchDefault the default
     * @throws IllegalArgumentException when the period lacks the values its mode needs
     */
    public static DhdrSearchDefault ofPeriod(DhdrSearchPeriod period, LocalDate today) {
        Objects.requireNonNull(period, "period");
        Objects.requireNonNull(today, "today");
        return switch (period.mode()) {
            case DAYS_BACK -> new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, period.days(), null, null);
            case DATE_RANGE -> {
                if (period.from() == null || period.to() == null) {
                    throw new IllegalArgumentException("a range needs both dates");
                }
                long fromDaysAgo = ChronoUnit.DAYS.between(period.from(), today);
                long toDaysAgo = Math.max(0, ChronoUnit.DAYS.between(period.to(), today));
                yield new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null,
                        Math.toIntExact(Math.max(fromDaysAgo, toDaysAgo)), Math.toIntExact(toDaysAgo));
            }
            case ALL_EVENTS -> new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, null, null, null);
        };
    }

    /**
     * The form kept in a user's preferences: {@code DAYS_BACK:120}, {@code DATE_RANGE:30:0} or
     * {@code ALL_EVENTS}.
     *
     * @return String the stored form
     */
    public String storedValue() {
        return switch (mode) {
            case DAYS_BACK -> mode.name() + SEPARATOR + days;
            case DATE_RANGE -> mode.name() + SEPARATOR + rangeFromDaysAgo + SEPARATOR + rangeToDaysAgo;
            case ALL_EVENTS -> mode.name();
        };
    }

    /**
     * Reads the stored form back. Anything else, including a stored default whose values are
     * out of order, reads as no default, so the next one in line is used.
     *
     * @param stored String the stored form, or {@code null}
     * @return Optional&lt;DhdrSearchDefault&gt; the default, or empty
     */
    public static Optional<DhdrSearchDefault> fromStoredValue(String stored) {
        if (stored == null || stored.isBlank()) {
            return Optional.empty();
        }
        String[] parts = stored.trim().split(String.valueOf(SEPARATOR), -1);
        Optional<DhdrSearchMode> mode = DhdrSearchMode.fromCode(parts[0]);
        if (mode.isEmpty()) {
            return Optional.empty();
        }
        try {
            return switch (mode.get()) {
                case DAYS_BACK -> parts.length == 2
                        ? Optional.of(new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, number(parts[1]), null, null))
                        : Optional.empty();
                case DATE_RANGE -> parts.length == 3
                        ? Optional.of(new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null,
                                number(parts[1]), number(parts[2])))
                        : Optional.empty();
                case ALL_EVENTS -> parts.length == 1
                        ? Optional.of(new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, null, null, null))
                        : Optional.empty();
            };
        } catch (IllegalArgumentException unusable) {
            return Optional.empty();
        }
    }

    /** A whole number of at most six digits, or {@code null}, which the constructor refuses. */
    private static Integer number(String text) {
        if (text.isEmpty() || text.length() > MAX_STORED_DIGITS) {
            return null;
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return null;
            }
        }
        return Integer.valueOf(text);
    }
}
