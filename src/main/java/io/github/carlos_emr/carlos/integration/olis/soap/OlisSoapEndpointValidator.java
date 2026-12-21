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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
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
    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "java.net.URI scheme/host components are ASCII-validated and restricted to https")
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
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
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
     * multicast, or unspecified.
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
            // 0.0.0.0/8, 10.0.0.0/8, 100.64.0.0/10 (CGNAT), 127.0.0.0/8,
            // 169.254.0.0/16, 172.16.0.0/12, 192.168.0.0/16
            if (b0 == 0 || b0 == 10 || b0 == 127) {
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
            return b0 == 192 && b1 == 168;
        }
        if (raw.length == 16) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            // IPv6 Unique Local (fc00::/7) or link-local (fe80::/10)
            if ((b0 & 0xFE) == 0xFC) {
                return true;
            }
            if (b0 == 0xFE && (b1 & 0xC0) == 0x80) {
                return true;
            }
        }
        return false;
    }

    private static void validateHostLiteral(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        if (normalized.startsWith("[") && normalized.endsWith("]")) {
            normalized = normalized.substring(1, normalized.length() - 1);
        }
        if ("localhost".equals(normalized)
                || normalized.endsWith(".localhost")
                || normalized.endsWith(".local")
                || normalized.endsWith(".internal")) {
            throw new OlisValidationException("OLIS SOAP endpoint host must not be a local or internal name");
        }
        if (isIpLiteral(normalized)) {
            try {
                InetAddress parsed = InetAddress.getByName(normalized);
                if (isForbiddenAddress(parsed)) {
                    throw new OlisValidationException(
                            "OLIS SOAP endpoint host must not target loopback, link-local, or private IP space");
                }
            } catch (UnknownHostException ex) {
                throw new OlisValidationException("OLIS SOAP endpoint IP literal is invalid", ex);
            }
        }
    }

    private static boolean isIpLiteral(String host) {
        if (host.indexOf(':') >= 0) {
            return true;
        }
        for (int i = 0; i < host.length(); i++) {
            char ch = host.charAt(i);
            if (!((ch >= '0' && ch <= '9') || ch == '.')) {
                return false;
            }
        }
        return !host.isEmpty();
    }
}
