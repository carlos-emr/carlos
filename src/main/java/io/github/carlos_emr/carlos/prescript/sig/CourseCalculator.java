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


import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Adds up what a direction comes to: every dose, at every place, on every day of every step.
 *
 * @since 2026-12-22
 */
final class CourseCalculator {

    /**
     * What a direction comes to.
     *
     * @param amount   ExactAmount units of the product, as far as they are known
     * @param days     ExactAmount length of the whole course in days, as far as it is known
     * @param complete boolean whether every step has a dose, a schedule and a length
     * @param steps    List of ExactAmount what each step comes to; empty when a part is missing
     */
    record Total(ExactAmount amount, ExactAmount days, boolean complete, List<ExactAmount> steps) {
    }

    /** Ten years: a longer course is a typing mistake. */
    private static final ExactAmount LONGEST_COURSE = ExactAmount.of(3660);
    private static final int MONTH = 30;
    private static final int FOUR_WEEKS = 28;

    private final SigReading reading;
    private final ProductDoseResolver product;
    private final MaximumDoseValidator maximums;
    private final Consumer<SigDoubt> doubts;

    /**
     * Prepares the sum of one direction.
     *
     * @param reading SigReading the direction
     * @param product ProductDoseResolver turns a dose into units of the product
     * @param doubts  Consumer of SigDoubt receives what stands in the way of a quantity
     */
    CourseCalculator(SigReading reading, ProductDoseResolver product, Consumer<SigDoubt> doubts) {
        this.reading = reading;
        this.product = product;
        this.maximums = new MaximumDoseValidator(product);
        this.doubts = doubts;
    }

    /**
     * Adds up the direction.
     *
     * @return Total what it comes to
     */
    Total total() {
        ExactAmount amount = ExactAmount.ZERO;
        ExactAmount days = ExactAmount.ZERO;
        ExactAmount start = ExactAmount.ZERO;
        boolean complete = true;
        List<ExactAmount> each = new ArrayList<>();
        List<Integer> offsets = new ArrayList<>();
        DayOfWeek firstDay = null;
        for (SigReading.Step step : reading.steps()) {
            start = step.alongside() ? start : days;
            int offset = start.wholeValue();
            offsets.add(offset);
            if (step.startDay() != null) {
                DayOfWeek implied = step.startDay().minus(offset);
                if (offset < 0 || firstDay != null && firstDay != implied) {
                    doubts.accept(SigDoubt.CALENDAR_UNRESOLVED);
                }
                firstDay = implied;
            }
            ExactAmount length = lengthOf(step);
            ExactAmount end = length == null ? start : start.plus(length);
            days = end.isAbove(days) ? end : days;
        }
        // A weekday on either of two parallel steps gives the start of both.
        for (int i = 0; i < reading.steps().size(); i++) {
            int offset = offsets.get(i);
            DayOfWeek first = firstDay == null || offset < 0 ? null : firstDay.plus(offset);
            ExactAmount taken = amountOf(reading.steps().get(i), first);
            complete &= taken != null;
            each.add(taken);
            amount = taken == null ? amount : amount.plus(taken);
        }
        boolean counted = reading.steps().stream().flatMap(step -> step.doses().stream())
                .anyMatch(dose -> dose.dose() != null);                            // not "apply BID x 7 d then daily"
        if (reading.steps().size() > 1 && counted
                && !reading.steps().stream().allMatch(CourseCalculator::isWrittenInFull)) {
            doubts.accept(isOnlyTheLastStepOpen() ? SigDoubt.LAST_STEP_OPEN : SigDoubt.STEP_INCOMPLETE);
        }
        if (reading.steps().stream().anyMatch(CourseCalculator::endsBeforeSecondDose)) {
            doubts.accept(SigDoubt.COURSE_TOO_SHORT);
        }
        if (reading.steps().stream().anyMatch(CourseCalculator::endsWithinCycle)) {
            doubts.accept(SigDoubt.DAYS_OF_A_PERIOD);
        }
        if (days.isAbove(LONGEST_COURSE)) {
            doubts.accept(SigDoubt.COURSE_TOO_LONG);
        }
        if (!isInOneUnit()) {
            doubts.accept(SigDoubt.UNITS_DIFFER);
        }
        return new Total(repeated(amount), days, complete, complete ? List.copyOf(each) : List.of());
    }

    /** {@code 1 tab daily x 7 days then 1 tab BID}: nothing is missing but how long the last step goes on. */
    private boolean isOnlyTheLastStepOpen() {
        SigReading.Step last = reading.steps().getLast();
        List<SigReading.Step> before = reading.steps().subList(0, reading.steps().size() - 1);
        return !last.alongside() && last.course() == null && last.doseCount() == 0 && !last.doses().isEmpty()
                && last.doses().stream().allMatch(dose -> dose.dose() != null && dose.schedule() != null)
                && before.stream().allMatch(CourseCalculator::isWrittenInFull);
    }

    /** Whether every dose is counted in the same unit, so that one number can stand for them all. */
    private boolean isInOneUnit() {
        List<DoseUnit> units = reading.steps().stream().flatMap(step -> step.doses().stream())
                .filter(dose -> dose.dose() != null).map(dose -> dose.dose().unit()).distinct().toList();
        return units.stream().allMatch(unit -> units.stream().allMatch(unit::addsUpWith));
    }

    /** {@code x 3 cycles}, {@code repeat in 7 days}. */
    private ExactAmount repeated(ExactAmount once) {
        ExactAmount amount = reading.cycles() > 0 ? once.times(reading.cycles()) : once;
        if (!reading.again()) {
            if (reading.daysOff() > 0 && reading.cycles() == 0) {
                doubts.accept(SigDoubt.DAYS_OFF);
            }
            return amount;
        }
        SigReading.Step only = reading.steps().getFirst();
        SigReading.TimedDose dose = reading.firstDose();
        boolean single = reading.steps().size() == 1 && only.doses().size() == 1 && only.course() == null
                && dose.schedule() != null && dose.schedule().isOnce();
        if (!single) {
            doubts.accept(SigDoubt.MAY_REPEAT);
        }
        return amount.times(2);
    }

    // ---- one step

    /** {@code every 2 weeks x 7 days}. */
    private static boolean endsBeforeSecondDose(SigReading.Step step) {
        return step.course() != null && step.doseCount() == 0 && step.doses().stream()
                .anyMatch(dose -> dose.schedule() != null && dose.schedule().isLongerThan(step.course().days()));
    }

    /** {@code 21 days on, 7 days off x 3 months}: three cycles, or 90 days with a part of a fourth. */
    private static boolean endsWithinCycle(SigReading.Step step) {
        Course course = step.course();
        if (course == null || course.unitDays() != MONTH) {
            return false;
        }
        Course ofFourWeeks = Course.of(course.amount(), FOUR_WEEKS);
        return step.doses().stream().map(SigReading.TimedDose::schedule)
                .anyMatch(schedule -> schedule != null && schedule.isCycleOfWeeks() && !schedule.calendarDependent()
                        && !course.administrations(schedule).sameValue(ofFourWeeks.administrations(schedule)));
    }

    /** Whether a step has every part, even when the strength of the product is not known. */
    private static boolean isWrittenInFull(SigReading.Step step) {
        boolean counted = step.course() == null && step.doseCount() > 0;
        return !step.doses().isEmpty() && step.doses().stream()
                .allMatch(dose -> dose.dose() != null && (counted
                        || dose.schedule() != null && !dose.schedule().isEveryFewMinutes()
                        && (dose.schedule().isOnce() || step.course() != null)));
    }

    /** What a step comes to, or {@code null} when a part of it is missing. */
    private ExactAmount amountOf(SigReading.Step step, DayOfWeek first) {
        List<UnitCount> units = new ArrayList<>();
        ExactAmount sum = ExactAmount.ZERO;
        boolean complete = !step.doses().isEmpty();
        boolean limited = reading.asNeeded() || reading.onOccasion();
        ExactAmount most = complete && limited ? maximums.most(step, reading.maxima()) : null;
        for (SigReading.TimedDose dose : step.doses()) {
            UnitCount one = product.resolve(dose.dose());
            ExactAmount times = administrations(step, dose.schedule(), first);
            if (step.course() != null && dose.schedule() != null && dose.schedule().calendarDependent()) {
                if (times == null || times.isZero() || reading.cycles() > 1
                        || step.doseCount() > 0 && !times.sameValue(ExactAmount.of(step.doseCount()))) {
                    doubts.accept(SigDoubt.CALENDAR_UNRESOLVED);
                }
            }
            // a written count is what the prescriber wants handed out, so nothing is worked out from the maximum
            boolean open = most != null && reading.dispensed() != null;
            units.add(one);
            if (one == null || open || most == null && times == null) {
                complete = false;
            } else {
                sum = most != null ? most : sum.plus(one.max().times(placesOf(dose)).times(times));
            }
            if (one != null && isUnclearNumber(step, dose, one)) {
                doubts.accept(SigDoubt.LENGTH_OPEN);                               // "2 tabs daily x 30"
            }
        }
        if (step.doseCount() > 0 && step.doses().size() > 1) {
            doubts.accept(SigDoubt.TWO_DOSES);
        }
        for (SigPhrase.Maximum maximum : most == null ? reading.maxima() : List.<SigPhrase.Maximum>of()) {
            SigDoubt excess = maximums.check(step, units, maximum, first);
            if (excess != null) {
                doubts.accept(excess);
            }
            ExactAmount allowed = excess == SigDoubt.OVER_MAXIMUM && complete && reading.asNeeded()
                    ? maximums.upTo(step, maximum) : null;
            sum = allowed == null ? sum : allowed;
        }
        return complete ? sum : null;
    }

    /** {@code daily x 30} is 30 days or 30 tablets, which is the same only for one tablet a day. */
    private static boolean isUnclearNumber(SigReading.Step step, SigReading.TimedDose dose, UnitCount one) {
        boolean number = step.course() != null && step.course().counted() == Course.Counted.DAYS_OR_UNITS;
        boolean oneADay = step.doses().size() == 1 && one.min().sameValue(ExactAmount.ONE)
                && one.max().sameValue(ExactAmount.ONE) && (dose.site() == null || dose.site().places() == 1);
        return number && !oneADay;
    }

    private int placesOf(SigReading.TimedDose dose) {
        if (dose.site() == null || dose.wholeDose()) {
            return 1;
        }
        if (dose.site().places() == Site.UNKNOWN) {
            doubts.accept(SigDoubt.SITES_UNKNOWN);
            return 1;
        }
        return dose.site().places();
    }

    private static ExactAmount administrations(SigReading.Step step, Schedule schedule, DayOfWeek first) {
        if (step.course() == null && step.doseCount() > 0) {
            return ExactAmount.of(step.doseCount());
        }
        if (schedule == null || schedule.isEveryFewMinutes()) {
            return null;
        }
        if (schedule.isOnce()) {
            return ExactAmount.ONE;
        }
        return step.course() == null ? null : step.course().administrations(schedule, first);
    }

    private static ExactAmount lengthOf(SigReading.Step step) {
        if (step.course() != null) {
            return step.course().days();
        }
        Schedule schedule = step.doses().size() == 1 ? step.doses().getFirst().schedule() : null;
        if (schedule != null && schedule.isOnce()) {
            return ExactAmount.of(schedule.days());
        }
        return schedule != null && schedule.isEveryFewMinutes() && step.doseCount() > 0 ? ExactAmount.ONE : null;
    }
}
