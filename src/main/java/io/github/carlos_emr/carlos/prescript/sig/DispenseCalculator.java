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

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.Objects;

/**
 * Converts between a quantity and a length of treatment, from the frequency code that is saved with a prescription.
 *
 * <p>The card uses it when the prescriber types a quantity and leaves the length empty. The codes are read in the same
 * way as the directions, so every code that a direction saves can be read back.
 *
 * @since 2026-12-15
 */
public final class DispenseCalculator {

    private DispenseCalculator() {
    }

    /**
     * The number of days in a saved unit of length.
     *
     * @param durationUnit String {@code D}, {@code W} or {@code M}, in any letter case; possibly {@code null}
     * @return double 1, 7 or 30, or 0 for any other text
     */
    public static double findNDays(String durationUnit) {
        return switch (Objects.toString(durationUnit, "").strip().toUpperCase(Locale.ROOT)) {
            case "D" -> 1;
            case "W" -> 7;
            case "M" -> 30;
            default -> 0;
        };
    }

    /**
     * How often a day a frequency code means, on average.
     *
     * @param frequency String saved code such as {@code BID} or {@code Q1Week}, possibly {@code null}
     * @return double administrations a day, or 0 when the code cannot be read
     */
    public static double findNPerDay(String frequency) {
        Schedule schedule = scheduleOf(frequency);
        return schedule == null ? 0 : (double) schedule.times() / schedule.days();
    }

    /**
     * Whether a word in a product's strength means one unit of the product: {@code 500 mg/tablet}.
     *
     * @param word String the word in any letter case, possibly {@code null}
     * @return boolean {@code true} for tablets, puffs, drops and the like
     */
    public static boolean isCountedForm(String word) {
        return word != null && DoseUnit.isFormInAStrength(word.toLowerCase(Locale.ROOT));
    }

    /**
     * Whether a quantity can be converted into a length for a schedule. A single dose has no length, and the days off
     * of a cycle cannot be spread over a quantity.
     *
     * @param schedule Schedule the schedule
     * @return boolean {@code true} when it can
     */
    static boolean isConvertible(Schedule schedule) {
        return schedule.doubt() == null && !schedule.isOnce() && !schedule.isEveryFewMinutes()
                && schedule.basis() != Schedule.Basis.CYCLE;
    }

    /**
     * How long a quantity lasts when the dose is known exactly.
     *
     * @param quantity     String plain decimal quantity
     * @param dose         ExactAmount units at one time, for all places together
     * @param frequency    String saved frequency code
     * @param durationUnit String unit of the answer: {@code D}, {@code W} or {@code M}
     * @return String whole number of units, rounded down, or {@code null} when it cannot be calculated
     */
    public static String durationCoveredBy(String quantity, ExactAmount dose, String frequency, String durationUnit) {
        Schedule schedule = scheduleOf(frequency);
        if (quantity == null || dose == null || schedule == null || dose.compareValueTo(ExactAmount.ZERO) <= 0
                || findNDays(durationUnit) == 0) {
            return null;
        }
        BigDecimal administrations = new BigDecimal(quantity).multiply(dose.denominator())
                .divide(dose.numerator(), 0, RoundingMode.FLOOR);
        return lengthOf(administrations, schedule, durationUnit).toPlainString();
    }

    /**
     * A saved weekly rate omits the actual weekdays. Only a supply of complete periods has an exact week count.
     *
     * @param quantity BigDecimal number of units supplied
     * @param dose ExactAmount units per administration, for all places together
     * @param frequency String saved weekly frequency code
     * @return String exact whole weeks, or {@code null} for a partial or unknown period
     */
    public static String wholeWeeksCoveredBy(BigDecimal quantity, ExactAmount dose, String frequency) {
        Schedule schedule = scheduleOf(frequency);
        if (schedule == null || schedule.days() % 7 != 0 || quantity == null || quantity.signum() <= 0
                || dose == null || dose.compareValueTo(ExactAmount.ZERO) <= 0) return null;
        BigDecimal[] periods = quantity.multiply(dose.denominator())
                .divideAndRemainder(dose.numerator().multiply(BigDecimal.valueOf(schedule.times())));
        if (periods[1].signum() != 0) return null;
        BigDecimal weeks = periods[0].multiply(BigDecimal.valueOf(schedule.days() / 7));
        return weeks.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0 ? null : weeks.toBigIntegerExact().toString();
    }

    /**
     * How long a quantity lasts when the dose comes from the database, where it was stored as a rounded number.
     *
     * @param quantity     BigDecimal the quantity
     * @param dose         BigDecimal units at one time, for all places together
     * @param frequency    String saved frequency code
     * @param durationUnit String unit of the answer: {@code D}, {@code W} or {@code M}
     * @return String whole number of units, rounded down, or {@code null} when it cannot be calculated
     */
    public static String durationCoveredBy(BigDecimal quantity, BigDecimal dose, String frequency,
            String durationUnit) {
        Schedule schedule = scheduleOf(frequency);
        if (quantity == null || dose == null || schedule == null || dose.signum() <= 0
                || findNDays(durationUnit) == 0) {
            return null;
        }
        BigDecimal administrations = wholeWhenNearly(quantity.divide(dose, MathContext.DECIMAL64));
        BigDecimal counted = schedule.days() == 1 ? administrations : administrations.setScale(0, RoundingMode.FLOOR);
        return lengthOf(counted, schedule, durationUnit).toPlainString();
    }

    /**
     * A third of a tablet is stored as {@code 0.33333334}, with seven digits, so that ten tablets come to a little less
     * than thirty doses. One part in a million hides that, but no real difference in dose.
     */
    private static BigDecimal wholeWhenNearly(BigDecimal administrations) {
        BigDecimal whole = administrations.setScale(0, RoundingMode.HALF_UP);
        BigDecimal rounding = administrations.movePointLeft(6);
        return whole.subtract(administrations).abs().compareTo(rounding) <= 0 ? whole : administrations;
    }

    private static BigDecimal lengthOf(BigDecimal administrations, Schedule schedule, String durationUnit) {
        return administrations.multiply(BigDecimal.valueOf(schedule.days()))
                .divide(BigDecimal.valueOf(schedule.times() * (long) findNDays(durationUnit)), 0, RoundingMode.FLOOR)
                .min(BigDecimal.valueOf(Integer.MAX_VALUE));
    }

    private static Schedule scheduleOf(String frequency) {
        if (frequency == null) {
            return null;
        }
        SigTokens tokens = SigLexer.tokenize("1 tab " + frequency.strip());
        SigReading reading = SigStepComposer.compose(SigPhraseParser.parse(tokens, ProductForm.of("")));
        SigReading.Step only = reading.steps().getFirst();
        Schedule schedule = reading.doubts().isEmpty() && reading.steps().size() == 1 && only.course() == null
                ? only.schedule() : null;
        return schedule == null || !isConvertible(schedule) ? null : schedule;
    }
}
