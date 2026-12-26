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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LegacyRourkeAgeUnitTest {
    @Test
    void pageConstructorUsesAnAvailableClinicDay() {
        assertThat(new LegacyRourkeAge().completed("01/01/2000")).containsOnlyKeys("day", "week", "month", "year");
    }

    @ParameterizedTest
    @CsvSource({
            "8/1/2024,   2024-01-08,   0,   0,  0, 0",
            "31/12/2023, 2024-01-01,   1,   0,  0, 0",
            "09/03/2024, 2024-03-16,   7,   1,  0, 0",
            "02/11/2024, 2024-11-09,   7,   1,  0, 0",
            "31/01/2023, 2023-02-28,  28,   4,  0, 0",
            "31/01/2023, 2023-03-01,  29,   4,  1, 0",
            "31/01/2024, 2024-02-29,  29,   4,  0, 0",
            "31/01/2024, 2024-03-01,  30,   4,  1, 0",
            "31/01/2024, 2024-03-30,  59,   8,  1, 0",
            "31/01/2024, 2024-03-31,  60,   8,  2, 0",
            "29/02/2024, 2025-02-27, 364,  52, 11, 0",
            "29/02/2024, 2025-02-28, 365,  52, 11, 0",
            "29/02/2024, 2025-03-01, 366,  52, 12, 1",
            "29/02/2024, 2028-02-29, 1461, 208, 48, 4",
            "15/06/2024, 2026-06-14, 729, 104, 23, 1",
            "15/06/2024, 2026-06-15, 730, 104, 24, 2"
    })
    void countsCompletedCalendarUnits(String birth, LocalDate reference, long days, long weeks, long months, long years) {
        var screen = new LegacyRourkeAge(reference);
        assertThat(screen.completed(birth)).isEqualTo(Map.of("day", days, "week", weeks, "month", months, "year", years));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0000-00-00", "01/01/0000", "29/02/2023", "31/04/2024", "1/3/2024", "not/a/date"})
    void preservesUnavailableAgeForMissingInvalidOrFutureDates(String birth) {
        var screen = new LegacyRourkeAge(LocalDate.parse("2024-02-29"));
        assertThat(screen.completed(birth)).isEmpty();
    }
}
