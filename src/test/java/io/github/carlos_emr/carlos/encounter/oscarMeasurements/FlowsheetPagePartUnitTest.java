/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The HTML files that a flowsheet shows at its top and a measurement group shows as decision support.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("measurement")
@DisplayName("HTML files of flowsheets and measurement groups")
class FlowsheetPagePartUnitTest extends CarlosUnitTestBase {

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("should read nothing when the definition names no file")
    void shouldReadNothing_whenNoFileIsNamed(String name) {
        MeasurementFlowSheet flowsheet = new MeasurementFlowSheet();
        flowsheet.setTopHTMLFileName(name);

        assertThat(flowsheet.getTopHTMLStream()).isEmpty();
        assertThat(MeasurementFlowSheet.getDSHTMLStream(name)).isEmpty();
    }

    @Test
    @DisplayName("should show the shipped file when the definition names it")
    void shouldShowShippedFile_whenDefinitionNamesIt() {
        MeasurementFlowSheet flowsheet = new MeasurementFlowSheet();
        flowsheet.setTopHTMLFileName("inr.html");

        assertThat(flowsheet.getTopHTMLStream()).containsIgnoringCase("INR").isEqualTo(MeasurementFlowSheet.getDSHTMLStream("inr.html"));
    }
}
