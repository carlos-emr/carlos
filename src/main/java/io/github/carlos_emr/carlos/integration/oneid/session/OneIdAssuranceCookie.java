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
package io.github.carlos_emr.carlos.integration.oneid.session;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Host-only, ModSecurity-safe dual-proof assurance cookie bound to post-login ONE ID Step-Up
 * browser grants without rotating the clinician's existing {@code JSESSIONID}.
 *
 * <p>Format invariants:</p>
 * <ul>
 *   <li>Cookie name: {@code ^CARLOS_ONEID_ASSURANCE_[0-9a-f]{16}$}</li>
 *   <li>Cookie value: {@code ^[0-9a-f]{64}$} (32 CSPRNG bytes as lowercase hex; only SHA-256 is persisted in DB)</li>
 *   <li>Attributes: {@code Path=<contextPath>; Secure; HttpOnly; SameSite=Lax}</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public final class OneIdAssuranceCookie {

    /** Regex contract for deployment-scoped assurance cookie names. */
    public static final Pattern NAME_PATTERN =
            Pattern.compile("^CARLOS_ONEID_ASSURANCE_[0-9a-f]{16}$");

    /** Regex contract for lowercase-hex 32-byte assurance cookie values. */
    public static final Pattern VALUE_PATTERN =
            Pattern.compile("^[0-9a-f]{64}$");

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat LOWER_HEX = HexFormat.of();

    private OneIdAssuranceCookie() {
    }

    /**
     * Mints a fresh 64-character lowercase hex assurance secret from 32 CSPRNG bytes.
     *
     * @return String value matching {@link #VALUE_PATTERN}
     */
    public static String mintValue() {
        byte[] secret = new byte[32];
        RANDOM.nextBytes(secret);
        return LOWER_HEX.formatHex(secret);
    }

    /**
     * Returns the host-only assurance cookie name for {@code deploymentId}.
     *
     * @param deploymentId String server-owned deployment id
     * @return String cookie name matching {@link #NAME_PATTERN}
     */
    public static String cookieName(String deploymentId) {
        String name = "CARLOS_ONEID_ASSURANCE_" + OneIdCorrelationCookie.deployHex16(deploymentId);
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw new IllegalArgumentException("Invalid ONE ID assurance cookie name");
        }
        return name;
    }

    /**
     * Computes the exact deployment context {@code Path} ({@code <contextPath>} or {@code "/"}).
     *
     * @param contextPath String servlet context path
     * @return String normalized cookie path
     */
    public static String cookiePath(String contextPath) {
        if (contextPath == null || contextPath.isBlank()) {
            return "/";
        }
        return contextPath;
    }

    /**
     * Emits the host-only assurance session cookie with exact {@code Path}, {@code Secure},
     * {@code HttpOnly}, and {@code SameSite=Lax}.
     *
     * @param response     HttpServletResponse servlet response
     * @param contextPath  String servlet context path
     * @param deploymentId String server-owned deployment id
     * @param value        String 64-character lowercase hex value matching {@link #VALUE_PATTERN}
     */
    public static void emit(
            HttpServletResponse response,
            String contextPath,
            String deploymentId,
            String value) {
        String name = cookieName(deploymentId);
        if (value == null || !VALUE_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid ONE ID assurance cookie value");
        }
        String header = name + "=" + value
                + "; Path=" + cookiePath(contextPath)
                + "; Secure; HttpOnly; SameSite=Lax";
        response.addHeader("Set-Cookie", header);
    }

    /**
     * Deletes the assurance cookie using its exact issued {@code Path}, {@code Secure},
     * {@code HttpOnly}, and {@code SameSite=Lax} attributes.
     *
     * @param response     HttpServletResponse servlet response
     * @param contextPath  String servlet context path
     * @param deploymentId String server-owned deployment id
     */
    public static void clear(
            HttpServletResponse response,
            String contextPath,
            String deploymentId) {
        clearByName(response, cookiePath(contextPath), cookieName(deploymentId));
    }

    /**
     * Returns whether {@code name} matches the strict ONE ID assurance cookie name pattern.
     *
     * @param name String candidate cookie name
     * @return boolean {@code true} when valid
     */
    public static boolean isAssuranceCookieName(String name) {
        return name != null && NAME_PATTERN.matcher(name).matches();
    }

    /**
     * Deletes a validated ONE ID assurance cookie using its exact issued {@code Path},
     * {@code Secure}, {@code HttpOnly}, and {@code SameSite=Lax} attributes.
     *
     * @param response   HttpServletResponse servlet response
     * @param exactPath  String exact cookie path
     * @param cookieName String validated cookie name matching {@link #NAME_PATTERN}
     */
    public static void clearByName(HttpServletResponse response, String exactPath, String cookieName) {
        if (!isAssuranceCookieName(cookieName)) {
            return;
        }
        String path = (exactPath == null || exactPath.isBlank()) ? "/" : exactPath;
        response.addHeader("Set-Cookie",
                cookieName + "=; Path=" + path + "; Max-Age=0; Secure; HttpOnly; SameSite=Lax");
    }

    /**
     * Extracts the single valid assurance cookie value, rejecting duplicates or malformed values.
     *
     * @param request      HttpServletRequest incoming request
     * @param deploymentId String server-owned deployment id
     * @return Optional&lt;String&gt; validated 64-hex value, or empty if absent/duplicated/invalid
     */
    public static Optional<String> extractSingleValidValue(
            HttpServletRequest request, String deploymentId) {
        if (request == null || deploymentId == null || deploymentId.isBlank()) {
            return Optional.empty();
        }
        String targetName = cookieName(deploymentId);
        Cookie[] cookies = request.getCookies();
        if (cookies == null || cookies.length == 0) {
            return Optional.empty();
        }
        String matched = null;
        for (Cookie cookie : cookies) {
            if (cookie != null && targetName.equals(cookie.getName())) {
                if (matched != null) {
                    return Optional.empty();
                }
                matched = cookie.getValue();
            }
        }
        if (matched == null || !VALUE_PATTERN.matcher(matched).matches()) {
            return Optional.empty();
        }
        return Optional.of(matched);
    }
}
