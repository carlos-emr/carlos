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

package io.github.carlos_emr.carlos.webserv.rest.exceptionMapping;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse;

import jakarta.ws.rs.core.Response;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link IllegalArgumentExceptionMapper}.
 *
 * @since 2026-06-21
 */
@Tag("unit")
@Tag("rest")
@Tag("exception")
@DisplayName("IllegalArgumentExceptionMapper")
class IllegalArgumentExceptionMapperUnitTest {

    private final IllegalArgumentExceptionMapper mapper = new IllegalArgumentExceptionMapper();

    @Test
    void shouldIdentifyARefusedMedicationRangeWithoutExposingClinicalValues() {
        var response = new IllegalArgumentExceptionMapper().toResponse(
                new io.github.carlos_emr.carlos.commn.model.Drug.InvalidDoseRangeException());
        assertThat(response.getStatus()).isEqualTo(400);
        var error = (io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse) response.getEntity();
        assertThat(error.getCode()).isEqualTo("INVALID_RX_DOSE_RANGE");
        assertThat(error.getMessage()).contains("finite and non-negative", "cannot exceed a recorded maximum");
    }

    @Test
    void shouldReturnAStableCapacityError_whenMedicationTextExceedsItsStorageLimit() {
        var failure = org.assertj.core.api.Assertions.catchThrowableOfType(
                io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.FieldCapacityException.class,
                () -> io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.requireFits("private note", 4));
        try (Response response = mapper.toResponse(failure)) {
            assertThat(response.getStatus()).isEqualTo(400);
            var error = (ErrorResponse) response.getEntity();
            assertThat(error.getCode()).isEqualTo("RX_FIELD_TOO_LONG");
            assertThat(error.getMessage()).isEqualTo("Medication text exceeds its storage capacity.");
        }
    }

    @Test
    void shouldDescribeDispensingConflictWithoutExposingThePrescription() {
        var error = org.assertj.core.api.Assertions.catchThrowableOfType(
                PrescriptionDispensingFooter.ConflictingInstructionsException.class,
                () -> PrescriptionDispensingFooter.updateEchoed("Qty:3 mL Repeats:0", "7", "mL", 0, "14", "mL", 0));
        try (Response response = mapper.toResponse(error)) {
            assertThat(response.getStatus()).isEqualTo(400);
            ErrorResponse entity = (ErrorResponse) response.getEntity();
            assertThat(entity.getCode()).isEqualTo("CONFLICTING_RX_DISPENSING_FIELDS");
            assertThat(entity.getMessage()).contains("written instructions").doesNotContain("mL");
        }
    }

    @Test
    @DisplayName("should return HTTP 400")
    void shouldReturn400Status_forErrorContract() {
        Response response = mapper.toResponse(new IllegalArgumentException("Unknown drug status: active"));

        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should return code VALIDATION_ERROR")
    void shouldReturnValidationErrorCode_forErrorContract() {
        Response response = mapper.toResponse(new IllegalArgumentException("Unknown drug status: active"));

        assertThat(((ErrorResponse) response.getEntity()).getCode()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    @DisplayName("should redact exception messages from client validation feedback")
    void shouldRedactExceptionMessage_forErrorContract() {
        Response response = mapper.toResponse(new IllegalArgumentException("Unknown drug status: active"));

        assertThat(((ErrorResponse) response.getEntity()).getMessage())
                .isEqualTo("One or more request parameters are invalid or malformed.");
    }
}
