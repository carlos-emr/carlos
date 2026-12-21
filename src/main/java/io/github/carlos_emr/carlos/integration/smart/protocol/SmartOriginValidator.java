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
package io.github.carlos_emr.carlos.integration.smart.protocol;

import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Set;

/**
 * Fail-closed HTTPS origin, redirect URI, JWKS URI, and contextual launch URL validator.
 *
 * <p>Rejects non-HTTPS schemes, wildcards, userinfo, fragments, control characters, path traversal,
 * and loopback/private/link-local hosts in production.</p>
 *
 * @since 2026-12-21
 */
public class SmartOriginValidator {

    private static final int MAX_URL_LENGTH = 512;

    private final boolean allowLoopbackForTests;

    /** Default fail-closed production validator rejecting all loopback/private addresses. */
    public SmartOriginValidator() {
        this(false);
    }

    /**
     * Constructor permitting loopback hosts strictly inside isolated offline unit tests.
     *
     * @param allowLoopbackForTests boolean {@code true} only in isolated test doubles
     */
    public SmartOriginValidator(boolean allowLoopbackForTests) {
        this.allowLoopbackForTests = allowLoopbackForTests;
    }

    /**
     * Validates an HTTPS URI (redirect URI, JWKS URI, FHIR base URL, or partner launch endpoint).
     *
     * @param rawUrl String candidate URI
     * @param label  String fixed non-PHI field label for diagnostics
     * @return URI validated normalized HTTPS URI
     */
    public URI validateHttpsUri(String rawUrl, String label) {
        if (rawUrl == null || rawUrl.isBlank() || rawUrl.length() > MAX_URL_LENGTH) {
            throw new SmartProtocolException(400, "invalid_request", "Invalid " + label);
        }
        String trimmed = rawUrl.trim();
        if (trimmed.contains("*") || trimmed.contains("\\") || containsControlOrWhitespace(trimmed)) {
            throw new SmartProtocolException(400, "invalid_request", "Unsafe characters in " + label);
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException e) {
            throw new SmartProtocolException(400, "invalid_request", "Malformed " + label);
        }
        if (uri.getScheme() == null || !"https".equals(uri.getScheme().toLowerCase(Locale.ROOT))) {
            throw new SmartProtocolException(400, "invalid_request", label + " must use HTTPS");
        }
        if (uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
            throw new SmartProtocolException(400, "invalid_request", label + " must not contain userinfo or fragment");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new SmartProtocolException(400, "invalid_request", label + " missing valid host");
        }
        String rawPath = uri.getRawPath();
        if (rawPath != null && (rawPath.contains("..") || rawPath.contains("//") || rawPath.contains("%2e")
                || rawPath.contains("%2E"))) {
            throw new SmartProtocolException(400, "invalid_request", label + " contains unsafe path segments");
        }
        validateHostNotPrivateOrLoopback(host, label);
        return uri;
    }

    /**
     * Extracts canonical {@code https://<host>[:<port>]} origin from a validated URI.
     *
     * @param uri URI validated HTTPS URI
     * @return String canonical lowercase origin
     */
    public String canonicalOrigin(URI uri) {
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        if (port < 0 || port == 443) {
            return "https://" + host;
        }
        return "https://" + host + ":" + port;
    }

    /**
     * Checks that a candidate HTTPS URL's canonical origin appears in {@code allowedOrigins}.
     *
     * @param rawUrl         String candidate HTTPS URL
     * @param allowedOrigins Set&lt;String&gt; configured allowed HTTPS origins
     * @param label          String fixed non-PHI field label
     * @return URI validated URI whose origin is allowlisted
     */
    public URI validateAgainstAllowedOrigins(String rawUrl, Set<String> allowedOrigins, String label) {
        URI uri = validateHttpsUri(rawUrl, label);
        if (allowedOrigins == null || allowedOrigins.isEmpty()) {
            throw new SmartProtocolException(403, "access_denied", "No allowed origins configured for " + label);
        }
        String origin = canonicalOrigin(uri);
        for (String candidate : allowedOrigins) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            URI allowedUri = validateHttpsUri(candidate, "allowed_origin");
            if (origin.equals(canonicalOrigin(allowedUri))) {
                return uri;
            }
        }
        throw new SmartProtocolException(403, "access_denied", label + " origin is not allowlisted");
    }

    private void validateHostNotPrivateOrLoopback(String host, String label) {
        String lower = host.toLowerCase(Locale.ROOT);
        if (allowLoopbackForTests && ("127.0.0.1".equals(lower) || "localhost".equals(lower) || "::1".equals(lower))) {
            return;
        }
        if ("localhost".equals(lower) || lower.endsWith(".localhost") || lower.endsWith(".local")
                || lower.endsWith(".internal") || "0.0.0.0".equals(lower)) {
            throw new SmartProtocolException(400, "invalid_request", label + " targets forbidden local host");
        }
        if (looksLikeIpLiteral(lower)) {
            try {
                InetAddress addr = InetAddress.getByName(stripBrackets(lower));
                if (addr.isAnyLocalAddress() || addr.isLoopbackAddress() || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress() || addr.isMulticastAddress() || isUniqueLocalIpv6(addr)) {
                    throw new SmartProtocolException(
                            400, "invalid_request", label + " targets private or loopback IP");
                }
            } catch (UnknownHostException e) {
                throw new SmartProtocolException(400, "invalid_request", label + " contains invalid IP literal");
            }
        }
    }

    private static boolean containsControlOrWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c <= 0x20 || c == 0x7F) {
                return true;
            }
        }
        return false;
    }

    private static boolean looksLikeIpLiteral(String host) {
        String bare = stripBrackets(host);
        if (bare.contains(":")) {
            return true;
        }
        for (int i = 0; i < bare.length(); i++) {
            char c = bare.charAt(i);
            if ((c < '0' || c > '9') && c != '.') {
                return false;
            }
        }
        return !bare.isEmpty();
    }

    private static String stripBrackets(String host) {
        if (host.startsWith("[") && host.endsWith("]") && host.length() > 2) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }

    private static boolean isUniqueLocalIpv6(InetAddress addr) {
        byte[] bytes = addr.getAddress();
        return bytes.length == 16 && (bytes[0] & 0xFE) == 0xFC;
    }
}
