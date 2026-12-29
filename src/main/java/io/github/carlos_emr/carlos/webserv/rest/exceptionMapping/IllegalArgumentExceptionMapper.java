/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.webserv.rest.exceptionMapping;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse;
import io.github.carlos_emr.carlos.webserv.rest.util.RestExceptionMapper;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** Returns a stable client-safe error; diagnostic messages, paths and identifiers stay redacted. */
public class IllegalArgumentExceptionMapper implements RestExceptionMapper<IllegalArgumentException> {
    private static final Logger logger = MiscUtils.getLogger();

    @Override
    public ResponseEntity<ErrorResponse> toResponse(IllegalArgumentException exception) {
        RestErrorDiagnostics.log(logger, Level.WARN, exception);
        if (exception instanceof PrescriptionDispensingFooter.ConflictingInstructionsException conflict && conflict.hasUnconfirmedUnit()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Carlos-Rx-Review", "dispensing")
                    .body(ErrorResponse.of("UNCONFIRMED_RX_DISPENSE_UNIT", "Review the historical dispensing unit before renewing this prescription."));
        }
        ErrorResponse body = switch (exception) {
            case io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.FieldCapacityException _ ->
                    ErrorResponse.of("RX_FIELD_TOO_LONG", "Medication text exceeds its storage capacity.");
            case Drug.InvalidDoseRangeException _ -> ErrorResponse.of("INVALID_RX_DOSE_RANGE",
                    "New dose bounds must be finite and non-negative. The minimum cannot exceed a recorded maximum.");
            case PrescriptionDispensingFooter.ConflictingInstructionsException _ -> ErrorResponse.of("CONFLICTING_RX_DISPENSING_FIELDS",
                    "Review the quantity and repeats in the written instructions before saving this prescription.");
            default -> ErrorResponse.of("VALIDATION_ERROR", "One or more request parameters are invalid or malformed.");
        };
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON).body(body);
    }
}
