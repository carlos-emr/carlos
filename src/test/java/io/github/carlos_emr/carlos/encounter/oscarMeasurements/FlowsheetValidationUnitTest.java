/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Upload validation must reject unrelated XML before importing measurement types. */
@Tag("unit")
class FlowsheetValidationUnitTest extends CarlosUnitTestBase {
    private MeasurementTemplateFlowSheetConfig configuration;
    private MeasurementTypeImportService measurementTypeImportService;

    @BeforeEach
    void createUnregisteredConfiguration() throws Exception {
        var constructor = MeasurementTemplateFlowSheetConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        configuration = constructor.newInstance();
        measurementTypeImportService = mock(MeasurementTypeImportService.class);
        configuration.setMeasurementTypeImportService(measurementTypeImportService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "<unrelated/>", "<flowsheet/>", "<flowsheet name=' '/>", "<x:flowsheet xmlns:x='urn:unrelated' name='fixture'/>",
            "<unrelated name='fixture'><measurement type='NEVER_IMPORT'/></unrelated>", "<flowsheet"})
    void shouldRejectWithoutImports_whenXmlIsNotANamedFlowsheet(String xml) {
        assertThat(configuration.validateFlowsheet(xml)).isNull();
        verifyNoInteractions(measurementTypeImportService);
    }

    @Test
    void shouldAcceptNamedDefinition_whenRootIsFlowsheet() {
        var flowsheet = configuration.validateFlowsheet("<flowsheet name='fixture' display_name='Fixture'/>");
        assertThat(flowsheet).isNotNull();
        assertThat(flowsheet.getName()).isEqualTo("fixture");
        verifyNoInteractions(measurementTypeImportService);
    }
}
