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
import java.time.temporal.ChronoUnit;
import java.util.OptionalInt;

/** Counts complete seven-day periods between civil dates, independent of time zones. */
public final class CompletedWeeksCalculator {
    private CompletedWeeksCalculator() {}

    /**
     * Returns empty if either date is missing. The start date is day zero.
     *
     * @throws IllegalArgumentException if the end date precedes the start date
     * @throws ArithmeticException if the count exceeds the integer range
     */
    public static OptionalInt calculate(LocalDate start, LocalDate end) {
        if (start == null || end == null) return OptionalInt.empty();
        if (end.isBefore(start)) throw new IllegalArgumentException("End date precedes start date");
        return OptionalInt.of(Math.toIntExact(ChronoUnit.WEEKS.between(start, end)));
    }
}
