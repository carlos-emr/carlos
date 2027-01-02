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
import java.util.EnumSet;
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
     * @param quantityUnit String the common measured unit, or empty for counts or an incompatible course
     */
    record Total(ExactAmount amount, ExactAmount days, boolean complete, List<ExactAmount> steps, String quantityUnit) {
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

    private record StepTimeline(List<Integer> offsets, List<ExactAmount> starts, List<ExactAmount> ends,
                                ExactAmount days, DayOfWeek firstDay) {
    }

    private record StepTotals(ExactAmount amount, boolean complete, List<ExactAmount> each) {
    }

    /**
     * Adds up the direction.
     *
     * @return Total what it comes to
     */
    Total total() {
        // Decline to infer a quantity when a course exceeds the validation budget.
        // Count repetitions before allocating the expanded timeline.
        long passes = (long) Math.max(1, reading.cycles()) * (reading.again() ? 2 : 1);
        if (reading.steps().size() > 192 || reading.maxima().size() > 16
                || reading.steps().stream().anyMatch(step -> step.doses().size() > 32)
                || (!reading.maxima().isEmpty() && passes * reading.steps().size() > 512)) {
            doubts.accept(SigDoubt.COURSE_TOO_LONG);
            return new Total(ExactAmount.ZERO, ExactAmount.ZERO, false, List.of(), "");
        }
        if (reading.steps().stream().anyMatch(step -> step.relation() == SigReading.Relation.UNRESOLVED)) {
            return new Total(ExactAmount.ZERO, ExactAmount.ZERO, false, List.of(), "");
        }
        StepTimeline timeline = computeTimeline();
        List<MaximumDoseValidator.StepSpan> spans = new ArrayList<>();
        StepTotals totals = evaluateSteps(timeline, spans);
        checkCourseMaxima(spans, timeline.days(), timeline.firstDay());
        ExactAmount cycleDays = reading.cycles() > 0 && !timeline.days().isZero()
                ? timeline.days().plus(ExactAmount.of(reading.daysOff())) : timeline.days();
        ExactAmount totalDays = reading.cycles() > 0 ? cycleDays.times(reading.cycles()) : timeline.days();
        checkCourseDoubts(totalDays);
        String unit = commonQuantityUnit();
        if (unit == null) {
            doubts.accept(SigDoubt.UNITS_DIFFER);
            return new Total(ExactAmount.ZERO, totalDays, false, List.of(), "");
        }
        return new Total(repeated(totals.amount()), totalDays, totals.complete(),
                totals.complete() ? List.copyOf(totals.each()) : List.of(), unit);
    }

    private StepTimeline computeTimeline() {
        ExactAmount days = ExactAmount.ZERO;
        ExactAmount start = ExactAmount.ZERO;
        List<Integer> offsets = new ArrayList<>();
        List<ExactAmount> starts = new ArrayList<>();
        List<ExactAmount> ends = new ArrayList<>();
        DayOfWeek firstDay = null;
        for (SigReading.Step step : reading.steps()) {
            start = step.course() != null && step.course().offset() > 0 ? ExactAmount.of(step.course().offset())
                    : step.alongside() ? start : days;
            int offset = start.wholeValue();
            offsets.add(offset);
            starts.add(start);
            firstDay = updateFirstDay(step, offset, firstDay);
            ExactAmount length = lengthOf(step);
            ExactAmount end = length == null ? start : start.plus(length);
            ends.add(end);
            days = end.isAbove(days) ? end : days;
        }
        return new StepTimeline(offsets, starts, ends, days, firstDay);
    }

    private DayOfWeek updateFirstDay(SigReading.Step step, int offset, DayOfWeek firstDay) {
        if (step.startDay() == null) {
            return firstDay;
        }
        DayOfWeek implied = step.startDay().minus(offset);
        if (offset < 0 || firstDay != null && firstDay != implied) {
            doubts.accept(SigDoubt.CALENDAR_UNRESOLVED);
        }
        return implied;
    }

    // A weekday on either of two parallel steps gives the start of both.
    private StepTotals evaluateSteps(StepTimeline timeline, List<MaximumDoseValidator.StepSpan> spans) {
        ExactAmount amount = ExactAmount.ZERO;
        boolean complete = true;
        List<ExactAmount> each = new ArrayList<>();
        for (int i = 0; i < reading.steps().size(); i++) {
            int offset = timeline.offsets().get(i);
            DayOfWeek first = timeline.firstDay() == null || offset < 0 ? null : timeline.firstDay().plus(offset);
            SigReading.Step step = reading.steps().get(i);
            List<UnitCount> resolved = new ArrayList<>();
            ExactAmount taken = amountOf(step, first, resolved);
            complete &= taken != null;
            each.add(taken);
            spans.add(new MaximumDoseValidator.StepSpan(step, timeline.starts().get(i), timeline.ends().get(i),
                    resolved));
            amount = taken == null ? amount : amount.plus(taken);
        }
        return new StepTotals(amount, complete, each);
    }

    private void checkCourseMaxima(List<MaximumDoseValidator.StepSpan> spans, ExactAmount days, DayOfWeek firstDay) {
        // Phase limits were checked on each explicitly separated step. Other windows cross boundaries.
        List<SigPhrase.Maximum> maxima = reading.maxima().stream().filter(limit -> !limit.perPhase()).distinct().toList();
        if (maxima.isEmpty() || reading.steps().size() <= 1 && reading.cycles() <= 1 && !reading.again()) {
            return;
        }
        List<MaximumDoseValidator.StepSpan> courseSpans = expandSpans(spans, days);
        ExactAmount courseDays = spanEnd(courseSpans);
        for (SigPhrase.Maximum maximum : maxima) {
            SigDoubt excess = maximums.checkCourse(courseSpans, courseDays, maximum, firstDay);
            if (excess != null) {
                doubts.accept(excess);
            }
        }
    }

    private void checkCourseDoubts(ExactAmount totalDays) {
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
        if (totalDays.isAbove(Timetable.LONGEST)) {
            doubts.accept(SigDoubt.COURSE_TOO_LONG);
        }
    }

    private List<MaximumDoseValidator.StepSpan> expandSpans(List<MaximumDoseValidator.StepSpan> baseSpans,
                                                            ExactAmount passDays) {
        List<MaximumDoseValidator.StepSpan> current = baseSpans;
        int cycles = reading.cycles();
        if (cycles > 1) {
            ExactAmount cycleStep = passDays.plus(ExactAmount.of(reading.daysOff()));
            if (cycles <= Timetable.LONGEST.wholeValue()
                    && !cycleStep.times(cycles).isAbove(Timetable.LONGEST)) {
                List<MaximumDoseValidator.StepSpan> expanded = new ArrayList<>(baseSpans.size() * cycles);
                for (int c = 0; c < cycles; c++) {
                    ExactAmount shift = cycleStep.times(c);
                    for (MaximumDoseValidator.StepSpan span : baseSpans) {
                        expanded.add(new MaximumDoseValidator.StepSpan(
                                span.step(), span.start().plus(shift), span.end().plus(shift), span.units()));
                    }
                }
                current = expanded;
            }
        }
        if (reading.again()) {
            ExactAmount end = spanEnd(current);
            ExactAmount shift = reading.againAfter() != null ? reading.againAfter()
                    : end.isZero() ? ExactAmount.ZERO : end;
            if (!end.plus(shift).isAbove(Timetable.LONGEST)) {
                List<MaximumDoseValidator.StepSpan> doubled = new ArrayList<>(current.size() * 2);
                doubled.addAll(current);
                for (MaximumDoseValidator.StepSpan span : current) {
                    doubled.add(new MaximumDoseValidator.StepSpan(
                            span.step(), span.start().plus(shift), span.end().plus(shift), span.units()));
                }
                current = doubled;
            }
        }
        return current;
    }

    private static ExactAmount spanEnd(List<MaximumDoseValidator.StepSpan> spans) {
        ExactAmount end = ExactAmount.ZERO;
        for (MaximumDoseValidator.StepSpan span : spans) {
            if (span.end().isAbove(end)) {
                end = span.end();
            }
        }
        return end;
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
        if (!open || last.alongside() || reading.asNeeded() || reading.onOccasion() || reading.again()
                || reading.cycles() > 0 || reading.daysOff() > 0) {
            return null;
        }
        // A written count includes the day of the last dose. Five doses eight hours apart
        // end on day two, even though five tablets cover only one full day of open-ended use.
        if (last.doseCount() > 0 && last.doses().size() == 1) {
            Schedule schedule = last.doses().getFirst().schedule();
            if (schedule.days() == 1 || schedule.isHourly()) {
                Total counted = total();
                return counted.complete() ? counted.days() : null;
            }
        }
        int maxDays = Timetable.LONGEST.wholeValue();
        long lcm = 1;
        for (SigReading.TimedDose dose : last.doses()) {
            long gran = stepGranularity(dose.schedule());
            lcm = lcmCapped(lcm, gran, maxDays + 1L);
            if (lcm > maxDays) {
                return null;
            }
        }
        int whole = (int) lcm;
        ExactAmount most = supply != null ? supply : total().amount();
        for (SigReading.Step step : reading.steps().subList(0, reading.steps().size() - 1)) {
            if (step.alongside() || lengthOf(step) == null) {
                return null;
            }
        }
        // The last step starts after the union of all earlier treatment days.
        ExactAmount finished = computeTimeline().starts().getLast();
        int low = 0;
        int high = maxDays / whole;
        while (low < high) {
            int middle = (low + high + 1) / 2;
            ExactAmount used = amountWithLastStepOf(middle * whole, null);
            if (used == null) {
                return null;
            }
            low = used.isAbove(most) ? low : middle;
            high = used.isAbove(most) ? middle - 1 : high;
        }
        if (low == 0) {
            return null;
        }
        List<SigDoubt> finalDoubts = new ArrayList<>();
        ExactAmount verified = amountWithLastStepOf(low * whole, finalDoubts);
        // A partial weekday pattern needs a start day. Discarding a remainder here would
        // silently shorten the course before the card can check for complete weeks.
        if (verified == null || !finalDoubts.isEmpty() || last.calendarDependent() && !verified.sameValue(most)) {
            return null;
        }
        return finished.plus(ExactAmount.of((long) low * whole));
    }

    private static long stepGranularity(Schedule often) {
        if (often.basis() == Schedule.Basis.CYCLE) {
            return 1;
        }
        int days = often.days();
        if (days <= 0) {
            return 1;
        }
        if (!often.weekdays().isEmpty() && days > 7) {
            return days;
        }
        if (days % 30 == 0) {
            return 30;
        }
        if (days % 7 == 0) {
            return often.calendarDependent() ? days : 7;
        }
        return 1;
    }

    private static long lcmCapped(long a, long b, long cap) {
        long x = a;
        long y = b;
        while (y != 0) {
            long t = x % y;
            x = y;
            y = t;
        }
        long div = a / Math.max(1L, x);
        return div > cap / b ? cap : div * b;
    }

    private ExactAmount amountWithLastStepOf(int days, List<SigDoubt> collected) {
        List<SigReading.Step> steps = new ArrayList<>(reading.steps());
        SigReading.Step last = steps.removeLast();
        steps.add(new SigReading.Step(last.doses(), Course.of(ExactAmount.of(days), 1), 0, null, false,
                last.startDay()));
        Consumer<SigDoubt> sink = collected == null ? why -> { } : collected::add;
        Total total = new CourseCalculator(new SigReading(steps, reading.method(), reading.routes(), reading.onBody(),
                false, false, 0, 0, false, reading.maxima(), null, List.of()), product, sink).total();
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

    /**
     * A strength can resolve to a count, a volume or a weight. Check that result as well as the written
     * units so a course can combine mg and mL of a solution, but never add ampoules to millilitres.
     *
     * @return String the common measure, empty for counts, or null if the doses cannot be added
     */
    private String commonQuantityUnit() {
        EnumSet<DoseUnit> written = EnumSet.noneOf(DoseUnit.class);
        String common = null;
        for (SigReading.Step step : reading.steps()) {
            for (SigReading.TimedDose timed : step.doses()) {
                Dose dose = timed.dose();
                if (dose == null) {
                    continue;
                }
                String resolved = product.quantityUnit(dose);
                if (common != null && !common.equals(resolved)) {
                    return null;
                }
                written.add(dose.unit());
                common = resolved;
            }
        }
        for (DoseUnit unit : written) {
            if (!written.stream().allMatch(unit::addsUpWith)) {
                return null;
            }
        }
        return common == null ? "" : common;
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
                && dose != null && dose.schedule() != null && dose.schedule().isOnce();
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
                        && !sameValue(course.administrations(schedule), ofFourWeeks.administrations(schedule)));
    }

    private static boolean sameValue(ExactAmount first, ExactAmount second) {
        return first == null ? second == null : second != null && first.sameValue(second);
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
    private ExactAmount amountOf(SigReading.Step step, DayOfWeek first, List<UnitCount> units) {
        List<ExactAmount> counts = collectStepDoseCounts(step, first, units);
        boolean limited = reading.asNeeded() || reading.onOccasion();
        UnitCount firstUnit = units.isEmpty() ? null : units.getFirst();
        ExactAmount most = !step.doses().isEmpty() && limited && firstUnit != null
                ? maximums.most(step, firstUnit, reading.maxima(), first) : null;
        if (step.doseCount() > 0 && step.doses().size() > 1) {
            doubts.accept(SigDoubt.TWO_DOSES);
        }
        if (most != null) {
            // Keep a bounded PRN total so the pharmacy count is checked just as for a written schedule.
            return most;
        }
        ExactAmount sum = sumStepDoses(step, units, counts);
        return applyStepMaxima(step, units, first, firstUnit, sum);
    }

    private List<ExactAmount> collectStepDoseCounts(SigReading.Step step, DayOfWeek first, List<UnitCount> units) {
        List<ExactAmount> counts = new ArrayList<>();
        for (SigReading.TimedDose dose : step.doses()) {
            UnitCount one = product.resolve(dose.dose());
            ExactAmount times = administrations(step, dose.schedule(), first);
            if (isUnresolvedCalendar(step, dose, times)) {
                doubts.accept(SigDoubt.CALENDAR_UNRESOLVED);
            }
            units.add(one);
            counts.add(times);
            if (one != null && isUnclearNumber(step, dose, one)) {
                doubts.accept(SigDoubt.LENGTH_OPEN);                               // "2 tabs daily x 30"
            }
        }
        return counts;
    }

    private boolean isUnresolvedCalendar(SigReading.Step step, SigReading.TimedDose dose, ExactAmount times) {
        if (step.course() == null || step.course().days().isAbove(Timetable.LONGEST)
                || dose.schedule() == null || dose.schedule().isEveryFewMinutes()) {
            return false;
        }
        if (times == null || times.isZero()) {
            return true;
        }
        return dose.schedule().calendarDependent()
                && (reading.cycles() > 1
                || step.doseCount() > 0 && !times.sameValue(ExactAmount.of(step.doseCount())));
    }

    private ExactAmount sumStepDoses(SigReading.Step step, List<UnitCount> units, List<ExactAmount> counts) {
        boolean complete = !step.doses().isEmpty();
        ExactAmount sum = ExactAmount.ZERO;
        for (int i = 0; i < step.doses().size(); i++) {
            UnitCount one = units.get(i);
            ExactAmount times = counts.get(i);
            if (one == null || times == null) {
                complete = false;
            } else {
                sum = sum.plus(one.max().times(placesOf(step.doses().get(i))).times(times));
            }
        }
        return complete ? sum : null;
    }

    /** A phase can use its own duration. A course can do so only if it consists of a single bounded step. */
    private SigPhrase.Maximum limitForStep(SigPhrase.Maximum written, SigReading.Step step) {
        if ((written.perPhase() || written.perCourse()) && reading.steps().size() == 1
                && reading.asNeeded() && reading.cycles() <= 1
                && !reading.again() && step.course() != null && step.course().days().wholeValue() > 0) {
            return written.forPeriod(step.course().days().wholeValue());
        }
        return written;
    }

    private ExactAmount applyStepMaxima(SigReading.Step step, List<UnitCount> units, DayOfWeek first,
                                        UnitCount firstUnit, ExactAmount sum) {
        boolean complete = sum != null;
        ExactAmount capped = complete ? sum : ExactAmount.ZERO;
        List<SigPhrase.Maximum> periodic = new ArrayList<>();
        boolean anyPeriodicOver = false;
        for (SigPhrase.Maximum written : reading.maxima()) {
            SigPhrase.Maximum maximum = limitForStep(written, step);
            SigDoubt excess = maximums.check(step, units, maximum, first);
            if (excess == SigDoubt.OVER_MAXIMUM && complete && reading.asNeeded() && maximum.days() > 0) {
                anyPeriodicOver = true;
            } else if (excess != null) {
                doubts.accept(excess);
            }
            if (maximum.days() > 0 && (excess == null || excess == SigDoubt.OVER_MAXIMUM)) {
                periodic.add(maximum);
            }
        }
        if (anyPeriodicOver) {
            // For as-needed directions, cap at whole doses allowed across all periodic maxima (Decision 3).
            ExactAmount allowed = maximums.upToAll(step, firstUnit, periodic, first);
            if (allowed == null) {
                doubts.accept(periodic.stream().anyMatch(limit -> limit.perSite() != null)
                        ? SigDoubt.MAXIMUM_NOT_COMPARABLE : SigDoubt.OVER_MAXIMUM);
            } else if (capped.isAbove(allowed)) {
                capped = allowed;
            }
        }
        return complete ? capped : null;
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

    /** {@code daily x 5 doses}: 5 days; {@code every other day x 4 doses}: 8 days; {@code BID x 3 doses}: 2 days. */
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
        if (low == 0) {
            return ExactAmount.ONE;
        }
        ExactAmount covered = Course.of(ExactAmount.of(low), 1).administrations(schedule);
        if (covered != null && ExactAmount.of(doses).isAbove(covered)) {
            return ExactAmount.of(low + 1L);
        }
        return ExactAmount.of(low);
    }
}
