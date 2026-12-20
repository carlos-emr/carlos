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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Collection;
import java.util.List;

/**
 * The response conventions every DHDR route shares: the headers that keep a reply out of caches
 * and referrers, JSON written with {@code <}, {@code >} and {@code &} escaped, and the DHDR page's
 * own Content-Security-Policy with a fresh nonce.
 *
 * @since 2026-12-08
 */
public final class DhdrWebReplies {

    /** The request attribute {@code csrf-token.jspf} and the logout broadcast read the nonce from. */
    public static final String NONCE_ATTRIBUTE = "cspNonce";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int NONCE_BYTES = 18;

    private DhdrWebReplies() {
    }

    /**
     * @param response HttpServletResponse the reply
     */
    public static void applySensitiveHeaders(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Content-Type-Options", "nosniff");
    }

    /**
     * Writes a JSON reply. The three characters that could end a script or an HTML context are
     * written as Unicode escapes; they occur only inside JSON strings, where the escape means the
     * same character.
     *
     * @param response HttpServletResponse the reply
     * @param status   int the HTTP status
     * @param body     Object the reply's value, serialised by Jackson
     * @throws IOException when the reply cannot be written
     */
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
     * Sends a bare error status with the sensitive headers.
     *
     * @param response HttpServletResponse the reply
     * @param status   int the HTTP status
     * @throws IOException when the reply cannot be written
     */
    public static void sendError(HttpServletResponse response, int status) throws IOException {
        applySensitiveHeaders(response);
        response.sendError(status);
    }

    /**
     * Publishes a fresh nonce for the page's inline blocks and sets the page's policy (plan
     * section 10): scripts only from CARLOS itself or carrying the nonce, frames only from the
     * listed origins, no plugins and no {@code <base>} elsewhere. There is deliberately no
     * {@code default-src}, so styles, fonts and images load as on any other page.
     *
     * @param request      HttpServletRequest the request whose page uses the nonce
     * @param response     HttpServletResponse the reply that carries the policy
     * @param frameOrigins Collection&lt;String&gt; the origins the page may frame; none gives {@code 'none'}
     * @return String the nonce
     */
    public static String applyPagePolicy(
            HttpServletRequest request, HttpServletResponse response, Collection<String> frameOrigins) {
        byte[] random = new byte[NONCE_BYTES];
        RANDOM.nextBytes(random);
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        request.setAttribute(NONCE_ATTRIBUTE, nonce);
        response.setHeader("Content-Security-Policy", contentSecurityPolicy(nonce, frameOrigins));
        return nonce;
    }

    /**
     * @param nonce        String the page's nonce
     * @param frameOrigins Collection&lt;String&gt; the origins the page may frame
     * @return String the policy
     */
    static String contentSecurityPolicy(String nonce, Collection<String> frameOrigins) {
        List<String> origins = frameOrigins == null ? List.of() : List.copyOf(frameOrigins);
        String frames = origins.isEmpty() ? "'none'" : String.join(" ", origins);
        return "script-src 'self' 'nonce-" + nonce + "'; frame-src " + frames
                + "; object-src 'none'; base-uri 'self'";
    }
}
