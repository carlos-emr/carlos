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
 * Unit tests for {@link EventDoseParser} and {@link EventRules}: doses around an operation, a scan or a flight, and
 * those of a vaccine series. Each moment is one dose. None is taken every day, so no daily frequency is saved.
 *
 * @since 2026-12-23
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("EventDoseParser: doses around one event and in a series")
class EventDoseParserUnitTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab the night before surgery                                       | 1",
        "Take 1 tab at bedtime the night before surgery                            | 1",
        "Take 2 tabs 1 hour before the dental appointment                          | 2",
        "Take 1 tab the night before and the morning of surgery                    | 2",
        "Take 1 tab the night before surgery and 1 tab the morning of surgery      | 2",
        "Take 1 tab the night before the MRI and 1 tab 1 hour before               | 2",
        "Take 1 tab the day before, the day of and the day after surgery           | 3",
        "Take 1 tab 13 hours, 7 hours and 1 hour before the CT scan                | 3",
        "Take 1 tab at 13, 7 and 1 hours prior to CT with contrast                 | 3",
        "Take 4 tabs 1 hour before the procedure and 2 tabs 6 hours later          | 6",
        "First tab now, second tab in 12 hours                                     | 2",
        "Take first tab at 6 pm the day before, second tab 5 hours before the scan | 2"})
    void shouldCountEachMomentOnce_aroundOneEvent(String directions, int quantity) {
        ParsedSig answer = tablets(directions);

        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
        assertThat(answer.suggestionSites()).isZero();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 2 tabs BID the day before surgery                                    | 4",
        "Take 2 tabs at 2 pm and 2 tabs at 8 pm the day before the colonoscopy     | 4"})
    void shouldReadACourseOfOneDay_beforeAnEvent(String directions, int quantity) {
        ParsedSig answer = tablets(directions);

        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
        assertThat(answer.duration() + answer.durationUnit()).isEqualTo("1D");
    }

    /** 2026.08 saved no frequency for these either. {@code QHS} would say that the tablet is taken every night. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 1 tab the night before surgery",
        "Take 1 tab at 6 pm the day before the colonoscopy",
        "Take 1 tab the night before and the morning of surgery"})
    void shouldSaveNoFrequency_forADoseOfOneDay(String directions) {
        assertThat(tablets(directions).frequencyCode()).isEmpty();
    }

    /** Nobody knows how many treatments, journeys or examinations there will be. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 1 tab 1 hour before chemo",
        "Take 1 tab 30 minutes before each treatment",
        "Take 1 tab 1 hour before travel",
        "Take 1 tab the night before every exam",
        "Take 1 tab 1 hour before exam x 3 exams"})
    void shouldNotCount_whenTheEventComesBack(String directions) {
        ParsedSig answer = tablets(directions);

        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.frequencyCode()).isEmpty();
    }

    /** {@code BID x 5 days, 1 tab the morning of surgery}: one of the ten tablets, or one more? */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab BID x 5 days and 1 tab the morning of surgery        | 11",
        "Take 1 tab BID x 5 days, then 1 tab 1 hour before the procedure | 11",
        "Take 1 tab the night before surgery then 1 tab BID x 5 days     | 11",
        "Take 1 tab BID x 5 days, 1 tab the morning of surgery           | 0",
        "Take 1 tab BID x 5 days. 1 tab the morning of surgery           | 0",
        "Take 1 tab daily x 5 days, including the morning of surgery     | 5",
        "Take 1 tab daily x 7 days, first tab tonight                    | 7"})
    void shouldAddTheDoseToACourse_onlyWhenItIsJoined(String directions, int quantity) {
        assertThat(tablets(directions).suggestedQuantity()).isEqualTo(quantity);
    }

    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "Fleet enema: 1 PR the night before and 1 PR the morning of the procedure | ENEMA | 2",
        "1 sachet at 6 pm the day before, 2nd sachet 5 hours before colonoscopy   | POWDER | 2",
        "1st sachet at 6 pm the day before, 2nd sachet 5 hours before colonoscopy | POWDER | 2",
        "1 drop OU 5 minutes before surgery                       | OPHTHALMIC SOLUTION | 2",
        "1 patch behind the ear 4 hours before travel, change q72h x 9 days       | PATCH | 3"})
    void shouldCountTheUnits_ofOtherForms(String directions, String form, int quantity) {
        assertThat(SigParser.parse(directions, ProductContext.ofForm(form)).suggestedQuantity()).isEqualTo(quantity);
    }

    /** In {@code at 0, 2 and 6 months} the 2 is no hour of the day, and the 6 months are no course. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "1 mL IM at 0, 2 and 6 months                | 3",
        "1 mL IM at 0,2,6 months                     | 3",
        "1 mL IM (0, 2, 6 months)                    | 3",
        "1 mL IM at months 0, 1 and 6                | 3",
        "1 mL IM at 0 and 6-12 months                | 2",
        "1 mL IM at 2, 4, 6 and 18 months            | 4",
        "1 mL IM at 0, 7 and 21 days                 | 3",
        "1 mL IM now, then at 1 and 6 months         | 3",
        "1 mL IM today, in 1 month and in 6 months   | 3",
        "1 mL IM today, 2nd dose at 1 month, 3rd dose at 6 months | 3",
        "1 mL IM x 3 doses at 0, 2 and 6 months      | 3",
        "1 mL IM, 2 dose series 6 months apart       | 2",
        "0.5 mL IM at 0, 2 and 6 months              | 2"})
    void shouldCountEachDoseOfASeries_whenItsTimesAreListed(String directions, int quantity) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm("SUSPENSION"));

        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
        assertThat(answer.frequencyCode()).isEmpty();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 4 tabs at 0, 8, 24, 36, 48 and 60 hours | 24",
        "Take 1 tab at 8, 2 and 8 x 7 days            | 21",
        "Take 1 tab at 8,2,8 x 7 days                 | 21",
        "Take 1 tab at 8 and 20 hours x 7 days        | 14",
        "Take 1 tab at 8 and 8, 7 days                | 14",
        "Take 1 tab x 2 doses at 0, 1 and 6 months    | 0",
        "Take 1 tab at 6 weeks                        | 0",
        "Take 1 tab daily x 90 days, blood test at 2, 4 and 6 weeks | 90"})
    void shouldTellASeries_fromHoursAndOtherDates(String directions, int quantity) {
        assertThat(tablets(directions).suggestedQuantity()).isEqualTo(quantity);
    }

    private static ParsedSig tablets(String directions) {
        return SigParser.parse(directions, ProductContext.ofForm("TABLET"));
    }
}
