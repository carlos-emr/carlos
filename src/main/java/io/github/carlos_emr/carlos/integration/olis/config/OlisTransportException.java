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
package io.github.carlos_emr.carlos.integration.olis.config;

/**
 * Structured non-PHI exception raised when an OLIS FHIR R4 or HL7 SOAP transport operation fails.
 *
 * @since 2026-12-20
 */
public class OlisTransportException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String errorCategory;
    private final String diagnosticCode;

    /**
     * Constructs a transport exception carrying fixed non-PHI error category and diagnostic code.
     *
     * @param errorCategory  String fixed error category (e.g. {@code TLS_OR_SIGNATURE_ERROR})
     * @param diagnosticCode String fixed diagnostic code
     * @param message        String PHI-free summary message
     */
    public OlisTransportException(String errorCategory, String diagnosticCode, String message) {
        super(message);
        this.errorCategory = errorCategory;
        this.diagnosticCode = diagnosticCode;
    }

    /**
     * Constructs a transport exception with root cause.
     *
     * @param errorCategory  String fixed error category
     * @param diagnosticCode String fixed diagnostic code
     * @param message        String PHI-free summary message
     * @param cause          Throwable root cause
     */
    public OlisTransportException(String errorCategory, String diagnosticCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCategory = errorCategory;
        this.diagnosticCode = diagnosticCode;
    }

    /**
     * Returns the fixed non-PHI error category.
     *
     * @return String error category
     */
    public String getErrorCategory() {
        return errorCategory;
    }

    /**
     * Returns the fixed non-PHI diagnostic code.
     *
     * @return String diagnostic code
     */
    public String getDiagnosticCode() {
        return diagnosticCode;
    }
}
