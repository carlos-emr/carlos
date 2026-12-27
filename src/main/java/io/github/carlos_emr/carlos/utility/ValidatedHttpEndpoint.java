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
package io.github.carlos_emr.carlos.utility;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.hc.client5.http.DnsResolver;

import java.net.InetAddress;
import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Locale;

/**
 * Validated outbound HTTP endpoint with a request-scoped, pinned DNS result.
 */
public final class ValidatedHttpEndpoint {

    private final URI uri;
    private final InetAddress[] addresses;
    private final boolean https;
    private final String normalizedHost;

    private ValidatedHttpEndpoint(
            URI uri, InetAddress[] addresses, boolean https, String normalizedHost) {
        this.uri = uri;
        this.addresses = addresses.clone();
        this.https = https;
        this.normalizedHost = normalizedHost;
    }

    private record ParsedEndpoint(URI uri, String normalizedHost, boolean https) {}

    /**
     * Checks HTTPS endpoint syntax without DNS or network access. Delivery must still
     * call {@link #resolve} to validate and pin the actual addresses.
     */
    public static boolean hasValidHttpsSyntax(String endpoint) {
        try {
            ParsedEndpoint parsed = parse(endpoint);
            URI uri = parsed.uri();
            return parsed.https() && !uri.getRawAuthority().endsWith(":")
                    && uri.getPort() != 0 && uri.getPort() <= 65535;
        } catch (ValidationException invalid) {
            return false;
        }
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "URI schemes and DNS host labels are protocol identifiers; Locale.ROOT and exact case-insensitive DNS comparison do not fold user identity")
    private static ParsedEndpoint parse(String endpoint) throws ValidationException {
        URI uri;
        try {
            uri = new URI(endpoint == null ? "" : endpoint.trim());
        } catch (URISyntaxException e) {
            throw new ValidationException("The endpoint is not a valid URI.", e);
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new ValidationException("The endpoint must use HTTP or HTTPS.");
        }
        if (uri.getUserInfo() != null) {
            throw new ValidationException("The endpoint must not embed user-info credentials.");
        }
        if (uri.getQuery() != null || uri.getFragment() != null) {
            throw new ValidationException("The endpoint must not contain a query or fragment.");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new ValidationException("The endpoint must include a host.");
        }
        return new ParsedEndpoint(uri, normalizeHost(host), "https".equals(scheme));
    }

    /**
     * Validates an operator-configured endpoint and resolves every address exactly once.
     *
     * <p>Hosts explicitly listed in {@code allowlistProperty} may resolve to private addresses, but
     * are still pinned to the validated result for the lifetime of the HTTP client.</p>
     */
    public static ValidatedHttpEndpoint resolve(String endpoint, String allowlistProperty)
            throws ValidationException {
        ParsedEndpoint parsed = parse(endpoint);
        String normalizedHost = parsed.normalizedHost();

        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(normalizedHost);
        } catch (UnknownHostException e) {
            throw new ValidationException("The endpoint host could not be resolved.", e);
        }
        if (addresses.length == 0) {
            throw new ValidationException("The endpoint host resolved to no addresses.");
        }

        if (!isAllowlisted(normalizedHost, allowlistProperty)) {
            for (InetAddress address : addresses) {
                if (address.isAnyLocalAddress()
                        || address.isLoopbackAddress()
                        || address.isLinkLocalAddress()
                        || address.isSiteLocalAddress()
                        || address.isMulticastAddress()
                        || isNonGlobalRange(address)) {
                    throw new ValidationException(
                            "The endpoint host resolves to a disallowed local or private address.");
                }
            }
        }
        return new ValidatedHttpEndpoint(
                parsed.uri(), addresses, parsed.https(), normalizedHost);
    }

    /**
     * Non-global address ranges that {@link InetAddress}'s own predicates do not report.
     *
     * <p>The JDK's {@code isSiteLocalAddress}/{@code isLinkLocalAddress}/{@code isLoopbackAddress}/
     * {@code isAnyLocalAddress} between them cover RFC 1918, 169.254/16, 127/8 and 0.0.0.0 — but
     * nothing else that is unroutable on the public internet. In particular
     * {@code isSiteLocalAddress} is fec0::/10 for IPv6, which is deprecated and does <em>not</em>
     * include the ULA range that actually gets used.</p>
     *
     * <p>Ranges added here, each unreachable from the internet and therefore only meaningful as an
     * internal target:</p>
     * <ul>
     *   <li>{@code 100.64.0.0/10} — carrier-grade NAT (RFC 6598)</li>
     *   <li>{@code 198.18.0.0/15} — benchmarking (RFC 2544)</li>
     *   <li>{@code 192.0.0.0/24} — IETF protocol assignments (RFC 6890)</li>
     *   <li>{@code 0.0.0.0/8} beyond the exact any-address, which is all this-network</li>
     *   <li>{@code 255.255.255.255} — limited broadcast</li>
     *   <li>{@code fc00::/7} — IPv6 unique local addresses (RFC 4193)</li>
     *   <li>{@code 64:ff9b::/96} — NAT64 well-known prefix (RFC 6052), which maps onto IPv4 and can
     *       therefore reach an internal v4 target through a v6 literal</li>
     * </ul>
     *
     * <p>This is defence in depth rather than a fix for an open door: both callers take an
     * operator-configured endpoint (a fax URL behind {@code _admin.fax} write, and a mail
     * {@code end_point} no request path writes at all), so the practical effect is that an admin can
     * no longer point credentials at these ranges without the allowlist the design intends them to
     * use.</p>
     */
    private static boolean isNonGlobalRange(InetAddress address) {
        byte[] octets = address.getAddress();
        if (octets.length == 4) {
            int first = octets[0] & 0xff;
            int second = octets[1] & 0xff;
            // 0.0.0.0/8 (this network) — the exact any-address is already covered upstream.
            if (first == 0) {
                return true;
            }
            // 100.64.0.0/10 (CGNAT).
            if (first == 100 && second >= 64 && second <= 127) {
                return true;
            }
            // 198.18.0.0/15 (benchmarking).
            if (first == 198 && (second == 18 || second == 19)) {
                return true;
            }
            // 192.0.0.0/24 (IETF protocol assignments).
            if (first == 192 && second == 0 && (octets[2] & 0xff) == 0) {
                return true;
            }
            // 240.0.0.0/4 (Class E reserved, including 255.255.255.255 limited broadcast).
            return first >= 240;
        }
        if (octets.length == 16) {
            int b0 = octets[0] & 0xff;
            int b1 = octets[1] & 0xff;
            int b2 = octets[2] & 0xff;
            int b3 = octets[3] & 0xff;
            // fc00::/7 (unique local). isSiteLocalAddress only covers the deprecated fec0::/10.
            if ((b0 & 0xfe) == 0xfc) {
                return true;
            }
            // ::/96 (IPv4-compatible IPv6), which can embed internal IPv4 destinations.
            if (allZero(octets, 0, 12)) {
                return true;
            }
            // ::ffff:0:0:0/96 (RFC 2765 SIIT IPv4-translated).
            if (allZero(octets, 0, 8)
                    && (octets[8] & 0xff) == 0xff && (octets[9] & 0xff) == 0xff
                    && octets[10] == 0 && octets[11] == 0) {
                return true;
            }
            // 64:ff9b::/96 (RFC 6052 well-known NAT64) and 64:ff9b:1::/48 (RFC 8215 local-use NAT64).
            if (b0 == 0x00 && b1 == 0x64 && b2 == 0xff && b3 == 0x9b) {
                if (allZero(octets, 4, 12) || (octets[4] == 0x00 && (octets[5] & 0xff) == 0x01)) {
                    return true;
                }
            }
            // 2002::/16 (RFC 3056 6to4), 2001:0000::/32 (RFC 4380 Teredo), 2001:db8::/32 (RFC 3849 docs).
            if (b0 == 0x20 && b1 == 0x02) {
                return true;
            }
            if (b0 == 0x20 && b1 == 0x01 && ((b2 == 0x00 && b3 == 0x00) || (b2 == 0x0d && b3 == 0xb8))) {
                return true;
            }
            // 100::/64 (RFC 6666 discard-only).
            return b0 == 0x01 && b1 == 0x00 && allZero(octets, 2, 8);
        }
        return false;
    }

    private static boolean allZero(byte[] octets, int fromInclusive, int toExclusive) {
        for (int i = fromInclusive; i < toExclusive; i++) {
            if (octets[i] != 0) {
                return false;
            }
        }
        return true;
    }

    public URI uri() {
        return uri;
    }

    public boolean isHttps() {
        return https;
    }

    /** True when every address pinned for this connection stays on this host. */
    public boolean isLoopbackOnly() {
        return java.util.Arrays.stream(addresses).allMatch(InetAddress::isLoopbackAddress);
    }

    /**
     * Returns a resolver that serves only the already-validated host and address set.
     */
    public DnsResolver pinnedDnsResolver() {
        String approvedHost = normalizedHost;
        InetAddress[] approvedAddresses = addresses.clone();
        return new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                if (!approvedHost.equals(normalizeResolverHost(host))) {
                    throw new UnknownHostException("Host was not part of the validated endpoint");
                }
                return approvedAddresses.clone();
            }

            @Override
            public String resolveCanonicalHostname(String host) throws UnknownHostException {
                if (!approvedHost.equals(normalizeResolverHost(host))) {
                    throw new UnknownHostException("Host was not part of the validated endpoint");
                }
                return approvedHost;
            }
        };
    }

    private static boolean isAllowlisted(String host, String propertyName) {
        if (propertyName == null || propertyName.isBlank()) {
            return false;
        }
        String value = System.getProperty(propertyName, "");
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(entry -> !entry.isEmpty())
                .map(ValidatedHttpEndpoint::normalizeAllowlistHost)
                .anyMatch(host::equals);
    }

    private static String normalizeAllowlistHost(String host) {
        try {
            return normalizeHost(host);
        } catch (ValidationException e) {
            return "";
        }
    }

    private static String normalizeResolverHost(String host) throws UnknownHostException {
        try {
            return normalizeHost(host);
        } catch (ValidationException e) {
            UnknownHostException failure = new UnknownHostException(e.getMessage());
            failure.initCause(e);
            throw failure;
        }
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "IDN.toASCII applies DNS normalization before Locale.ROOT folds the resulting ASCII protocol identifier")
    private static String normalizeHost(String host) throws ValidationException {
        if (host == null || host.isBlank()) {
            throw new ValidationException("The endpoint host is empty.");
        }
        String unwrapped = host.startsWith("[") && host.endsWith("]")
                ? host.substring(1, host.length() - 1)
                : host;
        if (unwrapped.indexOf(':') >= 0) {
            return unwrapped.toLowerCase(Locale.ROOT);
        }
        try {
            return IDN.toASCII(unwrapped, IDN.USE_STD3_ASCII_RULES)
                    .toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            throw new ValidationException("The endpoint host is not a valid DNS name.", e);
        }
    }

    public static class ValidationException extends Exception {
        private static final long serialVersionUID = 1L;

        ValidationException(String message) {
            super(message);
        }

        ValidationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
