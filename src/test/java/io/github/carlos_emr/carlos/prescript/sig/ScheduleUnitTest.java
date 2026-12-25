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
        "1 tab on Mondays and Tuesdays for 10 days starting Monday, max 1 tab every 2 days         | 0",
        "1 tab every 2 weeks on Monday for 15 days starting Monday                                  | 0",
        "1 tab on Mon and Tue for 10 days. Check blood pressure starting Monday.                     | 0"
    })
    void shouldCountActualDays_forEachDoseAndLimit(String words, int expected) {
        ParsedSig answer = SigParser.parse(words, ProductContext.ofForm("TABLET"));
        assertThat(answer.suggestedQuantity()).isEqualTo(expected);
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
