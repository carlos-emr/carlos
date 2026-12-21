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

import java.util.Objects;

/**
 * Immutable outbound OLIS HIAL SOAP 1.1 request envelope metadata and HL7 v2.5.1 ER7 payload.
 *
 * <p>{@link #toString()} strictly omits {@code hl7Payload} to uphold zero-PHI logging.</p>
 *
 * @param clientTransactionId   String unique client transaction UUID
 * @param submitterId           String HIAL submitter identifier
 * @param submitterFullName     String HIAL submitter display name
 * @param submitterRole         String HIAL submitter role (e.g. {@code PRACTITIONER}, {@code SYSTEM})
 * @param submitterOrganization String HIAL submitter HIC/organization name
 * @param hl7Payload            String encoded HL7 v2.5.1 ER7 query payload
 * @since 2026-12-20
 */
public record OlisSoapRequest(
        String clientTransactionId,
        String submitterId,
        String submitterFullName,
        String submitterRole,
        String submitterOrganization,
        String hl7Payload) {

    /** Validates non-null mandatory envelope fields. */
    public OlisSoapRequest {
        Objects.requireNonNull(clientTransactionId, "clientTransactionId");
        Objects.requireNonNull(hl7Payload, "hl7Payload");
    }

    @Override
    public String toString() {
        return "OlisSoapRequest{"
                + "clientTransactionId='" + clientTransactionId + '\''
                + ", submitterRole='" + submitterRole + '\''
                + ", hl7Payload=<REDACTED>"
                + '}';
    }
}
