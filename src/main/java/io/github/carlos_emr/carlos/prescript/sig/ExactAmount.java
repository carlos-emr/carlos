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

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.math.BigInteger;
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
public record ExactAmount(BigDecimal numerator, BigDecimal denominator) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Exact zero amount ({@code 0 / 1}). */
    public static final ExactAmount ZERO = new ExactAmount(BigDecimal.ZERO, BigDecimal.ONE);

    /** Exact unit amount ({@code 1 / 1}). */
    public static final ExactAmount ONE = new ExactAmount(BigDecimal.ONE, BigDecimal.ONE);

    private static final BigDecimal MAX_INT = BigDecimal.valueOf(Integer.MAX_VALUE);
    /** A number with fewer digits always fits an {@code int}. */
    private static final int DIGITS_OF_MAX_INT = 10;
    private static final int MAX_DECIMAL_TEXT_LENGTH = 64;
    private static final int MAX_EXPONENT_SCALE = 32;
    static final int MAX_COMPONENT_SCALE = 128;

    /**
     * Validates that both components are non-null, within scale/magnitude bounds, and the denominator is strictly
     * positive.
     *
     * @throws NullPointerException     if {@code numerator} or {@code denominator} is {@code null}
     * @throws IllegalArgumentException if {@code denominator} is zero or negative, or if either component's scale or
     *                                  magnitude exceeds {@link #MAX_COMPONENT_SCALE}
     */
    public ExactAmount {
        Objects.requireNonNull(numerator, "numerator must not be null");
        Objects.requireNonNull(denominator, "denominator must not be null");
        if (denominator.signum() <= 0) {
            throw new IllegalArgumentException("denominator must be strictly positive");
        }
        if (!isWithinBounds(numerator) || !isWithinBounds(denominator)) {
            throw new IllegalArgumentException("amount scale or magnitude exceeds bounds");
        }
    }

    /**
     * Whether a {@link BigDecimal} component has bounded scale and magnitude safe for exact rational arithmetic.
     *
     * @param value BigDecimal candidate component, possibly {@code null}
     * @return boolean {@code true} when non-null and within {@link #MAX_COMPONENT_SCALE}
     */
    static boolean isWithinBounds(BigDecimal value) {
        if (value == null) {
            return false;
        }
        long scale = value.scale();
        if (Math.abs(scale) > MAX_COMPONENT_SCALE) {
            return false;
        }
        return value.signum() == 0 || (long) value.precision() - scale <= MAX_COMPONENT_SCALE;
    }

    /**
     * Converts a {@link BigDecimal} to an {@link ExactAmount} when within component bounds, or returns {@code null}.
     *
     * @param value BigDecimal candidate value, possibly {@code null}
     * @return ExactAmount bounded exact value, or {@code null} when {@code null} or out of bounds
     */
    static ExactAmount ofBounded(BigDecimal value) {
        return isWithinBounds(value) ? new ExactAmount(value, BigDecimal.ONE) : null;
    }

    /**
     * Parses a decimal string ({@code 2}, {@code 0.5}, {@code .5}) or a fraction ({@code 5/6})
     * into an exact amount. Null, blank, malformed, out-of-bound exponent, or non-positive-denominator
     * text returns {@link #ZERO}.
     *
     * @param text String decimal or fraction text, possibly {@code null}
     * @return ExactAmount parsed exact value, or {@link #ZERO} when unparseable
     */
    public static ExactAmount parse(String text) {
        if (text == null || text.isBlank()) {
            return ZERO;
        }
        int separator = text.indexOf('/');
        if (separator < 0) {
            BigDecimal num = parseBoundedDecimal(text, true, true);
            return num == null ? ZERO : new ExactAmount(num, BigDecimal.ONE);
        }
        if (text.indexOf('/', separator + 1) >= 0) {
            return ZERO;
        }
        BigDecimal den = parseBoundedDecimal(text.substring(separator + 1), false, true);
        if (den == null || den.signum() <= 0) {
            return ZERO;
        }
        BigDecimal num = parseBoundedDecimal(text.substring(0, separator), true, true);
        return num == null ? ZERO : new ExactAmount(num, den);
    }

    /**
     * Parses a strictly positive plain unsigned decimal (digits with optional decimal point, no sign or exponent)
     * within {@link #MAX_DECIMAL_TEXT_LENGTH} characters without regular expressions.
     *
     * @param text String candidate plain decimal, possibly {@code null}
     * @return BigDecimal positive parsed value, or {@code null} when invalid or non-positive
     */
    public static BigDecimal parsePositivePlainDecimal(String text) {
        BigDecimal parsed = parseBoundedDecimal(text, false, false);
        return parsed != null && parsed.signum() > 0 ? parsed : null;
    }

    /**
     * Parses a non-negative bounded decimal (accepting small exponents within {@link #MAX_EXPONENT_SCALE}).
     *
     * @param text String candidate decimal, possibly {@code null}
     * @return BigDecimal non-negative parsed value, or {@code null} when invalid, negative, or out of bounds
     */
    static BigDecimal parseNonNegativeDecimal(String text) {
        BigDecimal parsed = parseBoundedDecimal(text, false, true);
        return parsed != null && parsed.signum() >= 0 ? parsed : null;
    }

    private static BigDecimal parseBoundedDecimal(String raw, boolean allowSigned, boolean allowExponent) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.strip();
        int len = trimmed.length();
        if (len == 0 || len > MAX_DECIMAL_TEXT_LENGTH) {
            return null;
        }
        int start = leadingSignOffset(trimmed, allowSigned);
        if (start < 0) {
            return null;
        }
        int mantissaEnd = scanMantissaEnd(trimmed, start, allowExponent);
        if (mantissaEnd < 0 || (!allowExponent && trimmed.charAt(len - 1) == '.')) {
            return null;
        }
        if (mantissaEnd < len && !isValidExponent(trimmed, mantissaEnd + 1)) {
            return null;
        }
        return parseWithinScaleBounds(trimmed);
    }

    private static int leadingSignOffset(String trimmed, boolean allowSigned) {
        char first = trimmed.charAt(0);
        if (first != '+' && first != '-') {
            return 0;
        }
        return allowSigned ? 1 : -1;
    }

    private static int scanMantissaEnd(String trimmed, int start, boolean allowExponent) {
        boolean sawDigit = false;
        boolean sawDot = false;
        int len = trimmed.length();
        for (int i = start; i < len; i++) {
            char c = trimmed.charAt(i);
            if (c >= '0' && c <= '9') {
                sawDigit = true;
            } else if (c == '.' && !sawDot) {
                sawDot = true;
            } else if ((c == 'e' || c == 'E') && allowExponent && sawDigit) {
                return i;
            } else {
                return -1;
            }
        }
        return sawDigit ? len : -1;
    }

    private static boolean isValidExponent(String trimmed, int expStart) {
        int len = trimmed.length();
        int expPos = expStart;
        if (expPos < len && (trimmed.charAt(expPos) == '+' || trimmed.charAt(expPos) == '-')) {
            expPos++;
        }
        int expDigits = len - expPos;
        if (expDigits < 1 || expDigits > 2) {
            return false;
        }
        for (int i = expPos; i < len; i++) {
            char c = trimmed.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static BigDecimal parseWithinScaleBounds(String trimmed) {
        BigDecimal parsed = new BigDecimal(trimmed);
        long scale = parsed.scale();
        if (Math.abs(scale) > MAX_EXPONENT_SCALE) {
            return null;
        }
        if (parsed.signum() != 0 && (long) parsed.precision() - scale > MAX_EXPONENT_SCALE) {
            return null;
        }
        return parsed;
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
     * Creates an exact amount from a whole number.
     *
     * @param value long whole number
     * @return ExactAmount exact representation of {@code value}
     */
    public static ExactAmount of(long value) {
        return new ExactAmount(BigDecimal.valueOf(value), BigDecimal.ONE);
    }

    /**
     * Creates an exact fraction of two whole numbers.
     *
     * @param numerator   long upper number
     * @param denominator long lower number, above zero
     * @return ExactAmount the fraction
     * @throws IllegalArgumentException if {@code denominator} is zero or negative
     */
    public static ExactAmount fraction(long numerator, long denominator) {
        return new ExactAmount(BigDecimal.valueOf(numerator), BigDecimal.valueOf(denominator));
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
     * Returns {@code true} when this amount is represented as an explicit fraction with a denominator other than one.
     *
     * @return boolean {@code true} when represented as {@code numerator / denominator} with {@code denominator != 1}
     */
    boolean isFraction() {
        return denominator.compareTo(BigDecimal.ONE) != 0;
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
        return factor == 1 ? this : reduced(numerator.multiply(BigDecimal.valueOf(factor)), denominator);
    }

    /**
     * Multiplies this amount by an exact decimal factor (such as administration count).
     *
     * @param factor BigDecimal decimal multiplier
     * @return ExactAmount scaled exact amount
     */
    public ExactAmount times(BigDecimal factor) {
        return reduced(numerator.multiply(factor), denominator);
    }

    /**
     * Returns the exact rational sum of this amount and {@code other}.
     *
     * @param other ExactAmount addend
     * @return ExactAmount exact sum
     */
    public ExactAmount plus(ExactAmount other) {
        if (denominator.compareTo(other.denominator) == 0) {
            return reduced(numerator.add(other.numerator), denominator);
        }
        return reduced(
                numerator.multiply(other.denominator).add(other.numerator.multiply(denominator)),
                denominator.multiply(other.denominator));
    }

    /**
     * Returns the exact rational difference {@code this - other}.
     *
     * @param other ExactAmount subtrahend
     * @return ExactAmount exact difference
     */
    ExactAmount minus(ExactAmount other) {
        if (denominator.compareTo(other.denominator) == 0) {
            return reduced(numerator.subtract(other.numerator), denominator);
        }
        return reduced(
                numerator.multiply(other.denominator).subtract(other.numerator.multiply(denominator)),
                denominator.multiply(other.denominator));
    }

    /**
     * Returns the exact product of this amount and {@code other}.
     *
     * @param other ExactAmount multiplier
     * @return ExactAmount exact product
     */
    public ExactAmount times(ExactAmount other) {
        return reduced(numerator.multiply(other.numerator), denominator.multiply(other.denominator));
    }

    /**
     * Returns this amount divided by {@code other}, exactly.
     *
     * @param other ExactAmount divisor; must be above zero
     * @return ExactAmount exact quotient
     * @throws IllegalArgumentException if {@code other} is zero or negative
     */
    public ExactAmount dividedBy(ExactAmount other) {
        return reduced(numerator.multiply(other.denominator), denominator.multiply(other.numerator));
    }

    /**
     * Whether this amount and {@code other} have the same value, however each is written: {@code 1/2}
     * equals {@code 0.5}. The record's own {@code equals} compares the written parts.
     *
     * @param other ExactAmount amount to compare with, possibly {@code null}
     * @return boolean {@code true} when the values are equal
     */
    public boolean sameValue(ExactAmount other) {
        return other != null && compareValueTo(other) == 0;
    }

    /**
     * Whether this amount is above {@code other}.
     *
     * @param other ExactAmount amount to compare with
     * @return boolean {@code true} when this amount is the larger
     */
    public boolean isAbove(ExactAmount other) {
        return compareValueTo(other) > 0;
    }

    /** Base-10 exponent {@code floor(log10(|value|))} of a non-zero {@link BigDecimal}. */
    private static long exponent(BigDecimal value) {
        return (long) value.precision() - (long) value.scale() - 1L;
    }

    /**
     * The value of a whole number.
     *
     * @return int the value when this amount is a whole number from 0 to {@link Integer#MAX_VALUE},
     *         otherwise {@code -1}
     */
    public int wholeValue() {
        int sign = numerator.signum();
        if (sign < 0) {
            return -1;
        }
        if (sign == 0) {
            return 0;
        }
        if (numerator.scale() == 0 && numerator.precision() < DIGITS_OF_MAX_INT
                && denominator.compareTo(BigDecimal.ONE) == 0) {
            return numerator.intValue();                                           // nearly every written number
        }
        long expDiff = exponent(numerator) - exponent(denominator);
        if (expDiff <= -1 || expDiff >= 11) {
            return -1;
        }
        BigDecimal[] parts = numerator.divideAndRemainder(denominator);
        return parts[1].signum() != 0 || parts[0].compareTo(MAX_INT) > 0 ? -1 : parts[0].intValue();
    }

    /**
     * Returns the greatest whole number not exceeding this amount, clamped to {@code [0, Integer.MAX_VALUE]}.
     *
     * @return int downward-rounded whole unit count
     */
    int floorUnits() {
        if (numerator.signum() <= 0) {
            return 0;
        }
        long expDiff = exponent(numerator) - exponent(denominator);
        if (expDiff <= -1) {
            return 0;
        }
        if (expDiff >= 11) {
            return Integer.MAX_VALUE;
        }
        return numerator.divide(denominator, 0, RoundingMode.FLOOR)
                .min(MAX_INT)
                .intValue();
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
        if (numerator.signum() <= 0) {
            return 0;
        }
        long expDiff = exponent(numerator) - exponent(denominator);
        if (expDiff <= -1) {
            return 1;
        }
        if (expDiff >= 11) {
            return Integer.MAX_VALUE;
        }
        return numerator.divide(denominator, 0, RoundingMode.CEILING)
                .min(MAX_INT)
                .intValue();
    }

    private static final int REDUCE_PRECISION_LIMIT = 12;

    /**
     * Reduces integer fractions and high-precision intermediate fractions to lowest integer terms so
     * multi-step sums keep denominators bounded while preserving readable decimal ratios such as
     * {@code 0.25/0.68}.
     */
    private static ExactAmount reduced(BigDecimal num, BigDecimal den) {
        if (den.signum() <= 0) {
            throw new IllegalArgumentException("denominator must be strictly positive");
        }
        if (num.signum() == 0) {
            return ZERO;
        }
        if (den.compareTo(BigDecimal.ONE) == 0) {
            return new ExactAmount(num, BigDecimal.ONE);
        }
        boolean decimalFraction = num.scale() > 0 || den.scale() > 0;
        if (decimalFraction && num.precision() <= REDUCE_PRECISION_LIMIT
                && den.precision() <= REDUCE_PRECISION_LIMIT) {
            return new ExactAmount(num, den);
        }
        return lowestTerms(num, den);
    }

    /** A value-based key for comparisons that must ignore the spelling of decimals and fractions. */
    ExactAmount asFraction() {
        return lowestTerms(numerator, denominator);
    }

    private static ExactAmount lowestTerms(BigDecimal num, BigDecimal den) {
        int scale = Math.max(Math.max(num.scale(), den.scale()), 0);
        BigInteger n = num.movePointRight(scale).toBigIntegerExact();
        BigInteger d = den.movePointRight(scale).toBigIntegerExact();
        BigInteger gcd = n.gcd(d);
        if (gcd.compareTo(BigInteger.ONE) > 0) {
            n = n.divide(gcd);
            d = d.divide(gcd);
        }
        return new ExactAmount(new BigDecimal(n), new BigDecimal(d));
    }

    /**
     * The amount as it would be written: {@code 2}, {@code 0.5}, {@code 5/6}.
     *
     * @return String plain digits, with a slash for a fraction
     */
    @Override
    public String toString() {
        String top = numerator.toPlainString();
        return denominator.compareTo(BigDecimal.ONE) == 0 ? top : top + "/" + denominator.toPlainString();
    }
}
