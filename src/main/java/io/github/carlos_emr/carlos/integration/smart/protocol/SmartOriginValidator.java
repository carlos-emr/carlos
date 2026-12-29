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
import java.util.Objects;
import java.util.Set;

/**
 * Fail-closed HTTPS origin, redirect URI, JWKS URI, and contextual launch URL validator.
 *
 * <p>Rejects non-HTTPS schemes, wildcards, userinfo, fragments, control characters, path traversal,
 * and loopback/private/link-local hosts in production.</p>
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII URI scheme and DNS host normalization using Locale.ROOT")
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
        // URI accepts an empty port and numbers outside the TCP range. Match the upgrade
        // rule for an explicit port (one to five digits, 1 through 65535).
        int port = uri.getPort();
        String authority = uri.getRawAuthority();
        if (authority.endsWith(":") || port == 0 || port > 65535
                || (port > 0 && authority.length() - authority.lastIndexOf(':') - 1 > 5)) {
            throw new SmartProtocolException(400, "invalid_request", label + " contains an invalid port");
        }
        String rawPath = uri.getRawPath();
        if (rawPath != null && (rawPath.contains("..") || rawPath.contains("//") || rawPath.contains("/./")
                || rawPath.endsWith("/.") || rawPath.contains("%2e") || rawPath.contains("%2E"))) {
            throw new SmartProtocolException(400, "invalid_request", label + " contains unsafe path segments");
        }
        validateHostNotPrivateOrLoopback(host, label);
        return uri;
    }

    /**
     * Compares absolute HTTPS resource references without rewriting their case-sensitive paths.
     * This compares identifiers only and does not authorize a network request.
     *
     * @param expected absolute reference for the expected resource
     * @param raw candidate reference
     * @return whether both references have the same HTTPS origin and exact raw path
     */
    public static boolean sameHttpsResource(String expected, String raw) {
        if (expected == null || raw == null || !raw.regionMatches(true, 0, "https://", 0, 8)) {
            return false;
        }
        try {
            URI target = URI.create(expected);
            URI candidate = URI.create(raw);
            return isHttpsResource(target) && isHttpsResource(candidate)
                    && target.getHost().equalsIgnoreCase(candidate.getHost())
                    && (target.getPort() == -1 ? 443 : target.getPort())
                            == (candidate.getPort() == -1 ? 443 : candidate.getPort())
                    && target.getRawPath().equals(candidate.getRawPath());
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    private static boolean isHttpsResource(URI uri) {
        return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                && uri.getRawUserInfo() == null && uri.getRawQuery() == null && uri.getRawFragment() == null
                && !uri.getRawAuthority().endsWith(":") && uri.getPort() != 0 && uri.getPort() <= 65535;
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

    /**
     * Resolves DNS for an already-validated HTTPS URI and verifies that every returned IP address
     * is globally routable (blocking private, loopback, link-local, CGNAT, 6to4, NAT64, and
     * IPv4-mapped private addresses).
     *
     * @param uri   URI previously validated by {@link #validateHttpsUri(String, String)}
     * @param label String fixed non-PHI field label
     * @return InetAddress[] validated resolved IP addresses
     */
    public InetAddress[] resolveAndValidatePublicAddresses(URI uri, String label) {
        Objects.requireNonNull(uri, "uri");
        String host = stripTrailingDots(stripBrackets(uri.getHost().toLowerCase(Locale.ROOT)));
        if (allowLoopbackForTests && ("127.0.0.1".equals(host) || "localhost".equals(host) || "::1".equals(host))) {
            try {
                return InetAddress.getAllByName(host);
            } catch (UnknownHostException e) {
                throw new SmartProtocolException(400, "invalid_request", label + " host could not be resolved");
            }
        }
        try {
            InetAddress[] resolved = InetAddress.getAllByName(host);
            if (resolved == null || resolved.length == 0) {
                throw new SmartProtocolException(400, "invalid_request", label + " host resolved to no addresses");
            }
            for (InetAddress addr : resolved) {
                if (isForbiddenAddress(addr)) {
                    throw new SmartProtocolException(
                            400, "invalid_request", label + " resolved to private or non-global IP");
                }
            }
            return resolved;
        } catch (SmartProtocolException e) {
            throw e;
        } catch (UnknownHostException e) {
            throw new SmartProtocolException(400, "invalid_request", label + " host could not be resolved");
        }
    }

    private void validateHostNotPrivateOrLoopback(String host, String label) {
        String lower = stripTrailingDots(host.toLowerCase(Locale.ROOT));
        String bare = stripBrackets(lower);
        if (bare.isEmpty()) {
            throw new SmartProtocolException(400, "invalid_request", label + " host is empty");
        }
        if (allowLoopbackForTests && ("127.0.0.1".equals(bare) || "localhost".equals(bare) || "::1".equals(bare))) {
            return;
        }
        if ("localhost".equals(bare) || bare.endsWith(".localhost") || bare.endsWith(".local")
                || bare.endsWith(".internal") || "0.0.0.0".equals(bare)) {
            throw new SmartProtocolException(400, "invalid_request", label + " targets forbidden local host");
        }
        if (looksLikeObscuredIpv4(bare)) {
            throw new SmartProtocolException(400, "invalid_request", label + " uses disallowed numeric IP encoding");
        }
        if (looksLikeIpLiteral(bare)) {
            try {
                InetAddress addr = InetAddress.getByName(bare);
                if (isForbiddenAddress(addr)) {
                    throw new SmartProtocolException(
                            400, "invalid_request", label + " targets private or non-global IP");
                }
            } catch (UnknownHostException e) {
                throw new SmartProtocolException(400, "invalid_request", label + " contains invalid IP literal");
            }
        }
    }

    /**
     * Returns {@code true} if the address falls in any non-global IPv4 or IPv6 range.
     *
     * @param addr InetAddress candidate address
     * @return boolean {@code true} when address must be blocked
     */
    public static boolean isForbiddenAddress(InetAddress addr) {
        if (addr == null || addr.isAnyLocalAddress() || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress() || addr.isSiteLocalAddress() || addr.isMulticastAddress()) {
            return true;
        }
        byte[] raw = addr.getAddress();
        if (raw.length == 4) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            int b2 = raw[2] & 0xFF;
            if (b0 == 0 || b0 == 10 || b0 == 127 || b0 >= 224) {
                return true;
            }
            if (b0 == 100 && b1 >= 64 && b1 <= 127) {
                return true;
            }
            if (b0 == 169 && b1 == 254) {
                return true;
            }
            if (b0 == 172 && b1 >= 16 && b1 <= 31) {
                return true;
            }
            if (b0 == 192 && b1 == 0 && (b2 == 0 || b2 == 2)) {
                return true;
            }
            if (b0 == 192 && b1 == 168) {
                return true;
            }
            if (b0 == 198 && (b1 == 18 || b1 == 19)) {
                return true;
            }
            if ((b0 == 198 && b1 == 51 && b2 == 100) || (b0 == 203 && b1 == 0 && b2 == 113)) {
                return true;
            }
            return false;
        }
        if (raw.length == 16) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            if ((b0 & 0xFE) == 0xFC || (b0 == 0xFE && (b1 & 0xC0) == 0x80) || (b0 == 0x20 && b1 == 0x02)) {
                return true;
            }
            if (b0 == 0x00 && b1 == 0x64
                    && (raw[2] & 0xFF) == 0xFF && (raw[3] & 0xFF) == 0x9B
                    && (isAllZero(raw, 4, 12) || (raw[4] == 0x00 && (raw[5] & 0xFF) == 0x01))) {
                return true;
            }
            if (b0 == 0x20 && b1 == 0x01
                    && (((raw[2] & 0xFF) == 0x00 && (raw[3] & 0xFF) == 0x00)
                            || ((raw[2] & 0xFF) == 0x0D && (raw[3] & 0xFF) == 0xB8))) {
                return true;
            }
            if (b0 == 0x01 && b1 == 0x00 && isAllZero(raw, 2, 8)) {
                return true;
            }
            if (isAllZero(raw, 0, 8) && (raw[8] & 0xFF) == 0xFF && (raw[9] & 0xFF) == 0xFF
                    && raw[10] == 0 && raw[11] == 0) {
                return true;
            }
            if (isAllZero(raw, 0, 12)) {
                return true;
            }
            if (isAllZero(raw, 0, 10) && (raw[10] & 0xFF) == 0xFF && (raw[11] & 0xFF) == 0xFF) {
                try {
                    return isForbiddenAddress(InetAddress.getByAddress(java.util.Arrays.copyOfRange(raw, 12, 16)));
                } catch (UnknownHostException ignored) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isAllZero(byte[] raw, int fromInclusive, int toExclusive) {
        for (int i = fromInclusive; i < toExclusive; i++) {
            if (raw[i] != 0) {
                return false;
            }
        }
        return true;
    }

    private static String stripTrailingDots(String host) {
        String s = host;
        while (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static boolean looksLikeObscuredIpv4(String bare) {
        if (bare.contains(":")) {
            return false;
        }
        // Single-integer IPv4 (e.g. 2130706433) or hex IP (0x7f000001)
        if (bare.startsWith("0x") || bare.matches("^[0-9]+$")) {
            return true;
        }
        // Dotted segments with hex (0x...) or octal leading zeros (0177.0.0.1) or <4 numeric labels
        String[] parts = bare.split("\\.", -1);
        boolean allNumericOrHex = parts.length >= 2;
        boolean hasObscuredSegment = false;
        for (String part : parts) {
            if (part.isEmpty()) {
                return false;
            }
            if (part.startsWith("0x") && part.length() > 2 && part.substring(2).matches("^[0-9a-f]+$")) {
                hasObscuredSegment = true;
            } else if (part.matches("^[0-9]+$")) {
                if (part.length() > 1 && part.startsWith("0")) {
                    hasObscuredSegment = true;
                }
            } else {
                allNumericOrHex = false;
                break;
            }
        }
        return allNumericOrHex && (hasObscuredSegment || parts.length != 4);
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
}
