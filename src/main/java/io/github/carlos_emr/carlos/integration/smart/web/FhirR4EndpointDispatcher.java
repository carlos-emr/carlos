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
package io.github.carlos_emr.carlos.integration.smart.web;

import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Extension point for authenticated FHIR R4 resource and operation handlers mounted behind
 * {@link FhirSmartProtocolFilter} under {@code /fhir/r4/**}.
 *
 * <p>Implementations handle bearer-authenticated FHIR R4 operations (such as Ontario eReferral
 * {@code POST /fhir/r4/$process-message} and FHIR R4 read/search endpoints) while transport
 * security headers, HTTPS checks, CORS, CDS maintenance checks, and live SMART/ONE ID bearer
 * verification remain centralized in {@link FhirSmartProtocolFilter}.</p>
 *
 * @since 2026-12-21
 */
public interface FhirR4EndpointDispatcher {

    /** Whether registration requires an Ontario clinic. */
    default boolean ontarioOnly() {
        return false;
    }

    /**
     * Reports whether this dispatcher handles the FHIR R4 sub-path (relative to {@code /fhir/r4})
     * and HTTP method.
     *
     * @param subPath String path relative to {@code /fhir/r4} (e.g. {@code /$process-message}, {@code /Patient/123})
     * @param method  String HTTP method (e.g. {@code GET}, {@code POST})
     * @return boolean {@code true} when this dispatcher owns the route
     */
    boolean handles(String subPath, String method);

    /**
     * Handles an authenticated FHIR R4 request after SMART bearer verification has succeeded.
     *
     * @param request       HttpServletRequest incoming request
     * @param response      HttpServletResponse outgoing response
     * @param principal     SmartAuthorizationService.SmartPrincipal verified SMART grant principal
     * @param subPath       String path relative to {@code /fhir/r4}
     * @param correlationId String request correlation identifier
     * @throws IOException if writing the response fails
     */
    void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            SmartAuthorizationService.SmartPrincipal principal,
            String subPath,
            String correlationId) throws IOException;
}
