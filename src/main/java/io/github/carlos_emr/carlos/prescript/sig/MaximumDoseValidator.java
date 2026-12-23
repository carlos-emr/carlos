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
 * <p>A maximum is never used to cut a quantity down. When the schedule can go above it, the direction
 * contradicts itself and the prescriber decides.
 *
 * @since 2026-12-22
 */
final class MaximumDoseValidator {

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
        int windows = windowsIn(step, maximum, first);
        for (int i = 0; i < windows; i++) {
            DayOfWeek start = first == null ? DayOfWeek.of(i + 1) : first.plus(i);
            List<SigDoubt> found = IntStream.range(0, ingredients)
                    .mapToObj(each -> check(step, units, maximum, each, start)).distinct().toList();
            if (found.size() != 1 || found.getFirst() != null) {
                return found.size() == 1 ? found.getFirst() : SigDoubt.MAXIMUM_NOT_COMPARABLE;
            }
        }
        return null;
    }

    /** Slide the maximum's window by one day until the course ends or the pattern repeats. */
    private static int windowsIn(SigReading.Step step, SigPhrase.Maximum maximum, DayOfWeek first) {
        if (maximum.days() == SigPhrase.Maximum.ONE_DOSE || !step.calendarDependent()) {
            return 1;
        }
        if (first == null || step.course() == null) {
            return 7;
        }
        int length = step.course().days().ceilingUnits();
        return Math.clamp(length - Math.max(1, maximum.days()) + 1, 1, 7);
    }

    private SigDoubt check(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum, int ingredient,
                           DayOfWeek start) {
        if (maximum.days() == SigPhrase.Maximum.ONE_DOSE) {
            return checkEachTime(step, units, maximum, ingredient);
        }
        SigDoubt excess = compare(step, units, maximum, ingredient, start);
        boolean bare = maximum.unit() == DoseUnit.UNSTATED && !units.contains(null)
                && step.doses().stream().anyMatch(dose -> dose.dose().unit().isStrength());
        if (!bare) {
            return excess;
        }
        // "100 mg BID, max 2 per day" of a 50 mg tablet: two doses, or two tablets
        SigDoubt counted = compare(step, units,
                new SigPhrase.Maximum(maximum.amount(), DoseUnit.TABLET, maximum.days()), ingredient, start);
        return excess == counted ? excess : SigDoubt.MAXIMUM_NOT_COMPARABLE;
    }

    /**
     * What a step comes to when only its maximum says how often: {@code 1 tab prn, max 4 per day x 10 days}. Like a
     * range, it is counted at the highest use.
     *
     * @param step    SigReading.Step the step
     * @param maximum List of SigPhrase.Maximum the maxima of the direction
     * @return ExactAmount the most units of the product, or {@code null} when the maximum does not say it
     */
    ExactAmount most(SigReading.Step step, List<SigPhrase.Maximum> maximum) {
        SigReading.TimedDose dose = step.doses().getFirst();
        boolean open = maximum.size() == 1
                && (dose.schedule() == null || isOfDaysWithADose(dose, maximum.getFirst()));
        return open ? upTo(step, maximum.getFirst()) : null;
    }

    /**
     * What a step comes to when no more is taken than the maximum allows.
     *
     * @param step  Step a step
     * @param limit Maximum a written maximum
     * @return ExactAmount the largest amount in units of the dose, or {@code null} when it cannot be said
     */
    ExactAmount upTo(SigReading.Step step, SigPhrase.Maximum limit) {
        SigReading.TimedDose dose = step.doses().getFirst();
        boolean open = step.doses().size() == 1 && dose.dose() != null && step.course() != null
                && step.doseCount() == 0 && limit.days() > 0 && (dose.site() == null || dose.site().places() == 1);
        if (!open || dose.dose().unit().isStrength()) {
            return null;
        }
        ExactAmount one = dose.dose().max();
        boolean units = limit.unit() == dose.dose().unit()
                || limit.unit() == DoseUnit.UNSTATED && dose.dose().isFixed() && one.sameValue(ExactAmount.ONE);
        ExactAmount each = units ? limit.amount() : limit.unit() == DoseUnit.DOSE ? limit.amount().times(one) : null;
        return each == null ? null : each.times(step.course().days()).dividedBy(ExactAmount.of(limit.days()));
    }

    /** {@code at bedtime as needed, max 3 nights a week}. */
    private static boolean isOfDaysWithADose(SigReading.TimedDose dose, SigPhrase.Maximum limit) {
        return dose.schedule().isOnceADay() && limit.unit() == DoseUnit.DOSE && limit.days() > 1
                && ExactAmount.of(limit.days()).isAbove(limit.amount());
    }

    private SigDoubt compare(SigReading.Step step, List<UnitCount> units, SigPhrase.Maximum maximum, int ingredient,
                             DayOfWeek start) {
        ExactAmount taken = ExactAmount.ZERO;
        for (int i = 0; i < step.doses().size(); i++) {
            SigReading.TimedDose dose = step.doses().get(i);
            ExactAmount times = administrations(step, dose.schedule(), Math.max(1, maximum.days()), start);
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

    /** How often a dose is taken in the period of the maximum, or {@code null} when nothing says so. */
    private static ExactAmount administrations(SigReading.Step step, Schedule schedule, int period, DayOfWeek start) {
        if (schedule == null) {
            return step.doseCount() > 0 ? ExactAmount.of(step.doseCount()) : null;
        }
        if (schedule.isOnce()) {
            return ExactAmount.ONE;
        }
        ExactAmount days = ExactAmount.of(period);
        ExactAmount course = step.course() == null ? days : step.course().days();
        ExactAmount window = days.isAbove(course) ? course : days;
        ExactAmount times = schedule.mostInWindow(window, start);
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
            ExactAmount drug = product.drugIn(dose, unit, ingredient);
            return drug == null ? null : drug.times(places);
        }
        boolean sameUnit = unit == dose.unit() || unit == DoseUnit.UNSTATED || dose.unit() == DoseUnit.UNSTATED;
        boolean tablets = strength && (unit == DoseUnit.TABLET || unit == DoseUnit.CAPSULE);
        return units == null || !sameUnit && !tablets ? null : units.max().times(places);
    }
}
