/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins {@link DateUtils#NextDay(int, int, int, int)}, which the OBEC report uses to turn a start
 * date and a day count into its end date (#7154 E3). The result is the unpadded
 * {@code year-month-day} string the report file has always carried.
 */
@Tag("unit")
@DisplayName("DateUtils.NextDay(day, month, year, numDays)")
class DateUtilsNextDayUnitTest {

    private final DateUtils dateUtils = new DateUtils();

    @Test
    void shouldReachMarch28_whenAdding56DaysToJanuary31InACommonYear() {
        assertThat(dateUtils.NextDay(31, 1, 2026, 56)).isEqualTo("2026-3-28");
    }

    @Test
    void shouldLeaveFebruary_whenAdding28DaysToFebruary28InACommonYear() {
        assertThat(dateUtils.NextDay(28, 2, 2026, 28)).isEqualTo("2026-3-28");
    }

    @Test
    void shouldCrossALeapDay_whenAdding56DaysToJanuary31InALeapYear() {
        assertThat(dateUtils.NextDay(31, 1, 2028, 56)).isEqualTo("2028-3-27");
    }

    @Test
    void shouldRollIntoNextYear_whenAddingDaysToLateDecember() {
        assertThat(dateUtils.NextDay(20, 12, 2026, 15)).isEqualTo("2027-1-4");
    }

    @Test
    void shouldReturnTheStartDate_whenNumberOfDaysIsNotPositive() {
        assertThat(dateUtils.NextDay(15, 6, 2026, 0)).isEqualTo("2026-6-15");
        assertThat(dateUtils.NextDay(15, 6, 2026, -5)).isEqualTo("2026-6-15");
    }

    @Test
    void shouldMatchCalendarArithmetic_forEveryStartDateAndUpToNinetyDays() {
        LocalDate last = LocalDate.of(2028, 12, 31);
        for (LocalDate start = LocalDate.of(2026, 1, 1); !start.isAfter(last); start = start.plusDays(1)) {
            for (int days = 1; days <= 90; days++) {
                LocalDate end = start.plusDays(days);
                String expected = end.getYear() + "-" + end.getMonthValue() + "-" + end.getDayOfMonth();
                assertThat(dateUtils.NextDay(start.getDayOfMonth(), start.getMonthValue(), start.getYear(), days))
                        .as("%s + %d days", start, days)
                        .isEqualTo(expected);
            }
        }
    }
}
