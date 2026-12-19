/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/** Completed calendar units for the same two civil dates, independent of the JVM clock. */
public final class CivilAgeCalculator {
    private CivilAgeCalculator() {}

    /** Each component is the total age in that unit, not the remainder after larger units. */
    public record Age(long days, long weeks, long months, long years) {}

    /**
     * The caller supplies the reference date in the clinic's calendar.
     * Returns empty for either missing date. Birth is day zero.
     *
     * <p>Provisional rule pending clinical review: an anniversary in a shorter month
     * falls on that month's last day, including February 28 for a leap birthday
     * in an ordinary year. Always count from the original birth date so February
     * cannot shift the dates of later anniversaries.</p>
     *
     * @throws IllegalArgumentException if the reference date precedes birth
     */
    public static Optional<Age> calculate(LocalDate birthDate, LocalDate referenceDate) {
        if (birthDate == null || referenceDate == null) return Optional.empty();
        if (referenceDate.isBefore(birthDate)) {
            throw new IllegalArgumentException("Reference date precedes birth");
        }
        long days = ChronoUnit.DAYS.between(birthDate, referenceDate);
        long months = ChronoUnit.MONTHS.between(YearMonth.from(birthDate), YearMonth.from(referenceDate));
        if (birthDate.plusMonths(months).isAfter(referenceDate)) {
            months--;
        }
        return Optional.of(new Age(days, days / 7, months, months / 12));
    }
}
