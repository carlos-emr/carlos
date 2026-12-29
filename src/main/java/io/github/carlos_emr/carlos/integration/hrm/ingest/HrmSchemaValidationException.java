/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.ingest;

/**
 * Typed, strictly PHI-free exception thrown when an OntarioMD HRM 1.1.2 XML document
 * fails size checks, XXE/DOCTYPE hardening, XSD 1.1.2 schema validation, or JAXB unmarshalling.
 *
 * @since 2026-12-20
 */
public class HrmSchemaValidationException extends Exception {

    private static final long serialVersionUID = 1L;

    /** Fixed PHI-free reason codes for audit logging and alerting. */
    public enum Reason {
        EMPTY_XML,
        PAYLOAD_TOO_LARGE,
        XXE_OR_DOCTYPE_REJECTED,
        SCHEMA_VIOLATION,
        MALFORMED_XML,
        UNMARSHAL_FAILED
    }

    private final Reason reason;

    /**
     * Constructs a schema validation exception with a fixed PHI-free message.
     *
     * @param reason  Reason classification
     * @param message String fixed PHI-free message
     */
    public HrmSchemaValidationException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    /**
     * Constructs a schema validation exception with a fixed PHI-free message and cause.
     *
     * @param reason  Reason classification
     * @param message String fixed PHI-free message
     * @param cause   Throwable underlying XML/JAXB failure
     */
    public HrmSchemaValidationException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    /**
     * Returns the fixed reason code.
     *
     * @return Reason failure classification
     */
    public Reason getReason() {
        return reason;
    }
}
