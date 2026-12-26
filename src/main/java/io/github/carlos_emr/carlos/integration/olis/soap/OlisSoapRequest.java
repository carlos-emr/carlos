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
 * One OLIS query, ready to be signed and sent. The specification asks for the person who asks in the {@code ZSH}
 * segment of the query; the submitter elements of the envelope are optional and on their way out, so they are not sent.
 *
 * <p>{@link #toString()} strictly omits {@code hl7Payload} to uphold zero-PHI logging.</p>
 *
 * @param clientTransactionId String unique transaction ID, equal to MSH-10 of the query
 * @param hl7Payload          String HL7 v2.3.1 ER7 query
 * @since 2026-12-20
 */
public record OlisSoapRequest(String clientTransactionId, String hl7Payload) {

    /** Validates non-null mandatory envelope fields. */
    public OlisSoapRequest {
        Objects.requireNonNull(clientTransactionId, "clientTransactionId");
        Objects.requireNonNull(hl7Payload, "hl7Payload");
    }

    @Override
    public String toString() {
        return "OlisSoapRequest{"
                + "clientTransactionId='" + clientTransactionId + '\''
                + ", hl7Payload=<REDACTED>"
                + '}';
    }
}
