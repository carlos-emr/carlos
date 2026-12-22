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
package io.github.carlos_emr.carlos.integration.olis.soap;

import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * Fail-closed SSRF and transport endpoint validator for OntarioMD OLIS HL7 v2.5.1 HIAL SOAP
 * endpoints.
 *
 * <p>Requires strict {@code https://} scheme, rejects userinfo, fragments, control characters,
 * loopback, link-local, site-local, private RFC 1918/ULA, and multicast targets.</p>
 *
 * @since 2026-12-20
 */
public final class OlisSoapEndpointValidator {

    private static final int MAX_ENDPOINT_LENGTH = 512;

    private OlisSoapEndpointValidator() {
    }

    /**
     * Validates a configured OLIS HIAL SOAP endpoint URL fail-closed without performing DNS I/O.
     *
     * @param rawUrl String candidate SOAP endpoint URL
     * @return URI normalized validated HTTPS URI
     * @throws OlisValidationException if the URL is null, malformed, non-HTTPS, or targets a forbidden host
     */
    public static URI validateEndpointUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new OlisValidationException("OLIS SOAP endpoint URL must not be blank");
        }
        String trimmed = rawUrl.trim();
        if (trimmed.length() > MAX_ENDPOINT_LENGTH) {
            throw new OlisValidationException("OLIS SOAP endpoint URL exceeds maximum length");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch <= 0x20 || ch == 0x7F) {
                throw new OlisValidationException("OLIS SOAP endpoint URL contains disallowed characters");
            }
        }
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException ex) {
            throw new OlisValidationException("OLIS SOAP endpoint URL is syntactically invalid", ex);
        }
        String scheme = uri.getScheme();
        if (scheme == null || !"https".equals(scheme.toLowerCase(Locale.ROOT))) {
            throw new OlisValidationException("OLIS SOAP endpoint URL must use https scheme");
        }
        if (uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
            throw new OlisValidationException("OLIS SOAP endpoint URL must not include userinfo or fragment");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new OlisValidationException("OLIS SOAP endpoint URL must specify a host");
        }
        if (uri.getPort() != -1 && (uri.getPort() < 1 || uri.getPort() > 65535)) {
            throw new OlisValidationException("OLIS SOAP endpoint URL port is out of range");
        }
        validateHostLiteral(host);
        return uri;
    }

    /**
     * Validates that all resolved IP addresses for an endpoint host are globally routable public IPs.
     *
     * @param host      String target hostname
     * @param addresses InetAddress[] DNS-resolved addresses
     * @throws OlisValidationException if no address is resolved or any address is private/loopback/link-local
     */
    public static void validateResolvedAddresses(String host, InetAddress[] addresses) {
        if (addresses == null || addresses.length == 0) {
            throw new OlisValidationException("OLIS SOAP endpoint host resolved to zero addresses");
        }
        for (InetAddress addr : addresses) {
            if (addr == null || isForbiddenAddress(addr)) {
                throw new OlisValidationException(
                        "OLIS SOAP endpoint host resolved to a forbidden non-public IP address");
            }
        }
    }

    /**
     * Checks whether a given {@link InetAddress} is loopback, link-local, site-local, private,
     * multicast, reserved, benchmark, broadcast, or unspecified.
     *
     * @param addr InetAddress candidate IP address
     * @return boolean {@code true} if the address is forbidden for production outbound SOAP calls
     */
    public static boolean isForbiddenAddress(InetAddress addr) {
        if (addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] raw = addr.getAddress();
        if (raw.length == 4) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            int b2 = raw[2] & 0xFF;
            // 0.0.0.0/8, 10.0.0.0/8, 100.64.0.0/10 (CGNAT), 127.0.0.0/8, 169.254.0.0/16,
            // 172.16.0.0/12, 192.0.0.0/24 (IETF protocol assignments), 192.168.0.0/16,
            // 198.18.0.0/15 (benchmarking), 240.0.0.0/4 (reserved), 255.255.255.255 (broadcast)
            if (b0 == 0 || b0 == 10 || b0 == 127 || b0 >= 240) {
                return true;
            }
            if (b0 == 100 && (b1 >= 64 && b1 <= 127)) {
                return true;
            }
            if (b0 == 169 && b1 == 254) {
                return true;
            }
            if (b0 == 172 && (b1 >= 16 && b1 <= 31)) {
                return true;
            }
            if (b0 == 192 && b1 == 0 && b2 == 0) {
                return true;
            }
            if (b0 == 192 && b1 == 168) {
                return true;
            }
            if (b0 == 198 && (b1 == 18 || b1 == 19)) {
                return true;
            }
            return false;
        }
        if (raw.length == 16) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            // IPv6 Unique Local (fc00::/7), link-local (fe80::/10), 6to4 (2002::/16),
            // NAT64 well-known prefix (64:ff9b::/96), or IPv4-compatible (::/96)
            if ((b0 & 0xFE) == 0xFC) {
                return true;
            }
            if (b0 == 0xFE && (b1 & 0xC0) == 0x80) {
                return true;
            }
            if (b0 == 0x20 && b1 == 0x02) {
                return true;
            }
            if (b0 == 0x00 && b1 == 0x64
                    && (raw[2] & 0xFF) == 0xFF && (raw[3] & 0xFF) == 0x9B
                    && isAllZero(raw, 4, 12)) {
                return true;
            }
            if (isAllZero(raw, 0, 12)) {
                return true;
            }
            if (isAllZero(raw, 0, 10)
                    && (raw[10] & 0xFF) == 0xFF && (raw[11] & 0xFF) == 0xFF) {
                try {
                    return isForbiddenAddress(InetAddress.getByAddress(
                            java.util.Arrays.copyOfRange(raw, 12, 16)));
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

    private static void validateHostLiteral(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        if (normalized.startsWith("[") && normalized.endsWith("]")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        while (normalized.endsWith(".")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.isEmpty()) {
            throw new OlisValidationException("OLIS SOAP endpoint URL must specify a host");
        }
        if ("localhost".equals(normalized)
                || normalized.endsWith(".localhost")
                || normalized.endsWith(".local")
                || normalized.endsWith(".internal")) {
            throw new OlisValidationException("OLIS SOAP endpoint host must not be a local or internal name");
        }
        if (normalized.indexOf(':') >= 0) {
            validateIpLiteralAddress(normalized);
            return;
        }
        if (isNonStandardNumericOrHexIpLiteral(normalized)) {
            throw new OlisValidationException(
                    "OLIS SOAP endpoint host must not use hex, octal, or non-standard numeric IP literals");
        }
        if (isDottedDecimalIpv4(normalized)) {
            validateIpLiteralAddress(normalized);
        }
    }

    private static void validateIpLiteralAddress(String literal) {
        try {
            InetAddress parsed = InetAddress.getByName(literal);
            if (isForbiddenAddress(parsed)) {
                throw new OlisValidationException(
                        "OLIS SOAP endpoint host must not target loopback, link-local, or private IP space");
            }
        } catch (UnknownHostException ex) {
            throw new OlisValidationException("OLIS SOAP endpoint IP literal is invalid", ex);
        }
    }

    private static boolean isNonStandardNumericOrHexIpLiteral(String host) {
        String[] labels = host.split("\\.", -1);
        if (labels.length == 0) {
            return true;
        }
        boolean allNumericOrHex = true;
        boolean anyHexOrOctal = false;
        for (String label : labels) {
            if (label.isEmpty()) {
                return true;
            }
            boolean isHex = label.startsWith("0x") && label.length() > 2 && isAllHexDigits(label.substring(2));
            boolean isDigits = isAllAsciiDigits(label);
            if (!isHex && !isDigits) {
                allNumericOrHex = false;
                break;
            }
            if (isHex || (isDigits && label.length() > 1 && label.startsWith("0"))) {
                anyHexOrOctal = true;
            }
        }
        if (!allNumericOrHex) {
            return false;
        }
        return labels.length != 4 || anyHexOrOctal;
    }

    private static boolean isDottedDecimalIpv4(String host) {
        String[] labels = host.split("\\.", -1);
        if (labels.length != 4) {
            return false;
        }
        for (String label : labels) {
            if (label.isEmpty() || !isAllAsciiDigits(label)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAllAsciiDigits(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return !value.isEmpty();
    }

    private static boolean isAllHexDigits(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f');
            if (!hex) {
                return false;
            }
        }
        return !value.isEmpty();
    }
}
