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
package io.github.carlos_emr.carlos.integration.dhdr.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The patient record's gender as FHIR spells it, the value a search sends, and the comparison
 * of the EMR's gender with the one DHDR returned.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrGendersUnitTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"M, male", "f, female", "X, other", "O, other", "T, other", "U, unknown", "Q, unknown"})
    @DisplayName("should map every recorded gender code")
    void shouldMapEmrCodes_toFhirCodes(String emr, String fhir) {
        assertThat(DhdrGenders.fhirCode(emr)).isEqualTo(fhir);
    }

    @Test
    @DisplayName("should treat no recorded gender as none")
    void shouldReturnNull_forBlankGender() {
        assertThat(DhdrGenders.fhirCode(null)).isNull();
        assertThat(DhdrGenders.fhirCode(" ")).isNull();
    }

    @Test
    @DisplayName("should send only male or female")
    void shouldSendOnlyMaleOrFemale_forSearch() {
        assertThat(DhdrGenders.searchValue("male")).contains("male");
        assertThat(DhdrGenders.searchValue("female")).contains("female");
        assertThat(DhdrGenders.searchValue("other")).isEmpty();
        assertThat(DhdrGenders.searchValue("unknown")).isEmpty();
        assertThat(DhdrGenders.searchValue(null)).isEmpty();
    }

    @Test
    @DisplayName("should match only the same male or female value")
    void shouldMatch_onlyBinaryValues() {
        assertThat(DhdrGenders.matches("female", " FEMALE ")).isTrue();
        assertThat(DhdrGenders.matches("male", "female")).isFalse();
        assertThat(DhdrGenders.matches("other", "other")).isFalse();
        assertThat(DhdrGenders.matches(null, "male")).isFalse();
    }
}
