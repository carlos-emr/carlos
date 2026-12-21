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
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Exact rational medication amount retained as {@code numerator / denominator} until a final
 * dispensing quantity or structured dose bound is produced.
 *
 * <p>Keeping decimals exact and fractions unrounded ensures fractional doses (such as {@code 5/6}
 * tablet over 6 days, or multi-step taper courses whose steps sum to an integer) are rounded upward
 * at most once, at the final dispense calculation.
 *
 * @param numerator   BigDecimal exact numerator of the amount
 * @param denominator BigDecimal strictly positive denominator of the amount
 * @since 2026-12-15
 */
public record ExactAmount(BigDecimal numerator, BigDecimal denominator) {

    /** Exact zero amount ({@code 0 / 1}). */
    public static final ExactAmount ZERO = new ExactAmount(BigDecimal.ZERO, BigDecimal.ONE);

    /** Exact unit amount ({@code 1 / 1}). */
    public static final ExactAmount ONE = new ExactAmount(BigDecimal.ONE, BigDecimal.ONE);

    private static final BigDecimal MAX_INT = BigDecimal.valueOf(Integer.MAX_VALUE);

    /**
     * Validates that both components are non-null and the denominator is strictly positive.
     *
     * @throws NullPointerException     if {@code numerator} or {@code denominator} is {@code null}
     * @throws IllegalArgumentException if {@code denominator} is zero or negative
     */
    public ExactAmount {
        Objects.requireNonNull(numerator, "numerator must not be null");
        Objects.requireNonNull(denominator, "denominator must not be null");
        if (denominator.signum() <= 0) {
            throw new IllegalArgumentException("denominator must be strictly positive");
        }
    }

    /**
     * Parses a decimal string ({@code 2}, {@code 0.5}, {@code .5}) or a fraction ({@code 5/6})
     * into an exact amount. Null, blank, malformed, or non-positive-denominator text returns
     * {@link #ZERO}.
     *
     * @param text String decimal or fraction text, possibly {@code null}
     * @return ExactAmount parsed exact value, or {@link #ZERO} when unparseable
     */
    public static ExactAmount parse(String text) {
        if (text == null || text.isBlank()) {
            return ZERO;
        }
        try {
            int separator = text.indexOf('/');
            if (separator < 0) {
                return new ExactAmount(new BigDecimal(text.trim()), BigDecimal.ONE);
            }
            BigDecimal den = new BigDecimal(text.substring(separator + 1).trim());
            if (den.signum() <= 0) {
                return ZERO;
            }
            BigDecimal num = new BigDecimal(text.substring(0, separator).trim());
            return new ExactAmount(num, den);
        } catch (NumberFormatException _) {
            return ZERO;
        }
    }

    /**
     * Creates an exact amount representing a plain decimal value over a denominator of one.
     *
     * @param value BigDecimal decimal value; {@code null} yields {@link #ZERO}
     * @return ExactAmount exact representation of {@code value}
     */
    public static ExactAmount of(BigDecimal value) {
        return value == null ? ZERO : new ExactAmount(value, BigDecimal.ONE);
    }

    /**
     * Returns {@code true} when this amount is numerically zero.
     *
     * @return boolean {@code true} if the numerator is zero
     */
    public boolean isZero() {
        return numerator.signum() == 0;
    }

    /**
     * Compares the numeric value of this amount against {@code other} without division loss.
     *
     * @param other ExactAmount amount to compare against
     * @return int negative, zero, or positive as this amount is less than, equal to, or greater than {@code other}
     */
    public int compareValueTo(ExactAmount other) {
        return numerator.multiply(other.denominator).compareTo(other.numerator.multiply(denominator));
    }

    /**
     * Multiplies this amount by an integer factor (such as bilateral ophthalmic administration sites).
     *
     * @param factor int integer multiplier
     * @return ExactAmount scaled exact amount
     */
    public ExactAmount times(int factor) {
        return factor == 1 ? this : new ExactAmount(numerator.multiply(BigDecimal.valueOf(factor)), denominator);
    }

    /**
     * Multiplies this amount by an exact decimal factor (such as administration count).
     *
     * @param factor BigDecimal decimal multiplier
     * @return ExactAmount scaled exact amount
     */
    public ExactAmount times(BigDecimal factor) {
        return new ExactAmount(numerator.multiply(factor), denominator);
    }

    /**
     * Returns the exact rational sum of this amount and {@code other}.
     *
     * @param other ExactAmount addend
     * @return ExactAmount exact sum
     */
    public ExactAmount plus(ExactAmount other) {
        return new ExactAmount(
                numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
                denominator.multiply(other.denominator));
    }

    /**
     * Returns the whole dispensable units covering this amount, rounded upward once at this final
     * division and capped at {@link Integer#MAX_VALUE}. A negative amount covers nothing and
     * returns {@code 0}: a supply is never negative, and narrowing an out-of-range negative value
     * would otherwise wrap to a positive count.
     *
     * @return int upward-rounded whole unit count, from {@code 0} to {@link Integer#MAX_VALUE}
     */
    public int ceilingUnits() {
        return numerator.divide(denominator, 0, RoundingMode.CEILING)
                .max(BigDecimal.ZERO)
                .min(MAX_INT)
                .intValue();
    }
}
