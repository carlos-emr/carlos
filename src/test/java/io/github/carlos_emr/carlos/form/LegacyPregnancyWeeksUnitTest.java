/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("form")
class LegacyPregnancyWeeksUnitTest {

    @Test
    void shouldReturnEmpty_whenEitherDateIsNullOrBlank() {
        assertThat(LegacyPregnancyWeeks.weeks(null, "2026-06-10")).isEmpty();
        assertThat(LegacyPregnancyWeeks.weeks("2026-03-11", null)).isEmpty();
        assertThat(LegacyPregnancyWeeks.weeks("  ", "2026-06-10")).isEmpty();
        assertThat(LegacyPregnancyWeeks.weeks("2026-03-11", "")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"2026-03-11,27", "2026-03-17,27", "2026-03-18,28", "2026-06-10,40", "2026-06-17,41"})
    void shouldComputeCompletedGestationalWeeks_forIsoDates(String day, String weeks) {
        assertThat(LegacyPregnancyWeeks.weeks(day, "2026-06-10")).isEqualTo(weeks);
    }

    @Test
    void shouldReturnUnknown_whenDateIsBeforeLmpOrMalformed() {
        assertThat(LegacyPregnancyWeeks.weeks("2025-09-02", "2026-06-10")).isEqualTo("Unknown");
        assertThat(LegacyPregnancyWeeks.weeks("not-a-date", "2026-06-10")).isEqualTo("Unknown");
        assertThat(LegacyPregnancyWeeks.weeks("2026-03-11", "2026-02-30")).isEqualTo("Unknown");
    }
}
