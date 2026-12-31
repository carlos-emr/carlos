/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.math.BigDecimal;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The amounts and the original claim number that a correction stores.
 *
 * @since 2026-10-07
 */
@Tag("unit")
@Tag("billing")
class LineAmountUnitTest {

    @Test
    void shouldRefuseExponentNotation_forFeesAndUnits() {
        assertThatThrownBy(() -> LineAmount.entered("P", "1E9")).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> LineAmount.entered("P", "1e9")).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> LineAmount.ofPrivateFee("P", "10.00", "1e3", null)).isInstanceOf(NumberFormatException.class);
    }

    @ParameterizedTest
    @CsvSource({"P,90071992547409.925,90071992547409.93", "P,1.005,1.01", "P,,0.00", "E,19.00,0.00", ",' 12.5 ',12.50"})
    void shouldKeepExactDecimalAmounts_forTheTotalOfThePage(String mode, String total, String expected) {
        assertThat(LineAmount.entered(mode, total)).isEqualTo(expected);
    }

    /** Matches calculateFee of adjustBill.jsp: the fee times the units, then the tax on the total. */
    @ParameterizedTest
    @CsvSource({"P,30.00,2,,60.00", "P,30.00,'',,30.00", "P,12.345,3,,37.04", "P,30.00,2,5,63.00", "P,30.00,1.5,5,47.25",
            "P,10.00,3,0,30.00", "P,12.345,1,,12.35", "E,12.34,1,,0.00"})
    void shouldApplyUnitsAndTax_forThePrivateFee(String mode, String fee, String units, String tax, String expected) {
        assertThat(LineAmount.ofPrivateFee(mode, fee, units, tax == null ? null : new BigDecimal(tax))).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"'',true", "12.50,true", "' 12.50 ',true", "-3,true", ".5,true", "1.,true", "' ',false", "1e3,false", "NaN,false", "12.5.1,false",
            "'1,000.00',false"})
    void shouldAcceptPlainDecimalNumbers_fromAForm(String typed, boolean accepted) {
        assertThat(typed.matches(LineAmount.DECIMAL)).isEqualTo(accepted);
    }

    @Test
    void shouldKeepTheEightDigitDate_whenReadingAnOriginalClaim() {
        var debit = new DebitReference("0000123", "20261105");
        String number = debit.numberFor("E", "12345");
        assertThat(DebitReference.of(number)).isEqualTo(debit);
        assertThat(DebitReference.of(number.substring(0, 12))).isEqualTo(new DebitReference("0000123", ""));
        assertThat(DebitReference.of(null)).isEqualTo(new DebitReference("", ""));
        assertThat(debit.numberFor("0", "12345")).isEqualTo("0".repeat(20));
    }
}
