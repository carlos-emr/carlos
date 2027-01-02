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
package io.github.carlos_emr.carlos.integration.oneid.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService.LaunchOutcome;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * The answers that the ONE ID addresses share. All of them forbid storing the answer and passing its address on. Each
 * writes the answer and returns {@code null}, which is what a handler that has answered returns.
 *
 * @since 2026-12-05
 */
public final class OneIdWebReplies {

    private static final String TRAMPOLINE_CSP =
            "default-src 'none'; base-uri 'none'; frame-ancestors 'none'";

    private OneIdWebReplies() {
    }

    static void applySensitiveHeaders(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Referrer-Policy", "no-referrer");
    }

    /** 404 outside Ontario, 503 where ONE ID is not in use yet: no session is made and no table is read for it. */
    static String unavailable(HttpServletResponse response, OneIdFeatureAvailability availability) {
        applySensitiveHeaders(response);
        availability.applyUnavailableHeadersAndStatus(response);
        return null;
    }

    static String tooManyRequests(HttpServletResponse response) throws IOException {
        applySensitiveHeaders(response);
        response.setHeader("Retry-After", "60");
        response.sendError(429, "Too Many Requests");
        return null;
    }

    /** 303, so that the browser asks for the location with GET. */
    // FindSecBugs UNVALIDATED_REDIRECT: caller supplies either a server-owned pinned broker URL or closed local enum path.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "location is strictly a server-owned pinned broker authorizeUrl or closed server-side OneIdReturnDestination path")
    static String seeOther(HttpServletResponse response, String location) {
        applySensitiveHeaders(response);
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", location);
        return null;
    }

    /** On to ONE ID when the launch succeeded, and to the status page with the reason when not. */
    static String launch(HttpServletRequest request, HttpServletResponse response, LaunchOutcome outcome)
            throws IOException {
        return outcome.launched()
                ? externalNavigation(response, outcome.authorizeRedirectUrl())
                : status(request, response, outcome.reasonCode(), outcome.supportRef());
    }

    /**
     * Navigates the browser from a POST form response to a server-owned external ONE ID endpoint
     * without triggering CSP {@code form-action 'self'} blocks on cross-origin 3xx redirects.
     *
     * <p>Responds with HTTP {@code 200 OK} and a zero-JavaScript HTML meta-refresh trampoline under
     * {@code default-src 'none'; base-uri 'none'; frame-ancestors 'none'} so Chromium and WebKit
     * complete the form submission to {@code 'self'} and then perform a clean top-level navigation
     * to the pinned Ontario Health URL.</p>
     *
     * @param response    HttpServletResponse servlet response
     * @param externalUrl String server-owned external ONE ID authorize or end-session URL
     * @return {@code null}: the answer is written
     * @throws IOException if writing the trampoline response fails
     */
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "externalUrl is a validated server-owned HTTPS URL encoded with SafeEncode.forHtmlAttribute under CSP default-src none")
    public static String externalNavigation(
            HttpServletResponse response, String externalUrl) throws IOException {
        if (externalUrl == null || externalUrl.isBlank()) {
            throw new IllegalArgumentException("externalUrl must not be blank");
        }
        String trimmed = externalUrl.trim();
        String lower = trimmed.toLowerCase(java.util.Locale.ROOT);
        if ((!lower.startsWith("https://") && !lower.startsWith("http://"))
                || trimmed.indexOf('\r') >= 0 || trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("externalUrl must be an http(s) URL without control characters");
        }
        applySensitiveHeaders(response);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Content-Security-Policy", TRAMPOLINE_CSP);
        response.setContentType("text/html; charset=UTF-8");
        response.setStatus(HttpServletResponse.SC_OK);
        String encodedUrl = SafeEncode.forHtmlAttribute(trimmed);
        PrintWriter writer = response.getWriter();
        if (writer != null) {
            writer.write("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"/>"
                    + "<meta http-equiv=\"refresh\" content=\"0;url=" + encodedUrl + "\"/>"
                    + "<title>Redirecting to Ontario ONE ID</title></head>"
                    + "<body><p><a href=\"" + encodedUrl + "\">Continue to Ontario ONE ID</a></p>"
                    + "</body></html>");
            writer.flush();
        }
        return null;
    }

    /**
     * Sends the browser to the page that explains why ONE ID could not go on.
     *
     * <p>The code travels as {@code reason}: {@code OneIdProtocolBoundaryFilter} removes a parameter
     * named {@code code} from every ONE ID page but the callback.</p>
     *
     * @param code       a reason that the page knows
     * @param supportRef the reference of the audit row, or {@code null}
     */
    static String status(HttpServletRequest request, HttpServletResponse response, String code, String supportRef) {
        StringBuilder url = new StringBuilder(
                OneIdReturnDestination.ONEID_STATUS.resolvePath(request.getContextPath()));
        url.append("?reason=").append(URLEncoder.encode(
                code != null && !code.isBlank() ? code : "ONEID_ERROR", StandardCharsets.UTF_8));
        if (supportRef != null && !supportRef.isBlank()) {
            url.append("&ref=").append(URLEncoder.encode(supportRef, StandardCharsets.UTF_8));
        }
        return seeOther(response, url.toString());
    }

    /** The address of the connection. No header is believed: anybody can send one. */
    static String clientIp(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        return address != null ? address : "";
    }
}
