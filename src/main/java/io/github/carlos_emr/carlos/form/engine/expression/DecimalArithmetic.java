/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.expression;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/**
 * Decimal arithmetic of the expression language. The browser module repeats every step with BigInt, so a result is the
 * same in both, digit for digit. A calculated number has at most 34 significant digits and 40 decimals, rounded half
 * even, and no trailing zeros. A number of 10^30 or more is missing.
 */
final class DecimalArithmetic {
    private static final BigDecimal BOUND = BigDecimal.TEN.pow(30);
    private static final int DECIMALS = 40;
    private static final Pattern NUMBER = Pattern.compile("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)");
    private static final Pattern LEADING = Pattern.compile("[+-]?(?:\\d+(?:\\.\\d+)?|\\.\\d+)");
    private static final int MAXIMUM_LENGTH = 255;

    // Fixed point with 50 decimals for real powers. Binary logarithms differ in the last bit between browsers and Java.
    private static final int PLACES = 50;
    private static final BigInteger ONE = BigInteger.TEN.pow(PLACES);
    private static final BigInteger TWO = ONE.shiftLeft(1);
    private static final BigInteger LN2 = new BigInteger("69314718055994530941723212145817656807550013436025");
    private static final BigInteger LN10 = new BigInteger("230258509299404568401799145468436420760110148862877");
    private static final int POWER_DIGITS = 12;

    private DecimalArithmetic() { }

    /** Number that a whole text denotes, with the decimals it was written with, or null. */
    static BigDecimal parse(String text) {
        return text != null && text.length() <= MAXIMUM_LENGTH && NUMBER.matcher(text).matches() ? written(text) : null;
    }

    /** Number at the start of a text, or null. */
    static BigDecimal leading(String text) {
        var match = LEADING.matcher(text);
        return match.lookingAt() && match.end() <= MAXIMUM_LENGTH ? written(match.group()) : null;
    }

    private static BigDecimal written(String text) {
        var value = new BigDecimal(text);
        return value.scale() > DECIMALS || value.abs().compareTo(BOUND) >= 0 ? null : value;
    }

    /** Bounds an exact result. */
    static BigDecimal limit(BigDecimal exact) {
        var value = exact.round(MathContext.DECIMAL128);
        if (value.scale() > DECIMALS) value = value.setScale(DECIMALS, RoundingMode.HALF_EVEN);
        return value.abs().compareTo(BOUND) >= 0 ? null : strip(value);
    }

    static BigDecimal strip(BigDecimal value) {
        var stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    static BigDecimal divide(BigDecimal a, BigDecimal b) {
        return b.signum() == 0 ? null : limit(a.divide(b, MathContext.DECIMAL128));
    }

    static BigDecimal floorDivide(BigDecimal a, BigDecimal b) {
        if (b.signum() == 0) return null;
        var parts = a.divideAndRemainder(b);
        boolean below = parts[1].signum() * b.signum() < 0;
        return limit(below ? parts[0].subtract(BigDecimal.ONE) : parts[0]);
    }

    static BigDecimal floorRemainder(BigDecimal a, BigDecimal b) {
        if (b.signum() == 0) return null;
        var rest = a.remainder(b);
        return limit(rest.signum() * b.signum() < 0 ? rest.add(b) : rest);
    }

    static BigDecimal ceil(BigDecimal value) {
        var floored = floorDivide(value.negate(), BigDecimal.ONE);
        return floored == null ? null : floored.negate();
    }

    static BigDecimal round(BigDecimal value, int digits) {
        var rounded = value.setScale(digits, RoundingMode.HALF_UP);
        return rounded.abs().compareTo(BOUND) >= 0 ? null : strip(rounded);
    }

    static String fixed(BigDecimal value, int digits) {
        return value.setScale(digits, RoundingMode.HALF_UP).toPlainString();
    }

    /** A whole number that fits an int, or null. */
    static Integer whole(BigDecimal value) {
        try {
            return value.intValueExact();
        } catch (ArithmeticException _) {
            return null;
        }
    }

    static BigDecimal power(BigDecimal base, BigDecimal exponent) {
        var whole = strip(exponent);
        if (whole.scale() == 0 && whole.signum() >= 0 && whole.compareTo(BigDecimal.valueOf(64)) <= 0)
            return limit(strip(base).pow(whole.intValue()));
        return base.signum() > 0 ? real(strip(base), whole) : null;
    }

    /** {@code e^(y ln x)} to 12 significant digits. */
    private static BigDecimal real(BigDecimal base, BigDecimal exponent) {
        int digits = base.precision() - 1;
        var mantissa = base.unscaledValue().multiply(ONE).divide(BigInteger.TEN.pow(digits));
        var log = logarithm(mantissa).add(LN10.multiply(BigInteger.valueOf((long) digits - base.scale())));
        var power = log.multiply(exponent.unscaledValue()).divide(BigInteger.TEN.pow(exponent.scale()));
        if (power.compareTo(ONE.multiply(BigInteger.valueOf(70))) > 0) return null;
        if (power.compareTo(ONE.multiply(BigInteger.valueOf(-100))) < 0) return BigDecimal.ZERO;
        int magnitude = power.divide(LN10).intValue() - (power.signum() < 0 ? 1 : 0);
        var value = exponential(power.subtract(LN10.multiply(BigInteger.valueOf(magnitude))));
        return limit(new BigDecimal(value, PLACES).round(new MathContext(POWER_DIGITS, RoundingMode.HALF_EVEN))
                .scaleByPowerOfTen(magnitude));
    }

    /** Natural logarithm of a number from 1 to 10. */
    private static BigInteger logarithm(BigInteger value) {
        int halvings = 0;
        while (value.compareTo(TWO) >= 0) {
            value = value.shiftRight(1);
            halvings++;
        }
        var z = value.subtract(ONE).multiply(ONE).divide(value.add(ONE));
        var square = z.multiply(z).divide(ONE);
        var sum = BigInteger.ZERO;
        for (int n = 1; z.signum() > 0; n += 2) {
            sum = sum.add(z.divide(BigInteger.valueOf(n)));
            z = z.multiply(square).divide(ONE);
        }
        return sum.shiftLeft(1).add(LN2.multiply(BigInteger.valueOf(halvings)));
    }

    /** Exponential of a number from 0 to the logarithm of 10. */
    private static BigInteger exponential(BigInteger value) {
        var small = value.shiftRight(8);
        var term = ONE;
        var sum = ONE;
        for (int n = 1; term.signum() > 0; n++) {
            term = term.multiply(small).divide(ONE.multiply(BigInteger.valueOf(n)));
            sum = sum.add(term);
        }
        for (int i = 0; i < 8; i++) sum = sum.multiply(sum).divide(ONE);
        return sum;
    }
}
