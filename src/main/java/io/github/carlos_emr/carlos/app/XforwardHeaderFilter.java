/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.app;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Resolves the client IP, and the protocol, host and port the client used, from proxy headers only
 * when the immediate peer is trusted.
 *
 * <p>The previous implementation trusted {@code X-Forwarded-For} from any client,
 * which made rate limiting and audit logging spoofable. This filter now honors
 * proxy headers only when the TCP peer address is explicitly trusted via
 * {@code WAF_TRUSTED_PROXY_IPS} or {@code WAF_TRUSTED_PROXY_CIDRS}.</p>
 *
 * <p>Forwarded hops and CIDR entries are read as IP literals only ({@link #parseLiteral}). A host
 * name is never resolved. An invalid hop ends traversal and the connection address is used. In
 * {@code WAF_TRUSTED_PROXY_CIDRS} a malformed entry is ignored with a warning at start-up.</p>
 *
 * <p>{@code X-Forwarded-Proto}, {@code X-Forwarded-Host} and {@code X-Forwarded-Port} matter where a
 * proxy ends HTTPS: a signed API call and the origin check of the REST interface both need the
 * address the client called. Where Tomcat's {@code RemoteIpValve} has read these headers, as in the
 * packaged setup, the peer is already the client and nothing here applies.</p>
 *
 * @since 2026-04-15
 */
public class XforwardHeaderFilter implements Filter {

    static final String TRUSTED_PROXY_IPS_PROPERTY = "WAF_TRUSTED_PROXY_IPS";
    static final String TRUSTED_PROXY_CIDRS_PROPERTY = "WAF_TRUSTED_PROXY_CIDRS";

    private static final Logger LOGGER = MiscUtils.getLogger();

    private Set<String> trustedProxyIps = Collections.emptySet();
    private Set<CidrRange> trustedProxyCidrs = Collections.emptySet();

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        CarlosProperties properties = CarlosProperties.getInstance();
        trustedProxyIps = parseCsv(properties.getProperty(TRUSTED_PROXY_IPS_PROPERTY, ""));
        trustedProxyCidrs = parseCidrs(properties.getProperty(TRUSTED_PROXY_CIDRS_PROPERTY, ""));
        LOGGER.info("XforwardHeaderFilter initialized: trustedProxyIps={}, trustedProxyCidrs={}",
                trustedProxyIps.size(), trustedProxyCidrs.size());
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (request instanceof HttpServletRequest httpRequest
                && (!trustedProxyIps.isEmpty() || !trustedProxyCidrs.isEmpty())) {
            chain.doFilter(new ModifyRemoteAddress(
                    httpRequest, trustedProxyIps, trustedProxyCidrs), response);
        } else {
            chain.doFilter(request, response);
        }
    }

    @Override
    public void destroy() {
        // no-op
    }

    static Set<String> parseCsv(String value) {
        if (value == null || value.trim().isEmpty()) {
            return Collections.emptySet();
        }

        Set<String> result = new HashSet<>();
        Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(XforwardHeaderFilter::parseLiteral)
                .filter(Objects::nonNull)
                .map(InetAddress::getHostAddress)
                .forEach(result::add);
        return Collections.unmodifiableSet(result);
    }

    static Set<CidrRange> parseCidrs(String value) {
        if (value == null || value.trim().isEmpty()) {
            return Collections.emptySet();
        }

        Set<CidrRange> result = new HashSet<>();
        for (String token : value.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                result.add(CidrRange.parse(trimmed));
            } catch (IllegalArgumentException e) {
                LOGGER.warn("Ignoring invalid trusted proxy CIDR '{}'", trimmed, e);
            }
        }
        return Collections.unmodifiableSet(result);
    }

    static boolean isTrustedProxy(
            String remoteAddr,
            Set<String> trustedProxyIps,
            Set<CidrRange> trustedProxyCidrs) {
        if (remoteAddr == null || remoteAddr.isBlank()) {
            return false;
        }

        InetAddress peer = parseLiteral(remoteAddr.trim());
        if (peer == null) return false;
        String normalized = peer.getHostAddress();
        if (trustedProxyIps.contains(normalized)) {
            return true;
        }

        for (CidrRange cidr : trustedProxyCidrs) {
            if (cidr.contains(normalized)) {
                return true;
            }
        }
        return false;
    }

    static String extractClientIp(
            String xForwardedFor,
            Set<String> trustedProxyIps,
            Set<CidrRange> trustedProxyCidrs) {
        if (xForwardedFor == null || xForwardedFor.isBlank()) {
            return null;
        }

        String[] tokens = xForwardedFor.split(",", -1);
        for (int i = tokens.length - 1; i >= 0; i--) {
            String candidate = tokens[i].trim();
            if (!isValidIpAddress(candidate)) {
                return null;
            }
            if (!isTrustedProxy(candidate, trustedProxyIps, trustedProxyCidrs)) {
                return candidate;
            }
        }
        return null;
    }

    static boolean isValidIpAddress(String candidate) {
        return parseLiteral(candidate) != null;
    }

    /**
     * Parses an IPv4 or IPv6 address literal without consulting any name service.
     *
     * <p>{@code InetAddress.getByName} resolves anything that is not a literal, so a host name
     * placed in {@code X-Forwarded-For} by a client made every request wait on a DNS lookup the
     * client chose, and a name that resolved was accepted as the client address. Only literals
     * can be client addresses here, so a name is simply not one.</p>
     *
     * @param candidate the text to parse; may be {@code null}
     * @return the address, or {@code null} when the text is blank or is not an IP literal
     */
    static InetAddress parseLiteral(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return null;
        }
        try {
            return InetAddress.ofLiteral(candidate);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static final class ModifyRemoteAddress extends HttpServletRequestWrapper {

        private static final Pattern HOST_NAME = Pattern.compile("[A-Za-z0-9._-]+");

        private final Set<String> trustedProxyIps;
        private final Set<CidrRange> trustedProxyCidrs;
        private boolean remoteAddrResolved;
        private String resolvedRemoteAddr;

        ModifyRemoteAddress(
                HttpServletRequest request,
                Set<String> trustedProxyIps,
                Set<CidrRange> trustedProxyCidrs) {
            super(request);
            this.trustedProxyIps = trustedProxyIps;
            this.trustedProxyCidrs = trustedProxyCidrs;
        }

        @Override
        public String getRemoteAddr() {
            if (remoteAddrResolved) {
                return resolvedRemoteAddr;
            }
            String remoteAddr = super.getRemoteAddr();
            String resolved = remoteAddr;
            if (isTrustedProxy(remoteAddr, trustedProxyIps, trustedProxyCidrs)) {
                // Repeated fields form a single ordered chain, including the last field
                // appended by the trusted peer.
                var fields = super.getHeaders("X-Forwarded-For");
                if (fields != null) {
                    String forwardedFor = String.join(",", Collections.list(fields));
                    String clientIp = extractClientIp(forwardedFor, trustedProxyIps, trustedProxyCidrs);
                    if (clientIp != null) {
                        resolved = clientIp;
                    }
                }
            }
            resolvedRemoteAddr = resolved;
            remoteAddrResolved = true;
            return resolved;
        }

        @Override
        public String getScheme() {
            String proto = forwardedProto();
            return proto != null ? proto : super.getScheme();
        }

        @Override
        public boolean isSecure() {
            String proto = forwardedProto();
            return proto != null ? "https".equals(proto) : super.isSecure();
        }

        @Override
        public String getServerName() {
            String host = forwardedHostName();
            return host != null ? host : super.getServerName();
        }

        @Override
        public int getServerPort() {
            if (!peerIsTrusted()) {
                return super.getServerPort();
            }
            Integer explicitPort = parsePort(firstToken(super.getHeader("X-Forwarded-Port")));
            if (explicitPort != null) {
                return explicitPort;
            }
            Integer hostPort = parsePort(hostPortPart(firstToken(super.getHeader("X-Forwarded-Host"))));
            if (hostPort != null) {
                return hostPort;
            }
            String proto = forwardedProto();
            if (proto != null) {
                return "https".equals(proto) ? 443 : 80;
            }
            return super.getServerPort();
        }

        /** As the container builds it, from the values above; its own still names the proxy's connection. */
        @Override
        public StringBuffer getRequestURL() {
            if (!peerIsTrusted()) {
                return super.getRequestURL();
            }
            String scheme = getScheme();
            String host = getServerName();
            int port = getServerPort();
            boolean bareIpv6 = host != null && host.indexOf(':') >= 0 && !host.startsWith("[");
            StringBuffer url = new StringBuffer(scheme).append("://")
                    .append(bareIpv6 ? "[" + host + "]" : host);
            if (port > 0 && port != ("https".equals(scheme) ? 443 : 80)) {
                url.append(':').append(port);
            }
            return url.append(getRequestURI());
        }

        private boolean peerIsTrusted() {
            return isTrustedProxy(super.getRemoteAddr(), trustedProxyIps, trustedProxyCidrs);
        }

        /**
         * @return the lowercased {@code X-Forwarded-Proto} value ({@code http} or {@code https})
         *         when the peer is trusted and the header is present and valid, otherwise {@code null}.
         */
        private String forwardedProto() {
            if (!peerIsTrusted()) {
                return null;
            }
            String proto = firstToken(super.getHeader("X-Forwarded-Proto"));
            if (equalsAsciiIgnoreCase(proto, "https")) {
                return "https";
            }
            if (equalsAsciiIgnoreCase(proto, "http")) {
                return "http";
            }
            return null;
        }

        /**
         * @return the host portion (port stripped) of {@code X-Forwarded-Host} when the peer is
         *         trusted and the header names a host, otherwise {@code null}. A bracketed IPv6
         *         literal keeps its brackets so it remains valid in a reconstructed URL.
         */
        private String forwardedHostName() {
            if (!peerIsTrusted()) {
                return null;
            }
            String host = firstToken(super.getHeader("X-Forwarded-Host"));
            if (host == null) {
                return null;
            }
            String name;
            if (host.startsWith("[")) {
                int close = host.indexOf(']');
                // A bracketed value with no closing bracket is malformed; ignore it so it
                // cannot override the server name (an empty name falls back to the peer below).
                name = (close >= 0) ? host.substring(0, close + 1).trim() : "";
            } else {
                int colon = host.indexOf(':');
                // Only treat as host:port when there is a single colon (IPv4 / hostname); an
                // unbracketed value with multiple colons is a bare IPv6 literal, so keep it whole.
                name = (colon >= 0 && host.indexOf(':', colon + 1) < 0)
                        ? host.substring(0, colon).trim() : host;
            }
            return isHost(name) ? name : null;
        }

        /** The value ends up in addresses CARLOS builds, so it has to be a name or an address literal. */
        private static boolean isHost(String name) {
            if (name.startsWith("[")) {
                return name.length() > 2 && parseLiteral(name.substring(1, name.length() - 1)) != null;
            }
            return HOST_NAME.matcher(name).matches() || parseLiteral(name) != null;
        }

        private static String hostPortPart(String host) {
            if (host == null) {
                return null;
            }
            if (host.startsWith("[")) {
                int close = host.indexOf(']');
                if (close >= 0 && close + 1 < host.length() && host.charAt(close + 1) == ':') {
                    String port = host.substring(close + 2).trim();
                    return port.isEmpty() ? null : port;
                }
                return null;
            }
            int colon = host.indexOf(':');
            // A single colon delimits host:port; multiple colons mean a bare IPv6 literal (no port).
            if (colon >= 0 && colon < host.length() - 1 && host.indexOf(':', colon + 1) < 0) {
                return host.substring(colon + 1).trim();
            }
            return null;
        }

        private static String firstToken(String header) {
            if (header == null) {
                return null;
            }
            int comma = header.indexOf(',');
            String token = (comma >= 0 ? header.substring(0, comma) : header).trim();
            return token.isEmpty() ? null : token;
        }

        private static Integer parsePort(String value) {
            if (value == null) {
                return null;
            }
            try {
                int port = Integer.parseInt(value);
                return (port >= 1 && port <= 65535) ? port : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }

        /**
         * ASCII-only case-insensitive equality against a known lowercase token. This deliberately
         * avoids {@link String#equalsIgnoreCase} / {@link String#toLowerCase}, whose Unicode case
         * folding trips the Find Security Bugs IMPROPER_UNICODE rule, while still matching the
         * small fixed set of expected scheme tokens.
         *
         * @param value             the candidate value (may be {@code null})
         * @param asciiLowerTarget  the target token, expected to be ASCII lowercase
         * @return {@code true} when {@code value} equals the target ignoring ASCII letter case
         */
        private static boolean equalsAsciiIgnoreCase(String value, String asciiLowerTarget) {
            if (value == null || value.length() != asciiLowerTarget.length()) {
                return false;
            }
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c >= 'A' && c <= 'Z') {
                    c += 32;
                }
                if (c != asciiLowerTarget.charAt(i)) {
                    return false;
                }
            }
            return true;
        }
    }

    static final class CidrRange {

        private final byte[] addressBytes;
        private final int prefixLength;

        private CidrRange(byte[] addressBytes, int prefixLength) {
            this.addressBytes = addressBytes;
            this.prefixLength = prefixLength;
        }

        static CidrRange parse(String cidr) {
            int slash = cidr.indexOf('/');
            if (slash <= 0 || slash == cidr.length() - 1) {
                throw new IllegalArgumentException("CIDR must be in address/prefix form");
            }

            String addressPart = cidr.substring(0, slash).trim();
            String prefixPart = cidr.substring(slash + 1).trim();

            InetAddress address;
            int prefixLength;
            try {
                // Literal only: a trusted range must not depend on what a name resolves to.
                address = InetAddress.ofLiteral(addressPart);
                prefixLength = Integer.parseInt(prefixPart);
            } catch (IllegalArgumentException e) {
                // Covers NumberFormatException, which is an IllegalArgumentException.
                throw new IllegalArgumentException("Invalid CIDR", e);
            }
            int maxBits = address.getAddress().length * 8;
            if (prefixLength < 0 || prefixLength > maxBits) {
                throw new IllegalArgumentException("CIDR prefix out of range");
            }
            return new CidrRange(address.getAddress(), prefixLength);
        }

        boolean contains(String address) {
            InetAddress parsed = parseLiteral(address);
            if (parsed == null) {
                return false;
            }
            byte[] candidate = parsed.getAddress();
            if (candidate.length != addressBytes.length) {
                return false;
            }

            int fullBytes = prefixLength / 8;
            int remainingBits = prefixLength % 8;

            for (int i = 0; i < fullBytes; i++) {
                if (candidate[i] != addressBytes[i]) {
                    return false;
                }
            }

            if (remainingBits == 0) {
                return true;
            }

            int mask = 0xFF << (8 - remainingBits);
            return (candidate[fullBytes] & mask) == (addressBytes[fullBytes] & mask);
        }
    }
}
