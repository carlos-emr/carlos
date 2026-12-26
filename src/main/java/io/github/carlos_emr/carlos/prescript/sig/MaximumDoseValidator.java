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
        } else if (step.doseCount() > 0 && hasNoSchedule(step)) {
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
            return checkEachTime(query.spans(), maximum, query.ingredient(), query.bareAsUnits());
        }
        if (maximum.unit() != DoseUnit.DOSE
                && isLessThanOneDose(query.spans(), maximum, query.ingredient(), query.bareAsUnits())) {
            return SigDoubt.OVER_MAXIMUM;
        }
        SigDoubt overDoubt = maximum.days() == 0 && (query.singleStep() || maximum.unit() == DoseUnit.UNSTATED)
                ? SigDoubt.MAXIMUM_NOT_COMPARABLE : SigDoubt.OVER_MAXIMUM;
        if (maximum.days() == 0 && !query.openLength()) {
            return checkWholeCourse(query, overDoubt);
        }
        if (query.totalDays().isAbove(Timetable.LONGEST)) {
            return null;
        }
        return checkRollingWindows(query, overDoubt);
    }

    private SigDoubt checkRollingWindows(InterpretationQuery query, SigDoubt overDoubt) {
        int windowDays = Math.max(1, query.maximum().days());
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
        if (dose.dose() == null || (schedule == null ? window.doseCount() <= 0 : schedule.isEveryFewMinutes())) {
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
        if (schedule.isEveryFewMinutes()) {
            return null;
        }
        if (schedule.isOnce()) {
            return overlapStart.sameValue(span.start()) ? ExactAmount.ONE : ExactAmount.ZERO;
        }
        if (span.start().sameValue(span.end())) {
            return span.step().doseCount() > 0 ? ExactAmount.of(span.step().doseCount()) : ExactAmount.ZERO;
        }
        ExactAmount times;
        if (schedule.isHourly() || schedule.days() == 1) {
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
                    return SigDoubt.OVER_MAXIMUM;
                }
                all.add(new LocatedDose(span, timed, one));
            }
        }
        if (!combineSimultaneous) {
            return verdict;
        }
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
                if (group.stream().allMatch(existing -> sharesAdministrationMoment(existing, cand))) {
                    group.add(cand);
                    sum = sum.plus(cand.amount());
                    if (sum.isAbove(limit)) {
                        return SigDoubt.OVER_MAXIMUM;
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
        return open ? upTo(step, resolved, maximum.getFirst(), first) : null;
    }

    /**
     * What a step comes to when no more is taken than the maximum allows, expressed in resolved dispensing units.
     *
     * @param step     Step a step
     * @param resolved UnitCount resolved dispensing units for the step's single dose
     * @param limit    Maximum a written maximum
     * @param first    DayOfWeek first day of the step, or {@code null} when unknown
     * @return ExactAmount the largest amount in resolved units of the product, or {@code null} when it cannot be said
     */
    ExactAmount upTo(SigReading.Step step, UnitCount resolved, SigPhrase.Maximum limit, DayOfWeek first) {
        if (step.doses().size() != 1) {
            return null;
        }
        SigReading.TimedDose dose = step.doses().getFirst();
        boolean open = dose.dose() != null && resolved != null && !resolved.max().isZero()
                && step.course() != null && step.doseCount() == 0 && limit.days() > 0
                && (dose.site() == null || dose.site().places() == 1);
        if (!open || isStrengthWithoutUnit(limit)) {
            return null;
        }
        ExactAmount each = perPeriodCap(dose.dose(), resolved, limit);
        if (each == null || each.isZero()) {
            return null;
        }
        return acrossCourse(step, dose, resolved, limit, each, first);
    }

    /**
     * What a step comes to when every periodic maximum in {@code maxima} holds simultaneously, computed by an
     * iterative bottom-up shortest-path DP over {@code [0, courseDays]}.
     *
     * @param step     SigReading.Step the step
     * @param resolved UnitCount resolved dispensing units for the step's single dose
     * @param maxima   List of SigPhrase.Maximum periodic maxima (all with {@code days() > 0})
     * @param first    DayOfWeek first day of the step, or {@code null} when unknown
     * @return ExactAmount tightest achievable course amount across all periodic maxima, or {@code null} when unclear
     */
    ExactAmount upToAll(SigReading.Step step, UnitCount resolved, List<SigPhrase.Maximum> maxima, DayOfWeek first) {
        if (maxima.isEmpty()) {
            return null;
        }
        if (maxima.size() == 1) {
            return upTo(step, resolved, maxima.getFirst(), first);
        }
        if (step.doses().size() != 1) {
            return null;
        }
        SigReading.TimedDose dose = step.doses().getFirst();
        boolean open = dose.dose() != null && resolved != null && !resolved.max().isZero()
                && step.course() != null && step.doseCount() == 0
                && (dose.site() == null || dose.site().places() == 1);
        if (!open) {
            return null;
        }
        int courseDays = step.course().days().wholeValue();
        if (courseDays <= 0 || courseDays > Timetable.LONGEST.wholeValue()) {
            return null;
        }
        int[] periods = new int[maxima.size()];
        ExactAmount[] caps = new ExactAmount[maxima.size()];
        boolean hasDailyLimit = false;
        for (int k = 0; k < maxima.size(); k++) {
            SigPhrase.Maximum limit = maxima.get(k);
            if (limit.days() <= 0 || isStrengthWithoutUnit(limit)) {
                return null;
            }
            ExactAmount cap = perPeriodCap(dose.dose(), resolved, limit);
            if (cap == null || cap.isZero()) {
                return null;
            }
            periods[k] = limit.days();
            caps[k] = cap;
            hasDailyLimit |= limit.days() == 1;
        }
        Schedule schedule = dose.schedule();
        if (schedule == null && !hasDailyLimit) {
            return null;
        }
        ExactAmount[] dp = new ExactAmount[courseDays + 1];
        dp[0] = ExactAmount.ZERO;
        boolean multiDaySchedule = schedule != null && !schedule.isHourly() && schedule.days() > 1;
        ExactAmount dailyMax = multiDaySchedule
                ? resolved.max().times(maxWindowDoses(schedule, ExactAmount.ONE, first)) : null;
        ExactAmount periodMax = multiDaySchedule
                ? resolved.max().times(maxWindowDoses(schedule, ExactAmount.of(schedule.days()), first)) : null;
        for (int d = 1; d <= courseDays; d++) {
            ExactAmount best = null;
            if (schedule != null) {
                if (schedule.isHourly() || schedule.days() <= 1) {
                    best = resolved.max().times(schedule.mostInWindow(ExactAmount.of(d), 0, first));
                } else {
                    best = dp[d - 1].plus(dailyMax);
                    int schedPeriod = schedule.days();
                    ExactAmount byPeriod = d <= schedPeriod ? periodMax : dp[d - schedPeriod].plus(periodMax);
                    if (best.isAbove(byPeriod)) {
                        best = byPeriod;
                    }
                }
            }
            for (int k = 0; k < periods.length; k++) {
                int p = periods[k];
                ExactAmount candidate = d <= p ? caps[k] : dp[d - p].plus(caps[k]);
                if (best == null || best.isAbove(candidate)) {
                    best = candidate;
                }
            }
            if (best == null) {
                return null;
            }
            dp[d] = best;
        }
        return dp[courseDays];
    }

    /** Achievable dispensing units allowed within one period of {@code limit}, or {@code null} when unclear. */
    private ExactAmount perPeriodCap(Dose one, UnitCount resolved, SigPhrase.Maximum limit) {
        if (limit.unit() == DoseUnit.DOSE) {
            return limit.amount().wholeValue() > 0 ? resolved.max().times(limit.amount()) : null;
        }
        ExactAmount effectiveLimit = product.capInResolvedUnits(one, resolved, limit);
        if (effectiveLimit == null) {
            return null;
        }
        boolean counted = product.quantityUnit(one).isEmpty();
        if (counted && !resolved.isFixed()
                && (!product.isSplittable() || resolved.min().wholeValue() > 0 && resolved.max().wholeValue() > 0)) {
            effectiveLimit = ExactAmount.of(effectiveLimit.floorUnits());
        }
        // whole doses only: "2 tabs, max 5 tabs per day" is 4, "1-2 tabs, max 5 tabs per day" is 5
        if (resolved.isFixed()) {
            ExactAmount doses = wholeDoses(effectiveLimit, resolved.max());
            return doses.isZero() ? null : resolved.max().times(doses);
        }
        ExactAmount minDose = resolved.min().isZero() ? resolved.max() : resolved.min();
        ExactAmount doses = wholeDoses(effectiveLimit, minDose);
        if (doses.isZero()) {
            return null;
        }
        ExactAmount each = resolved.max().times(doses);
        return each.isAbove(effectiveLimit) ? effectiveLimit : each;
    }

    /**
     * Multiplies the per-period cap across full periods and bounds any partial trailing period. Scheduled PRN courses
     * take the exact schedule-bounded remainder; unscheduled PRN courses with a partial trailing period withhold
     * because neither rolling-window doubling nor pro-rating is safe without a dosing interval.
     */
    private static ExactAmount acrossCourse(SigReading.Step step, SigReading.TimedDose dose, UnitCount resolved,
                                            SigPhrase.Maximum limit, ExactAmount each, DayOfWeek first) {
        ExactAmount courseDays = step.course().days();
        ExactAmount periodDays = ExactAmount.of(limit.days());
        ExactAmount fullPeriods = wholeDoses(courseDays, periodDays);
        ExactAmount remDays = courseDays.minus(periodDays.times(fullPeriods));
        ExactAmount base = each.times(fullPeriods);
        if (remDays.isZero()) {
            return base;
        }
        if (dose.schedule() == null) {
            return null;
        }
        ExactAmount remTimes = maxWindowDoses(dose.schedule(), remDays, first);
        ExactAmount remBySchedule = resolved.max().times(remTimes);
        ExactAmount remCapped = remBySchedule.isAbove(each) ? each : remBySchedule;
        return base.plus(remCapped);
    }

    /** Tightest achievable administration count for {@code schedule} over any window of {@code remDays}. */
    private static ExactAmount maxWindowDoses(Schedule schedule, ExactAmount remDays, DayOfWeek first) {
        if (schedule.isHourly() || schedule.days() <= 1) {
            return schedule.mostInWindow(remDays, 0, first);
        }
        int offsets = Math.min(schedule.days(), MAX_PERIOD_SWEEP);
        ExactAmount best = ExactAmount.ZERO;
        for (int from = 0; from < offsets; from++) {
            ExactAmount candidate = schedule.mostInWindow(remDays, from, first);
            if (candidate.isAbove(best)) {
                best = candidate;
            }
        }
        return best;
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
        if (unit.isStrength()) {
            ExactAmount drug = product.drugIn(dose, units, unit, ingredient);
            return drug == null ? null : drug.times(places);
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
        return distinct.size() == 1 ? distinct.getFirst() : SigDoubt.MAXIMUM_NOT_COMPARABLE;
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
