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
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Compares what a step comes to with the most that may be taken: {@code 1-2 tabs q4h, max 8 per day}.
 *
 * <p>For scheduled (regular) directions, a schedule that exceeds the written maximum contradicts itself and
 * withholds the quantity ({@link SigDoubt#OVER_MAXIMUM}). For as-needed (PRN) directions, the quantity is capped
 * at achievable whole doses within the written maximum (Owner Decision 3) and marked as an upper bound.
 *
 * @since 2026-12-22
 */
final class MaximumDoseValidator {

    /** More units in a day than this are not written without a unit. */
    private static final ExactAmount MOST_UNITS = ExactAmount.of(50);

    private static final int MAX_PERIOD_SWEEP = 366;

    private final ProductDoseResolver product;

    /**
     * Compares the doses of one direction.
     *
     * @param product ProductDoseResolver how much drug a unit of the product holds
     */
    MaximumDoseValidator(ProductDoseResolver product) {
        this.product = product;
    }

    /**
     * One step positioned on the course timeline with its resolved dispensing units.
     *
     * @param step  SigReading.Step the step
     * @param start ExactAmount start day offset on the course timeline
     * @param end   ExactAmount end day offset on the course timeline
     * @param units List of UnitCount resolved units for each dose in {@code step}
     */
    record StepSpan(SigReading.Step step, ExactAmount start, ExactAmount end, List<UnitCount> units) {
    }

    /** Non-constant scheduled dose evaluated via O(1) prefix queries during integer window sweeps. */
    private record ActiveDose(int start, int end, ExactAmount one, Schedule schedule, Timetable.Prefix prefix,
                              DayOfWeek stepFirst, int doseCount) {

        ExactAmount administrationsIn(int ovStart, int ovEnd) {
            if (schedule == null) {
                return ExactAmount.of(doseCount);
            }
            ExactAmount times = prefix != null
                    ? ExactAmount.of(prefix.mostBetween(ovStart - start, ovEnd - start))
                    : schedule.mostInWindow(ExactAmount.of((long) ovEnd - ovStart), ovStart - start, stepFirst);
            if (doseCount > 0) {
                ExactAmount cap = ExactAmount.of(doseCount);
                return times.isAbove(cap) ? cap : times;
            }
            return times;
        }
    }

    /**
     * Compares a single step with a maximum using the unified span-based timeline validator.
     *
     * @param step    SigReading.Step the step
     * @param units   List of UnitCount each dose of the step in units of the product, or {@code null} when not known
     * @param maximum SigPhrase.Maximum the most that may be taken
     * @param first   DayOfWeek first day of the step, or {@code null} when it is not known
     * @return SigDoubt what is wrong, or {@code null} when the step stays within the maximum or cannot be counted
     */
    SigDoubt check(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum, DayOfWeek first) {
        boolean openLength = false;
        ExactAmount end;
        if (step.course() != null) {
            ExactAmount courseDays = step.course().days();
            if (courseDays.isAbove(Timetable.LONGEST) && maximum.days() > 0) {
                end = openHorizon(step, maximum);
                openLength = true;
            } else {
                end = courseDays;
            }
        } else if (step.doseCount() > 0 && (hasNoSchedule(step) || maximum.days() == 0)) {
            end = ExactAmount.ZERO;
        } else if (isOnlyOnceDoses(step)) {
            end = ExactAmount.ONE;
        } else {
            end = openHorizon(step, maximum);
            openLength = true;
        }
        StepSpan single = new StepSpan(step, ExactAmount.ZERO, end, units);
        return checkSpans(List.of(single), end, maximum, first, openLength, true);
    }

    /**
     * Compares a multi-step, multi-cycle, or repeated course against a written maximum across step boundaries
     * (both counted and strength units).
     *
     * @param spans     List of StepSpan positioned steps of the course
     * @param totalDays ExactAmount total length of the course in days
     * @param maximum   SigPhrase.Maximum the written maximum
     * @param firstDay  DayOfWeek day 0 of the course, or {@code null} when unknown
     * @return SigDoubt what is wrong, or {@code null} when every cross-step window stays within the maximum
     */
    SigDoubt checkCourse(List<StepSpan> spans, ExactAmount totalDays, SigPhrase.Maximum maximum, DayOfWeek firstDay) {
        return checkSpans(spans, totalDays, maximum, firstDay, false, false);
    }

    private SigDoubt checkSpans(List<StepSpan> spans, ExactAmount totalDays, SigPhrase.Maximum maximum,
                                DayOfWeek firstDay, boolean openLength, boolean singleStep) {
        if (maximum.perSite() == null) {
            return checkAmounts(spans, totalDays, maximum, firstDay, openLength, singleStep);
        }
        // Keep the original timeline (including gaps) and evaluate each side independently.
        SigDoubt verdict = null;
        for (Site.Side side : List.of(Site.Side.LEFT, Site.Side.RIGHT)) {
            List<StepSpan> selected = new ArrayList<>();
            for (StepSpan span : spans) {
                StepSpan part = forSide(span, maximum.perSite(), side);
                if (part == null) {
                    return SigDoubt.MAXIMUM_NOT_COMPARABLE;
                }
                if (!part.step().doses().isEmpty()) {
                    selected.add(part);
                }
            }
            SigDoubt result = checkAmounts(selected, totalDays, maximum, firstDay, openLength, singleStep);
            if (result == SigDoubt.OVER_MAXIMUM || result == SigDoubt.DOSE_OVER_MAXIMUM) {
                return result;
            }
            if (result != null) {
                verdict = result;
            }
        }
        return verdict;
    }

    private static StepSpan forSide(StepSpan span, Site.Organ organ, Site.Side side) {
        SigReading.Step step = span.step();
        List<SigReading.TimedDose> doses = new ArrayList<>();
        List<UnitCount> units = new ArrayList<>();
        for (int i = 0; i < step.doses().size(); i++) {
            SigReading.TimedDose timed = step.doses().get(i);
            Site site = timed.site();
            if (site == null || site.organ() != organ || site.places() == Site.UNKNOWN
                    || timed.wholeDose() && site.places() > 1) {
                return null;
            }
            if (!site.side().isCertain() || site.side() == side) {
                doses.add(new SigReading.TimedDose(timed.dose(), timed.schedule(), new Site(organ, 1, side),
                        false, timed.condition(), timed.division()));
                units.add(span.units().get(i));
            }
        }
        var selected = new SigReading.Step(doses, step.course(), step.doseCount(), step.counted(),
                step.relation(), step.startDay());
        return new StepSpan(selected, span.start(), span.end(), units);
    }

    private SigDoubt checkAmounts(List<StepSpan> spans, ExactAmount totalDays, SigPhrase.Maximum maximum,
                                  DayOfWeek firstDay, boolean openLength, boolean singleStep) {
        if (spans.isEmpty()) {
            return null;
        }
        if (isStrengthWithoutUnit(maximum)) {
            return SigDoubt.MAXIMUM_NOT_COMPARABLE;
        }
        // "max 4 g per day" of tablets with 5 mg and 325 mg: evaluate each ingredient across the entire course first.
        int ingredients = ingredientsFor(spans, maximum.unit());
        boolean bare = isBareWithStrength(spans, maximum);
        int bareModes = bare ? 2 : 1;
        List<SigDoubt> verdicts = new ArrayList<>(ingredients * bareModes);
        for (int ingredient = 0; ingredient < ingredients; ingredient++) {
            for (int b = 0; b < bareModes; b++) {
                verdicts.add(checkInterpretation(new InterpretationQuery(
                        spans, totalDays, maximum, ingredient, b == 1, firstDay, openLength, singleStep)));
            }
        }
        return combineVerdicts(verdicts);
    }

    private record InterpretationQuery(
            List<StepSpan> spans,
            ExactAmount totalDays,
            SigPhrase.Maximum maximum,
            int ingredient,
            boolean bareAsUnits,
            DayOfWeek firstDay,
            boolean openLength,
            boolean singleStep) {
    }

    private record WindowQuery(
            List<StepSpan> spans,
            SigPhrase.Maximum maximum,
            int ingredient,
            boolean bareAsUnits,
            DayOfWeek day0,
            SigDoubt overDoubt) {
    }

    private SigDoubt checkInterpretation(InterpretationQuery query) {
        SigPhrase.Maximum maximum = query.maximum();
        if (maximum.days() == SigPhrase.Maximum.ONE_DOSE) {
            if (query.spans().stream().flatMap(span -> span.step().doses().stream())
                    .anyMatch(dose -> dose.division() != null)) {
                return SigDoubt.MAXIMUM_NOT_COMPARABLE;
            }
            return checkEachTime(query.spans(), maximum, query.ingredient(), query.bareAsUnits());
        }
        if (maximum.unit() != DoseUnit.DOSE
                && isLessThanOneDose(query.spans(), maximum, query.ingredient(), query.bareAsUnits())) {
            return SigDoubt.DOSE_OVER_MAXIMUM;
        }
        SigDoubt overDoubt = maximum.days() == 0 && !maximum.perPhase()
                && (query.singleStep() || maximum.unit() == DoseUnit.UNSTATED)
                ? SigDoubt.MAXIMUM_NOT_COMPARABLE : SigDoubt.OVER_MAXIMUM;
        if (maximum.days() == 0 && !query.openLength()) {
            return checkWholeCourse(query, overDoubt);
        }
        boolean clockLimit = maximum.rolling24Hours() && !query.singleStep();
        if (query.totalDays().isAbove(Timetable.LONGEST)) {
            return clockLimit ? SigDoubt.MAXIMUM_NOT_COMPARABLE : null;
        }
        if (clockLimit) {
            SigDoubt clockVerdict = checkClockWindows(query);
            if (clockVerdict != SigDoubt.MAXIMUM_NOT_COMPARABLE) {
                return clockVerdict;
            }
            // Any 24 hours lie within two adjacent calendar days. Their combined maximum can
            // prove safety without a clock, but exceeding it cannot prove a violation.
            return checkRollingWindows(query, SigDoubt.MAXIMUM_NOT_COMPARABLE, 2);
        }
        return checkRollingWindows(query, overDoubt, Math.max(1, maximum.days()));
    }

    private record Event(int minute, ExactAmount amount) {
    }

    /** A midnight boundary does not reset a 24-hour limit. Never substitute a usual time for a written clock. */
    private SigDoubt checkClockWindows(InterpretationQuery query) {
        final int minutesPerDay = 24 * 60;
        List<Event> events = new ArrayList<>();
        for (StepSpan span : query.spans()) {
            int start = span.start().wholeValue();
            int end = span.end().wholeValue();
            if (start < 0 || end <= start || span.end().isAbove(Timetable.LONGEST) || span.step().doseCount() > 0) {
                return SigDoubt.MAXIMUM_NOT_COMPARABLE;
            }
            for (int i = 0; i < span.step().doses().size(); i++) {
                SigReading.TimedDose timed = span.step().doses().get(i);
                Schedule schedule = timed.schedule();
                if (timed.dose() == null || schedule == null || !schedule.isMoments()) {
                    return SigDoubt.MAXIMUM_NOT_COMPARABLE;
                }
                ExactAmount one = inUnitsOf(query.maximum(), timed.dose(), span.units().get(i), placesOf(timed),
                        query.ingredient(), query.bareAsUnits());
                for (DayMoment moment : schedule.moments()) {
                    if (one == null || !(moment instanceof DayMoment.Clock clock) || events.size() + end - start > 65536) {
                        return SigDoubt.MAXIMUM_NOT_COMPARABLE;
                    }
                    for (int day = start; day < end; day++) {
                        events.add(new Event(day * minutesPerDay + clock.minutes(), one));
                    }
                }
            }
        }
        events.sort(Comparator.comparingInt(Event::minute));
        ExactAmount limit = query.maximum().unit().inBaseUnits(query.maximum().amount());
        ExactAmount sum = ExactAmount.ZERO;
        int left = 0;
        for (Event event : events) {
            while (events.get(left).minute() <= event.minute() - minutesPerDay) {
                sum = sum.minus(events.get(left++).amount());
            }
            sum = sum.plus(event.amount());
            if (sum.isAbove(limit)) {
                return SigDoubt.OVER_MAXIMUM;
            }
        }
        return null;
    }

    private SigDoubt checkRollingWindows(InterpretationQuery query, SigDoubt overDoubt, int windowDays) {
        int dayChoices = calendarDayChoices(query.spans(), query.firstDay());
        boolean allInteger = query.totalDays().wholeValue() >= 0
                && query.spans().stream().allMatch(span -> span.start().wholeValue() >= 0 && span.end().wholeValue() >= 0);
        SigDoubt verdict = null;
        for (int d = 0; d < dayChoices; d++) {
            DayOfWeek day0 = query.firstDay() != null ? query.firstDay() : DayOfWeek.of(d + 1);
            WindowQuery window = new WindowQuery(
                    query.spans(), query.maximum(), query.ingredient(), query.bareAsUnits(), day0, overDoubt);
            SigDoubt found = allInteger
                    ? checkIntegerWindows(window, query.totalDays().ceilingUnits(), windowDays)
                    : checkFractionalWindows(window, query.totalDays(), windowDays);
            if (found == overDoubt) {
                return overDoubt;
            }
            if (found != null) {
                verdict = found;
            }
        }
        return verdict;
    }

    private static int calendarDayChoices(List<StepSpan> spans, DayOfWeek firstDay) {
        return firstDay == null && spans.stream().anyMatch(span -> span.step().calendarDependent()) ? 7 : 1;
    }

    /** Exact O(S) sum over all completed/counted steps for whole-course maxima, including zero-length doseCount steps. */
    private SigDoubt checkWholeCourse(InterpretationQuery query, SigDoubt overDoubt) {
        ExactAmount limit = query.maximum().unit().inBaseUnits(query.maximum().amount());
        int dayChoices = calendarDayChoices(query.spans(), query.firstDay());
        SigDoubt verdict = null;
        for (int d = 0; d < dayChoices; d++) {
            DayOfWeek day0 = query.firstDay() != null ? query.firstDay() : DayOfWeek.of(d + 1);
            CourseAccumulation acc = sumWholeCourseForStartDay(query, day0);
            if (!acc.countedAny()) {
                continue;
            }
            if (acc.taken().isAbove(limit)) {
                return overDoubt;
            }
            if (acc.nonComparable()) {
                verdict = SigDoubt.MAXIMUM_NOT_COMPARABLE;
            }
        }
        return verdict;
    }

    private record CourseAccumulation(ExactAmount taken, boolean countedAny, boolean nonComparable) {
    }

    private CourseAccumulation sumWholeCourseForStartDay(InterpretationQuery query, DayOfWeek day0) {
        ExactAmount taken = ExactAmount.ZERO;
        boolean countedAny = false;
        boolean nonComparable = false;
        for (StepSpan span : query.spans()) {
            int stepOffset = span.start().wholeValue();
            DayOfWeek stepFirst = stepOffset < 0 ? null : day0.plus(stepOffset);
            for (int i = 0; i < span.step().doses().size(); i++) {
                SigReading.TimedDose dose = span.step().doses().get(i);
                ExactAmount times = dose.dose() == null ? null : wholeCourseAdministrations(span, dose, stepFirst);
                if (times == null || times.isZero()) {
                    continue;
                }
                countedAny = true;
                ExactAmount one = inUnitsOf(query.maximum(), dose.dose(), span.units().get(i), placesOf(dose),
                        query.ingredient(), query.bareAsUnits());
                if (one == null) {
                    nonComparable = true;
                } else {
                    taken = taken.plus(one.times(times));
                }
            }
        }
        return new CourseAccumulation(taken, countedAny, nonComparable);
    }

    private static ExactAmount wholeCourseAdministrations(StepSpan span, SigReading.TimedDose dose,
                                                          DayOfWeek stepFirst) {
        if (span.step().course() == null && span.step().doseCount() > 0) {
            return ExactAmount.of(span.step().doseCount());
        }
        Schedule schedule = dose.schedule();
        if (schedule == null || schedule.isEveryFewMinutes()) {
            return null;
        }
        if (schedule.isOnce()) {
            return ExactAmount.ONE;
        }
        if (span.step().course() == null) {
            return null;
        }
        ExactAmount times = schedule.mostInWindow(span.step().course().days(), 0, stepFirst);
        ExactAmount doses = ExactAmount.of(span.step().doseCount());
        return span.step().doseCount() > 0 && times.isAbove(doses) ? doses : times;
    }

    private static final class IntegerSweepState {
        final int effectiveHorizon;
        final int width;
        final ExactAmount[] constDiff;
        final ExactAmount[] pointAdd;
        final List<ActiveDose> active = new ArrayList<>();
        boolean nonComparable;
        boolean hasAny;

        IntegerSweepState(int effectiveHorizon, int width) {
            this.effectiveHorizon = effectiveHorizon;
            this.width = width;
            this.constDiff = new ExactAmount[effectiveHorizon + 1];
            this.pointAdd = new ExactAmount[effectiveHorizon];
        }
    }

    /** Exact O(H + S) rolling-window sweep for integer-bounded courses, including zero-length doseCount steps. */
    private SigDoubt checkIntegerWindows(WindowQuery query, int horizon, int windowDays) {
        int effectiveHorizon = effectiveIntegerHorizon(query.spans(), horizon);
        if (effectiveHorizon <= 0) {
            return null;
        }
        int width = Math.min(effectiveHorizon, windowDays);
        IntegerSweepState sweep = new IntegerSweepState(effectiveHorizon, width);
        for (StepSpan span : query.spans()) {
            collectIntegerSpan(query, span, sweep);
        }
        if (!sweep.hasAny) {
            return null;
        }
        ExactAmount[] additivePref = buildAdditivePrefix(sweep);
        return sweepIntegerWindows(query, sweep, additivePref);
    }

    private static int effectiveIntegerHorizon(List<StepSpan> spans, int horizon) {
        int effectiveHorizon = horizon;
        for (StepSpan span : spans) {
            int s = span.start().wholeValue();
            int e = span.end().wholeValue();
            if (s == e && span.step().doseCount() > 0 && s >= 0 && s < Timetable.LONGEST.wholeValue()) {
                effectiveHorizon = Math.max(effectiveHorizon, s + 1);
            }
        }
        return effectiveHorizon;
    }

    private record IntegerSpanWindow(int start, int end, int doseCount, boolean zeroLengthDoseCount,
                                     DayOfWeek stepFirst) {
    }

    private void collectIntegerSpan(WindowQuery query, StepSpan span, IntegerSweepState sweep) {
        int s = span.start().wholeValue();
        int e = span.end().wholeValue();
        int doseCount = span.step().doseCount();
        boolean zeroLengthDoseCount = s == e && doseCount > 0 && s >= 0 && s < sweep.effectiveHorizon;
        if (s >= e && !zeroLengthDoseCount) {
            return;
        }
        IntegerSpanWindow window = new IntegerSpanWindow(s, e, doseCount, zeroLengthDoseCount, query.day0().plus(s));
        for (int i = 0; i < span.step().doses().size(); i++) {
            addIntegerDose(query, span, i, window, sweep);
        }
    }

    private void addIntegerDose(WindowQuery query, StepSpan span, int doseIndex,
                                IntegerSpanWindow window, IntegerSweepState sweep) {
        SigReading.TimedDose dose = span.step().doses().get(doseIndex);
        Schedule schedule = dose.schedule();
        // A minute interval alone has no reliable duration. A finite count (including
        // one derived from an explicit number of hours) still has to respect the limit.
        if (dose.dose() == null || window.doseCount() <= 0 && (schedule == null || schedule.isEveryFewMinutes())) {
            return;
        }
        sweep.hasAny = true;
        ExactAmount one = inUnitsOf(query.maximum(), dose.dose(), span.units().get(doseIndex), placesOf(dose),
                query.ingredient(), query.bareAsUnits());
        if (one == null) {
            sweep.nonComparable = true;
            return;
        }
        if (one.isZero()) {
            return;
        }
        recordIntegerDoseContribution(window, schedule, one, sweep);
    }

    private static void recordIntegerDoseContribution(IntegerSpanWindow window, Schedule schedule,
                                                      ExactAmount one, IntegerSweepState sweep) {
        if (window.zeroLengthDoseCount()) {
            ExactAmount times = schedule != null && schedule.isOnce()
                    ? ExactAmount.ONE : ExactAmount.of(window.doseCount());
            sweep.pointAdd[window.start()] = addNullable(sweep.pointAdd[window.start()], one.times(times));
        } else if (schedule == null) {
            sweep.active.add(new ActiveDose(window.start(), window.end(), one, null, null,
                    window.stepFirst(), window.doseCount()));
        } else if (schedule.isOnce()) {
            sweep.pointAdd[window.start()] = addNullable(sweep.pointAdd[window.start()], one);
        } else if (window.doseCount() == 0 && schedule.days() == 1) {
            ExactAmount rate = one.times(schedule.times());
            sweep.constDiff[window.start()] = addNullable(sweep.constDiff[window.start()], rate);
            sweep.constDiff[window.end()] = subtractNullable(sweep.constDiff[window.end()], rate);
        } else {
            recordPeriodicIntegerContribution(window, schedule, one, sweep);
        }
    }

    private static void recordPeriodicIntegerContribution(IntegerSpanWindow window, Schedule schedule,
                                                          ExactAmount one, IntegerSweepState sweep) {
        int s = window.start();
        int e = window.end();
        Timetable.Prefix prefix = schedule.prefix(e - s, window.stepFirst());
        if (window.doseCount() == 0 && prefix != null && prefix.isAdditive() && e - s <= 4 * sweep.width) {
            for (int day = s; day < e; day++) {
                long count = prefix.onDay(day - s);
                if (count > 0) {
                    ExactAmount add = count == 1 ? one : one.times(ExactAmount.of(count));
                    sweep.pointAdd[day] = addNullable(sweep.pointAdd[day], add);
                }
            }
        } else {
            sweep.active.add(new ActiveDose(s, e, one, schedule, prefix, window.stepFirst(), window.doseCount()));
        }
    }

    private static ExactAmount[] buildAdditivePrefix(IntegerSweepState sweep) {
        ExactAmount[] additivePref = new ExactAmount[sweep.effectiveHorizon + 1];
        additivePref[0] = ExactAmount.ZERO;
        ExactAmount runningRate = ExactAmount.ZERO;
        for (int day = 0; day < sweep.effectiveHorizon; day++) {
            if (sweep.constDiff[day] != null) {
                runningRate = runningRate.plus(sweep.constDiff[day]);
            }
            ExactAmount dayAmt = sweep.pointAdd[day] == null ? runningRate : runningRate.plus(sweep.pointAdd[day]);
            additivePref[day + 1] = dayAmt.isZero() ? additivePref[day] : additivePref[day].plus(dayAmt);
        }
        return additivePref;
    }

    private static SigDoubt sweepIntegerWindows(WindowQuery query, IntegerSweepState sweep,
                                                ExactAmount[] additivePref) {
        ExactAmount limit = query.maximum().unit().inBaseUnits(query.maximum().amount());
        sweep.active.sort(Comparator.comparingInt(ActiveDose::start));
        int[] activeMaxEnd = buildActiveMaxEnd(sweep.active);
        int maxStart = Math.max(0, sweep.effectiveHorizon - sweep.width);
        int firstActive = 0;
        for (int w = 0; w <= maxStart; w++) {
            int wEnd = w + sweep.width;
            while (firstActive < sweep.active.size() && activeMaxEnd[firstActive] <= w) {
                firstActive++;
            }
            ExactAmount taken = additivePref[wEnd].minus(additivePref[w])
                    .plus(activeOverlapSum(sweep.active, firstActive, w, wEnd));
            if (taken.isAbove(limit)) {
                return query.overDoubt();
            }
        }
        return sweep.nonComparable ? SigDoubt.MAXIMUM_NOT_COMPARABLE : null;
    }

    private static int[] buildActiveMaxEnd(List<ActiveDose> active) {
        int[] maxEnd = new int[active.size()];
        for (int i = 0; i < active.size(); i++) {
            maxEnd[i] = i == 0 ? active.get(i).end() : Math.max(maxEnd[i - 1], active.get(i).end());
        }
        return maxEnd;
    }

    private static ExactAmount activeOverlapSum(List<ActiveDose> active, int firstActive, int w, int wEnd) {
        ExactAmount extra = ExactAmount.ZERO;
        for (int idx = firstActive; idx < active.size(); idx++) {
            ActiveDose ad = active.get(idx);
            if (ad.start() >= wEnd) {
                break;
            }
            if (ad.end() <= w) {
                continue;
            }
            ExactAmount times = ad.administrationsIn(Math.max(w, ad.start()), Math.min(wEnd, ad.end()));
            if (!times.isZero()) {
                extra = extra.plus(ad.one().times(times));
            }
        }
        return extra;
    }

    private record FractionalOverlap(ExactAmount start, ExactAmount end) {
    }

    /** Exact rolling-window sweep for courses with fractional day boundaries (e.g. hours or half-day repeats). */
    private SigDoubt checkFractionalWindows(WindowQuery query, ExactAmount totalDays, int windowDays) {
        ExactAmount limit = query.maximum().unit().inBaseUnits(query.maximum().amount());
        ExactAmount wLen = ExactAmount.of(windowDays);
        if (wLen.isAbove(totalDays)) {
            wLen = totalDays;
        }
        Set<ExactAmount> starts = fractionalWindowStarts(query.spans(), wLen, totalDays.minus(wLen));
        if (starts == null) return SigDoubt.MAXIMUM_NOT_COMPARABLE;
        SigDoubt verdict = null;
        for (ExactAmount wFrom : starts) {
            CourseAccumulation acc = sumFractionalWindow(query, totalDays, wFrom, wFrom.plus(wLen));
            if (acc.taken().isAbove(limit)) {
                return query.overDoubt();
            }
            if (acc.nonComparable()) {
                verdict = SigDoubt.MAXIMUM_NOT_COMPARABLE;
            }
        }
        return verdict;
    }

    private CourseAccumulation sumFractionalWindow(WindowQuery query, ExactAmount totalDays,
                                                   ExactAmount wFrom, ExactAmount wTo) {
        ExactAmount taken = ExactAmount.ZERO;
        boolean nonComparable = false;
        for (StepSpan span : query.spans()) {
            FractionalOverlap overlap = fractionalSpanOverlap(span, totalDays, wFrom, wTo);
            if (overlap == null) {
                continue;
            }
            CourseAccumulation spanAcc = sumFractionalSpanDoses(query, span, overlap);
            taken = taken.plus(spanAcc.taken());
            nonComparable |= spanAcc.nonComparable();
        }
        return new CourseAccumulation(taken, true, nonComparable);
    }

    private static FractionalOverlap fractionalSpanOverlap(StepSpan span, ExactAmount totalDays,
                                                           ExactAmount wFrom, ExactAmount wTo) {
        if (span.start().sameValue(span.end()) && span.step().doseCount() > 0) {
            boolean inside = !wFrom.isAbove(span.start())
                    && (wTo.isAbove(span.start()) || span.start().sameValue(totalDays) && wTo.sameValue(totalDays));
            return inside ? new FractionalOverlap(span.start(), span.end()) : null;
        }
        if (!wTo.isAbove(span.start())) {
            return null;
        }
        ExactAmount overlapStart = wFrom.isAbove(span.start()) ? wFrom : span.start();
        ExactAmount overlapEnd = wTo.isAbove(span.end()) ? span.end() : wTo;
        return overlapEnd.isAbove(overlapStart) ? new FractionalOverlap(overlapStart, overlapEnd) : null;
    }

    private CourseAccumulation sumFractionalSpanDoses(WindowQuery query, StepSpan span, FractionalOverlap overlap) {
        int stepOffset = span.start().wholeValue();
        DayOfWeek stepFirst = stepOffset < 0 ? null : query.day0().plus(stepOffset);
        ExactAmount taken = ExactAmount.ZERO;
        boolean nonComparable = false;
        for (int i = 0; i < span.step().doses().size(); i++) {
            SigReading.TimedDose dose = span.step().doses().get(i);
            ExactAmount times = dose.dose() == null ? null
                    : windowAdministrationsFractional(span, dose, overlap.start(), overlap.end(), stepFirst);
            if (times == null || times.isZero()) {
                continue;
            }
            ExactAmount one = inUnitsOf(query.maximum(), dose.dose(), span.units().get(i), placesOf(dose),
                    query.ingredient(), query.bareAsUnits());
            if (one == null) {
                nonComparable = true;
            } else {
                taken = taken.plus(one.times(times));
            }
        }
        return new CourseAccumulation(taken, true, nonComparable);
    }

    private static Set<ExactAmount> fractionalWindowStarts(List<StepSpan> spans, ExactAmount wLen,
                                                           ExactAmount maxStart) {
        Set<ExactAmount> starts = new TreeSet<>(ExactAmount::compareValueTo);
        starts.add(ExactAmount.ZERO);
        starts.add(maxStart);
        int maxInt = maxStart.floorUnits();
        // Bound both generated starts and the later sweep over every dose at each start.
        long doses = spans.stream().mapToLong(span -> span.step().doses().size()).sum();
        long startsBound = maxInt + 3L + spans.size() * 2L
                + (maxInt + 1L) * spans.stream().filter(span -> span.start().wholeValue() < 0).count();
        if (startsBound > 4096 || startsBound * doses > 100_000) return null;
        for (int w = 0; w <= maxInt; w++) {
            starts.add(ExactAmount.of(w));
        }
        for (StepSpan span : spans) {
            if (!span.start().isAbove(maxStart)) {
                starts.add(span.start());
            }
            if (span.end().isAbove(wLen)) {
                ExactAmount rightAlign = span.end().minus(wLen);
                if (!rightAlign.isAbove(maxStart)) {
                    starts.add(rightAlign);
                }
            }
            if (span.start().wholeValue() < 0) {
                for (int k = 1; k <= maxInt + 1; k++) {
                    ExactAmount shifted = span.start().plus(ExactAmount.of(k));
                    if (shifted.isAbove(maxStart)) {
                        break;
                    }
                    starts.add(shifted);
                }
            }
        }
        return starts;
    }

    private static ExactAmount windowAdministrationsFractional(StepSpan span, SigReading.TimedDose dose,
                                                               ExactAmount overlapStart, ExactAmount overlapEnd,
                                                               DayOfWeek stepFirst) {
        Schedule schedule = dose.schedule();
        if (schedule == null) {
            return span.step().doseCount() > 0 ? ExactAmount.of(span.step().doseCount()) : null;
        }
        if (schedule.isEveryFewMinutes() && span.step().doseCount() <= 0) {
            return null;
        }
        if (schedule.isOnce()) {
            return overlapStart.sameValue(span.start()) ? ExactAmount.ONE : ExactAmount.ZERO;
        }
        if (span.start().sameValue(span.end())) {
            return span.step().doseCount() > 0 ? ExactAmount.of(span.step().doseCount()) : ExactAmount.ZERO;
        }
        ExactAmount times;
        if (schedule.isHourly() || schedule.isEveryFewMinutes() || schedule.days() == 1) {
            times = schedule.mostInWindow(overlapEnd.minus(overlapStart), 0, stepFirst);
        } else {
            int localFrom = overlapStart.minus(span.start()).ceilingUnits();
            int localTo = overlapEnd.minus(span.start()).ceilingUnits();
            times = localTo <= localFrom ? ExactAmount.ZERO
                    : schedule.mostInWindow(ExactAmount.of((long) localTo - localFrom), localFrom, stepFirst);
        }
        ExactAmount doses = ExactAmount.of(span.step().doseCount());
        return span.step().doseCount() > 0 && times.isAbove(doses) ? doses : times;
    }

    /** Checks per-dose maxima across simultaneous overlapping steps (such as parallel eyes or co-timed schedules). */
    private SigDoubt checkEachTime(List<StepSpan> spans, SigPhrase.Maximum maximum, int ingredient,
                                   boolean bareAsUnits) {
        ExactAmount limit = maximum.unit().inBaseUnits(maximum.amount());
        boolean combineSimultaneous = maximum.unit() != DoseUnit.DOSE;
        SigDoubt verdict = null;
        List<LocatedDose> all = new ArrayList<>();
        for (StepSpan span : spans) {
            for (int i = 0; i < span.step().doses().size(); i++) {
                SigReading.TimedDose timed = span.step().doses().get(i);
                if (timed.dose() == null) {
                    continue;
                }
                ExactAmount one = inUnitsOf(maximum, timed.dose(), span.units().get(i), placesOf(timed),
                        ingredient, bareAsUnits);
                if (one == null) {
                    verdict = SigDoubt.MAXIMUM_NOT_COMPARABLE;
                    continue;
                }
                if (one.isAbove(limit)) {
                    return SigDoubt.DOSE_OVER_MAXIMUM;
                }
                all.add(new LocatedDose(span, timed, one));
            }
        }
        if (!combineSimultaneous) {
            return verdict;
        }
        int remainingComparisons = 100_000;
        for (int i = 0; i < all.size(); i++) {
            LocatedDose seed = all.get(i);
            if (isBareDoseCountMode(maximum, seed.timed().dose(), bareAsUnits)) {
                continue;
            }
            List<LocatedDose> group = new ArrayList<>();
            group.add(seed);
            ExactAmount sum = seed.amount();
            for (int j = i + 1; j < all.size(); j++) {
                LocatedDose cand = all.get(j);
                if (isBareDoseCountMode(maximum, cand.timed().dose(), bareAsUnits)) {
                    continue;
                }
                remainingComparisons -= group.size();
                if (remainingComparisons < 0) return SigDoubt.MAXIMUM_NOT_COMPARABLE;
                if (group.stream().allMatch(existing -> sharesAdministrationMoment(existing, cand))) {
                    group.add(cand);
                    sum = sum.plus(cand.amount());
                    if (sum.isAbove(limit)) {
                        return SigDoubt.DOSE_OVER_MAXIMUM;
                    }
                }
            }
        }
        return verdict;
    }

    private record LocatedDose(StepSpan span, SigReading.TimedDose timed, ExactAmount amount) {
    }

    private static boolean sharesAdministrationMoment(LocatedDose a, LocatedDose b) {
        if (a.span() != b.span()) {
            boolean overlaps = a.span().end().isAbove(b.span().start()) && b.span().end().isAbove(a.span().start());
            if (!overlaps) {
                return false;
            }
        }
        Schedule sa = a.timed().schedule();
        Schedule sb = b.timed().schedule();
        if (sa != null && sb != null && sa.isOnce() && sb.isOnce() && !a.span().start().sameValue(b.span().start())) {
            return false;
        }
        return canShareMoment(sa, sb);
    }

    private static boolean canShareMoment(Schedule a, Schedule b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.isAtOtherTimesThan(b)) {
            return false;
        }
        if (!a.weekdays().isEmpty() && !b.weekdays().isEmpty()
                && Collections.disjoint(a.weekdays(), b.weekdays())) {
            return false;
        }
        return !a.sharesDaysWith(b) && !b.sharesDaysWith(a);
    }

    private static boolean isBareDoseCountMode(SigPhrase.Maximum maximum, Dose dose, boolean bareAsUnits) {
        return maximum.unit() == DoseUnit.UNSTATED && dose.unit().isStrength() && !bareAsUnits;
    }

    /** Synthetic sweep horizon for a single open-length step so every periodic phase is checked once. */
    private static ExactAmount openHorizon(SigReading.Step step, SigPhrase.Maximum maximum) {
        int period = combinedPeriod(step);
        int windowDays = Math.max(1, maximum.days());
        long spanDays = (long) period + windowDays - 1L;
        return ExactAmount.of(Math.min(Timetable.LONGEST.wholeValue(), spanDays));
    }

    private static boolean hasNoSchedule(SigReading.Step step) {
        return step.doses().stream().allMatch(dose -> dose.schedule() == null);
    }

    private static boolean isOnlyOnceDoses(SigReading.Step step) {
        boolean anyOnce = false;
        for (SigReading.TimedDose dose : step.doses()) {
            if (dose.schedule() == null) {
                continue;
            }
            if (!dose.schedule().isOnce()) {
                return false;
            }
            anyOnce = true;
        }
        return anyOnce;
    }

    private static int combinedPeriod(SigReading.Step step) {
        long period = 1;
        boolean hasWeekdays = false;
        for (SigReading.TimedDose dose : step.doses()) {
            Schedule schedule = dose.schedule();
            if (schedule != null && schedule.days() > 1) {
                period = lcmCapped(period, schedule.days(), MAX_PERIOD_SWEEP);
            }
            if (schedule != null && !schedule.weekdays().isEmpty()) {
                hasWeekdays = true;
            }
        }
        if (hasWeekdays) {
            period = lcmCapped(period, 7, MAX_PERIOD_SWEEP);
        }
        return (int) period;
    }

    private static long lcmCapped(long a, long b, long cap) {
        long g = gcd(a, b);
        long div = a / g;
        return div > cap / b ? cap : div * b;
    }

    private static long gcd(long a, long b) {
        long x = a;
        long y = b;
        while (y != 0) {
            long t = x % y;
            x = y;
            y = t;
        }
        return Math.max(1, x);
    }

    /**
     * What a step comes to when only its maximum says how often: {@code 1 tab prn, max 4 per day x 10 days}. Like a
     * range, it is counted at the highest use.
     *
     * @param step     SigReading.Step the step
     * @param resolved UnitCount resolved dispensing units for the step's single dose
     * @param maximum  List of SigPhrase.Maximum the maxima of the direction
     * @param first    DayOfWeek first day of the step, or {@code null} when unknown
     * @return ExactAmount the most units of the product, or {@code null} when the maximum does not say it
     */
    ExactAmount most(SigReading.Step step, UnitCount resolved, List<SigPhrase.Maximum> maximum, DayOfWeek first) {
        if (step.doses().size() != 1 || maximum.size() != 1) {
            return null;
        }
        SigReading.TimedDose dose = step.doses().getFirst();
        boolean open = dose.schedule() == null || isOfDaysWithADose(dose, maximum.getFirst());
        return open ? upToAll(step, resolved, maximum, first) : null;
    }

    /**
     * What a step comes to when every periodic maximum in {@code maxima} holds simultaneously.
     *
     * @param step     SigReading.Step the step
     * @param resolved UnitCount resolved dispensing units for the step's single dose
     * @param maxima   List of SigPhrase.Maximum periodic maxima (all with {@code days() > 0})
     * @param first    DayOfWeek first day of the step, or {@code null} when unknown
     * @return ExactAmount tightest achievable course amount across all periodic maxima, or {@code null} when unclear
     */
    ExactAmount upToAll(SigReading.Step step, UnitCount resolved, List<SigPhrase.Maximum> maxima, DayOfWeek first) {
        if (maxima.isEmpty() || step.doses().size() != 1) {
            return null;
        }
        SigReading.TimedDose dose = step.doses().getFirst();
        int places = placesOf(dose);
        if (places > 1 && maxima.stream().anyMatch(limit -> limit.perSite() != dose.site().organ())) {
            return null;
        }
        ExactAmount allowed = allowedPerSite(step, dose, resolved, maxima, first);
        return allowed == null ? null : allowed.times(places);
    }

    private ExactAmount allowedPerSite(SigReading.Step step, SigReading.TimedDose dose, UnitCount resolved,
                                       List<SigPhrase.Maximum> maxima, DayOfWeek first) {
        boolean open = dose.dose() != null && resolved != null && !resolved.max().isZero()
                && step.course() != null && step.doseCount() == 0
                && (dose.site() == null || dose.site().places() == 1 || !dose.wholeDose() && dose.site().places() > 1);
        if (!open) {
            return null;
        }
        List<PeriodCap> caps = new ArrayList<>(maxima.size());
        for (SigPhrase.Maximum limit : maxima) {
            if (limit.days() <= 0 || isStrengthWithoutUnit(limit)) {
                return null;
            }
            PeriodCap cap = perPeriodCap(dose.dose(), resolved, limit);
            if (cap == null || cap.amount().isZero()) {
                return null;
            }
            caps.add(cap);
        }
        Schedule schedule = dose.schedule();
        ExactAmount length = step.course().days();
        if (schedule != null && !resolved.isFixed()) {
            int days = length.wholeValue();
            for (PeriodCap cap : caps) {
                if (cap.days() > 1 && length.isAbove(ExactAmount.of(cap.days())) && days % cap.days() != 0) {
                    return partialPeriod(schedule, days, first, resolved, caps, cap.days());
                }
            }
        }
        ExactAmount largest = resolved.max();
        if (schedule != null && schedule.days() > 1 && !resolved.isFixed()
                && (schedule.isHourly() || schedule.isEveryFewDays())) {
            // An interval can be longer than a limit's window. Every administration must still
            // fit inside even the tightest limit, including one expressed per week.
            for (PeriodCap cap : caps) {
                if (largest.isAbove(cap.amount())) {
                    largest = cap.amount();
                }
            }
            // A partially filled extra slot in one window need not recur in the next. Treating
            // two small doses on different days as one full dose loses the spacing requirement.
            for (PeriodCap cap : caps) {
                if (cap.requiresPartialInterval(schedule, length, largest)) {
                    return null;
                }
            }
        }
        if (caps.size() == 1 && (schedule == null || schedule.days() == 1
                || schedule.isHourly() && schedule.times() > schedule.days())) {
            return acrossCourse(length, schedule, resolved.max(), caps.getFirst());
        }
        int days = length.wholeValue();
        if (days <= 0 || days > Timetable.LONGEST.wholeValue() || schedule == null) {
            return null;
        }
        if (schedule.days() > 1 && (schedule.parts() != null || !schedule.isRate() && !schedule.isEveryFewDays())) {
            return cappedTimetable(schedule, days, first, resolved.max(), caps);
        }
        return cappedRate(schedule, days, largest, caps);
    }

    /**
     * A partial period can overlap two different full windows. For example, with 2-3 tablets daily
     * and a maximum of 4 in any 7 days, taking 3 on day 8 leaves at most 1 on days 2-7, too little
     * for even one dose. The best eight-day total is 6 (3 on each end), not 4 + 3.
     *
     * <p>Use one repeating period only when the schedule and all limits permit the same pattern
     * to repeat. The prefix is as long as the final partial period.
     */
    private static ExactAmount partialPeriod(Schedule schedule, int days, DayOfWeek first, UnitCount dose,
                                              List<PeriodCap> caps, int period) {
        if (days <= 0 || days > Timetable.LONGEST.wholeValue() || dose.min().isZero()
                || schedule.days() <= 0
                || caps.stream().anyMatch(cap -> cap.days() != 1 && cap.days() != period)) {
            return null;
        }
        int prefix = days % period;
        int suffix = period - prefix;
        int times = schedule.timesADay();
        int recurring = Integer.MAX_VALUE;
        if (schedule.days() > 1 && (schedule.isHourly() || schedule.isEveryFewDays())) {
            // A PRN interval can restart after a gap. Each part can hold a dose at its start,
            // but the pair needs room for a full interval before its first dose repeats.
            if (schedule.times() > schedule.days() && caps.stream().anyMatch(cap -> cap.days() == 1)) {
                return null;
            }
            prefix = Math.ceilDiv(prefix * schedule.times(), schedule.days());
            suffix = Math.ceilDiv(suffix * schedule.times(), schedule.days());
            recurring = period * schedule.times() / schedule.days();
            times = 1;
        } else if (schedule.days() > 1) {
            if (period % schedule.days() != 0 || schedule.isRate()) {
                return null;
            }
            Timetable table = schedule.timetable();
            Timetable.Count head = table.between(0, prefix, first);
            Timetable.Count tail = table.between(prefix, period, first);
            if (times <= 0 || head.least() != head.most() || tail.least() != tail.most()
                    || head.most() % times != 0 || tail.most() % times != 0) {
                return null;
            }
            prefix = Math.toIntExact(head.most() / times);
            suffix = Math.toIntExact(tail.most() / times);
        }
        ExactAmount daily = dose.max().times(times);
        ExactAmount amount = daily.times(prefix + suffix);
        int count = Math.multiplyExact(times, prefix + suffix);
        for (PeriodCap cap : caps) {
            if (cap.days() == 1) {
                if (daily.isAbove(cap.amount())) {
                    daily = cap.amount();
                }
            } else {
                count = Math.min(count, cap.doses().floorUnits());
                if (amount.isAbove(cap.amount())) {
                    amount = cap.amount();
                }
            }
        }
        int full = wholeDoses(daily, dose.max()).wholeValue();
        RangedDay day = new RangedDay(dose, full, daily.minus(dose.max().times(full)));
        ExactAmount best = day.repeatedAmount(prefix, suffix, days / period, count, amount);
        // If the upper bound needs more intervals than fit, a drifting schedule could differ.
        return count <= recurring || best.sameValue(day.repeatedAmount(prefix, suffix, days / period, recurring, amount))
                ? best : null;
    }

    /** A treatment day fits several full doses and possibly one more by reducing the others. */
    private record RangedDay(UnitCount dose, int full, ExactAmount remainder) {

        private ExactAmount capacity(int days, int administrations) {
            int largest = Math.min(full * days, administrations);
            return dose.max().times(largest).plus(remainder.times(Math.min(days, administrations - largest)));
        }

        /**
         * Split each period into a prefix the length of the trailing part, and a suffix. Remove
         * the lightest prefix from the course. What remains pairs into whole windows on either
         * side, each with a prefix at least that heavy. Repeating the best such pair and its prefix
         * therefore attains the optimum and respects every rolling window.
         *
         * <p>For each possible suffix dose count, reserve its minimum amount and give the prefix
         * as much as possible. Once a pair fills the cap, further suffix doses can only shrink
         * the prefix. The loop is bounded by scheduled administrations, independent of dose scale.
         */
        ExactAmount repeatedAmount(int prefix, int suffix, int periods, int count, ExactAmount cap) {
            int slots = suffix * (full + (remainder.isZero() ? 0 : 1));
            ExactAmount best = ExactAmount.ZERO;
            for (int n = 0; n <= Math.min(count, slots); n++) {
                ExactAmount available = cap.minus(dose.min().times(n));
                int headCount = Math.min(count - n, wholeDoses(available, dose.min()).wholeValue());
                ExactAmount head = capacity(prefix, headCount);
                if (head.isAbove(available)) {
                    head = available;
                }
                ExactAmount pair = head.plus(capacity(suffix, n));
                boolean filled = !cap.isAbove(pair);
                ExactAmount total = (filled ? cap : pair).times(periods).plus(head);
                if (total.isAbove(best)) {
                    best = total;
                }
                if (filled) {
                    break;
                }
            }
            return best;
        }
    }

    /** Keep the number of whole administrations behind a limit, even for a ranged dose. */
    private record PeriodCap(int days, ExactAmount amount, ExactAmount doses) {

        /** At q5h, four full intervals fit per day. A fifth dose can fit once, not every day. */
        boolean requiresPartialInterval(Schedule schedule, ExactAmount course, ExactAmount dose) {
            long intervals = (long) schedule.times() * days;
            if (intervals % schedule.days() == 0) {
                return false;
            }
            long whole = intervals / schedule.days();
            ExactAmount full = dose.times(ExactAmount.of(whole));
            return course.isAbove(ExactAmount.of(days)) && amount.isAbove(full) && full.plus(dose).isAbove(amount);
        }

        /**
         * Spread the allowed doses over treatment days, filling the largest doses first.
         * For 3-4 tablets with a daily limit of 6, a second administration adds at most
         * 2 tablets to that day's total (3 + 3 instead of 4). Three doses over two
         * treatment days therefore allow 10 tablets, even with a weekly limit of 11.
         */
        ExactAmount onDays(int treatmentDays, DailyLimit daily) {
            if (days == 1 || daily == null) {
                return amount;
            }
            ExactAmount full = daily.fullDoses().times(treatmentDays);
            if (!doses.isAbove(full)) {
                return amount;
            }
            ExactAmount achievable = daily.maxDose().times(full)
                    .plus(daily.remainder().times(doses.minus(full)));
            return amount.isAbove(achievable) ? achievable : amount;
        }
    }

    /** How many maximum-size doses fit each day and how much room remains for a smaller dose. */
    private record DailyLimit(ExactAmount maxDose, ExactAmount fullDoses, ExactAmount remainder) {
        static DailyLimit of(ExactAmount dose, List<PeriodCap> caps) {
            ExactAmount daily = null;
            for (PeriodCap cap : caps) {
                if (cap.days() == 1 && (daily == null || daily.isAbove(cap.amount()))) {
                    daily = cap.amount();
                }
            }
            if (daily == null) {
                return null;
            }
            ExactAmount full = wholeDoses(daily, dose);
            return new DailyLimit(dose, full, daily.minus(full.times(dose)));
        }
    }

    /** PRN intervals permit postponing a dose. A rolling bound lets an interval restart after a gap. */
    private static ExactAmount cappedRate(Schedule schedule, int days, ExactAmount dose, List<PeriodCap> caps) {
        if (schedule.days() > 1) {
            caps.add(new PeriodCap(schedule.days(), dose.times(schedule.times()), ExactAmount.of(schedule.times())));
        }
        return cappedCourse(days, dose, caps, schedule, null);
    }

    /** A start weekday may be omitted only if all possible starts give the same capped total. */
    private static ExactAmount cappedTimetable(Schedule schedule, int days, DayOfWeek first,
                                                ExactAmount dose, List<PeriodCap> caps) {
        Timetable table = schedule.timetable();
        if (table.some() > 0) {
            return cappedUnspecifiedDays(table, schedule.timesADay(), days, dose, caps);
        }
        if (first != null || table.weekdays().isEmpty()) {
            return cappedCourse(days, dose, caps, schedule, table.prefix(days, first));
        }
        ExactAmount result = null;
        for (DayOfWeek start : DayOfWeek.values()) {
            ExactAmount total = cappedCourse(days, dose, caps, schedule, table.prefix(days, start));
            if (result != null && !result.sameValue(total)) {
                return null;
            }
            result = total;
        }
        return result;
    }

    /**
     * For "BID 5 days a week" every chosen day has two administrations. Count whole blocks
     * without inventing weekdays. A shorter window or a partial block needs their positions.
     */
    private static ExactAmount cappedUnspecifiedDays(Timetable table, int timesPerDay, int days,
                                                      ExactAmount dose, List<PeriodCap> caps) {
        if (timesPerDay <= 0 || caps.stream().anyMatch(cap -> cap.days() != 1 && cap.days() != table.each())) {
            return null;
        }
        DailyLimit daily = DailyLimit.of(dose, caps);
        ExactAmount total = ExactAmount.ZERO;
        for (int start = 0; start < days; start += table.each()) {
            // An outer cycle (three weeks on, one off) can remove entire blocks.
            Timetable.Count count = table.between(start, Math.min(days, start + table.each()), null);
            if (count.least() != count.most() || count.most() % timesPerDay != 0) {
                return null;
            }
            int active = Math.toIntExact(count.most() / timesPerDay);
            ExactAmount block = dose.times(ExactAmount.of(count.most()));
            for (PeriodCap cap : caps) {
                ExactAmount bound = cap.days() == 1 ? cap.amount().times(active) : cap.onDays(active, daily);
                if (block.isAbove(bound)) {
                    block = bound;
                }
            }
            total = total.plus(block);
        }
        return total;
    }

    /**
     * The best total through day d is bounded by yesterday's total plus today's scheduled doses,
     * and by the total before each rolling window plus its cap. Continuous rates retain their
     * cumulative bound so hourly intervals crossing midnight are never rounded once per day.
     */
    private static ExactAmount cappedCourse(int days, ExactAmount dose, List<PeriodCap> caps,
                                            Schedule schedule, Timetable.Prefix timetable) {
        DailyLimit daily = DailyLimit.of(dose, caps);
        // A daily limit below the top of the range restricts every administration.
        if (daily != null && daily.fullDoses().isZero()) {
            dose = daily.remainder();
        }
        int[] active = new int[days + 1];
        ExactAmount[] dp = new ExactAmount[days + 1];
        dp[0] = ExactAmount.ZERO;
        for (int d = 1; d <= days; d++) {
            active[d] = active[d - 1] + (timetable == null || timetable.onDay(d - 1) > 0 ? 1 : 0);
            ExactAmount best = timetable == null
                    ? dose.times(ExactAmount.of(Math.ceilDiv((long) d * schedule.times(), schedule.days())))
                    : dp[d - 1].plus(dose.times(ExactAmount.of(timetable.onDay(d - 1))));
            for (PeriodCap cap : caps) {
                int start = Math.max(0, d - cap.days());
                ExactAmount candidate = dp[start].plus(cap.onDays(active[d] - active[start], daily));
                if (best.isAbove(candidate)) {
                    best = candidate;
                }
            }
            dp[d] = best;
        }
        return dp[days];
    }

    /** Achievable dispensing units allowed within one period of {@code limit}, or {@code null} when unclear. */
    private PeriodCap perPeriodCap(Dose one, UnitCount resolved, SigPhrase.Maximum limit) {
        if (limit.unit() == DoseUnit.DOSE) {
            return limit.amount().wholeValue() > 0
                    ? new PeriodCap(limit.days(), resolved.max().times(limit.amount()), limit.amount()) : null;
        }
        ExactAmount effectiveLimit = product.capInResolvedUnits(one, resolved, limit);
        if (effectiveLimit == null) {
            return null;
        }
        if (product.quantityUnit(one).isEmpty() && !resolved.isFixed()) {
            effectiveLimit = attainableLimit(effectiveLimit, resolved);
            if (effectiveLimit == null) {
                return null;
            }
        }
        // whole doses only: "2 tabs, max 5 tabs per day" is 4, "1-2 tabs, max 5 tabs per day" is 5
        ExactAmount minDose = resolved.min().isZero() ? resolved.max() : resolved.min();
        ExactAmount doses = wholeDoses(effectiveLimit, minDose);
        ExactAmount amount = resolved.max().times(doses);
        return new PeriodCap(limit.days(), amount.isAbove(effectiveLimit) ? effectiveLimit : amount, doses);
    }

    /**
     * Use the coarsest supported division that expresses both ends of the dose range. For half to one
     * 5 mg tablet, a 12 mg daily limit allows four halves. The remaining 2 mg cannot carry into tomorrow.
     */
    private ExactAmount attainableLimit(ExactAmount limit, UnitCount range) {
        int maxParts = product.isSplittable() ? 4 : 1;
        for (int parts = 1; parts <= maxParts; parts *= 2) {
            if (range.min().times(parts).wholeValue() >= 0 && range.max().times(parts).wholeValue() >= 0) {
                return ExactAmount.fraction(limit.times(parts).floorUnits(), parts);
            }
        }
        return null;
    }

    /**
     * Multiplies the per-period cap across full periods and bounds any partial trailing period. Scheduled PRN courses
     * take the exact schedule-bounded remainder; unscheduled PRN courses with a partial trailing period withhold
     * because neither rolling-window doubling nor pro-rating is safe without a dosing interval.
     */
    private static ExactAmount acrossCourse(ExactAmount courseDays, Schedule schedule, ExactAmount dose,
                                            PeriodCap cap) {
        ExactAmount periodDays = ExactAmount.of(cap.days());
        ExactAmount fullPeriods = wholeDoses(courseDays, periodDays);
        ExactAmount remDays = courseDays.minus(periodDays.times(fullPeriods));
        ExactAmount base = cap.amount().times(fullPeriods);
        if (remDays.isZero()) {
            return base;
        }
        if (schedule == null) {
            return null;
        }
        ExactAmount remBySchedule = dose.times(schedule.mostInWindow(remDays, 0, null));
        return base.plus(remBySchedule.isAbove(cap.amount()) ? cap.amount() : remBySchedule);
    }

    private static ExactAmount wholeDoses(ExactAmount limit, ExactAmount one) {
        if (one.isZero()) {
            return ExactAmount.ZERO;
        }
        return ExactAmount.of(limit.dividedBy(one).floorUnits());
    }

    /** {@code max 4000/day}: nobody takes that many units, so it is a strength without its unit. */
    private static boolean isStrengthWithoutUnit(SigPhrase.Maximum limit) {
        return limit.unit() == DoseUnit.UNSTATED && limit.amount().isAbove(MOST_UNITS);
    }

    /** {@code at bedtime as needed, max 3 nights a week}. */
    private static boolean isOfDaysWithADose(SigReading.TimedDose dose, SigPhrase.Maximum limit) {
        return dose.schedule().isOnceADay() && limit.unit() == DoseUnit.DOSE && limit.days() > 1
                && ExactAmount.of(limit.days()).isAbove(limit.amount());
    }

    /** {@code 2 tabs prn, max 1 tab per day}: checked uniformly across every step in a single-step or multi-step course. */
    private boolean isLessThanOneDose(List<StepSpan> spans, SigPhrase.Maximum maximum, int ingredient,
                                      boolean bareAsUnits) {
        ExactAmount limit = maximum.unit().inBaseUnits(maximum.amount());
        for (StepSpan span : spans) {
            for (int i = 0; i < span.step().doses().size(); i++) {
                SigReading.TimedDose timed = span.step().doses().get(i);
                Dose dose = timed.dose();
                if (dose == null || maximum.unit() == DoseUnit.UNSTATED && !dose.unit().isCounted() && !bareAsUnits) {
                    continue;
                }
                UnitCount resolved = span.units().get(i);
                ExactAmount one = inUnitsOf(maximum, dose, resolved, placesOf(timed), ingredient, bareAsUnits);
                // of a range, the smaller amount
                ExactAmount least;
                if (one == null) {
                    least = null;
                } else if (resolved != null && !resolved.max().isZero()) {
                    least = resolved.isFixed() ? one : one.times(resolved.min()).dividedBy(resolved.max());
                } else {
                    least = dose.isFixed() || dose.max().isZero()
                            ? one : one.times(dose.min()).dividedBy(dose.max());
                }
                if (least != null && least.isAbove(limit)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** One administration in what the maximum counts, or {@code null} when the two cannot be compared. */
    private ExactAmount inUnitsOf(SigPhrase.Maximum maximum, Dose dose, UnitCount units, int places, int ingredient,
                                  boolean bareAsUnits) {
        DoseUnit unit = maximum.unit();
        boolean strength = dose.unit().isStrength();
        if (unit == DoseUnit.DOSE || unit == DoseUnit.UNSTATED && strength && !bareAsUnits) {
            return ExactAmount.ONE;
        }
        if (unit == DoseUnit.UNSTATED && strength) {
            return units == null ? null : units.max().times(places);
        }
        if (dose.unit().isCounted() && units != null && product.quantityUnit(dose).equals("g")) {
            // A bare limit could refer either to the written count or to the weight beside it.
            if (unit == DoseUnit.UNSTATED) {
                return null;
            }
            if (unit == DoseUnit.GRAM) {
                return unit.inBaseUnits(units.max()).times(places);
            }
        }
        if (unit.isStrength()) {
            ExactAmount drug = product.drugIn(dose, units, unit, ingredient);
            return drug == null ? null : drug.times(places);
        }
        // A pump or scoop may be dispensed by weight. A limit in pumps or scoops
        // still counts the written administrations in that unit, not the resolved grams.
        if (unit == dose.unit() && unit.isCounted() && units != null) {
            return dose.max().times(places);
        }
        boolean sameUnit = unit == dose.unit() || unit == DoseUnit.UNSTATED || dose.unit() == DoseUnit.UNSTATED;
        boolean counted = strength && product.isCountedIn(dose, unit);
        return units == null || !sameUnit && !counted ? null : units.max().times(places);
    }

    private int ingredientsFor(List<StepSpan> spans, DoseUnit unit) {
        if (!unit.isStrength()) {
            return 1;
        }
        int count = product.ingredientsIn(unit);
        boolean hasSecond = spans.stream().flatMap(span -> span.step().doses().stream())
                .map(SigReading.TimedDose::dose).filter(Objects::nonNull)
                .anyMatch(dose -> dose.second() != null || dose.strength() != null && dose.strength().second() != null);
        return hasSecond ? Math.max(count, 2) : count;
    }

    private static boolean isBareWithStrength(List<StepSpan> spans, SigPhrase.Maximum maximum) {
        if (maximum.unit() != DoseUnit.UNSTATED) {
            return false;
        }
        boolean hasStrength = false;
        for (StepSpan span : spans) {
            for (int i = 0; i < span.step().doses().size(); i++) {
                Dose dose = span.step().doses().get(i).dose();
                if (dose != null && dose.unit().isStrength()) {
                    if (span.units().get(i) == null) {
                        return false;
                    }
                    hasStrength = true;
                }
            }
        }
        return hasStrength;
    }

    private static SigDoubt combineVerdicts(List<SigDoubt> verdicts) {
        List<SigDoubt> distinct = verdicts.stream().distinct().toList();
        if (distinct.size() == 1) {
            return distinct.getFirst();
        }
        // All interpretations exceed the limit. Do not assume that reducing the frequency
        // will suffice if even one interpretation rules out the individual dose.
        return distinct.stream().allMatch(d -> d == SigDoubt.DOSE_OVER_MAXIMUM || d == SigDoubt.OVER_MAXIMUM)
                ? SigDoubt.DOSE_OVER_MAXIMUM : SigDoubt.MAXIMUM_NOT_COMPARABLE;
    }

    private static int placesOf(SigReading.TimedDose dose) {
        return dose.site() == null || dose.wholeDose() ? 1 : Math.max(1, dose.site().places());
    }

    private static ExactAmount addNullable(ExactAmount current, ExactAmount delta) {
        return current == null ? delta : current.plus(delta);
    }

    private static ExactAmount subtractNullable(ExactAmount current, ExactAmount delta) {
        return current == null ? ExactAmount.ZERO.minus(delta) : current.minus(delta);
    }
}
