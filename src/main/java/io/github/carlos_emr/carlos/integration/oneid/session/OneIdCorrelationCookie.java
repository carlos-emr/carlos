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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdResponseMode;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Host-only, ModSecurity-safe per-attempt OIDC browser correlation cookie.
 *
 * <p>Format invariants (strictly aligned with ModSecurity CRS exclusion rules 1095–1098):</p>
 * <ul>
 *   <li>Cookie name: {@code ^CARLOS_ONEID_CORR_[0-9a-f]{16}_[0-9a-f]{8}$}</li>
 *   <li>Cookie value: {@code ^[0-9a-f]{64}\.[0-9a-f]{64}$} (two 32-byte lowercase-hex secrets
 *       joined by a single literal dot — incapable of matching CRS SQLi/XSS token patterns)</li>
 *   <li>Attributes: {@code Path=<contextPath>/oneId; Max-Age=300; Secure; HttpOnly; SameSite=Lax}
 *       for {@code QUERY} or {@code SameSite=None} for {@code FORM_POST}</li>
 * </ul>
 *
 * @since 2026-12-05
 */
public final class OneIdCorrelationCookie {

    /** Regex contract for per-attempt correlation cookie names. */
    public static final Pattern NAME_PATTERN =
            Pattern.compile("^CARLOS_ONEID_CORR_[0-9a-f]{16}_[0-9a-f]{8}$");

    /** Regex contract for hex-only correlation cookie values. */
    public static final Pattern VALUE_PATTERN =
            Pattern.compile("^[0-9a-f]{64}\\.[0-9a-f]{64}$");

    /** Correlation cookie TTL in seconds (matches {@code oneid_auth_attempt} TTL). */
    public static final int MAX_AGE_SECONDS = 300;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat LOWER_HEX = HexFormat.of();

    private OneIdCorrelationCookie() {
    }

    /**
     * Derives the deterministic 16-character lowercase hex deployment suffix from {@code deploymentId}.
     *
     * @param deploymentId String server-owned deployment id
     * @return String 16-character lowercase hex prefix of {@code SHA-256(deploymentId)}
     */
    public static String deployHex16(String deploymentId) {
        if (deploymentId == null || deploymentId.isBlank()) {
            throw new IllegalArgumentException("deploymentId must not be blank");
        }
        return OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(deploymentId)).substring(0, 16);
    }

    /**
     * Mints an 8-character lowercase hex per-attempt identifier (4 CSPRNG bytes).
     *
     * @return String 8 lowercase hex characters
     */
    public static String mintAttemptHex8() {
        byte[] bytes = new byte[4];
        RANDOM.nextBytes(bytes);
        return LOWER_HEX.formatHex(bytes);
    }

    /**
     * Mints a fresh ModSecurity-safe cookie value ({@code <64 hex>.<64 hex>}) from 64 CSPRNG bytes.
     *
     * @return String value matching {@link #VALUE_PATTERN}
     */
    public static String mintValue() {
        byte[] part1 = new byte[32];
        byte[] part2 = new byte[32];
        RANDOM.nextBytes(part1);
        RANDOM.nextBytes(part2);
        return LOWER_HEX.formatHex(part1) + "." + LOWER_HEX.formatHex(part2);
    }

    /**
     * Builds the validated host-only correlation cookie name for a deployment and attempt.
     *
     * @param deploymentId String server-owned deployment id
     * @param attemptHex8  String 8 lowercase hex chars
     * @return String cookie name matching {@link #NAME_PATTERN}
     */
    public static String cookieName(String deploymentId, String attemptHex8) {
        String name = "CARLOS_ONEID_CORR_" + deployHex16(deploymentId) + "_" + attemptHex8;
        if (!NAME_PATTERN.matcher(name).matches()) {
            throw new IllegalArgumentException("Invalid ONE ID correlation cookie name");
        }
        return name;
    }

    /**
     * Computes the exact cookie {@code Path} scoped to {@code <contextPath>/oneId}.
     *
     * @param contextPath String servlet context path
     * @return String normalized {@code /oneId} path
     */
    public static String cookiePath(String contextPath) {
        String prefix = (contextPath == null || "/".equals(contextPath)) ? "" : contextPath;
        return prefix + "/oneId";
    }

    /**
     * Emits the correlation cookie via {@code Set-Cookie} with exact {@code Path}, {@code Secure},
     * {@code HttpOnly}, {@code Max-Age=300}, and mode-specific {@code SameSite} attributes.
     *
     * @param response     HttpServletResponse servlet response
     * @param contextPath  String servlet context path
     * @param deploymentId String server-owned deployment id
     * @param attemptHex8  String 8 lowercase hex attempt suffix
     * @param value        String hex-dotted cookie value matching {@link #VALUE_PATTERN}
     * @param responseMode OneIdResponseMode {@code QUERY} ({@code SameSite=Lax}) or {@code FORM_POST} ({@code SameSite=None})
     */
    public static void emit(
            HttpServletResponse response,
            String contextPath,
            String deploymentId,
            String attemptHex8,
            String value,
            OneIdResponseMode responseMode) {
        String name = cookieName(deploymentId, attemptHex8);
        if (value == null || !VALUE_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid ONE ID correlation cookie value");
        }
        String sameSite = (responseMode == OneIdResponseMode.FORM_POST) ? "None" : "Lax";
        String header = name + "=" + value
                + "; Path=" + cookiePath(contextPath)
                + "; Max-Age=" + MAX_AGE_SECONDS
                + "; Secure; HttpOnly; SameSite=" + sameSite;
        response.addHeader("Set-Cookie", header);
    }

    /**
     * Clears the correlation cookie using its exact issued {@code Path}, {@code Secure},
     * {@code HttpOnly}, and {@code SameSite} attributes.
     *
     * @param response     HttpServletResponse servlet response
     * @param contextPath  String servlet context path
     * @param deploymentId String server-owned deployment id
     * @param attemptHex8  String 8 lowercase hex attempt suffix
     * @param responseMode OneIdResponseMode response mode used when emitting
     */
    public static void clear(
            HttpServletResponse response,
            String contextPath,
            String deploymentId,
            String attemptHex8,
            OneIdResponseMode responseMode) {
        String name = cookieName(deploymentId, attemptHex8);
        String sameSite = (responseMode == OneIdResponseMode.FORM_POST) ? "None" : "Lax";
        String header = name + "="
                + "; Path=" + cookiePath(contextPath)
                + "; Max-Age=0"
                + "; Secure; HttpOnly; SameSite=" + sameSite;
        response.addHeader("Set-Cookie", header);
    }

    /**
     * Returns whether {@code name} matches the strict ONE ID correlation cookie name pattern.
     *
     * @param name String candidate cookie name
     * @return boolean {@code true} when valid
     */
    public static boolean isCorrelationCookieName(String name) {
        return name != null && NAME_PATTERN.matcher(name).matches();
    }

    /**
     * Deletes a validated ONE ID correlation cookie using its exact issued {@code Path},
     * {@code Secure}, and {@code HttpOnly} attributes.
     *
     * @param response   HttpServletResponse servlet response
     * @param exactPath  String exact {@code /oneId} path
     * @param cookieName String validated correlation cookie name
     */
    public static void clearByName(HttpServletResponse response, String exactPath, String cookieName) {
        if (!isCorrelationCookieName(cookieName)) {
            return;
        }
        String path = (exactPath == null || exactPath.isBlank()) ? "/oneId" : exactPath;
        response.addHeader("Set-Cookie",
                cookieName + "=; Path=" + path + "; Max-Age=0; Secure; HttpOnly; SameSite=Lax");
    }

    /**
     * Extracts a single valid correlation cookie value, rejecting duplicate cookie names or
     * malformed values (cookie smuggling / duplicate security cookie defense).
     *
     * @param request      HttpServletRequest incoming request
     * @param deploymentId String server-owned deployment id
     * @param attemptHex8  String 8 lowercase hex attempt suffix
     * @return Optional&lt;String&gt; validated cookie value, or empty if absent/invalid/duplicated
     */
    public static Optional<String> extractSingleValidValue(
            HttpServletRequest request, String deploymentId, String attemptHex8) {
        if (request == null || attemptHex8 == null) {
            return Optional.empty();
        }
        String targetName;
        try {
            targetName = cookieName(deploymentId, attemptHex8);
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null || cookies.length == 0) {
            return Optional.empty();
        }
        String matched = null;
        for (Cookie cookie : cookies) {
            if (cookie != null && targetName.equals(cookie.getName())) {
                if (matched != null) {
                    // Reject duplicate security cookies.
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

    /**
     * Detects whether the request carries duplicate cookies with the same name for any deployment
     * security cookie ({@code JSESSIONID}, {@code CARLOS_ONEID_CORR_*}, {@code CARLOS_ONEID_ASSURANCE_*}).
     *
     * @param request HttpServletRequest incoming request
     * @return boolean {@code true} if any duplicate security cookie name is present
     */
    public static boolean hasDuplicateSecurityCookies(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null || cookies.length <= 1) {
            return false;
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Cookie cookie : cookies) {
            if (cookie == null || cookie.getName() == null) {
                continue;
            }
            String name = cookie.getName();
            if ("JSESSIONID".equalsIgnoreCase(name)
                    || name.startsWith("CARLOS_ONEID_CORR_")
                    || name.startsWith("CARLOS_ONEID_ASSURANCE_")) {
                if (!seen.add(name)) {
                    return true;
                }
            }
        }
        return false;
    }
}
