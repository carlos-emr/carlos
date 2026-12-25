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
                    : schedule.mostInWindow(ExactAmount.of(ovEnd - ovStart), ovStart - start, stepFirst);
            if (doseCount > 0) {
                ExactAmount cap = ExactAmount.of(doseCount);
                return times.isAbove(cap) ? cap : times;
            }
            return times;
        }
    }

    /**
     * Compares a single step with a maximum.
     *
     * @param step    SigReading.Step the step
     * @param units   List of UnitCount each dose of the step in units of the product, or {@code null} when not known
     * @param maximum SigPhrase.Maximum the most that may be taken
     * @param first   DayOfWeek first day of the step, or {@code null} when it is not known
     * @return SigDoubt what is wrong, or {@code null} when the step stays within the maximum or cannot be counted
     */
    SigDoubt check(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum, DayOfWeek first) {
        if (isStrengthWithoutUnit(maximum)) {
            return SigDoubt.MAXIMUM_NOT_COMPARABLE;
        }
        // "max 4 g per day" of tablets with 5 mg and 325 mg: evaluate each ingredient across the entire step first.
        int ingredients = ingredientsFor(step, maximum.unit());
        boolean bare = isBareWithStrength(step, units, maximum);
        int bareModes = bare ? 2 : 1;
        List<SigDoubt> verdicts = new ArrayList<>(ingredients * bareModes);
        for (int ingredient = 0; ingredient < ingredients; ingredient++) {
            for (int b = 0; b < bareModes; b++) {
                verdicts.add(checkStepInterpretation(step, units, maximum, ingredient, b == 1, first));
            }
        }
        return combineVerdicts(verdicts);
    }

    private SigDoubt checkStepInterpretation(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum,
                                             int ingredient, boolean bareAsUnits, DayOfWeek first) {
        if (maximum.days() == SigPhrase.Maximum.ONE_DOSE) {
            return checkEachTime(step, units, maximum, ingredient, bareAsUnits);
        }
        if (maximum.unit() != DoseUnit.DOSE && isLessThanOneDose(step, units, maximum, ingredient, bareAsUnits)) {
            return SigDoubt.OVER_MAXIMUM;
        }
        // Without weekdays, day 0 may as well be a Monday.
        int windows = windowsIn(step, maximum);
        int dayChoices = first == null && step.calendarDependent() ? 7 : 1;
        SigDoubt verdict = null;
        for (int d = 0; d < dayChoices; d++) {
            DayOfWeek start = first != null ? first : DayOfWeek.of(d + 1);
            for (int from = 0; from < windows; from++) {
                SigDoubt found = compare(step, units, maximum, ingredient, bareAsUnits, from, start);
                if (found == SigDoubt.OVER_MAXIMUM) {
                    return SigDoubt.OVER_MAXIMUM;
                }
                if (found != null) {
                    verdict = found;
                }
            }
        }
        return verdict;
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
        if (spans.isEmpty()) {
            return null;
        }
        if (isStrengthWithoutUnit(maximum)) {
            return SigDoubt.MAXIMUM_NOT_COMPARABLE;
        }
        int ingredients = ingredientsFor(spans, maximum.unit());
        boolean bare = isBareWithStrength(spans, maximum);
        int bareModes = bare ? 2 : 1;
        if (maximum.days() == SigPhrase.Maximum.ONE_DOSE) {
            List<SigDoubt> verdicts = new ArrayList<>(ingredients * bareModes);
            for (int ingredient = 0; ingredient < ingredients; ingredient++) {
                for (int b = 0; b < bareModes; b++) {
                    verdicts.add(checkCourseEachTime(spans, maximum, ingredient, b == 1));
                }
            }
            return combineVerdicts(verdicts);
        }
        if (totalDays.isAbove(Timetable.LONGEST)) {
            return null;
        }
        List<SigDoubt> verdicts = new ArrayList<>(ingredients * bareModes);
        for (int ingredient = 0; ingredient < ingredients; ingredient++) {
            for (int b = 0; b < bareModes; b++) {
                verdicts.add(checkCourseInterpretation(spans, totalDays, maximum, ingredient, b == 1, firstDay));
            }
        }
        return combineVerdicts(verdicts);
    }

    private SigDoubt checkCourseInterpretation(List<StepSpan> spans, ExactAmount totalDays, SigPhrase.Maximum maximum,
                                               int ingredient, boolean bareAsUnits, DayOfWeek firstDay) {
        boolean whole = maximum.days() == 0 && maximum.unit() != DoseUnit.UNSTATED;
        if (whole) {
            return checkWholeCourse(spans, maximum, ingredient, bareAsUnits, firstDay);
        }
        int horizon = totalDays.ceilingUnits();
        if (horizon <= 0) {
            return null;
        }
        int windowDays = Math.max(1, maximum.days());
        boolean calendar = firstDay == null && spans.stream().anyMatch(span -> span.step().calendarDependent());
        int dayChoices = calendar ? 7 : 1;
        boolean allInteger = totalDays.wholeValue() >= 0
                && spans.stream().allMatch(span -> span.start().wholeValue() >= 0 && span.end().wholeValue() >= 0);
        SigDoubt verdict = null;
        for (int d = 0; d < dayChoices; d++) {
            DayOfWeek day0 = firstDay != null ? firstDay : DayOfWeek.of(d + 1);
            SigDoubt found = allInteger
                    ? checkIntegerWindows(spans, horizon, windowDays, maximum, ingredient, bareAsUnits, day0)
                    : checkFractionalWindows(spans, totalDays, windowDays, maximum, ingredient, bareAsUnits, day0);
            if (found == SigDoubt.OVER_MAXIMUM) {
                return SigDoubt.OVER_MAXIMUM;
            }
            if (found != null) {
                verdict = found;
            }
        }
        return verdict;
    }

    /** Exact O(S) sum over all completed/counted steps for whole-course maxima, including zero-length doseCount steps. */
    private SigDoubt checkWholeCourse(List<StepSpan> spans, SigPhrase.Maximum maximum, int ingredient,
                                      boolean bareAsUnits, DayOfWeek firstDay) {
        ExactAmount limit = maximum.unit().inBaseUnits(maximum.amount());
        boolean calendar = firstDay == null && spans.stream().anyMatch(span -> span.step().calendarDependent());
        int dayChoices = calendar ? 7 : 1;
        SigDoubt verdict = null;
        for (int d = 0; d < dayChoices; d++) {
            DayOfWeek day0 = firstDay != null ? firstDay : DayOfWeek.of(d + 1);
            ExactAmount taken = ExactAmount.ZERO;
            boolean nonComparable = false;
            for (StepSpan span : spans) {
                int stepOffset = span.start().wholeValue();
                DayOfWeek stepFirst = stepOffset < 0 ? null : day0.plus(stepOffset);
                for (int i = 0; i < span.step().doses().size(); i++) {
                    SigReading.TimedDose dose = span.step().doses().get(i);
                    if (dose.dose() == null) {
                        continue;
                    }
                    ExactAmount times = wholeCourseAdministrations(span, dose, stepFirst);
                    if (times == null || times.isZero()) {
                        continue;
                    }
                    ExactAmount one = inUnitsOf(maximum, dose.dose(), span.units().get(i), placesOf(dose),
                            ingredient, bareAsUnits);
                    if (one == null) {
                        nonComparable = true;
                        continue;
                    }
                    taken = taken.plus(one.times(times));
                }
            }
            if (taken.isAbove(limit)) {
                return SigDoubt.OVER_MAXIMUM;
            }
            if (nonComparable) {
                verdict = SigDoubt.MAXIMUM_NOT_COMPARABLE;
            }
        }
        return verdict;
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

    /** Exact O(H + S) rolling-window sweep for integer-bounded courses. */
    private SigDoubt checkIntegerWindows(List<StepSpan> spans, int horizon, int windowDays, SigPhrase.Maximum maximum,
                                         int ingredient, boolean bareAsUnits, DayOfWeek day0) {
        int width = Math.min(horizon, windowDays);
        int maxStart = Math.max(0, horizon - width);
        ExactAmount limit = maximum.unit().inBaseUnits(maximum.amount());
        ExactAmount[] constDiff = new ExactAmount[horizon + 1];
        ExactAmount[] pointAdd = new ExactAmount[horizon];
        List<ActiveDose> active = new ArrayList<>();
        boolean nonComparable = false;
        boolean hasAny = false;
        for (StepSpan span : spans) {
            int s = span.start().wholeValue();
            int e = span.end().wholeValue();
            if (s >= e) {
                continue;
            }
            DayOfWeek stepFirst = day0.plus(s);
            int doseCount = span.step().doseCount();
            for (int i = 0; i < span.step().doses().size(); i++) {
                SigReading.TimedDose dose = span.step().doses().get(i);
                Schedule schedule = dose.schedule();
                if (dose.dose() == null) {
                    continue;
                }
                if (schedule == null ? doseCount <= 0 : schedule.isEveryFewMinutes()) {
                    continue;
                }
                hasAny = true;
                ExactAmount one = inUnitsOf(maximum, dose.dose(), span.units().get(i), placesOf(dose),
                        ingredient, bareAsUnits);
                if (one == null) {
                    nonComparable = true;
                    continue;
                }
                if (one.isZero()) {
                    continue;
                }
                if (schedule == null) {
                    active.add(new ActiveDose(s, e, one, null, null, stepFirst, doseCount));
                } else if (schedule.isOnce()) {
                    pointAdd[s] = addNullable(pointAdd[s], one);
                } else if (doseCount == 0 && schedule.days() == 1) {
                    ExactAmount rate = one.times(schedule.times());
                    constDiff[s] = addNullable(constDiff[s], rate);
                    constDiff[e] = subtractNullable(constDiff[e], rate);
                } else {
                    Timetable.Prefix prefix = schedule.prefix(e - s, stepFirst);
                    if (doseCount == 0 && prefix != null && prefix.isAdditive() && e - s <= 4 * width) {
                        for (int day = s; day < e; day++) {
                            long count = prefix.onDay(day - s);
                            if (count > 0) {
                                ExactAmount add = count == 1 ? one : one.times(ExactAmount.of(count));
                                pointAdd[day] = addNullable(pointAdd[day], add);
                            }
                        }
                    } else {
                        active.add(new ActiveDose(s, e, one, schedule, prefix, stepFirst, doseCount));
                    }
                }
            }
        }
        if (!hasAny) {
            return null;
        }
        ExactAmount[] additivePref = new ExactAmount[horizon + 1];
        additivePref[0] = ExactAmount.ZERO;
        ExactAmount runningRate = ExactAmount.ZERO;
        for (int day = 0; day < horizon; day++) {
            if (constDiff[day] != null) {
                runningRate = runningRate.plus(constDiff[day]);
            }
            ExactAmount dayAmt = pointAdd[day] == null ? runningRate : runningRate.plus(pointAdd[day]);
            additivePref[day + 1] = dayAmt.isZero() ? additivePref[day] : additivePref[day].plus(dayAmt);
        }
        active.sort(Comparator.comparingInt(ActiveDose::start));
        int[] activeMaxEnd = new int[active.size()];
        for (int i = 0; i < active.size(); i++) {
            activeMaxEnd[i] = i == 0 ? active.get(i).end() : Math.max(activeMaxEnd[i - 1], active.get(i).end());
        }
        int firstActive = 0;
        for (int w = 0; w <= maxStart; w++) {
            int wEnd = w + width;
            while (firstActive < active.size() && activeMaxEnd[firstActive] <= w) {
                firstActive++;
            }
            ExactAmount taken = additivePref[wEnd].minus(additivePref[w]);
            for (int idx = firstActive; idx < active.size(); idx++) {
                ActiveDose ad = active.get(idx);
                if (ad.start() >= wEnd) {
                    break;
                }
                if (ad.end() <= w) {
                    continue;
                }
                int ovStart = Math.max(w, ad.start());
                int ovEnd = Math.min(wEnd, ad.end());
                ExactAmount times = ad.administrationsIn(ovStart, ovEnd);
                if (!times.isZero()) {
                    taken = taken.plus(ad.one().times(times));
                }
            }
            if (taken.isAbove(limit)) {
                return SigDoubt.OVER_MAXIMUM;
            }
        }
        return nonComparable ? SigDoubt.MAXIMUM_NOT_COMPARABLE : null;
    }

    /** Exact rolling-window sweep for courses with fractional day boundaries (e.g. hours or half-day repeats). */
    private SigDoubt checkFractionalWindows(List<StepSpan> spans, ExactAmount totalDays, int windowDays,
                                            SigPhrase.Maximum maximum, int ingredient, boolean bareAsUnits,
                                            DayOfWeek day0) {
        ExactAmount limit = maximum.unit().inBaseUnits(maximum.amount());
        ExactAmount wLen = ExactAmount.of(windowDays);
        if (wLen.isAbove(totalDays)) {
            wLen = totalDays;
        }
        ExactAmount maxStart = totalDays.minus(wLen);
        Set<ExactAmount> starts = fractionalWindowStarts(spans, wLen, maxStart);
        SigDoubt verdict = null;
        for (ExactAmount wFrom : starts) {
            ExactAmount wTo = wFrom.plus(wLen);
            ExactAmount taken = ExactAmount.ZERO;
            boolean nonComparable = false;
            for (StepSpan span : spans) {
                if (!wTo.isAbove(span.start())) {
                    continue;
                }
                ExactAmount overlapStart = wFrom.isAbove(span.start()) ? wFrom : span.start();
                ExactAmount overlapEnd = wTo.isAbove(span.end()) ? span.end() : wTo;
                if (!overlapEnd.isAbove(overlapStart)) {
                    continue;
                }
                int stepOffset = span.start().wholeValue();
                DayOfWeek stepFirst = stepOffset < 0 ? null : day0.plus(stepOffset);
                for (int i = 0; i < span.step().doses().size(); i++) {
                    SigReading.TimedDose dose = span.step().doses().get(i);
                    if (dose.dose() == null) {
                        continue;
                    }
                    ExactAmount times = windowAdministrationsFractional(span, dose, overlapStart, overlapEnd,
                            stepFirst);
                    if (times == null || times.isZero()) {
                        continue;
                    }
                    ExactAmount one = inUnitsOf(maximum, dose.dose(), span.units().get(i), placesOf(dose),
                            ingredient, bareAsUnits);
                    if (one == null) {
                        nonComparable = true;
                        continue;
                    }
                    taken = taken.plus(one.times(times));
                }
            }
            if (taken.isAbove(limit)) {
                return SigDoubt.OVER_MAXIMUM;
            }
            if (nonComparable) {
                verdict = SigDoubt.MAXIMUM_NOT_COMPARABLE;
            }
        }
        return verdict;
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
        ExactAmount times;
        if (schedule.isHourly() || schedule.days() == 1) {
            times = schedule.mostInWindow(overlapEnd.minus(overlapStart), 0, stepFirst);
        } else {
            int localFrom = overlapStart.minus(span.start()).ceilingUnits();
            int localTo = overlapEnd.minus(span.start()).ceilingUnits();
            times = localTo <= localFrom ? ExactAmount.ZERO
                    : schedule.mostInWindow(ExactAmount.of(localTo - localFrom), localFrom, stepFirst);
        }
        ExactAmount doses = ExactAmount.of(span.step().doseCount());
        return span.step().doseCount() > 0 && times.isAbove(doses) ? doses : times;
    }

    /** Checks per-dose maxima across simultaneous overlapping steps (such as parallel eyes or co-timed schedules). */
    private SigDoubt checkCourseEachTime(List<StepSpan> spans, SigPhrase.Maximum maximum, int ingredient,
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

    /** The maximum's window slides by one day until the course ends or the schedule comes again. */
    private static int windowsIn(SigReading.Step step, SigPhrase.Maximum maximum) {
        if (maximum.days() == 0 && maximum.unit() != DoseUnit.UNSTATED && step.course() != null) {
            return 1;
        }
        int period = combinedPeriod(step);
        int length = step.course() == null ? period + Math.max(1, maximum.days()) : step.course().days().ceilingUnits();
        return Math.clamp((long) length - Math.max(1, maximum.days()) + 1L, 1, period);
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

    /** {@code max 8} is said of a day, {@code max 20 tablets} of the whole direction. */
    private static int periodOf(SigReading.Step step, SigPhrase.Maximum maximum) {
        boolean whole = maximum.days() == 0 && maximum.unit() != DoseUnit.UNSTATED && step.course() != null;
        return whole ? step.course().days().ceilingUnits() : Math.max(1, maximum.days());
    }

    private SigDoubt compare(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum, int ingredient,
                             boolean bareAsUnits, int from, DayOfWeek start) {
        ExactAmount taken = ExactAmount.ZERO;
        boolean countedAny = false;
        boolean nonComparable = false;
        for (int i = 0; i < step.doses().size(); i++) {
            SigReading.TimedDose dose = step.doses().get(i);
            ExactAmount times = administrations(step, dose.schedule(), periodOf(step, maximum), from, start);
            if (dose.dose() == null || times == null) {
                continue;
            }
            countedAny = true;
            ExactAmount one = inUnitsOf(maximum, dose.dose(), units.get(i), placesOf(dose), ingredient, bareAsUnits);
            if (one == null) {
                nonComparable = true;
                continue;
            }
            taken = taken.plus(one.times(times));
        }
        if (!countedAny) {
            return null;
        }
        if (taken.isAbove(maximum.unit().inBaseUnits(maximum.amount()))) {
            return maximum.days() == 0 ? SigDoubt.MAXIMUM_NOT_COMPARABLE : SigDoubt.OVER_MAXIMUM;
        }
        return nonComparable ? SigDoubt.MAXIMUM_NOT_COMPARABLE : null;
    }

    private SigDoubt checkEachTime(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum,
                                   int ingredient, boolean bareAsUnits) {
        StepSpan singleSpan = new StepSpan(step, ExactAmount.ZERO, ExactAmount.ONE, units);
        return checkCourseEachTime(List.of(singleSpan), maximum, ingredient, bareAsUnits);
    }

    /** {@code 2 tabs prn, max 1 tab per day}. */
    private boolean isLessThanOneDose(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum,
                                      int ingredient, boolean bareAsUnits) {
        for (int i = 0; i < step.doses().size(); i++) {
            SigReading.TimedDose timed = step.doses().get(i);
            Dose dose = timed.dose();
            if (dose == null || maximum.unit() == DoseUnit.UNSTATED && !dose.unit().isCounted() && !bareAsUnits) {
                continue;
            }
            ExactAmount one = inUnitsOf(maximum, dose, units.get(i), placesOf(timed), ingredient, bareAsUnits);
            // of a range, the smaller amount
            ExactAmount least = one == null || dose.isFixed() || dose.max().isZero()
                    ? one : one.times(dose.min()).dividedBy(dose.max());
            if (least != null && least.isAbove(maximum.unit().inBaseUnits(maximum.amount()))) {
                return true;
            }
        }
        return false;
    }

    /** How often a dose is taken in the period of the maximum, or {@code null} when nothing says so. */
    private static ExactAmount administrations(SigReading.Step step, Schedule schedule, int period, int from,
                                               DayOfWeek start) {
        if (schedule == null) {
            return step.doseCount() > 0 ? ExactAmount.of(step.doseCount()) : null;
        }
        if (schedule.isOnce()) {
            return ExactAmount.ONE;
        }
        ExactAmount days = ExactAmount.of(period);
        ExactAmount course = step.course() == null ? days : step.course().days();
        ExactAmount window = days.isAbove(course) ? course : days;
        ExactAmount times = schedule.mostInWindow(window, from, start);
        ExactAmount doses = ExactAmount.of(step.doseCount());
        return step.doseCount() > 0 && times.isAbove(doses) ? doses : times;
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

    private int ingredientsFor(SigReading.Step step, DoseUnit unit) {
        if (!unit.isStrength()) {
            return 1;
        }
        int count = product.ingredientsIn(unit);
        boolean hasSecond = step.doses().stream().map(SigReading.TimedDose::dose).filter(Objects::nonNull)
                .anyMatch(dose -> dose.second() != null || dose.strength() != null && dose.strength().second() != null);
        return hasSecond ? Math.max(count, 2) : count;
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

    private static boolean isBareWithStrength(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum) {
        return maximum.unit() == DoseUnit.UNSTATED && !units.contains(null)
                && step.doses().stream().map(SigReading.TimedDose::dose).filter(Objects::nonNull)
                        .anyMatch(dose -> dose.unit().isStrength());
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
