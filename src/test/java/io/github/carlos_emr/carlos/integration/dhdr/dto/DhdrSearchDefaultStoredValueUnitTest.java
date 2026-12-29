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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How a user's default search period is kept as a preference value and read back, and how a
 * searched period becomes a default that moves with the date (DHDR02.03).
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrSearchDefaultStoredValueUnitTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    @Test
    @DisplayName("should write and read back each kind of default")
    void shouldRoundTrip_forEachMode() {
        DhdrSearchDefault days = new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 90, null, null);
        DhdrSearchDefault range = new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null, 30, 0);
        DhdrSearchDefault all = new DhdrSearchDefault(DhdrSearchMode.ALL_EVENTS, null, null, null);

        assertThat(days.storedValue()).isEqualTo("DAYS_BACK:90");
        assertThat(range.storedValue()).isEqualTo("DATE_RANGE:30:0");
        assertThat(all.storedValue()).isEqualTo("ALL_EVENTS");
        assertThat(DhdrSearchDefault.fromStoredValue(days.storedValue())).contains(days);
        assertThat(DhdrSearchDefault.fromStoredValue(range.storedValue())).contains(range);
        assertThat(DhdrSearchDefault.fromStoredValue(all.storedValue())).contains(all);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "SOMETHING", "DAYS_BACK", "DAYS_BACK:", "DAYS_BACK:0", "DAYS_BACK:-5",
            "DAYS_BACK:1234567", "DAYS_BACK:12a", "DAYS_BACK:1:2", "DATE_RANGE:10", "DATE_RANGE:5:10",
            "DATE_RANGE:x:0", "ALL_EVENTS:1", "days_back:10"})
    @DisplayName("should ignore a stored value it cannot use")
    void shouldReturnEmpty_forUnusableValue(String stored) {
        assertThat(DhdrSearchDefault.fromStoredValue(stored)).isEmpty();
    }

    @Test
    @DisplayName("should keep a range as days before today, so it moves with the date")
    void shouldStoreRangeAsDaysAgo_forDateRange() {
        DhdrSearchDefault value = DhdrSearchDefault.ofPeriod(
                DhdrSearchPeriod.dateRange(TODAY.minusDays(45), TODAY.minusDays(5)), TODAY);

        assertThat(value).isEqualTo(new DhdrSearchDefault(DhdrSearchMode.DATE_RANGE, null, 45, 5));
        assertThat(value.toPeriod(TODAY.plusDays(10)))
                .isEqualTo(DhdrSearchPeriod.dateRange(TODAY.minusDays(35), TODAY.plusDays(5)));
    }

    @Test
    @DisplayName("should keep a range that ends tomorrow as ending today")
    void shouldClampFutureEnd_toToday() {
        DhdrSearchDefault value = DhdrSearchDefault.ofPeriod(
                DhdrSearchPeriod.dateRange(TODAY.minusDays(10), TODAY.plusDays(1)), TODAY);

        assertThat(value.rangeFromDaysAgo()).isEqualTo(10);
        assertThat(value.rangeToDaysAgo()).isZero();
    }

    @Test
    @DisplayName("should keep days back and all events as they are")
    void shouldCopyMode_forDaysBackAndAllEvents() {
        assertThat(DhdrSearchDefault.ofPeriod(DhdrSearchPeriod.daysBack(200), TODAY))
                .isEqualTo(new DhdrSearchDefault(DhdrSearchMode.DAYS_BACK, 200, null, null));
        assertThat(DhdrSearchDefault.ofPeriod(DhdrSearchPeriod.allEvents(), TODAY).mode())
                .isEqualTo(DhdrSearchMode.ALL_EVENTS);
    }
}
