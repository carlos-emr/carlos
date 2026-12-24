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
import java.util.Objects;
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
        if (complete && reading.steps().size() > 1 && isAboveMaximumOfAllSteps(amount, days)) {
            doubts.accept(SigDoubt.OVER_MAXIMUM);
        }
        if (reading.steps().stream().anyMatch(CourseCalculator::endsBeforeSecondDose)) {
            doubts.accept(SigDoubt.COURSE_TOO_SHORT);
        }
        if (reading.steps().stream().anyMatch(CourseCalculator::endsWithinCycle)) {
            doubts.accept(SigDoubt.DAYS_OF_A_PERIOD);
        }
        ExactAmount totalDays = reading.cycles() > 0 ? days.times(reading.cycles()) : days;
        if (totalDays.isAbove(Timetable.LONGEST)) {
            doubts.accept(SigDoubt.COURSE_TOO_LONG);
        }
        if (!isInOneUnit()) {
            doubts.accept(SigDoubt.UNITS_DIFFER);
        }
        return new Total(repeated(amount), totalDays, complete, complete ? List.copyOf(each) : List.of());
    }

    /** {@code 2 tabs QID x 3 days then 1 tab QID x 3 days. Max 30 tabs per week}: each step alone is below it. */
    private boolean isAboveMaximumOfAllSteps(ExactAmount amount, ExactAmount days) {
        DoseUnit unit = reading.firstDose().dose() == null ? DoseUnit.UNSTATED : reading.firstDose().dose().unit();
        return reading.maxima().stream().anyMatch(maximum -> maximum.days() != SigPhrase.Maximum.ONE_DOSE
                && maximum.unit() == unit && unit.isCounted() && amount.isAbove(maximum.amount())
                && (maximum.days() == 0 || !days.isAbove(ExactAmount.of(maximum.days()))));
    }

    /**
     * How long a supply lasts at the highest use: the longest course that does not come to more than it. The steps
     * that say how long they last are taken as written, and what is left goes to a last step that does not.
     *
     * @param supply ExactAmount units of the product, or {@code null} for the number of doses that is written
     * @return ExactAmount days, or {@code null} when the directions do not say how much or how often
     */
    ExactAmount daysCoveredBy(ExactAmount supply) {
        SigReading.Step last = reading.steps().getLast();
        boolean open = last.course() == null && !last.doses().isEmpty()
                && last.doses().stream().map(SigReading.TimedDose::schedule)
                .allMatch(often -> often != null && !often.isOnce() && !often.isEveryFewMinutes());
        if (!open || last.alongside() || reading.asNeeded() || reading.onOccasion() || reading.again()) {
            return null;
        }
        // Whole weeks of a weekly dose, whole months of a monthly one, and otherwise whole days.
        int days = last.doses().stream().map(SigReading.TimedDose::schedule)
                .mapToInt(often -> often.basis() == Schedule.Basis.CYCLE ? 1 : often.days()).max().orElse(1);
        int whole = days % 30 == 0 ? 30 : days % 7 == 0 ? 7 : 1;
        ExactAmount most = supply != null ? supply : total().amount();
        ExactAmount finished = lengthOfFirst(reading.steps().size() - 1);
        int low = 0;
        int high = Timetable.LONGEST.wholeValue() / whole;
        while (low < high) {
            int middle = (low + high + 1) / 2;
            ExactAmount used = finished == null ? null : amountWithLastStepOf(middle * whole);
            if (used == null) {
                return null;
            }
            low = used.isAbove(most) ? low : middle;
            high = used.isAbove(most) ? middle - 1 : high;
        }
        return low == 0 ? null : finished.plus(ExactAmount.of((long) low * whole));
    }

    private ExactAmount lengthOfFirst(int steps) {
        ExactAmount days = ExactAmount.ZERO;
        for (SigReading.Step step : reading.steps().subList(0, steps)) {
            ExactAmount length = step.alongside() ? null : lengthOf(step);
            if (length == null) {
                return null;
            }
            days = days.plus(length);
        }
        return days;
    }

    private ExactAmount amountWithLastStepOf(int days) {
        List<SigReading.Step> steps = new ArrayList<>(reading.steps());
        SigReading.Step last = steps.removeLast();
        steps.add(new SigReading.Step(last.doses(), Course.of(ExactAmount.of(days), 1), 0, null, false,
                last.startDay()));
        Total total = new CourseCalculator(new SigReading(steps, reading.method(), reading.routes(), reading.onBody(),
                false, false, 0, 0, false, reading.maxima(), null, List.of()), product, why -> { }).total();
        return total.complete() ? total.amount() : null;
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
                        && !Objects.equals(course.administrations(schedule), ofFourWeeks.administrations(schedule)));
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
        List<ExactAmount> counts = new ArrayList<>();
        boolean complete = !step.doses().isEmpty();
        for (SigReading.TimedDose dose : step.doses()) {
            UnitCount one = product.resolve(dose.dose());
            ExactAmount times = administrations(step, dose.schedule(), first);
            if (step.course() != null && !step.course().days().isAbove(Timetable.LONGEST)
                    && dose.schedule() != null && !dose.schedule().isEveryFewMinutes()
                    && (times == null || times.isZero() || dose.schedule().calendarDependent()
                    && (reading.cycles() > 1
                    || step.doseCount() > 0 && !times.sameValue(ExactAmount.of(step.doseCount()))))) {
                doubts.accept(SigDoubt.CALENDAR_UNRESOLVED);
            }
            units.add(one);
            counts.add(times);
            if (one != null && isUnclearNumber(step, dose, one)) {
                doubts.accept(SigDoubt.LENGTH_OPEN);                               // "2 tabs daily x 30"
            }
        }
        boolean limited = reading.asNeeded() || reading.onOccasion();
        UnitCount firstUnit = units.isEmpty() ? null : units.getFirst();
        ExactAmount most = complete && limited && firstUnit != null
                ? maximums.most(step, firstUnit, reading.maxima(), first) : null;
        ExactAmount sum = ExactAmount.ZERO;
        if (most != null) {
            // a written count is what the prescriber wants handed out, so nothing is worked out from the maximum
            if (reading.dispensed() != null) {
                complete = false;
            } else {
                sum = most;
            }
        } else {
            for (int i = 0; i < step.doses().size(); i++) {
                UnitCount one = units.get(i);
                ExactAmount times = counts.get(i);
                if (one == null || times == null) {
                    complete = false;
                } else {
                    sum = sum.plus(one.max().times(placesOf(step.doses().get(i))).times(times));
                }
            }
        }
        if (step.doseCount() > 0 && step.doses().size() > 1) {
            doubts.accept(SigDoubt.TWO_DOSES);
        }
        if (most == null) {
            ExactAmount capped = sum;
            for (SigPhrase.Maximum maximum : reading.maxima()) {
                SigDoubt excess = maximums.check(step, units, maximum, first);
                ExactAmount allowed = excess == SigDoubt.OVER_MAXIMUM && complete && reading.asNeeded()
                        ? maximums.upTo(step, firstUnit, maximum, first) : null;
                // For as-needed directions, cap at whole doses allowed by the written maximum (Decision 3).
                if (excess != null && allowed == null) {
                    doubts.accept(excess);
                } else if (allowed != null && capped.isAbove(allowed)) {
                    capped = allowed;
                }
            }
            sum = capped;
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
        if (schedule == null || step.doseCount() == 0) {
            return null;
        }
        return schedule.isEveryFewMinutes() ? ExactAmount.ONE : daysOfDoses(schedule, step.doseCount());
    }

    /** {@code daily x 5 doses}: 5 days; {@code every other day x 4 doses}: 8 days, for the next dose would be on the 9th. */
    private static ExactAmount daysOfDoses(Schedule schedule, int doses) {
        int low = 0;
        int high = Timetable.LONGEST.wholeValue();
        while (low < high) {
            int middle = (low + high + 1) / 2;
            ExactAmount taken = Course.of(ExactAmount.of(middle), 1).administrations(schedule);
            if (taken == null) {
                return null;
            }
            boolean over = taken.isAbove(ExactAmount.of(doses));
            low = over ? low : middle;
            high = over ? middle - 1 : high;
        }
        return low == 0 ? ExactAmount.ONE : ExactAmount.of(low);
    }
}
