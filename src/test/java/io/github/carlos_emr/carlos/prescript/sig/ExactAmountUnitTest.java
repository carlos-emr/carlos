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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link ExactAmount}: doses are added and multiplied without rounding, and rounded up once at the end.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("ExactAmount: exact arithmetic on doses")
class ExactAmountUnitTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({"2, 2, 1", "0.5, 1, 2", ".5, 1, 2", "5/6, 5, 6", "' 1/3 ', 1, 3", "1 / 4, 1, 4"})
    void shouldReadANumber_writtenAsADecimalOrAFraction(String text, long numerator, long denominator) {
        assertThat(ExactAmount.parse(text).sameValue(ExactAmount.fraction(numerator, denominator))).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "abc", "1/0", "1/-2", "/2", "1/", "1/2/3", "1,000"})
    void shouldAnswerZero_forTextThatIsNoNumber(String text) {
        assertThat(ExactAmount.parse(text)).isEqualTo(ExactAmount.ZERO);
    }

    /** A third of a tablet three times a day for a week is seven tablets, not eight. */
    @Test
    void shouldRoundOnce_atTheEndOfTheCalculation() {
        ExactAmount third = ExactAmount.fraction(1, 3);

        assertThat(third.times(3).times(7).ceilingUnits()).isEqualTo(7);
        assertThat(third.plus(third).plus(third).sameValue(ExactAmount.ONE)).isTrue();
        assertThat(third.times(2).ceilingUnits()).isEqualTo(1);
        assertThat(ExactAmount.fraction(5, 6).times(ExactAmount.fraction(6, 5)).wholeValue()).isEqualTo(1);
        assertThat(ExactAmount.of(500).dividedBy(ExactAmount.of(250)).wholeValue()).isEqualTo(2);
        assertThat(ExactAmount.of(2).times(new BigDecimal("0.25")).sameValue(ExactAmount.fraction(1, 2))).isTrue();
    }

    @Test
    void shouldCompareByValue_whateverTheFraction() {
        ExactAmount half = ExactAmount.parse("0.5");

        assertThat(half.sameValue(ExactAmount.fraction(2, 4))).isTrue();
        assertThat(half.isAbove(ExactAmount.fraction(1, 3))).isTrue();
        assertThat(half.isAbove(ExactAmount.fraction(2, 4))).isFalse();
        assertThat(ExactAmount.parse("0.0").isZero()).isTrue();
    }

    @ParameterizedTest(name = "{0} is the whole number {1}")
    @CsvSource({"3, 3", "6/2, 3", "0, 0", "2.5, -1", "-2, -1", "2147483647, 2147483647", "2147483648, -1"})
    void shouldAnswerAWholeNumber_onlyWhenItIsOne(String text, int expected) {
        assertThat(ExactAmount.parse(text).wholeValue()).isEqualTo(expected);
    }

    /** A supply is never negative and never overflows. */
    @ParameterizedTest(name = "{0} needs {1} units")
    @CsvSource({"13.01, 14", "14, 14", "0, 0", "-3, 0", "99999999999, 2147483647", "-99999999999, 0"})
    void shouldKeepASupplyWithinBounds_forAnyAmount(String text, int expected) {
        assertThat(ExactAmount.parse(text).ceilingUnits()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} is written {1}")
    @CsvSource({"2, 2", "0.5, 0.5", "5/6, 5/6", "1E+3, 1000"})
    void shouldWritePlainDigits_forTheCard(String text, String expected) {
        assertThat(ExactAmount.parse(text)).hasToString(expected);
    }

    @Test
    void shouldRefuseAFraction_withoutAPositiveDenominator() {
        assertThatThrownBy(() -> ExactAmount.fraction(1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExactAmount(BigDecimal.ONE, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ExactAmount(null, BigDecimal.ONE)).isInstanceOf(NullPointerException.class);
        assertThat(ExactAmount.of((BigDecimal) null)).isEqualTo(ExactAmount.ZERO);
    }

    @Test
    void shouldDistinguishFractions_subtractAndFloorCleanly() {
        assertThat(ExactAmount.fraction(5, 6).isFraction()).isTrue();
        assertThat(ExactAmount.parse("0.5").isFraction()).isFalse();
        assertThat(ExactAmount.of(2).isFraction()).isFalse();
        assertThat(ExactAmount.fraction(5, 6).minus(ExactAmount.fraction(1, 6))
                .sameValue(ExactAmount.fraction(2, 3))).isTrue();
        assertThat(ExactAmount.fraction(7, 2).floorUnits()).isEqualTo(3);
        assertThat(ExactAmount.of(-2).floorUnits()).isEqualTo(0);
    }

    @Test
    void shouldKeepDenominatorsBounded_whilePreservingReadableDecimalRatios() {
        ExactAmount sum = ExactAmount.ZERO;
        for (int i = 0; i < 30; i++) {
            sum = sum.plus(ExactAmount.fraction(1, 6));
        }
        assertThat(sum.wholeValue()).isEqualTo(5);
        assertThat(sum.denominator()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(ExactAmount.parse("0.25").dividedBy(ExactAmount.parse("0.68"))).hasToString("0.25/0.68");
    }

    @Test
    void shouldRejectUnboundedExponentsAndMalformedPlainDecimals_whenParsingBoundedAmounts() {
        assertThat(ExactAmount.parse("1e100000000")).isEqualTo(ExactAmount.ZERO);
        assertThat(ExactAmount.parse("1e-100000000")).isEqualTo(ExactAmount.ZERO);
        assertThat(ExactAmount.parse("1e33")).isEqualTo(ExactAmount.ZERO);
        assertThat(ExactAmount.parse("1".repeat(65))).isEqualTo(ExactAmount.ZERO);
        assertThat(ExactAmount.parse("1/2/3")).isEqualTo(ExactAmount.ZERO);

        assertThat(ExactAmount.parsePositivePlainDecimal("2.5")).isEqualByComparingTo("2.5");
        assertThat(ExactAmount.parsePositivePlainDecimal(".5")).isEqualByComparingTo("0.5");
        assertThat(ExactAmount.parsePositivePlainDecimal("5.")).isNull();
        assertThat(ExactAmount.parsePositivePlainDecimal("0")).isNull();
        assertThat(ExactAmount.parsePositivePlainDecimal("-1")).isNull();
        assertThat(ExactAmount.parsePositivePlainDecimal("1e2")).isNull();
        assertThat(ExactAmount.parsePositivePlainDecimal("1".repeat(40))).isNull();
        assertThat(ExactAmount.parsePositivePlainDecimal(null)).isNull();
    }

    @Test
    void shouldEnforceComponentScaleBoundsAndConstantTimeQuotients_onExtremeAmounts() {
        // Scale / magnitude bounds reject unbounded scales including Integer.MIN_VALUE without int abs overflow.
        assertThatThrownBy(() -> new ExactAmount(new BigDecimal("1E129"), BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExactAmount(new BigDecimal("1E-129"), BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExactAmount(BigDecimal.ONE, new BigDecimal("1E-129")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExactAmount(BigDecimal.valueOf(1, Integer.MIN_VALUE), BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExactAmount(BigDecimal.valueOf(1, Integer.MAX_VALUE), BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);

        // Valid high-scale bounds remain accepted and evaluate quotients accurately in O(1).
        ExactAmount twoBillion = new ExactAmount(new BigDecimal("1E10"), BigDecimal.valueOf(5));
        assertThat(twoBillion.wholeValue()).isEqualTo(2_000_000_000);
        assertThat(twoBillion.floorUnits()).isEqualTo(2_000_000_000);
        assertThat(twoBillion.ceilingUnits()).isEqualTo(2_000_000_000);

        ExactAmount huge = new ExactAmount(new BigDecimal("1E100"), new BigDecimal("1E-100"));
        assertThat(huge.wholeValue()).isEqualTo(-1);
        assertThat(huge.floorUnits()).isEqualTo(Integer.MAX_VALUE);
        assertThat(huge.ceilingUnits()).isEqualTo(Integer.MAX_VALUE);

        ExactAmount tiny = new ExactAmount(new BigDecimal("1E-100"), new BigDecimal("1E100"));
        assertThat(tiny.wholeValue()).isEqualTo(-1);
        assertThat(tiny.floorUnits()).isZero();
        assertThat(tiny.ceilingUnits()).isEqualTo(1);

        ExactAmount nineTenths = new ExactAmount(BigDecimal.valueOf(9), BigDecimal.TEN);
        assertThat(nineTenths.wholeValue()).isEqualTo(-1);
        assertThat(nineTenths.floorUnits()).isZero();
        assertThat(nineTenths.ceilingUnits()).isEqualTo(1);
    }

    @Test
    void shouldRequireNonNullComponents_whenConstructingParsedSig() {
        assertThatThrownBy(() -> new ParsedSig(null, ExactAmount.ZERO, "", "", "", "0", "", false, false, 0,
                null, "", java.util.List.of(), null, 0, "", false, "", "", false, java.util.List.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ParsedSig(ExactAmount.ZERO, ExactAmount.ZERO, null, "", "", "0", "", false, false,
                0, null, "", java.util.List.of(), null, 0, "", false, "", "", false, java.util.List.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ParsedSig(ExactAmount.ZERO, ExactAmount.ZERO, "", "", "", "0", "", false, false,
                0, null, "", java.util.List.of(), null, 0, "", false, null, "", false, java.util.List.of()))
                .isInstanceOf(NullPointerException.class);
        // Nullable fields (noQuantityReason and saveBlocker) remain permitted.
        ParsedSig valid = new ParsedSig(ExactAmount.ZERO, ExactAmount.ZERO, "", "", "", "0", "", false, false, 0,
                null, "", java.util.List.of(), null, 0, "", false, "", "", false, java.util.List.of());
        assertThat(valid.noQuantityReason()).isNull();
        assertThat(valid.saveBlocker()).isNull();
    }
}
