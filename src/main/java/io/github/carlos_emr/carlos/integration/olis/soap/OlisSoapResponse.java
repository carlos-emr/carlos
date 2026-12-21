/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.soap;

/**
 * Immutable parsed response from an OLIS HIAL SOAP 1.1 exchange.
 *
 * <p>{@link #toString()} strictly omits {@code hl7ResponsePayload} to protect patient privacy.</p>
 *
 * @param success            boolean {@code true} if a non-fault HIAL response was received
 * @param httpStatus         Integer HTTP status code if available (nullable)
 * @param serverTransactionId String HIAL response correlation transaction ID (nullable)
 * @param hl7ResponsePayload String extracted HL7 v2.5.1 ER7 response payload (nullable on fault)
 * @param faultCode          String SOAP Fault code if a SOAP Fault was returned (nullable)
 * @param faultCategory      String fixed non-PHI fault/error category (nullable)
 * @param durationMs         long elapsed round-trip milliseconds
 * @since 2026-12-20
 */
public record OlisSoapResponse(
        boolean success,
        Integer httpStatus,
        String serverTransactionId,
        String hl7ResponsePayload,
        String faultCode,
        String faultCategory,
        long durationMs) {

    @Override
    public String toString() {
        return "OlisSoapResponse{"
                + "success=" + success
                + ", httpStatus=" + httpStatus
                + ", serverTransactionId='" + serverTransactionId + '\''
                + ", faultCode='" + faultCode + '\''
                + ", faultCategory='" + faultCategory + '\''
                + ", durationMs=" + durationMs
                + ", hl7ResponsePayload=<REDACTED>"
                + '}';
    }
}
