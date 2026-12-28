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

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link Schedule} and {@link Course}: how two statements about one dose combine, and how many
 * administrations a course holds.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Schedule: how often a dose is taken")
class ScheduleUnitTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({"le matin, MORNING", "le soir, EVENING"})
    void shouldKeepTheTimeOfDay_whenTheFrenchIntervalStartsWithADigit(String when, DayMoment.Part part) {
        Schedule schedule = read(when + " 1 jour sur 2");

        assertThat(schedule.moments()).containsExactly(part);
        assertThat(schedule.code()).isEqualTo("every 2 days");
        assertThat(schedule.administrations(ExactAmount.of(7))).hasToString("4");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "1/2 comprimé 1 jour sur 2 pendant 2 semaines                      | 4",
        "cordarone matin et soir 1 comprimé 1 jour sur 2 pendant 7 jours  | 8",
        "1 comprimé 2 fois par jour 1 jour sur 2 pendant 3 semaines        | 22",
        "1 comprimé 1 jour sur 2 pendant 2 semaines puis 1 comprimé "
                + "chaque jour pendant 2 semaines puis 2 comprimés chaque jour pendant 2 semaines "
                + "puis 3 comprimés chaque jour pendant 2 semaines          | 91"
    })
    void shouldCountOnlyTreatmentDays_whenFrenchDirectionsUseNumericAlternateDays(String text, int expected) {
        ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);

        assertThat(answer.suggestedQuantity()).isEqualTo(expected);
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "1 jour sur 2 pendant 1 semaine",
        "1 comprimé 1 jour sur 3 pendant 1 semaine",
        "1 comprimé le matin 1 soir sur 2 pendant 1 semaine",
        "1 comprimé 1 jour sur 2 sauf dimanche pendant 3 semaines",
        "1 comprimé 1 jour sur 2 à 3 semaines",
        "1 comprimé 1 jour sur 2-3 semaines",
        "prendre 2,1 jour sur 2 pendant 7 jours",
        "prendre 2/1 jour sur 2 pendant 7 jours",
        "ne pas prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone ne pas prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone arrêter 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone suspendre la prise de 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone contre-indiqué 1 comprimé 1 jour sur 2 pendant 7 jours",
        "si douleur prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone si aggravation prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone ne plus prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "éviter de prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone evitez de prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "jamais prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "interdit de prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone proscrit 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone interrompre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone arrêté 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone en cas de douleur prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "1 comprimé 1 jour sur 2 pendant 7 jours seulement si douleur",
        "1 comprimé 1 jour sur 2 pendant 7 jours si douleur",
        "1 tablet every other day for 7 days only if in pain",
        "1 tablet every other day for 7 days when in pain",
        "en cas d'angoisse prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "prise proscrite de 1 comprimé 1 jour sur 2 pendant 7 jours",
        "administration interdite de 1 comprimé 1 jour sur 2 pendant 7 jours",
        "non recommandé de prendre 1 comprimé 1 jour sur 2 pendant 7 jours"
    })
    void shouldWithholdAQuantity_whenTheFrenchIntervalIsUnclearOrDenied(String text) {
        ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isNotNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "1 jour sur 2 pendant 7 jours puis 2 comprimés par jour pendant 2 semaines",
        "1 jour sur 2 puis 1 comprimé le matin pendant 7 jours",
        "1 jour sur 2 puis 2 comprimés 1 jour sur 2 pendant 2 semaines",
        "1 jour sur 2 pendant 7 jours ou 2 comprimés par jour pendant 2 semaines",
        "Every other day for 7 days, 2 tablets daily for 14 days"
    })
    void shouldNotBorrowALaterDose_forAnIncompleteFirstStep(String text) {
        ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.STEP_INCOMPLETE);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "cordarone si besoin prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone en cas de besoin prendre 1 comprimé 1 jour sur 2 pendant 7 jours",
        "cordarone 1 comprimé 1 jour sur 2 pendant 7 jours si besoin"
    })
    void shouldKeepAnAsNeededLimit_whenTheProductNamePrecedesTheAlternateDayDose(String text) {
        ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);

        assertThat(answer.suggestedQuantity()).isEqualTo(4);
        assertThat(answer.prn()).isTrue();
        assertThat(answer.atMost()).isTrue();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1 tablet every other day for 7 days, if fever persists call the clinic",
        "1 tablet every other day for 7 days if uncertain call the clinic",
        "1 tablet every other day for 7 days stop if rash"
    })
    void shouldRetainAnAlternateDayCourse_whenAConditionDoesNotGovernTheDose(String text) {
        ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);

        assertThat(answer.suggestedQuantity()).isEqualTo(4);
    }

    @Test
    void shouldEnforceTheDailyMaximum_onEachAlternateTreatmentDay() {
        String text = "2 comprimés 1 jour sur 2 pendant 1 semaine maximum 1 comprimé par jour";
        ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
    }

    @ParameterizedTest(name = "{0} -> {1} drops")
    @CsvSource(delimiter = '|', value = {
        "on Mondays and Tuesdays for 10 days starting Monday   | 16",
        "on Mondays and Fridays for 11 days starting Monday    | 12",
        "on Tuesdays and Mondays for 10 days starting on Mon   | 16",
        "on weekends for 3 days starting Friday                | 8",
        "on weekdays for 10 days starting Monday               | 32",
        "on weekdays for 10 days starting Friday               | 24",
        "every Monday for 1 year starting Monday               | 212",
        "every Monday for 1 year starting Tuesday              | 208",
        "on Monday and Tuesday for 14 days                     | 16",
        "2 days on 5 days off for 10 days                      | 16",
        "every other day for 9 days                            | 20"
    })
    void shouldUseTheCalendar_forThePartialWeek(String words, int expected) {
        ParsedSig answer = SigParser.parse("1 drop OU BID " + words, ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(answer.suggestedQuantity()).isEqualTo(expected);
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "on Mondays and Tuesdays for 10 days",
        "on weekdays for 10 days starting Monday starting Friday",
        "on weekends for 1.5 days starting Sunday",
        "5 days per week for 10 days",
        "on Mondays and Tuesdays for 10 days, dispense 12 drops"
    })
    void shouldWithholdUnresolvedEyeSchedules_withoutBlockingSave(String words) {
        String text = "1 drop OU BID " + words;
        ParsedSig answer = SigParser.parse(text, ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.DAYS_OFF);
        assertThat(answer.suggestionSites()).isZero();
        assertThat(answer.saveBlocker()).isNull();
        ProductContext bottle = new ProductContext("OPHTHALMIC SOLUTION", "", "", "bottles", false, "");
        assertThat(SigParser.parse(text, bottle).saveBlocker()).isNull();
    }

    @Test
    void shouldWithholdAnUncertainCalendarCount_withoutBlockingTablets() {
        ParsedSig answer = SigParser.parse("Take 1 tab on Mon and Tue for 10 days", ProductContext.ofForm("TABLET"));

        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.DAYS_OFF);
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "1/2 tab on Mondays and Fridays for 11 days starting Monday                               | 2",
        "1 tab on Mon, Tue and Wed for 3 days starting Monday then 2 tabs on Thu and Fri for 2 days | 7",
        "1 tab Mon to Fri, 2 tabs Sat and Sun for 10 days starting Friday, max 2 tablets daily     | 14",
        "1 tab daily except 2 tablets every Monday for 8 weeks                                      | 64",
        "1 tab on Mondays and 2 tablets on all other days for 8 weeks                               | 104",
        "1 tab every Monday and 2 tablets the rest of the week for 8 weeks                         | 104",
        "1 tab once daily in the morning and once daily at night on Monday for 8 weeks             | 16",
        "1 tab in the morning and 2 at bedtime, on Mondays for 8 weeks                             | 24",
        "1 tab in the morning, at 2 pm and 8 pm on Mondays for 8 weeks                              | 24",
        "1 tab twice fortnightly for 8 weeks                                                       | 8",
        "1 tab on Mondays and Tuesdays for 10 days starting Monday, max 1 tab every 2 days         | 0",
        "1 tab every 2 weeks on Monday for 15 days starting Monday                                  | 0",
        "1 tab on Mon and Tue for 10 days. Check blood pressure starting Monday.                     | 0"
    })
    void shouldCountActualDays_forEachDoseAndLimit(String words, int expected) {
        ParsedSig answer = SigParser.parse(words, ProductContext.ofForm("TABLET"));
        assertThat(answer.suggestedQuantity()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} -> {1} tablets")
    @CsvSource(delimiter = '|', value = {
        "m-f give 2 tablets once daily for 14 days                     | 20",
        "M-f give 2 tablets once daily for 14 days                     | 20",
        "m/W/f give 2 tablets once daily for 14 days                   | 12",
        "m,w,f give 2 tablets once daily for 14 days                   | 12",
        "m w f give 2 tablets once daily for 14 days                   | 12",
        "m to f give 2 tablets once daily for 14 days                  | 20",
        "m-w-f give 2 tablets once daily for 14 days                   | 12",
        "T/th give 2 tablets once daily for 14 days                    | 8",
        "t th give 2 tablets once daily for 14 days                    | 8",
        "sa su give 2 tablets once daily for 14 days                   | 8",
        "Sa/su give 2 tablets once daily for 14 days                   | 8",
        "Give 2 tablets once daily for 14 days. m-f only               | 20",
        "Give 2 tablets once daily for 14 days. m-th only              | 16",
        "Give 2 tablets once daily for 14 days. m/w/f only             | 12",
        "Give 2 tablets once daily on w/f for 14 days                  | 8",
        "Give 2 tablets once daily on wed and f for 14 days            | 8",
        "Give 2 tablets once daily on tu, wed, th, sat, sun for 14 days | 20",
        "Give 2 tablets once daily on Wednesday, f for 14 days         | 8"
    })
    void shouldRespectWeekdayLists_beforeAndAfterTheDose(String text, int count) {
        ParsedSig answer = SigParser.parse(text, ProductContext.ofForm("TABLET"));

        assertThat(answer.suggestedQuantity()).isEqualTo(count);
        assertThat(answer.calendarDependent()).isTrue();
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "Give 1 tablet daily for 14 days. TuThSa only                   | TWO_READINGS",
        "Give 1 tablet daily for 14 days. TTS only                      | TWO_READINGS",
        "Give 1 tablet daily for 14 days. QMWF                          | TWO_READINGS",
        "Take 1 T, Th, Sa for 2 weeks                                   | TWO_READINGS",
        "m-w give 2 tablets once daily for 14 days                      | TWO_READINGS",
        "T-Th give 2 tablets once daily for 14 days                     | TWO_READINGS",
        "w/f give 2 tablets once daily for 14 days                      | TWO_READINGS",
        "Give 2 tablets once daily w/m for 14 days                      | TWO_READINGS",
        "Give 2 tablets once daily on f for 14 days                     | TWO_READINGS",
        "Give 2 tablets once daily for 14 days. S only                  | UNREAD_TEXT",
        "Give 2 tablets once daily for 14 days. m-s only                | TWO_READINGS",
        "Give 2 tablets once daily for 14 days. Only F                  | TWO_READINGS",
        "Give 2 tablets once daily for 14 days. F and S only            | TWO_READINGS",
        "Give 2 tablets once daily for 14 days. m,w,f,s                 | UNREAD_TEXT",
        "Give 2 tablets once daily for 14 days, not on w                | TWO_READINGS",
        "Give 1 tablet on T/Th w/f for 14 days                          | TWO_READINGS",
        "Give 1 tablet on T/Th w/m for 14 days                          | TWO_READINGS",
        "Give 1 tablet Mon, w/f for 14 days                             | TWO_READINGS",
        "Give 1 tablet T/Th/Sa w/f for 14 days                         | TWO_READINGS",
        "Take 1 T/Th for 14 days                                        | UNREAD_TEXT",
        "Take 1 T/Th/Sa for 2 weeks                                     | TWO_READINGS",
        "Take 1 T/R/Sa for 2 weeks                                      | TWO_READINGS",
        "Take 1 t/th/sat for 2 weeks                                    | TWO_READINGS",
        "Give 2 tablets once daily for 14 days. r/f                     | TWO_READINGS",
        "Give 2 tablets once daily for 14 days. w f                     | TWO_READINGS",
        "Give 2 tablets once daily for 14 days. w/s                     | TWO_READINGS",
        "Give 2 tablets once daily for 14 days. s/m only                | UNREAD_TEXT",
        "Give 2 tablets once daily for 14 days. W/F only                | TWO_READINGS",
        "Give 2 tablets once daily for 14 days. t-th only               | TWO_READINGS",
        "Give 2 tablets once daily on M-W for 14 days                   | TWO_READINGS",
        "Give 2 tablets once daily for 14 days. S/S only                | UNREAD_TEXT",
        "Give 15 mg twice daily and on Fridays 15 mg for 14 days        | TWO_READINGS",
        "Give 15 mg twice daily, on Fridays give 15 mg for 14 days      | TWO_READINGS",
        "Give 15 mg twice daily and on Fridays, give 15 mg for 14 days  | TWO_READINGS",
        "Give 15 mg twice daily. On Fridays 15 mg for 14 days           | TWO_READINGS",
        "Give 15 mg twice daily on Fridays 15 mg for 14 days            | TWO_READINGS",
        "Give 15 mg twice daily on Fridays, 15 mg for 14 days           | TWO_READINGS",
        "Give 1 tablet twice daily and on Fridays 15 mg for 14 days     | TWO_READINGS"
    })
    void shouldWithholdTheFrequency_whenTheWeekdayOrItsDoseIsUnclear(String text, NoQuantityReason reason) {
        ProductContext tablets = new ProductContext("TABLET", "15 mg", "", "", false, "");
        ParsedSig answer = SigParser.parse(text, tablets);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(reason);
        assertThat(answer.frequencyCode()).isEmpty();
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest(name = "{0} -> {1} tablets")
    @CsvSource(delimiter = '|', value = {
        "Give 15 mg twice daily on Fridays for 2 weeks                      | 4",
        "Give 15 mg twice daily on Fridays (15 mg) for 2 weeks              | 4",
        "Give 15 mg twice daily on Tuesdays, 15 mg on Fridays for 2 weeks  | 6",
        "Give 1 t Monday, Wednesday, Friday for 2 weeks                     | 6",
        "Give 1 t, Monday, Wednesday, Friday for 2 weeks                    | 6",
        "Give 1 t, M/W/F for 2 weeks                                       | 6",
        "Take 2 t/w for 2 weeks                                            | 4",
        "Take 2 t/Wed for 2 weeks                                          | 4",
        "Take 1 tablet T/Th for 14 days                                     | 4",
        "Give 1 tablet daily for 14 days. Avoid exposure to sun            | 14",
        "Give 1 tablet daily for 14 days. Avoid sun exposure                | 14",
        "Give 1 tablet daily for 1 w, Monday only                           | 1",
        "Give 1 tablet daily w/ food for 2 weeks                            | 14",
        "Give 15 mg M-F twice daily and 15 mg on Saturdays for 2 weeks      | 22",
        "Give 15 mg twice daily for 2 weeks. Monitor for S/S of infection   | 28"
    })
    void shouldKeepExplicitSchedules_andStrengthRestatements(String text, int count) {
        ProductContext tablets = new ProductContext("TABLET", "15 mg", "", "", false, "");
        ParsedSig answer = SigParser.parse(text, tablets);

        assertThat(answer.suggestedQuantity()).isEqualTo(count);
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"Sat/Sun", "sa/su", "Saturday and Sunday", "Sat or Sun", "Sat to Sun", "Sat through Sun",
            "Sat thru Sun"})
    void shouldWithholdWhenAWeekendIsExcluded_inASeparateSentence(String days) {
        ParsedSig answer = SigParser.parse("Give 1 tablet daily for 14 days. Do not take on " + days,
                ProductContext.ofForm("TABLET"));

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.UNREAD_TEXT);
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest(name = "{0} -> {1} tablets")
    @CsvSource(delimiter = '|', value = {
        "every other Monday                                             | 4  | Q2Week",
        "every other Monday and every other Wednesday                   | 8  | 2 days weekly alternate weeks",
        "every second Tuesday and every 2nd Thursday                    | 8  | 2 days weekly alternate weeks",
        "every other Mon, every other Wed and every other Fri           | 12 | 3 days weekly alternate weeks",
        "every other Monday and 1 tablet every other Wednesday          | 8  | 2 days weekly alternate weeks",
        "every other Monday and 1 tablet every Wednesday                | 12 | ''",
        "every other Monday and 2 tablets every other Wednesday         | 12 | ''"
    })
    void shouldKeepDistinctWeekdays_whenCountingAlternateWeeks(String schedule, int count, String code) {
        ParsedSig answer = SigParser.parse("Take 1 tablet " + schedule + " for 8 weeks",
                ProductContext.ofForm("TABLET"));

        assertThat(answer.suggestedQuantityText()).isEqualTo(Integer.toString(count));
        assertThat(answer.frequencyCode()).isEqualTo(code);
        assertThat(answer.calendarDependent()).isTrue();
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "every other Monday and every other Wednesday for 7 weeks                   | DAYS_OFF",
        "every other Monday and Wednesday for 8 weeks                               | TWO_READINGS",
        "every other Monday every other Wednesday for 8 weeks                       | TWO_READINGS",
        "every other Monday each week for 8 weeks                                   | TWO_READINGS",
        "every other Monday or every other Wednesday for 8 weeks                    | TWO_READINGS",
        "every other Monday and every other Monday for 8 weeks                      | TWO_READINGS",
        "every other Monday and every other Wednesday weekly for 8 weeks            | TWO_READINGS",
        "every other Monday and every other Wednesday for 8 weeks, max 1 tab weekly | OVER_MAXIMUM",
        "every other Monday and every other Wednesday for 8 weeks. Dispense 4 tabs  | DISPENSED_DIFFERS",
        "every other Monday for 8 weeks, hold the next dose                         | MAY_CHANGE",
        "every other Monday for 8 weeks. Hold the next dose.                        | MAY_CHANGE",
        "every other Monday and 2 tablets the rest of the week for 8 weeks          | TWO_READINGS",
        "weekly and 2 tablets on all other days for 8 weeks                         | TWO_READINGS",
        "daily for 8 weeks, skip every other Monday                                 | TWO_READINGS",
        "daily except 2 tablets every other Monday for 8 weeks                      | TWO_READINGS",
        "every other Monday and 2 tablets on all other days for 8 weeks             | TWO_READINGS"
    })
    void shouldWithholdTheCount_whenAlternateWeekPatternsCannotBeReconciled(String words, NoQuantityReason reason) {
        ParsedSig answer = SigParser.parse("Take 1 tablet " + words, ProductContext.ofForm("TABLET"));

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(reason);
    }

    @Test
    void shouldRejectUnsupportedUnions_whenAddingNamedWeekdays() {
        Schedule monday = read("every other Monday");
        Schedule wednesday = read("every other Wednesday");
        assertThat(ScheduleCombiner.and(monday, monday)).isNull();
        assertThat(ScheduleCombiner.and(monday, read("every Wednesday"))).isNull();
        assertThat(ScheduleCombiner.and(ScheduleCombiner.with(monday, read("BID")), wednesday)).isNull();
        assertThat(ScheduleCombiner.and(monday, ScheduleCombiner.with(wednesday, read("BID")))).isNull();
        assertThat(ScheduleCombiner.and(read("every 3 weeks on Monday"), read("every 3 weeks on Wednesday"))).isNull();
    }

    @Test
    void shouldWithholdRepeatedOrConflictingTimes_whenTheyCannotBeAdded() {
        ProductContext tablet = ProductContext.ofForm("TABLET");
        assertThat(SigParser.parse("Take 1 tablet now and stat", tablet).noQuantityReason())
                .isEqualTo(NoQuantityReason.MAY_CHANGE);
        assertThat(SigParser.parse("Take 1 tablet at 8 am and 1 at 8 pm, TID for 8 weeks", tablet)
                .noQuantityReason()).isEqualTo(NoQuantityReason.TWO_READINGS);
        assertThat(SigParser.parse("Take 1 tablet in the morning, at 9 am and 3 pm for 8 weeks", tablet)
                .noQuantityReason()).isEqualTo(NoQuantityReason.TWO_READINGS);
    }

    @Test
    void shouldShareTheStartAcrossBothEyes_whenTheCoursesRunTogether() {
        String words = "Instill 1 drop in right eye on Mondays and Tuesdays for 10 days "
                + "and 1 drop in left eye on Wednesdays and Thursdays for 11 days starting Monday";
        ParsedSig answer = SigParser.parse(words, ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(answer.suggestedQuantity()).isEqualTo(8);
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"maximum 3 drops daily, OVER_MAXIMUM", "dispense 12 drops, DISPENSED_DIFFERS"})
    void shouldCompareWrittenCountsWithActualUse_onTheEligibleDays(String qualifier, NoQuantityReason reason) {
        String words = "1 drop OU BID on Mon and Tue for 10 days starting Monday, " + qualifier;
        ParsedSig answer = SigParser.parse(words, ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.noQuantityReason()).isEqualTo(reason);
        assertThat(answer.saveBlocker()).isEqualTo(SigClarification.COURSE);
    }

    /** A schedule that is said twice is compared, never added up. */
    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "BID              | in the morning and evening | BID",
        "BID              | at 8 am and 8 pm           | BID",
        "BID              | at bedtime                 | BID",
        "daily            | at bedtime                 | OD",
        "every 6 hours    | four times daily           | Q6H",
        "in the morning   | at bedtime                 | BID",
        "every other day  | at bedtime                 | every 2 days",
        "every other day  | every 48 hours             | every 2 days",
        "3 times a week   | on Mon, Wed and Fri        | 3 days weekly",
        "weekly           | on Sunday                  | Q1Week",
        "every 2 weeks    | on Monday                  | Q2Week"
    })
    void shouldKeepOneSchedule_whenItIsSaidTwice(String first, String second, String code) {
        assertThat(ScheduleCombiner.with(read(first), read(second)).code()).isEqualTo(code);
    }

    @ParameterizedTest(name = "{0}, {1} -> {2}, {3} in 28 days")
    @CsvSource(delimiter = '|', value = {
        "BID    | on Mon, Wed and Fri    | BID 3 days weekly   | 24",
        "TID    | 5 days per week        | TID 5 days weekly   | 60",
        "BID    | every other day        | BID every 2 days    | 28",
        "BID    | every other week       | BID alternate weeks | 28",
        "BID    | 21 days on, 7 days off | BID 21 days of 28   | 42",
        "daily  | 21 days on, 7 days off | 21 days of 28       | 21",
        "weekly | 3 weeks on, 1 week off | Q1Week 21 days of 28 | 3"
    })
    void shouldMultiplyTheTimesADay_byTheDaysTheyApplyTo(String often, String days, String code, String inFourWeeks) {
        Schedule both = ScheduleCombiner.with(read(often), read(days));

        assertThat(both.code()).isEqualTo(code);
        assertThat(both.administrations(ExactAmount.of(28))).hasToString(inFourWeeks);
        assertThat(ScheduleCombiner.with(read(days), read(often))).as("in the other order").isEqualTo(both);
    }

    @ParameterizedTest(name = "{0}, {1}")
    @CsvSource(delimiter = '|', value = {
        "BID            | TID",
        "BID            | every 6 hours",
        "BID            | weekly",
        "daily          | every 3 days",
        "every 3 days   | TID",
        "BID            | at 8 am, noon and 8 pm",
        "5 days a week  | 3 days a week",
        "twice weekly   | on Monday",
        "every 5 minutes | BID"
    })
    void shouldFindAContradiction_whenTwoStatementsDiffer(String first, String second) {
        assertThat(ScheduleCombiner.with(read(first), read(second))).isNull();
        assertThat(ScheduleCombiner.with(read(second), read(first))).as("in the other order").isNull();
    }

    /** What is said after days and times a day is compared with the part it speaks about. */
    @Test
    void shouldCompareEachPart_whenAScheduleInTwoPartsIsRepeated() {
        Schedule both = ScheduleCombiner.with(read("BID"), read("on Mon, Wed and Fri"));

        assertThat(ScheduleCombiner.with(both, read("at 8 am and 8 pm")).administrations(ExactAmount.of(7)))
                .hasToString("6");
        assertThat(ScheduleCombiner.with(both, read("BID"))).isEqualTo(both);
        assertThat(ScheduleCombiner.with(both, read("on Mon, Wed and Fri"))).isEqualTo(both);
        assertThat(ScheduleCombiner.with(both, read("TID"))).isNull();
        assertThat(ScheduleCombiner.with(both, read("on Tue and Thu"))).isNull();
    }

    /** Intervals count each dose that falls within the course. */
    @ParameterizedTest(name = "{0} for {1} days -> {2}")
    @CsvSource(delimiter = '|', value = {
        "BID                    | 7   | 14",
        "BID                    | 1.5 | 3",
        "TID                    | 1.5 | 4.5",
        "every 8 hours          | 1.5 | 5",
        "every 36 hours         | 7   | 5",
        "every 72 hours         | 30  | 10",
        "every other day        | 7   | 4",
        "weekly                 | 28  | 4",
        "weekly                 | 30  | 5",
        "twice weekly           | 10  | 3",
        "every other week       | 28  | 2",
        "every 28 days          | 84  | 3",
        "21 days on, 7 days off | 84  | 63",
        "21 days on, 7 days off | 30  | 23",
        "5 days per month       | 90  | 15"
    })
    void shouldCountAdministrations_inACourseOfDays(String schedule, String days, String expected) {
        assertThat(Course.of(ExactAmount.parse(days), 1).administrations(read(schedule))
                .sameValue(ExactAmount.parse(expected))).isTrue();
    }

    @ParameterizedTest(name = "{0} for {1} x {2} days -> {3}")
    @CsvSource(delimiter = '|', value = {
        "monthly       | 1  | 365 | 12",
        "weekly        | 1  | 365 | 52",
        "every 4 weeks | 1  | 365 | 13",
        "monthly       | 31 | 1   | 1",
        "monthly       | 92 | 1   | 3",
        "every 3 months | 1 | 365 | 4"
    })
    void shouldCountWholeMonthsAndWeeks_inAYear(String schedule, int amount, int unitDays, String expected) {
        assertThat(Course.of(ExactAmount.of(amount), unitDays).administrations(read(schedule))).hasToString(expected);
    }

    @Test
    void shouldAddTheTimesOfTwoDoses_onlyWhenNoneIsNamedTwice() {
        assertThat(ScheduleCombiner.and(read("at 8 am"), read("at 8 pm")).code()).isEqualTo("BID");
        assertThat(ScheduleCombiner.and(read("on Monday"), read("on Thursday")).code()).isEqualTo("2 days weekly");
        assertThat(ScheduleCombiner.and(read("at bedtime"), read("at bedtime"))).isNull();
        assertThat(ScheduleCombiner.and(read("BID"), read("at bedtime"))).isNull();
    }

    @Test
    void shouldCompareRates_whateverTheirPeriod() {
        assertThat(read("every 12 hours").sameRate(read("BID"))).isTrue();
        assertThat(read("every 84 hours").sameRate(read("twice weekly"))).isTrue();
        assertThat(read("every 3 days").sameRate(read("twice weekly"))).isFalse();
    }

    @Test
    void shouldDefensivelyCopyNumberedBitSet_onConstructionAndAccess() {
        java.util.BitSet source = new java.util.BitSet();
        source.set(0);
        source.set(7);
        source.set(14);
        Schedule schedule = Schedule.cycle(3, 28).onDays(source);
        int originalHash = schedule.hashCode();

        // Mutating the caller's input BitSet must not affect the Schedule record.
        source.set(20);
        assertThat(schedule.numbered().get(20)).isFalse();
        assertThat(schedule.numbered().cardinality()).isEqualTo(3);
        assertThat(schedule.hashCode()).isEqualTo(originalHash);

        // Mutating the returned BitSet must likewise leave the Schedule record unchanged.
        java.util.BitSet exposed = schedule.numbered();
        exposed.clear(0);
        assertThat(schedule.numbered().get(0)).isTrue();
        assertThat(schedule.hashCode()).isEqualTo(originalHash);
        assertThat(Schedule.rate(1, 1).numbered()).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "every 30 days for 31 days  | 2  | every 30 days",
        "q30d x 31 days             | 2  | every 30 days",
        "every 30 days for 365 days | 13 | every 30 days",
        "every 90 days for 91 days  | 2  | every 90 days",
        "every 30 days for 1 year   | 13 | every 30 days",
        "monthly for 31 days        | 1  | Q1Month",
        "monthly for 365 days       | 12 | Q1Month",
        "every 7 days for 1 year    | 53 | Q1Week",
        "weekly for 1 year          | 52 | Q1Week"
    })
    void shouldDistinguishFixedIntervalsFromCalendarPeriods(String text, int expected, String frequency) {
        ParsedSig answer = SigParser.parse("Take 1 tablet " + text, ProductContext.ofForm("TABLET"));

        assertThat(answer.suggestedQuantity()).isEqualTo(expected);
        assertThat(answer.frequencyCode()).isEqualTo(frequency);
    }

    @Test
    void shouldUseExactGregorianMonthBounds_forCalendarLengths() {
        assertThat(Course.of(ExactAmount.of(2), 30).days()).isEqualTo(ExactAmount.of(60));
        // Exact Gregorian consecutive-month maxima: 2 months <= 62d, 3 months <= 92d, 12 months <= 366d.
        assertThat(SigParser.parse("Take 1 tab monthly x 62 days", ProductContext.ofForm("TABLET"))
                .suggestedQuantity()).isEqualTo(2);
        assertThat(SigParser.parse("Take 1 tab monthly x 63 days", ProductContext.ofForm("TABLET"))
                .suggestedQuantity()).isEqualTo(3);
        assertThat(SigParser.parse("Take 1 tab monthly x 92 days", ProductContext.ofForm("TABLET"))
                .suggestedQuantity()).isEqualTo(3);
        assertThat(SigParser.parse("Take 1 tab monthly x 93 days", ProductContext.ofForm("TABLET"))
                .suggestedQuantity()).isEqualTo(4);
        assertThat(SigParser.parse("Take 1 tab monthly x 366 days", ProductContext.ofForm("TABLET"))
                .suggestedQuantity()).isEqualTo(12);
        assertThat(SigParser.parse("Take 1 tab monthly x 367 days", ProductContext.ofForm("TABLET"))
                .suggestedQuantity()).isEqualTo(13);
    }

    @Test
    void shouldExcludeFromOdFromEquality_andPropagateThroughTransforms() {
        Schedule plain = Schedule.rate(1, 1);
        Schedule fromOd = plain.withFromOd();
        assertThat(fromOd).isEqualTo(plain);
        assertThat(fromOd.hashCode()).isEqualTo(plain.hashCode());
        assertThat(fromOd.fromOd()).isTrue();
        assertThat(fromOd.named("QD").fromOd()).isTrue();
        assertThat(fromOd.doubted(SigDoubt.TIMES_UNCLEAR).fromOd()).isTrue();
        assertThat(fromOd.onDays(new java.util.BitSet()).fromOd()).isTrue();
        Schedule combined = ScheduleCombiner.with(fromOd, Schedule.at(Set.of(DayMoment.Part.MORNING)));
        assertThat(combined).isNotNull();
        assertThat(combined.fromOd()).isTrue();
        assertThat(combined.atItsTime().fromOd()).isTrue();
    }

    @Test
    void shouldPreserveDoubtsAcrossCombination_andEnforceTimetableAndRateBounds() {
        // ScheduleCombiner.with preserves doubts from either input across all branches.
        Schedule doubtedRate = Schedule.rate(1, 1).doubted(SigDoubt.IMPLAUSIBLE_RATE);
        Schedule combinedWith = ScheduleCombiner.with(doubtedRate, Schedule.at(Set.of(DayMoment.Part.MORNING)));
        assertThat(combinedWith).isNotNull();
        assertThat(combinedWith.doubt()).isEqualTo(SigDoubt.IMPLAUSIBLE_RATE);

        Schedule doubtedDay = Schedule.daysAWeek(8);
        assertThat(doubtedDay.times()).isEqualTo(7);
        assertThat(doubtedDay.doubt()).isEqualTo(SigDoubt.SCHEDULES_DIFFER);
        Schedule combinedDay = ScheduleCombiner.with(doubtedDay, Schedule.rate(2, 1));
        assertThat(combinedDay).isNotNull();
        assertThat(combinedDay.doubt()).isEqualTo(SigDoubt.SCHEDULES_DIFFER);

        Schedule zeroDay = Schedule.daysAWeek(0);
        assertThat(zeroDay.times()).isEqualTo(1);
        assertThat(zeroDay.doubt()).isEqualTo(SigDoubt.SCHEDULES_DIFFER);

        // ScheduleCombiner.and preserves doubts from either input.
        Schedule doubtedAm = Schedule.at(Set.of(DayMoment.Part.MORNING)).doubted(SigDoubt.TIMES_UNCLEAR);
        Schedule combinedAnd = ScheduleCombiner.and(doubtedAm, Schedule.at(Set.of(DayMoment.Part.EVENING)));
        assertThat(combinedAnd).isNotNull();
        assertThat(combinedAnd.doubt()).isEqualTo(SigDoubt.TIMES_UNCLEAR);

        // Timetable rejects invalid invariants and guards nested multiplication against int overflow.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new Timetable(java.util.List.of(), Set.of(), 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new Timetable(java.util.List.of(), Set.of(), -1, 7))
                .isInstanceOf(IllegalArgumentException.class);
        Timetable outer = new Timetable(java.util.List.of(), Set.of(), 5, 7);
        Timetable hugeInner = Timetable.one(new int[] {1_000_000_000});
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> outer.nested(hugeInner))
                .isInstanceOf(ArithmeticException.class);

        // Huge countInHours rate combined with weekly pattern fails closed quickly without overflow or hang.
        ParsedSig hugeRate = SigParser.parse("Take 1 tab 1000000000 in 1 day 5 days a week x 7 days",
                ProductContext.ofForm("TABLET"));
        assertThat(hugeRate.suggestedQuantity()).isZero();
        assertThat(hugeRate.noQuantityReason()).isEqualTo(NoQuantityReason.IMPLAUSIBLE);
    }

    private static Schedule read(String words) {
        return SigPhraseParser.parse(SigLexer.tokenize("1 tab " + words), ProductForm.of("TABLET")).stream()
                .filter(Schedule.class::isInstance).map(Schedule.class::cast)
                .reduce(ScheduleCombiner::with).orElseThrow();
    }
}
