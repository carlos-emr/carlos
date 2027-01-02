/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;

/**
 * Shared loopback, context-path, session-lookup, entity-decoding, and guarded error helpers for
 * the eForm browser PDF rendering endpoints and HTML pipeline.
 *
 * @since 2026-12-19
 */
final class EFormRenderLoopbackSupport {

    /** Query parameter carrying the one-time bootstrap render token on loopback render-page requests. */
    static final String RENDER_TOKEN_PARAM = "renderToken";

    private EFormRenderLoopbackSupport() {
    }

    /**
     * Checks whether {@code remoteAddress} is an IPv4, IPv6, or IPv4-mapped IPv6 loopback IP
     * literal without performing any DNS resolution.
     *
     * @param remoteAddress raw peer address string from the servlet container
     * @return {@code true} only when {@code remoteAddress} parses as a loopback IP literal
     */
    static boolean isStrictLoopbackLiteral(String remoteAddress) {
        if (remoteAddress == null || remoteAddress.isEmpty()) {
            return false;
        }
        try {
            return InetAddress.ofLiteral(remoteAddress).isLoopbackAddress();
        } catch (IllegalArgumentException _) {
            return false;
        }
    }

    /**
     * Formats a validated loopback local socket address for use inside a CSP origin expression.
     * Returns {@code null} for any non-loopback, malformed, or non-literal value (zero DNS).
     *
     * @param localAddr raw socket local address from {@link HttpServletRequest#getLocalAddr()}
     * @return formatted host literal ({@code 127.x.y.z} or {@code [::1]}), or {@code null}
     */
    static String formatLoopbackHostForOrigin(String localAddr) {
        if (localAddr == null || localAddr.isEmpty()) {
            return null;
        }
        final InetAddress parsed;
        try {
            parsed = InetAddress.ofLiteral(localAddr);
        } catch (IllegalArgumentException _) {
            return null;
        }
        if (!parsed.isLoopbackAddress()) {
            return null;
        }
        if (parsed instanceof Inet4Address) {
            return parsed.getHostAddress();
        }
        if (parsed instanceof Inet6Address) {
            return "[::1]";
        }
        return null;
    }

    /**
     * Resolves the single normalized effective context path for a render.
     *
     * <p>When {@code contextPath} is non-null, ROOT deployments ({@code ""} or {@code "/"})
     * normalize to {@code ""} and never fall back to {@code project_home}. Fallback to
     * {@code project_home} occurs strictly when {@code contextPath == null}.</p>
     *
     * @param contextPath raw servlet context path, possibly {@code null}
     * @return {@code ""} for ROOT, or {@code "/<segment...>"} with a single leading slash and no
     *         trailing slash
     */
    static String resolveEffectiveContextPath(String contextPath) {
        if (contextPath != null) {
            return normalizeExplicitPath(contextPath);
        }
        String projectHome = CarlosProperties.getInstance().getProperty("project_home");
        if (projectHome == null || projectHome.isBlank()) {
            return "";
        }
        return normalizeExplicitPath(projectHome);
    }

    private static String normalizeExplicitPath(String raw) {
        String trimmed = raw.trim();
        int end = trimmed.length();
        while (end > 0 && trimmed.charAt(end - 1) == '/') {
            end--;
        }
        int start = 0;
        while (start < end && trimmed.charAt(start) == '/') {
            start++;
        }
        if (start >= end) {
            return "";
        }
        return "/" + trimmed.substring(start, end);
    }

    /**
     * Reads an authenticated {@link LoggedInInfo} from an existing session without ever allocating
     * a new {@link HttpSession}.
     *
     * @param request incoming HTTP request
     * @return authenticated {@link LoggedInInfo} with both provider and security populated, or
     *         {@code null}
     */
    static LoggedInInfo readAuthenticatedSession(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return null;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(session);
        if (loggedInInfo == null
                || loggedInInfo.getLoggedInProvider() == null
                || loggedInInfo.getLoggedInSecurity() == null) {
            return null;
        }
        return loggedInInfo;
    }

    /**
     * Sends an HTTP error status with a fixed non-PHI message only if the response is uncommitted,
     * absorbing client-disconnect {@link IOException}s so error handlers never throw.
     *
     * @param response servlet response
     * @param status   HTTP status code
     * @param message  fixed non-PHI status message
     */
    static void sendErrorQuietly(HttpServletResponse response, int status, String message) {
        if (response == null || response.isCommitted()) {
            return;
        }
        try {
            response.sendError(status, message);
        } catch (IOException _) {
            // Client disconnected while writing the error response.
        }
    }

    /**
     * Sends an HTTP error status without a body message only if the response is uncommitted,
     * absorbing client-disconnect {@link IOException}s.
     *
     * @param response servlet response
     * @param status   HTTP status code
     */
    static void sendErrorQuietly(HttpServletResponse response, int status) {
        if (response == null || response.isCommitted()) {
            return;
        }
        try {
            response.sendError(status);
        } catch (IOException _) {
            // Client disconnected while writing the error response.
        }
    }

    /**
     * Reverses {@code editControl2.js}'s {@code saveRTL()} entity escaping in exact reverse order
     * so {@code &amp;} is decoded last and double-escaped sequences like {@code &amp;lt;} survive
     * as {@code &lt;}.
     *
     * @param encoded stored {@code Letter} value, possibly {@code null}
     * @return decoded HTML fragment, or {@code ""} when {@code encoded} is {@code null}
     */
    static String decodeRichTextLetterEntities(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return "";
        }
        return encoded
                .replace("&#39;", "'")
                .replace("&gt;", ">")
                .replace("&lt;", "<")
                .replace("&quot;", "\"")
                .replace("&amp;", "&");
    }

    /**
     * Checks whether {@code value} is a non-empty string consisting exclusively of ASCII digits.
     *
     * @param value candidate string
     * @return {@code true} if non-empty and all characters are {@code '0'..'9'}
     */
    static boolean isAsciiDigits(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }
}
