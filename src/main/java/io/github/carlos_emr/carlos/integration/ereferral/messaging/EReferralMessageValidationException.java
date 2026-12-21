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
package io.github.carlos_emr.carlos.integration.ereferral.messaging;

import java.io.Serial;

/**
 * Deterministic, PHI-free validation or protocol exception mapped directly to an HTTP status and
 * FHIR R4 {@code OperationOutcome}.
 *
 * <p>Diagnostic text MUST remain fixed, non-PHI, and free of raw patient inputs or stack traces.</p>
 *
 * @since 2026-12-21
 */
public class EReferralMessageValidationException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final int httpStatus;
    private final String issueCode;
    private final String errorCategory;

    public EReferralMessageValidationException(
            int httpStatus, String issueCode, String errorCategory, String safeDiagnostics) {
        super(safeDiagnostics);
        this.httpStatus = httpStatus;
        this.issueCode = issueCode;
        this.errorCategory = errorCategory;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getIssueCode() {
        return issueCode;
    }

    public String getErrorCategory() {
        return errorCategory;
    }
}
