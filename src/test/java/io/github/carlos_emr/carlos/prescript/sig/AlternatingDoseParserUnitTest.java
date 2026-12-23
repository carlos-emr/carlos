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
package io.github.carlos_emr.carlos.prescript.sig;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link AlternatingDoseParser}: two amounts that take turns, a day each. They are two doses with days
 * of their own, so that a course with an odd number of days counts one more of the first.
 *
 * @since 2026-12-23
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("AlternatingDoseParser: doses that take turns")
class AlternatingDoseParserUnitTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 1 tab alternating with 2 tabs daily x 10 days",
        "Take 1 tab one day and 2 tabs the next x 10 days",
        "Take 1 tab every other day, 2 tabs on the other days x 10 days",
        "Alternate 1 tab and 2 tabs daily x 10 days",
        "Take 1 tab and 2 tabs on alternate days x 10 days",
        "Take 1 and 2 tabs on alternate days x 10 days",
        "Take 1 tab daily alternating with 2 tabs daily x 10 days"})
    void shouldGiveEachDoseItsDays_whenTheyTakeTurns(String written) {
        assertThat(SigReadingText.of(written, "TABLET"))
                .isEqualTo("1 tablet every 2 days + 2 tablet days between 10 days");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 5 mg and 4 mg on alternate days x 30 days  | 5 milligram every 2 days + 4 milligram days between 30 days",
        "Alternate 1 tab and 1/2 tab daily x 30 days     | 1 tablet every 2 days + 1/2 tablet days between 30 days"})
    void shouldReadAmountsOfDrugAndParts_whenTheyTakeTurns(String written, String reading) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo(reading);
    }

    /** Nothing says which day has which dose, or the two cannot be compared. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 1 tab alternating with 2 tabs x 10 days",
        "Take 1 tab in the morning alternating with 2 tabs at bedtime x 10 days",
        "Take 1 tab BID alternating with 2 tabs BID x 10 days",
        "Take 1 tab alternating with 5 mL daily x 10 days"})
    void shouldRecordADoubt_whenTheDaysAreNotSaid(String written) {
        assertThat(SigReadingText.of(written, "TABLET")).contains("UNREAD_SCHEDULING_WORD \"alternating\"");
    }

    @Test
    void shouldNotTakeTurns_betweenEqualAmounts() {
        assertThat(SigReadingText.of("Take 1 tab and 1 tab on alternate days x 30 days", "TABLET"))
                .isEqualTo("1 tablet every 2 days 30 days; TWO_AMOUNTS");
    }
}
