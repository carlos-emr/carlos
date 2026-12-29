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

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Fail-closed terminal servlet mapped to {@code /fhir/r4/*} in {@code web.xml}.
 *
 * <p>All live {@code /fhir/r4/*} requests are intercepted and terminated ahead of the servlet
 * container by the Tier 1 {@code fhirSmartProtocol} filter ({@link FhirSmartProtocolFilter}).
 * This servlet provides an explicit {@code web.xml} route anchor and fails closed with HTTP 404
 * if ever reached directly.</p>
 *
 * @since 2026-12-21
 */
public final class FhirSmartTerminalServlet extends HttpServlet {

    private static final long serialVersionUID = 1L;
    private static final byte[] NOT_FOUND_BODY =
            "{\"error\":\"not_found\"}".getBytes(StandardCharsets.UTF_8);

    @Override
    protected void service(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setStatus(HttpServletResponse.SC_NOT_FOUND);
        resp.setHeader("Cache-Control", "no-store");
        resp.setHeader("Referrer-Policy", "no-referrer");
        resp.setHeader("X-Content-Type-Options", "nosniff");
        resp.setContentType("application/json;charset=UTF-8");
        resp.setContentLength(NOT_FOUND_BODY.length);
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- static application/json 404 literal with nosniff
        resp.getOutputStream().write(NOT_FOUND_BODY);
    }
}
