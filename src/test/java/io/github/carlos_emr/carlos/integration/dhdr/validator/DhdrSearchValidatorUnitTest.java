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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reading and checking the period of a search (DHDR05.01): the three modes, the bounds on each
 * value and the error code of every refusal.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrSearchValidatorUnitTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    private final DhdrSearchValidator validator = new DhdrSearchValidator();

    @Test
    @DisplayName("should read each mode's values")
    void shouldParsePeriod_forEachMode() {
        assertThat(validator.parse("DAYS_BACK", " 120 ", null, null, TODAY).period())
                .isEqualTo(DhdrSearchPeriod.daysBack(120));
        assertThat(validator.parse("DATE_RANGE", null, "2026-01-01", "2026-12-09", TODAY).period())
                .isEqualTo(DhdrSearchPeriod.dateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 9)));
        assertThat(validator.parse("ALL_EVENTS", "junk", "junk", "junk", TODAY).period())
                .isEqualTo(DhdrSearchPeriod.allEvents());
    }

    @Test
    @DisplayName("should refuse an unknown mode")
    void shouldRefuseMode_whenUnknown() {
        assertThat(validator.parse("SOMETIMES", "1", null, null, TODAY).errors())
                .containsExactly(DhdrSearchValidator.MODE_INVALID);
        assertThat(validator.parse(null, "1", null, null, TODAY).isValid()).isFalse();
    }

    @Test
    @DisplayName("should refuse a number of days that is not a whole number within range")
    void shouldRefuseDays_whenInvalid() {
        for (String bad : new String[] {null, "", "-1", "1.5", "12a", "1234567"}) {
            assertThat(validator.parse("DAYS_BACK", bad, null, null, TODAY).errors()).as(String.valueOf(bad))
                    .containsExactly(DhdrSearchValidator.DAYS_INVALID);
        }
        assertThat(validator.parse("DAYS_BACK", "0", null, null, TODAY).errors())
                .containsExactly(DhdrSearchValidator.DAYS_OUT_OF_RANGE);
        assertThat(validator.parse("DAYS_BACK", "36501", null, null, TODAY).errors())
                .containsExactly(DhdrSearchValidator.DAYS_OUT_OF_RANGE);
        assertThat(validator.parse("DAYS_BACK", "36500", null, null, TODAY).isValid()).isTrue();
    }

    @Test
    @DisplayName("should refuse dates that are not real days in the one format")
    void shouldRefuseDates_whenMalformed() {
        assertThat(validator.parse("DATE_RANGE", null, "2026-02-30", "2026/03/01", TODAY).errors())
                .containsExactly(DhdrSearchValidator.FROM_INVALID, DhdrSearchValidator.TO_INVALID);
    }

    @Test
    @DisplayName("should refuse a reversed, too early or future range")
    void shouldRefuseRange_whenOutOfBounds() {
        assertThat(validator.parse("DATE_RANGE", null, "2026-03-01", "2026-02-01", TODAY).errors())
                .containsExactly(DhdrSearchValidator.FROM_AFTER_TO);
        assertThat(validator.parse("DATE_RANGE", null, "1899-12-31", "2026-02-01", TODAY).errors())
                .containsExactly(DhdrSearchValidator.FROM_TOO_EARLY);
        assertThat(validator.parse("DATE_RANGE", null, "2026-01-01", "2026-12-10", TODAY).errors())
                .containsExactly(DhdrSearchValidator.TO_IN_FUTURE);
    }

    @Test
    @DisplayName("should check a period however it was built")
    void shouldValidateBuiltPeriods_forEachMode() {
        assertThat(validator.validate(null, TODAY)).containsExactly(DhdrSearchValidator.MODE_INVALID);
        assertThat(validator.validate(new DhdrSearchPeriod(DhdrSearchMode.DAYS_BACK, null, null, null), TODAY))
                .containsExactly(DhdrSearchValidator.DAYS_INVALID);
        assertThat(validator.validate(DhdrSearchPeriod.dateRange(null, null), TODAY))
                .containsExactly(DhdrSearchValidator.FROM_INVALID, DhdrSearchValidator.TO_INVALID);
        assertThat(validator.validate(DhdrSearchPeriod.allEvents(), TODAY)).isEmpty();
    }
}
