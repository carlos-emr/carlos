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
package io.github.carlos_emr.carlos.integration.smart.config;

/**
 * Non-PHI protocol error raised by SMART-on-FHIR v2.0 authorization, token, and bearer-validation flows.
 *
 * @since 2026-12-21
 */
public class SmartProtocolException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int httpStatus;
    private final String errorCode;

    /**
     * Constructs a SMART protocol exception carrying fixed non-PHI OAuth2 error semantics.
     *
     * @param httpStatus  int HTTP status code
     * @param errorCode   String RFC 6749 / OIDC error code
     * @param description String safe non-PHI diagnostic text
     */
    public SmartProtocolException(int httpStatus, String errorCode, String description) {
        super(description);
        this.httpStatus = httpStatus;
        this.errorCode = errorCode;
    }

    /**
     * @return int HTTP status code
     */
    public int getHttpStatus() {
        return httpStatus;
    }

    /**
     * @return String RFC 6749 / OIDC error code
     */
    public String getErrorCode() {
        return errorCode;
    }

    /**
     * @return String safe non-PHI diagnostic description
     */
    public String getSafeDescription() {
        return getMessage() != null ? getMessage() : errorCode;
    }
}
