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
package io.github.carlos_emr.carlos.integration.olis.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collection;
import java.util.List;

/**
 * Shared HTTP response helpers for all OLIS clinician and administrator Struts 7 actions:
 * cache/nosniff/referrer headers, HTML-safe JSON serialization, CSP {@code frame-src} header
 * emission for the PCOI consent viewlet, and validated same-origin PRG redirects.
 *
 * @since 2026-12-20
 */
public final class OlisWebReplies {

    /** Request attribute exposing the per-page CSP nonce to JSPs. */
    public static final String NONCE_ATTRIBUTE = "cspNonce";

    private static final ObjectMapper JSON = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int NONCE_BYTES = 18;

    private OlisWebReplies() {
    }

    /**
     * Applies sensitive clinical response headers preventing caching, MIME sniffing, and referrer
     * leakage.
     *
     * @param response HttpServletResponse target HTTP response
     */
    public static void applySensitiveHeaders(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Content-Type-Options", "nosniff");
    }

    /**
     * Writes an HTML-safe JSON response escaping {@code <}, {@code >}, and {@code &} as Unicode
     * escape sequences inside JSON strings.
     *
     * @param response HttpServletResponse target HTTP response
     * @param status   int HTTP status code
     * @param body     Object JSON-serializable payload
     * @throws IOException if writing the response fails
     */
    @SuppressFBWarnings(
            value = "XSS_SERVLET",
            justification = "JSON serialized via Jackson with <, >, & Unicode-escaped and Content-Type: application/json + nosniff")
    public static void writeJson(HttpServletResponse response, int status, Object body) throws IOException {
        String json = JSON.writeValueAsString(body)
                .replace("<", "\\u003c")
                .replace(">", "\\u003e")
                .replace("&", "\\u0026");
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        applySensitiveHeaders(response);
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
        response.getOutputStream().flush();
    }

    /**
     * Writes a bare HTTP error status with sensitive security headers.
     *
     * @param response HttpServletResponse target HTTP response
     * @param status   int HTTP error status
     * @throws IOException if sending the error fails
     */
    public static void sendError(HttpServletResponse response, int status) throws IOException {
        applySensitiveHeaders(response);
        response.sendError(status);
    }

    /**
     * Emits a Content-Security-Policy header with a fresh per-request nonce and pinned PCOI
     * {@code frame-src} origins.
     *
     * @param request      HttpServletRequest incoming request
     * @param response     HttpServletResponse outgoing response
     * @param frameOrigins Collection&lt;String&gt; pinned PCOI HTTPS origins (empty becomes {@code 'none'})
     * @return String generated CSP nonce
     */
    public static String applyPagePolicy(
            HttpServletRequest request, HttpServletResponse response, Collection<String> frameOrigins) {
        byte[] random = new byte[NONCE_BYTES];
        RANDOM.nextBytes(random);
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        request.setAttribute(NONCE_ATTRIBUTE, nonce);
        response.setHeader("Content-Security-Policy", buildContentSecurityPolicy(nonce, frameOrigins));
        return nonce;
    }

    /**
     * Builds the Content-Security-Policy header string for OLIS clinician pages.
     *
     * @param nonce        String base64url nonce
     * @param frameOrigins Collection&lt;String&gt; allowed PCOI iframe origins
     * @return String CSP policy value
     */
    public static String buildContentSecurityPolicy(String nonce, Collection<String> frameOrigins) {
        List<String> origins = frameOrigins == null ? List.of() : List.copyOf(frameOrigins);
        String frames = origins.isEmpty() ? "'none'" : String.join(" ", origins);
        return "script-src 'self' 'nonce-" + nonce + "'; frame-src " + frames
                + "; object-src 'none'; base-uri 'self'";
    }

    /**
     * Validates a relative application path and issues an HTTP {@code 303 See Other} PRG redirect,
     * rejecting protocol-relative URLs, external origins, backslashes, and CR/LF response-splitting
     * characters.
     *
     * @param request      HttpServletRequest current servlet request
     * @param response     HttpServletResponse target servlet response
     * @param relativePath String validated relative path starting with {@code '/'}
     * @throws IllegalArgumentException if {@code relativePath} or context path fails strict validation
     */
    @SuppressFBWarnings(
            value = "UNVALIDATED_REDIRECT",
            justification = "Strictly validated relative same-origin path (starts with '/', no '//', no CR/LF/backslash)")
    public static void sendValidatedPrgRedirect(
            HttpServletRequest request, HttpServletResponse response, String relativePath) {
        validateRelativeRedirectPath(relativePath);
        String ctx = request == null || request.getContextPath() == null ? "" : request.getContextPath();
        if (!ctx.isEmpty()) {
            validateRelativeRedirectPath(ctx);
        }
        String location = ("/".equals(ctx) ? "" : ctx) + relativePath;
        validateRelativeRedirectPath(location);
        applySensitiveHeaders(response);
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", location);
    }

    /**
     * Enforces strict relative redirect path invariants: non-blank, starts with {@code '/'}, does
     * not start with {@code "//"}, and contains no CR, LF, NUL, or backslash characters.
     *
     * @param path String candidate relative redirect path
     * @throws IllegalArgumentException if path violates relative redirect invariants
     */
    public static void validateRelativeRedirectPath(String path) {
        if (path == null || path.isBlank() || !path.startsWith("/") || path.startsWith("//")
                || path.indexOf('\r') >= 0 || path.indexOf('\n') >= 0
                || path.indexOf('\0') >= 0 || path.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("Invalid relative redirect path");
        }
    }

    /**
     * Parses an optional positive integer parameter safely without throwing.
     *
     * @param raw String candidate numeric parameter
     * @return Integer positive integer or {@code null}
     */
    public static Integer parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int val = Integer.parseInt(raw.trim());
            return val > 0 ? val : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
