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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link NumberedWeekParser}: numbered weeks are the steps of a course when they start with the first
 * and leave none out. Otherwise they are weeks of something the direction does not explain.
 *
 * @since 2026-12-23
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("NumberedWeekParser: week 1, week 2")
class NumberedWeekParserUnitTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Week 1: 1 tab daily, week 2: 2 tabs daily",
        "Week 1 - 1 tab daily, week 2 - 2 tabs daily",
        "Take 1 tab daily in week 1 and 2 tabs daily in week 2",
        "Take 1 tab daily week 1, then 2 tabs daily week 2",
        "Take 1 tab daily for the first week, 2 tabs daily for the second week",
        "Take 1 tab daily for the 1st week, 2 tabs daily for the 2nd week"})
    void shouldMakeAStepOfEachWeek_inEveryWording(String written) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo("1 tablet OD 7 days | 2 tablet OD 7 days");
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = ';', value = {
        "Take 1 tab daily weeks 1 to 4, then 2 tabs daily weeks 5-8; 1 tablet OD 28 days | 2 tablet OD 28 days",
        "Week 1 and 2: 1 tab daily, week 3: 2 tabs daily; 1 tablet OD 14 days | 2 tablet OD 7 days",
        "Take 1 tab daily for the first week then 2 tabs daily x 3 weeks; 1 tablet OD 7 days | 2 tablet OD 21 days"})
    void shouldCountTheWeeks_ofEachStep(String written, String reading) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo(reading);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Week 1: 1 tab daily, week 3: 2 tabs daily",
        "Week 2: 1 tab daily, week 3: 2 tabs daily",
        "Week 1: 1 tab daily, week 2 onwards: 2 tabs daily",
        "Take 1 tab daily in week 2"})
    void shouldRecordADoubt_whenTheWeeksAreNotAWholeCourse(String written) {
        assertThat(SigReadingText.of(written, "TABLET")).contains("DAYS_OF_A_PERIOD");
    }

    /** {@code x 1 week} is a length and {@code every first week} a schedule nobody numbered. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 1 tab daily x 1 week",
        "Take 1 tab daily for one week",
        "Take 1 tab daily, 1 week"})
    void shouldLeaveALengthAlone_thatCountsWeeks(String written) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo("1 tablet OD 7 days");
    }
}
