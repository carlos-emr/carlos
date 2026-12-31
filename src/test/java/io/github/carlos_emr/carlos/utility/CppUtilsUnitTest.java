/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * Maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link CppUtils}.
 *
 * @since 2026-03-31
 */
@DisplayName("CppUtils Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("utility")
@Tag("clinical")
class CppUtilsUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"OMeds", "SocHistory", "MedHistory", "Concerns", "FamHistory", "Reminders", "RiskFactors",
            "OcularMedication", "TicklerNote", "ExternalNote", "CurrentHistory", "DiagnosticNotes", "PastOcularHistory"})
    @DisplayName("should know the code of an issue that files notes under a section")
    void shouldKnowTheCode_ofASectionOfTheChart(String code) {
        assertThat(CppUtils.isCppCode(code)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"250", "omeds", ""})
    @DisplayName("should take every other code for a problem of the patient")
    void shouldRefuse_everyOtherCode(String code) {
        assertThat(CppUtils.isCppCode(code)).isFalse();
    }

    @Test
    @DisplayName("should take an issue without a code for a problem of the patient")
    void shouldRefuse_anIssueWithoutACode() {
        assertThat(CppUtils.isCppCode(null)).isFalse();
    }
}
