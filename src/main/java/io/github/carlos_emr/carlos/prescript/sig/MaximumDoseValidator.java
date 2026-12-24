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
import java.util.List;
import java.util.stream.IntStream;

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
     * Compares a step with a maximum.
     *
     * @param step    SigReading.Step the step
     * @param units   List of UnitCount each dose of the step in units of the product, or {@code null} when not known
     * @param maximum SigPhrase.Maximum the most that may be taken
     * @param first   DayOfWeek first day of the step, or {@code null} when it is not known
     * @return SigDoubt what is wrong, or {@code null} when the step stays within the maximum or cannot be counted
     */
    SigDoubt check(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum, DayOfWeek first) {
        // "max 4 g per day" of tablets with 5 mg and 325 mg: whichever of the two is meant
        int ingredients = maximum.unit().isStrength() ? product.ingredientsIn(maximum.unit()) : 1;
        // without weekdays, day 0 may as well be a Monday
        int windows = windowsIn(step, maximum) * (first == null && step.calendarDependent() ? 7 : 1);
        for (int i = 0; i < windows; i++) {
            int from = first == null && step.calendarDependent() ? i / 7 : i;
            DayOfWeek start = first != null ? first : DayOfWeek.of(i % 7 + 1);
            List<SigDoubt> found = IntStream.range(0, ingredients)
                    .mapToObj(each -> check(step, units, maximum, each, from, start)).distinct().toList();
            if (found.size() != 1 || found.getFirst() != null) {
                return found.size() == 1 ? found.getFirst() : SigDoubt.MAXIMUM_NOT_COMPARABLE;
            }
        }
        return null;
    }

    /** The maximum's window slides by one day until the course ends or the schedule comes again. */
    private static int windowsIn(SigReading.Step step, SigPhrase.Maximum maximum) {
        int period = step.doses().stream().filter(dose -> dose.schedule() != null)
                .mapToInt(dose -> dose.schedule().days()).max().orElse(1);
        int length = step.course() == null ? period + maximum.days() : step.course().days().ceilingUnits();
        return maximum.days() == SigPhrase.Maximum.ONE_DOSE ? 1
                : Math.clamp(length - Math.max(1, maximum.days()) + 1, 1, Math.min(period, 366));
    }

    private SigDoubt check(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum, int ingredient,
                           int from, DayOfWeek start) {
        if (maximum.days() == SigPhrase.Maximum.ONE_DOSE) {
            return checkEachTime(step, units, maximum, ingredient);
        }
        if (isStrengthWithoutUnit(maximum)) {
            return SigDoubt.MAXIMUM_NOT_COMPARABLE;
        }
        if (maximum.unit() != DoseUnit.DOSE && isLessThanOneDose(step, units, maximum, ingredient)) {
            return SigDoubt.OVER_MAXIMUM;
        }
        SigDoubt excess = compare(step, units, maximum, ingredient, from, start);
        boolean bare = maximum.unit() == DoseUnit.UNSTATED && !units.contains(null)
                && step.doses().stream().anyMatch(dose -> dose.dose().unit().isStrength());
        if (!bare) {
            return excess;
        }
        // "100 mg BID, max 2 per day" of a 50 mg tablet: two doses, or two tablets
        SigDoubt counted = compare(step, units,
                new SigPhrase.Maximum(maximum.amount(), DoseUnit.TABLET, maximum.days()), ingredient, from, start);
        return excess == counted ? excess : SigDoubt.MAXIMUM_NOT_COMPARABLE;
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
        SigReading.TimedDose dose = step.doses().getFirst();
        boolean open = maximum.size() == 1
                && (dose.schedule() == null || isOfDaysWithADose(dose, maximum.getFirst()));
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
        SigReading.TimedDose dose = step.doses().getFirst();
        boolean open = step.doses().size() == 1 && dose.dose() != null && resolved != null && !resolved.max().isZero()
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
        int offsets = Math.min(schedule.days(), 366);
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
                             int from, DayOfWeek start) {
        ExactAmount taken = ExactAmount.ZERO;
        for (int i = 0; i < step.doses().size(); i++) {
            SigReading.TimedDose dose = step.doses().get(i);
            ExactAmount times = administrations(step, dose.schedule(), periodOf(step, maximum), from, start);
            if (dose.dose() == null || times == null) {
                return null;
            }
            int places = dose.site() == null || dose.wholeDose() ? 1 : Math.max(1, dose.site().places());
            ExactAmount one = inUnitsOf(maximum, dose.dose(), units.get(i), places, ingredient);
            if (one == null) {
                return SigDoubt.MAXIMUM_NOT_COMPARABLE;
            }
            taken = taken.plus(one.times(times));
        }
        if (!taken.isAbove(maximum.unit().inBaseUnits(maximum.amount()))) {
            return null;
        }
        return maximum.days() == 0 ? SigDoubt.MAXIMUM_NOT_COMPARABLE : SigDoubt.OVER_MAXIMUM;
    }

    private SigDoubt checkEachTime(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum,
                                   int ingredient) {
        for (int i = 0; i < step.doses().size(); i++) {
            Dose dose = step.doses().get(i).dose();
            ExactAmount one = dose == null ? ExactAmount.ZERO : inUnitsOf(maximum, dose, units.get(i), 1, ingredient);
            if (one == null) {
                return SigDoubt.MAXIMUM_NOT_COMPARABLE;
            }
            if (one.isAbove(maximum.unit().inBaseUnits(maximum.amount()))) {
                return SigDoubt.OVER_MAXIMUM;
            }
        }
        return null;
    }

    /** {@code 2 tabs prn, max 1 tab per day}. */
    private boolean isLessThanOneDose(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum,
                                      int ingredient) {
        for (int i = 0; i < step.doses().size(); i++) {
            Dose dose = step.doses().get(i).dose();
            ExactAmount one = dose == null || maximum.unit() == DoseUnit.UNSTATED && !dose.unit().isCounted() ? null
                    : inUnitsOf(maximum, dose, units.get(i), 1, ingredient);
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
    private ExactAmount inUnitsOf(SigPhrase.Maximum maximum, Dose dose, UnitCount units, int places, int ingredient) {
        DoseUnit unit = maximum.unit();
        boolean strength = dose.unit().isStrength();
        if (unit == DoseUnit.DOSE || unit == DoseUnit.UNSTATED && strength) {
            return ExactAmount.ONE;
        }
        if (unit.isStrength()) {
            ExactAmount drug = product.drugIn(dose, units, unit, ingredient);
            return drug == null ? null : drug.times(places);
        }
        boolean sameUnit = unit == dose.unit() || unit == DoseUnit.UNSTATED || dose.unit() == DoseUnit.UNSTATED;
        boolean counted = strength && product.isCountedIn(dose, unit);
        return units == null || !sameUnit && !counted ? null : units.max().times(places);
    }
}
