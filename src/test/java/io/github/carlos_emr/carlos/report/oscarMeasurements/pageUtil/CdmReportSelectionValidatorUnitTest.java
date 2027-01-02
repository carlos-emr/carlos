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

package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.commn.model.MeasurementType;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The CDM report forms echo each row's type and instruction in hidden fields. The validator
 * accepts a row only when those echoes match what the server rendered for that row.
 */
@Tag("unit")
@Tag("report")
@Tag("security")
@DisplayName("CdmReportSelectionValidator")
class CdmReportSelectionValidatorUnitTest {

    private RptMeasurementTypesBeanHandler definitions;

    @BeforeEach
    void buildDefinitions() {
        MeasurementType aacp = type("AACP", "Asthma Action Plan", "Provided/Revised/Reviewed");
        MeasurementType bp = type("BP", "Blood Pressure", "Sitting");
        definitions = new RptMeasurementTypesBeanHandler(List.of(row(aacp), row(bp)), List.of(
                new RptMeasuringInstructionBeanHandler(List.of(aacp), Map.of("AACP", List.of("Yes/No"))),
                new RptMeasuringInstructionBeanHandler(List.of(bp), Map.of())));
    }

    private static RptMeasurementTypesBean row(MeasurementType type) {
        return new RptMeasurementTypesBean(type.getId(), type.getType(), type.getTypeDisplayName(),
                type.getTypeDescription(), type.getMeasuringInstruction(), type.getValidation());
    }

    @Test
    @DisplayName("should accept the type and instructions rendered for a row")
    void shouldAcceptSelectors_whenTheyMatchTheRenderedRow() {
        CdmReportSelectionValidator validator = new CdmReportSelectionValidator(definitions);

        assertThat(validator.isMeasurementType(0, "AACP")).isTrue();
        assertThat(validator.isMeasurementType(1, "BP")).isTrue();
        assertThat(validator.isMeasuringInstruction(0, "Provided/Revised/Reviewed")).isTrue();
        assertThat(validator.isMeasuringInstruction(0, "Yes/No")).isTrue();
        assertThat(validator.isMeasuringInstruction(1, "Sitting")).isTrue();
        assertThat(validator.acceptedMeasurementType(0, "AACP")).isEqualTo("AACP");
        assertThat(validator.acceptedMeasuringInstruction(0, "Yes/No")).isEqualTo("Yes/No");
    }

    @Test
    @DisplayName("should reject a type or instruction that is not part of the rendered row")
    void shouldRejectSelectors_whenTheyDoNotMatchTheRenderedRow() {
        CdmReportSelectionValidator validator = new CdmReportSelectionValidator(definitions);

        assertThat(validator.isMeasurementType(0, "BP")).as("type of another row").isFalse();
        assertThat(validator.isMeasurementType(0, "HIV")).as("type outside the group").isFalse();
        assertThat(validator.isMeasurementType(0, "aacp")).as("case differs").isFalse();
        assertThat(validator.isMeasurementType(2, "AACP")).as("row index past the end").isFalse();
        assertThat(validator.isMeasurementType(-1, "AACP")).isFalse();
        assertThat(validator.isMeasurementType(0, null)).isFalse();
        assertThat(validator.isMeasuringInstruction(1, "Yes/No")).as("instruction of another row").isFalse();
        assertThat(validator.isMeasuringInstruction(0, "%")).as("wildcard").isFalse();
        assertThat(validator.isMeasuringInstruction(0, "Sitting' OR '1'='1")).isFalse();
        assertThat(validator.isMeasuringInstruction(5, "Sitting")).isFalse();
        assertThat(validator.acceptedMeasurementType(0, "HIV")).isNull();
        assertThat(validator.acceptedMeasuringInstruction(0, "%")).isNull();
    }

    @Test
    @DisplayName("should accept a posted row index only when it names a rendered row every array can be indexed by")
    void shouldAcceptRowIndex_whenRenderedAndIndexable() {
        CdmReportSelectionValidator validator = new CdmReportSelectionValidator(definitions);

        assertThat(validator.rowCount()).isEqualTo(2);
        assertThat(validator.acceptedRow("0", 2, 2)).isZero();
        assertThat(validator.acceptedRow("1", 2, 2, 2)).isEqualTo(1);
        assertThat(validator.acceptedRow("1", 2, 1)).as("one array too short").isEqualTo(-1);
        assertThat(validator.acceptedRow("2", 5, 5)).as("past the rendered rows").isEqualTo(-1);
        assertThat(validator.acceptedRow("-1", 5)).isEqualTo(-1);
        assertThat(validator.acceptedRow("abc", 5)).isEqualTo(-1);
        assertThat(validator.acceptedRow("", 5)).isEqualTo(-1);
        assertThat(validator.acceptedRow(null, 5)).isEqualTo(-1);
        assertThat(validator.acceptedRow("99999999999", 5)).as("would overflow int").isEqualTo(-1);
        assertThat(validator.acceptedRow("0 OR 1=1", 5)).isEqualTo(-1);
        assertThat(new CdmReportSelectionValidator(null).acceptedRow("0", 5)).isEqualTo(-1);
    }

    @Test
    @DisplayName("should bound the instruction loop by the rendered list, never by the posted count")
    void shouldReturnRenderedInstructionCount_forRow() {
        CdmReportSelectionValidator validator = new CdmReportSelectionValidator(definitions);

        assertThat(validator.instructionCount(0)).as("Provided/Revised/Reviewed and legacy Yes/No").isEqualTo(2);
        assertThat(validator.instructionCount(1)).isEqualTo(1);
        assertThat(validator.instructionCount(2)).isZero();
        assertThat(validator.instructionCount(-1)).isZero();
        assertThat(new CdmReportSelectionValidator(null).instructionCount(0)).isZero();
    }

    @Test
    @DisplayName("should pass an unticked (null) instruction through unchanged")
    void shouldReturnNull_forUntickedInstruction() {
        CdmReportSelectionValidator validator = new CdmReportSelectionValidator(definitions);

        assertThat(validator.acceptedMeasuringInstruction(0, null)).isNull();
    }

    /** The session may hold the rows of a form that was opened later in another window. */
    @Test
    @DisplayName("should accept nothing without the rows of this form")
    void shouldRejectEverything_whenTheFormWasNotFound() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute("measurementTypes", definitions);

        CdmReportSelectionValidator validator = CdmReportSelectionValidator.of(request);

        assertThat(validator.isMeasurementType(0, "AACP")).isFalse();
        assertThat(validator.isMeasuringInstruction(0, "Yes/No")).isFalse();
    }

    @Test
    @DisplayName("should read the rows of the form that was found for the request")
    void shouldUseTheRowsOfTheForm_whenItWasFound() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute("measurementTypes", definitions);

        CdmReportSelectionValidator validator = CdmReportSelectionValidator.of(request);

        assertThat(validator.isMeasurementType(1, "BP")).isTrue();
        assertThat(validator.isMeasurementType(1, "AACP")).isFalse();
    }

    private static MeasurementType type(String code, String displayName, String instruction) {
        MeasurementType mt = mock(MeasurementType.class);
        when(mt.getId()).thenReturn(1);
        when(mt.getType()).thenReturn(code);
        when(mt.getTypeDisplayName()).thenReturn(displayName);
        when(mt.getTypeDescription()).thenReturn(displayName);
        when(mt.getMeasuringInstruction()).thenReturn(instruction);
        when(mt.getValidation()).thenReturn("1");
        return mt;
    }
}
