/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit coverage for {@code FeeCodeSuffixExceptions}: the Schedule of Benefits section 4.11 list
 * of codes whose B and C suffixes are flat fees of their own (#7154 D2).
 */
@DisplayName("Fee code suffix B/C exceptions")
@Tag("unit")
@Tag("billing")
class FeeCodeSuffixExceptionsUnitTest {

    @ParameterizedTest(name = "{0}{1} -> {2}")
    @CsvSource({
            // The cases the plan names.
            "J100, B, true",
            "J399, C, true",
            "J400, B, false",
            "J400, C, true",
            "J489, B, false",
            "J489, C, true",
            "J490, B, true",
            "J894, C, false",
            "X001, B, true",
            "X001, A, false",
            "G176, C, false",
            "P015, C, true",
            "Y700, B, false",
            "A001, B, false",
            "R441, B, false",
            "J10A, B, false",
            // Range edges and the remaining list shapes.
            "J099, B, false",
            "J498, B, true",
            "J498, C, true",
            "J499, B, false",
            "J499, C, false",
            "J500, C, true",
            "J507, B, true",
            "J508, B, false",
            "J601, C, false",
            "J602, B, true",
            "J689, C, true",
            "J690, B, false",
            "J802, C, true",
            "J889, B, true",
            "J890, C, false",
            "Y602, C, true",
            "Y689, B, true",
            "Y802, B, true",
            "Y889, C, true",
            "Y890, B, false",
            "X091, C, true",
            "G176, B, true",
            "Z449, B, true",
            "Z449, C, false",
            "C983, B, true",
            "C985, C, true",
            "C985, B, false",
            "C998, B, true",
            "C998, C, true",
            "E005, C, true",
            "E005, B, false",
            "E450, B, true",
            "E451, C, true",
            "J402, B, true",
            "J483, C, true",
            "J894, B, true",
            // Not a code of four characters, or not an upper-case B/C suffix.
            "J10, B, false",
            "J1000, B, false",
            "J102, b, false",
            "x001, B, false"
    })
    void shouldMatchSpecException_forCodeAndSuffix(String feeCode, char suffix, boolean expected) {
        assertThat(FeeCodeSuffixExceptions.hasOwnFee(feeCode, suffix)).isEqualTo(expected);
    }

    @Test
    void shouldReturnFalse_forNullCode() {
        assertThat(FeeCodeSuffixExceptions.hasOwnFee(null, 'B')).isFalse();
    }

    @Test
    void shouldReturnFalse_forNonAsciiDigitsInARange() {
        // Arabic-Indic digits pass Character.isDigit but are not a fee code number.
        assertThat(FeeCodeSuffixExceptions.hasOwnFee("J١٠٢", 'B')).isFalse();
    }
}
