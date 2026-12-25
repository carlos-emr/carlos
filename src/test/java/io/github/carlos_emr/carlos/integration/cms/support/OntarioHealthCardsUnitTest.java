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
package io.github.carlos_emr.carlos.integration.cms.support;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Which health numbers Ontario Health's services may be given as an Ontario one.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("cms")
@DisplayName("Ontario health card number of a patient record")
class OntarioHealthCardsUnitTest {

    @ParameterizedTest(name = "card type \"{0}\", number \"{1}\"")
    @CsvSource({"ON, 9999999999, 9999999999", "' on ', 9999-999-999 AB, 9999999999", "ON, 9999 999 999, 9999999999",
            "ON, 99999999990, ", "ON, 12345, ", "ON, '', ", "ON, , ",
            "BC, 9999999999, ", "NS, 9999999999, ", "QC, ABCD99999999, ", "'', 9999999999, ", ", 9999999999, "})
    @DisplayName("should give the ten digits only for an Ontario card")
    void shouldGiveDigits_forOntarioCardOnly(String cardType, String number, String expected) {
        Demographic patient = new Demographic();
        patient.setHcType(cardType);
        patient.setHin(number);

        assertThat(OntarioHealthCards.numberOf(patient)).isEqualTo(expected);
    }
}
