/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;

/**
 * The address of the clinic AI machine (design v2): a private-network or loopback IP literal, never a name.
 *
 * <p>Real document text may go only to a machine on the clinic's own network. A name would be resolved by whatever DNS the
 * CARLOS host uses, at every connection, so a changed record could move the text elsewhere; an IP literal is fixed in
 * {@code carlos.properties}. Accepted: 10/8, 172.16/12 and 192.168/16 (IPv4 site-local), fc00::/7 (IPv6 unique-local) and
 * loopback (a single-box clinic). Refused: public, link-local (169.254/16 is the cloud metadata range), CGNAT 100.64/10,
 * multicast, the wildcard, IPv4-mapped forms and names. This stops mistakes; a deliberate VPN to elsewhere is an operator
 * rule (the pilot runbook), not something an address check can prove.
 */
final class ClinicAiEndpoint {
    private static final String OCTET = "(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)";
    private static final Pattern IPV4 = Pattern.compile(OCTET + "(?:\\." + OCTET + "){3}");
    /** Hex digits and colons only: no zone index, no brackets, no embedded IPv4 (so no IPv4-mapped form). */
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:]{2,39}");

    private ClinicAiEndpoint() { }

    /**
     * The configured address, parsed without any name lookup.
     *
     * @throws IllegalArgumentException with a fixed message (never the value) when it is not a private or loopback IP literal
     */
    static InetAddress privateAddress(String value) {
        String literal = value == null ? "" : value.trim();
        boolean ipv4 = IPV4.matcher(literal).matches();
        boolean ipv6 = literal.indexOf(':') >= 0 && IPV6.matcher(literal).matches();
        if (!ipv4 && !ipv6) {
            throw new IllegalArgumentException("The clinic AI machine address must be an IP address, not a name");
        }
        InetAddress address;
        try {
            address = InetAddress.getByName(literal);   // a literal: parsed, never looked up
        } catch (UnknownHostException invalid) {
            throw new IllegalArgumentException("The clinic AI machine address is not a valid IP address");
        }
        if (!isPrivateOrLoopback(address)) {
            throw new IllegalArgumentException("The clinic AI machine address must be a private clinic address "
                    + "(10/8, 172.16/12, 192.168/16, fc00::/7) or loopback");
        }
        return address;
    }

    static boolean isPrivateOrLoopback(InetAddress address) {
        if (address.isLoopbackAddress()) return true;
        if (address instanceof Inet4Address) return address.isSiteLocalAddress();   // exactly 10/8, 172.16/12, 192.168/16
        return (address.getAddress()[0] & 0xfe) == 0xfc;                             // fc00::/7
    }

    /** The host part of a URI for {@code address}: IPv6 in brackets. */
    static String uriHost(InetAddress address) {
        String literal = address.getHostAddress();
        return address instanceof Inet4Address ? literal : "[" + literal + "]";
    }
}
