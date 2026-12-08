/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.time.LocalDate;
import java.util.Objects;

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
}
