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
package io.github.carlos_emr.carlos.integration.olis.parser;

/**
 * Unchecked PHI-free exception raised when an OLIS FHIR R4 or HL7 v2.5.1 payload violates size
 * limits, XML security rules, or structural syntax requirements.
 *
 * <p>Messages MUST carry only fixed structural codes and generic descriptions — never raw HL7
 * segments, FHIR patient fields, HIN values, or clinical observation text.</p>
 *
 * @since 2026-12-20
 */
public class OlisParseException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String errorCode;

    /**
     * Constructs a PHI-free OLIS parse exception with a structural error code.
     *
     * @param errorCode String fixed non-PHI structural error code
     * @param message   String fixed non-PHI diagnostic message
     */
    public OlisParseException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode == null ? "OLIS_PARSE_ERROR" : errorCode;
    }

    /**
     * Constructs a PHI-free OLIS parse exception with a cause omitted from the top-level text.
     *
     * @param errorCode String fixed non-PHI structural error code
     * @param message   String fixed non-PHI diagnostic message
     * @param cause     Throwable underlying structural failure
     */
    public OlisParseException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode == null ? "OLIS_PARSE_ERROR" : errorCode;
    }

    /**
     * Returns the fixed structural error code.
     *
     * @return String non-PHI structural error code
     */
    public String getErrorCode() {
        return errorCode;
    }
}
