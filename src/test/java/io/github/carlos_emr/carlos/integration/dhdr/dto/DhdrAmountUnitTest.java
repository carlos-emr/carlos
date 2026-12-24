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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How a number DHDR returned is written on the page and the printout: in full while it is short,
 * and with an exponent when writing it out would make a huge string.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrAmountUnitTest {

    @Test
    @DisplayName("should write an ordinary amount in full, without trailing zeros, then its unit")
    void shouldWriteInFull_forOrdinaryAmount() {
        assertThat(new DhdrAmount(new BigDecimal("500.00"), " mg ").display()).isEqualTo("500 mg");
        assertThat(new DhdrAmount(new BigDecimal("1E+3"), null).display()).isEqualTo("1000");
        assertThat(new DhdrAmount(new BigDecimal("0.250"), "mL").display()).isEqualTo("0.25 mL");
    }

    @Test
    @DisplayName("should write a number with a huge exponent briefly rather than in full")
    void shouldUseExponent_whenExponentIsHuge() {
        assertThat(DhdrAmount.plainText(new BigDecimal("1e999999999"))).isEqualTo("1E+999999999");
        assertThat(DhdrAmount.plainText(new BigDecimal("1e-999999999"))).isEqualTo("1E-999999999");
        assertThat(new DhdrAmount(new BigDecimal("2.5e40"), "mg").display()).isEqualTo("2.5E+40 mg");
        // The scale of this one is Integer.MIN_VALUE, whose absolute value is still negative.
        assertThat(DhdrAmount.plainText(new BigDecimal("1E+2147483648"))).isEqualTo("1E+2147483648");
    }
}
