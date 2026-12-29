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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Answers an authorization request at the redirect address of the application (RFC 6749 sections 4.1.2
 * and 4.1.2.1). Callers pass only an address that is registered for the application.
 *
 * @since 2026-12-25
 */
final class SmartCallback {

    /** The errors an application is told; the last one comes from OpenID Connect Core 3.1.2.6. */
    private static final Set<String> ERRORS = Set.of("access_denied", "invalid_request", "invalid_scope",
            "unsupported_response_type", "temporarily_unavailable", "login_required");

    private SmartCallback() {
    }

    /** The address with an authorization code. */
    static String withCode(String redirectUri, String code, String state, String issuer) {
        return build(redirectUri, "code=" + encode(code), state, issuer);
    }

    /**
     * The address with an error.
     *
     * @param redirectUri String registered address of the application
     * @param error       String error code
     * @param description String reason for the developer of the application, or null
     * @param state       String state of the request, or null when it had none that can be sent back
     * @param issuer      String issuer of this server (RFC 9207)
     * @return String complete address
     */
    static String withError(String redirectUri, String error, String description, String state, String issuer) {
        String code = error != null && ERRORS.contains(error) ? error : "access_denied";
        return build(redirectUri, "error=" + code
                + (description == null ? "" : "&error_description=" + encode(description)), state, issuer);
    }

    /** Sends the browser there. */
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "the address was matched exactly against the HTTPS addresses registered for the client")
    static void send(HttpServletResponse response, String target) {
        // The address was matched exactly against the HTTPS addresses an administrator registered.
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }

    private static String build(String redirectUri, String answer, String state, String issuer) {
        return redirectUri + (redirectUri.contains("?") ? "&" : "?") + answer
                + (state == null ? "" : "&state=" + encode(state))
                + "&iss=" + encode(issuer);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
