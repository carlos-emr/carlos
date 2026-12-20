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
import java.util.Objects;
import java.util.Optional;

/**
 * The period one search covers, as the user chose it. Whether the values are acceptable is
 * {@code DhdrSearchValidator}'s decision; this record only carries them.
 *
 * @param mode DhdrSearchMode how the period is given
 * @param days Integer the number of days back, for {@link DhdrSearchMode#DAYS_BACK}; else {@code null}
 * @param from LocalDate the first day, for {@link DhdrSearchMode#DATE_RANGE}; else {@code null}
 * @param to   LocalDate the last day, for {@link DhdrSearchMode#DATE_RANGE}; else {@code null}
 * @since 2026-12-08
 */
public record DhdrSearchPeriod(DhdrSearchMode mode, Integer days, LocalDate from, LocalDate to) {

    /** Requires the mode. */
    public DhdrSearchPeriod {
        Objects.requireNonNull(mode, "mode");
    }

    /**
     * @param days int how many days back from today
     * @return DhdrSearchPeriod a days-back period
     */
    public static DhdrSearchPeriod daysBack(int days) {
        return new DhdrSearchPeriod(DhdrSearchMode.DAYS_BACK, days, null, null);
    }

    /**
     * @param from LocalDate the first day
     * @param to   LocalDate the last day
     * @return DhdrSearchPeriod a date-range period
     */
    public static DhdrSearchPeriod dateRange(LocalDate from, LocalDate to) {
        return new DhdrSearchPeriod(DhdrSearchMode.DATE_RANGE, null, from, to);
    }

    /**
     * @return DhdrSearchPeriod the period that covers every event
     */
    public static DhdrSearchPeriod allEvents() {
        return new DhdrSearchPeriod(DhdrSearchMode.ALL_EVENTS, null, null, null);
    }

    /**
     * The first day sent to DHDR. An "all available events" search sends the configured early
     * date, because the current statement says the service otherwise assumes 120 days.
     *
     * @param today         LocalDate today's date at the clinic
     * @param allEventsFrom LocalDate the configured early date
     * @return LocalDate the lower bound of the dispensed date
     */
    public LocalDate lowerBound(LocalDate today, LocalDate allEventsFrom) {
        return switch (mode) {
            case DAYS_BACK -> today.minusDays(days);
            case DATE_RANGE -> from;
            case ALL_EVENTS -> allEventsFrom;
        };
    }

    /**
     * @return Optional&lt;LocalDate&gt; the last day sent to DHDR, present only for a date range
     */
    public Optional<LocalDate> upperBound() {
        return mode == DhdrSearchMode.DATE_RANGE ? Optional.ofNullable(to) : Optional.empty();
    }
}
