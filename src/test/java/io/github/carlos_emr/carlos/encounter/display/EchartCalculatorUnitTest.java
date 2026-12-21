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
package io.github.carlos_emr.carlos.encounter.display;

import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the eChart Calculators menu list: one switch per calculator, labels that resolve, and no
 * patient detail in an outside site's address.
 */
@Tag("unit")
@Tag("fast")
@Tag("encounter")
@DisplayName("EchartCalculator")
class EchartCalculatorUnitTest {

    @Test
    @DisplayName("should give every calculator its own clinic-wide preference key")
    void shouldMapEachCalculator_toItsOwnPreferenceKey() {
        assertThat(Arrays.stream(EchartCalculator.values()).map(EchartCalculator::getPreferenceKey))
                .doesNotHaveDuplicates()
                .containsExactlyInAnyOrder(SystemPreferences.ECHART_CALCULATOR_KEYS.values());
    }

    @Test
    @DisplayName("should resolve every menu label from the English bundle")
    void shouldResolveEveryLabel_fromEnglishBundle() throws IOException {
        Properties english = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/oscarResources_en.properties")) {
            assertThat(in).isNotNull();
            english.load(in);
        }
        for (EchartCalculator calculator : EchartCalculator.values()) {
            assertThat(english.getProperty(calculator.getLabelKey()))
                    .as("label for %s", calculator).isNotBlank();
        }
    }

    @ParameterizedTest
    @EnumSource(EchartCalculator.class)
    @DisplayName("should never place patient sex or age in an outside site's address")
    void shouldOmitPatientDetails_forExternalCalculators(EchartCalculator calculator) {
        String url = calculator.url("/carlos", "F", "55");
        if (calculator.isExternal()) {
            assertThat(url).startsWith("https://").doesNotContain("sex=").doesNotContain("age=");
        } else {
            assertThat(url).startsWith("/carlos/encounter/calculators/");
        }
    }

    @ParameterizedTest
    @EnumSource(EchartCalculator.class)
    @DisplayName("should not offer the retired Framingham/UKPDS calculator")
    void shouldNotOfferRetiredRiskCalculator_forAnyMenuEntry(EchartCalculator calculator) {
        // 2026.08 retired the combined Framingham/UKPDS page and web.xml refuses every request under
        // riskcalc/, so an entry pointing there would put a link that always answers 403 in the menu.
        assertThat(calculator.url("/carlos", "F", "55")).doesNotContain("riskcalc");
        assertThat(calculator.name()).doesNotContain("FRAMINGHAM");
    }

    @Test
    @DisplayName("should URI-encode sex and age for CARLOS calculators that read them")
    void shouldEncodeSexAndAge_forInternalCalculators() {
        assertThat(EchartCalculator.CORONARY_ARTERY_DISEASE.url("/carlos", "F&x=1", "55"))
                .isEqualTo("/carlos/encounter/calculators/ViewCoronaryArteryDiseaseRiskPrediction?sex=F%26x%3D1&age=55");
        assertThat(EchartCalculator.OSTEOPOROTIC_FRACTURE.url("/carlos", null, null))
                .isEqualTo("/carlos/encounter/calculators/ViewOsteoporoticFracture?sex=&age=");
        assertThat(EchartCalculator.SIMPLE.url("/carlos", "F", "55"))
                .isEqualTo("/carlos/encounter/calculators/ViewSimpleCalculator");
    }

    @Test
    @DisplayName("should build a root-relative address when there is no context path")
    void shouldBuildRootRelativeAddress_whenContextPathIsNull() {
        assertThat(EchartCalculator.GENERAL_CONVERSIONS.url(null, "F", "55"))
                .isEqualTo("/encounter/calculators/ViewGeneralCalculators");
        assertThat(EchartCalculator.CORONARY_ARTERY_DISEASE.url(null, "M", "61"))
                .isEqualTo("/encounter/calculators/ViewCoronaryArteryDiseaseRiskPrediction?sex=M&age=61");
    }
}
