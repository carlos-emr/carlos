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
 * Unit tests for {@link SigStepComposer}: which doses, times and lengths belong together.
 *
 * <p>{@link SigReadingText} explains how a reading is written here.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigStepComposer: the steps of a direction")
class SigStepComposerUnitTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tablet twice daily for 7 days                             | 1 tablet BID 7 days",
        "Take 1 tab x 7 days                                              | 1 tablet 7 days",
        "Take BID x 7 days                                                | ? BID 7 days",
        "Take 1 tab BID                                                   | 1 tablet BID",
        "Take 1 or 2 tabs BID x 7 days                                    | 1-2 tablet BID 7 days",
        "Take 1 tab BID or TID x 7 days                                   | 1 tablet BID-TID 7 days",
        "Take 1 tab daily on Mon, Wed and Fri x 4 weeks                   | 1 tablet 3 days weekly 28 days",
        "1 tab on Mon and Tue x 10 days starting Monday  | 1 tablet 2 days weekly 10 days starting monday",
        "Take 1 tab daily 5 days a week (Mon-Fri) x 4 weeks               | 1 tablet 5 days weekly 28 days",
        "Take 1 tab for 3 doses                                           | 1 tablet 3 doses",
        "Take 1 tab every 12 hours for 6 doses                            | 1 tablet Q12H 6 doses",
        "Take 3 tabs daily in divided doses x 7 days                      | 3 tablet OD 7 days",
        "Take 4 tabs daily divided BID x 7 days                           | 2 tablet BID 7 days",
        "Take 1 tab daily x 5 days starting on day 3 of the cycle         | 1 tablet OD 5 days",
        "Take 1 tab daily x 10 days starting day 14 of each month         | 1 tablet OD 10 days",
        "Take 1 tab daily starting on day 3 of the cycle                  | 1 tablet OD"})
    void shouldComposeOneStep_forASingleDose(String written, String reading) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo(reading);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 2 tabs daily x 3 days then 1 tab daily x 4 days             | 2 tablet OD 3 days ; 1 tablet OD 4 days",
        "2 tabs daily x 3 days, 1 tab daily x 4 days                      | 2 tablet OD 3 days ; 1 tablet OD 4 days",
        "Take 3 tabs daily x 3 days, then 2 x 3 days, then 1 x 3 days     | 3 tablet OD 3 days ; 2 OD 3 days ; 1 OD 3 days",
        "1 tab BID x 7 days then daily x 7 days                           | 1 tablet BID 7 days ; 1 tablet OD 7 days",
        "1 tab BID x 7 days then stop                                     | 1 tablet BID 7 days",
        "1 tab BID for 1 week and then once daily for 2 weeks and then stop | 1 tablet BID 7 days ; 1 tablet OD 14 days",
        "1 tab daily x 3 days then increase to 1 tab BID                  | 1 tablet OD 3 days ; 1 tablet BID",
        "Take 1 tab daily for 3 days, then BID to complete 14 days        | 1 tablet OD 3 days ; 1 tablet BID 11 days",
        "2 tabs today then 1 tab daily for a total of 5 days              | 2 tablet once ; 1 tablet OD 4 days",
        "Take 2 tabs stat then 1 tab q6h x 5 days                         | 2 tablet once ; 1 tablet q6h 5 days",
        "Take 4 tabs daily, decrease by 2 tabs every 3 days until finished | 4 tablet OD 3 days ; 2 tablet OD 3 days",
        "40 mg daily for 5 days, then 20 mg for 5 days                    | 40 milligram OD 5 days ; 20 milligram OD 5 days"})
    void shouldComposeOneStepAfterTheOther_forATaper(String written, String reading) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo(reading.replace(" ; ", " | "));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab in the morning and 2 tabs at bedtime x 7 days         | 1 tablet QAM + 2 tablet QHS 7 days",
        "1 tab qam, 1 tab noon and 2 tabs qhs x 7 days                    | 1 tablet qam + 1 tablet OD + 2 tablet qhs 7 days",
        "Take 1 tab BID and 2 tabs at bedtime x 7 days                    | 1 tablet BID + 2 tablet QHS 7 days",
        "1 tab Mon to Fri, 2 tabs Sat and Sun x 4 weeks                   | 1 tablet 5 days weekly + 2 tablet 2 days weekly 28 days",
        "Take 1 tab TID and at bedtime x 7 days                           | 1 tablet QID 7 days",
        "Take 1 tab ac/hs x 7 days                                        | 1 tablet QID 7 days",
        "Take 1 tab at 8 am, noon and 8 pm x 7 days                       | 1 tablet TID 7 days",
        "Take 1 tab in the morning and again 6 hours later x 7 days       | 1 tablet BID 7 days",
        "Take 1 tab at supper, 6 pm x 7 days                              | 1 tablet QPM 7 days"})
    void shouldPutDosesOfTheSameDays_inOneStep(String written, String reading) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo(reading);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = ';', value = {
        "1 drop in the right eye BID and 1 drop in the left eye TID x 7 days"
                + "; 1 drop BID right eye x1 + 1 drop TID left eye x1 7 days",
        "1 drop in right eye BID x 7 days and 1 drop in left eye BID x 14 days"
                + "; 1 drop BID right eye x1 7 days | and 1 drop BID left eye x1 14 days",
        "1 drop OD BID x 7 days, then 1 drop OU daily x 7 days"
                + "; 1 drop BID right eye x1 7 days | 1 drop OD both eye x2 7 days",
        "2 drops total, 1 drop in each eye BID x 7 days"
                + "; 1 drop BID each eye x2 7 days",
        "1 drop BID x 7 days (14 drops) then 1 drop daily x 7 days (7 drops)"
                + "; 1 drop BID 7 days (dispense 14 drop) | 1 drop OD 7 days (dispense 7 drop)"})
    void shouldKeepThePlaceOfEachDose_forDrops(String written, String reading) {
        assertThat(SigReadingText.of(written, "DROPS")).isEqualTo(reading);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab BID x 21 days, 7 days off x 3 cycles                  | 1 tablet BID 21 days of 28 84 days",
        "Take 1 tab daily, 21 days on 7 days off x 3 months               | 1 tablet 21 days of 28 90 days",
        "Take 1 tab BID x 14 days every 21 days for 6 cycles              | 1 tablet BID 14 days of 21 126 days",
        "Take 1 tab BID for 5 days each month for 3 months                | 1 tablet BID 5 days monthly 90 days",
        "Take 1 tab daily x 7 days starting on day 5 of chemo x 4 cycles  | 1 tablet OD 7 days; 4 cycles"})
    void shouldComposeTheWholeLength_forRepeatedCourses(String written, String reading) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo(reading);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Apply to affected area BID x 7 days                              | ? BID 7 days; on the body",
        "Take 1 tab BID x 7 days, repeat once                             | 1 tablet BID 7 days; once more",
        "Take 1 tab q4h prn, max 6 per day x 5 days | 1 tablet q4h 5 days; as needed; max 6 unstated a day",
        "Take 1 tab after each loose stool, max 6 a day x 3 days | 1 tablet 3 days; each time; max 6 unstated a day",
        "Take 1 tab BID for 7 days. Mitte 14                              | 1 tablet BID 7 days; dispense 14 unstated"})
    void shouldRememberWhatHoldsForTheWholeDirection_besideItsSteps(String written, String reading) {
        assertThat(SigReadingText.of(written, "")).isEqualTo(reading);
    }

    /** More doses than the direction states, or parts that contradict each other: the reading says why. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab BID xyzzy x 7 days                                    | 1 tablet BID 7 days; UNKNOWN_WORD \"xyzzy\"",
        "Take 1 tab BID and PRN x 7 days                                  | 1 tablet BID 7 days; as needed; MAY_REPEAT",
        "Take 1 tab BID, may repeat once x 7 days                         | 1 tablet BID 7 days; MAY_REPEAT \"may\"",
        "Take 1 tab BID or as needed x 7 days                             | 1 tablet BID 7 days; as needed; MAY_REPEAT",
        "Take 1 tab BID or if in pain x 7 days                            | 1 tablet BID 7 days; MAY_REPEAT \"if\"",
        "Take 1 tab prn or BID x 7 days                                   | 1 tablet BID 7 days; as needed; MAY_REPEAT",
        "Take 1 tab BID x 7 days. May take an extra tab if needed         | 1 tablet BID 7 days; EXTRA_DOSE \"take\"",
        "Take 1 tab BID, may take TID if needed x 7 days                  | 1 tablet BID 7 days; FREQUENCY_CHANGE \"take\"",
        "Take 1 tab q4h while awake x 7 days                              | 1 tablet q4h 7 days; HOURLY_WHILE_AWAKE",
        "Take 1 tab daily x 7 days for 2 weeks                            | 1 tablet OD 7 days; LENGTHS_DIFFER",
        "Take 1 tab daily and 2 tabs on Sundays x 4 weeks                 | 1 tablet OD + 2 tablet Q1Week 28 days; TWO_SCHEDULES"})
    void shouldRecordADoubt_whenNoQuantityFollows(String written, String reading) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo(reading);
    }

    /** A second step that is as long and comes to as much may be the same days again. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 1 tab BID x 7 days, 2 tabs daily x 7 days",
        "Take 1 tab BID x 7 days. 2 tabs daily x 7 days",
        "Take 500 mg BID x 7 days, 1 tab BID x 7 days",
        "Take 1 tab in the morning and 1 tab at bedtime x 7 days, 2 tabs daily x 7 days",
        "Take 1 tab in the morning and at bedtime x 7 days, 1 tab at 8 am and 8 pm x 7 days",
        "Take 1 tab at bedtime x 7 days, 1 tab daily x 7 days",
        "Take 1 tab weekly x 4 weeks, 1 tab on Monday x 4 weeks"})
    void shouldRecordADoubt_whenTheLastStepMaySayTheSameAgain(String written) {
        assertThat(SigReadingText.of(written, "TABLET")).endsWith("; LENGTH_OPEN");
    }

    /** {@code then} makes it the next week. Other amounts, places or times cannot be the same dose. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = ';', value = {
        "Take 1 tab BID x 7 days then 2 tabs daily x 7 days; 1 tablet BID 7 days | 2 tablet OD 7 days",
        "Take 1 tab BID x 7 days, 1 tab daily x 7 days; 1 tablet BID 7 days | 1 tablet OD 7 days",
        "Take 1 tab BID x 7 days. Take 2 tabs QHS x 7 days; 1 tablet BID 7 days | 2 tablet QHS 7 days",
        "Take 1 tab qam x 7 days, 1 tab qhs x 7 days; 1 tablet qam 7 days | and 1 tablet qhs 7 days"})
    void shouldAddTheLastStep_whenItCannotBeTheSameAgain(String written, String reading) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo(reading);
    }

    /** What stands after a complete direction and gives no other dose is a remark. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab BID x 7 days, may repeat x 2",
        "Take 1 tab BID, repeat x 3, x 7 days",
        "Take 1 tab BID, repeat BW in 4 weeks, x 7 days",
        "Take 1 tab BID x 7 days. Do not take extra doses",
        "Take 1 tab BID, may take with food x 7 days",
        "Take 1 tab BID, may take another antacid x 7 days",
        "Take 1 tab BID with food x 7 days",
        "Take 1 tab BID for pain or if vomiting x 7 days",
        "Take 1 tab BID or as directed x 7 days",
        "Take 1 tab BID or less often x 7 days",
        "Take 1 tab BID 2 hours before other medications x 7 days",
        "Take 1 tab BID for anxiety and sleep x 7 days"})
    void shouldHaveNoDoubt_whenARemarkGivesNoOtherDose(String written) {
        assertThat(SigReadingText.of(written, "TABLET")).isEqualTo("1 tablet BID 7 days");
    }
}
