/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * The per-clinic on-switch for myCarlos sending: which public base URLs a clinic may enable it with.
 *
 * <p>{@code patient_portal.mycarlos.mode} is {@code off} (the default, also when the property is absent), {@code demo}
 * (exactly the synthetic milestone's behaviour: {@code https://localhost[:port][/path]} only) or {@code clinic} (a real
 * portal at a public DNS name). Anything else is a configuration error, never a silent fallback. The four existing gates
 * (portal, delivery, approval, sender) stay as they are, so each part remains separately switchable; the mode decides
 * only which public bases are acceptable and, in {@code clinic} mode, that {@link PortalMyCarlosReadiness} must pass.
 *
 * <p>The public base is the string the phone, the stored patient bindings and the configuration hash that every queued
 * delivery is fenced to all carry. It is an identity, not a label: changing it while sending is on gives a different
 * configuration hash, so queued sends are fenced for good (switching the sender off instead only pauses them).
 */
public final class PortalMyCarlosMode {
    public static final String KEY = "patient_portal.mycarlos.mode";

    /** The three modes; {@link #OFF} is the default. */
    public enum Mode { OFF, DEMO, CLINIC }

    private static final int MAX_BASE_BYTES = 1024;
    /** A path of canonical segments: letters, digits, underscore and hyphen, no empty segment, no trailing slash. */
    private static final String PATH = "(?:/[A-Za-z0-9_-]++)*+";
    private static final String PORT = "(?::[1-9][0-9]{0,4})?";
    /** One lower-case DNS label: letters, digits and inner hyphens, 1 to 63 characters (punycode is ASCII). */
    private static final String LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    /** The last label must be alphabetic: this refuses every IP-literal spelling (decimal, hex, dotted) outright. */
    private static final String TOP_LABEL = "[a-z]{2,63}";
    /**
     * The label repetition is possessive: Java repeats a group by recursion, so a greedy one grows the stack with every
     * label. It changes no match, because every repeated label ends in a dot and the top label has none.
     */
    private static final Pattern CLINIC_BASE = clinicBasePattern();

    // REDOS is a false positive: the host-label and path repetitions are possessive, the repetition inside one
    // label is bounded, and a value over MAX_BASE_BYTES is refused before it is matched.
    @SuppressFBWarnings(value = "REDOS", justification = "possessive repetitions, bounded label, input length checked first")
    private static Pattern clinicBasePattern() {
        return Pattern.compile("https://((?:" + LABEL + "\\.)++" + TOP_LABEL + ")" + PORT + PATH);
    }
    /**
     * Names that are never a public clinic portal: a loopback or private-network convention (RFC 6761, RFC 6762, RFC 8375
     * and the usual intranet suffixes), refused outright. A private-LAN portal is a different, explicit decision, not an
     * accident, and there is deliberately no second property that allows it.
     */
    private static final Set<String> RESERVED_SUFFIXES = Set.of("localhost", "local", "localdomain", "lan", "home", "internal",
            "intranet", "corp", "private", "test", "example", "invalid", "onion", "arpa");

    /**
     * Public wildcard-DNS services that answer any embedded IP address, private and loopback ones included
     * ({@code 192.168.1.10.nip.io}, {@code 10-0-0-5.sslip.io}, {@code lvh.me}). A name under one of them is a LAN or
     * loopback address in disguise, so it is refused like the address itself. DNS is not resolved: this list and the
     * embedded-address rule below are the whole check.
     */
    private static final Set<String> WILDCARD_IP_DOMAINS = Set.of("nip.io", "sslip.io", "xip.io", "nip.direct", "lvh.me",
            "localtest.me", "vcap.me", "traefik.me", "local.gd", "localhost.direct");
    /** Four dot-separated all-digit labels anywhere in the name: an IPv4 address spelled as labels. */
    private static final Pattern DOTTED_QUAD_LABELS = Pattern.compile("(?:^|\\.)[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}\\.[0-9]{1,3}(?:\\.|$)");
    /** A label holding four dash-separated numbers: an IPv4 address spelled with dashes ({@code 10-0-0-5}). */
    private static final Pattern DASHED_QUAD = Pattern.compile("(?:^|[.-])[0-9]{1,3}-[0-9]{1,3}-[0-9]{1,3}-[0-9]{1,3}(?:[.-]|$)");

    private PortalMyCarlosMode() {}

    /** The configured mode: {@link Mode#OFF} when absent or blank; an unknown word is a configuration error. */
    static Mode mode() {
        return mode(PatientPortalSettings::rawProperty);
    }

    static Mode mode(Function<String, String> lookup) {
        String value = lookup.apply(KEY);
        if (value == null || value.isBlank()) return Mode.OFF;
        return switch (value) {
            case "off" -> Mode.OFF;
            case "demo" -> Mode.DEMO;
            case "clinic" -> Mode.CLINIC;
            default -> throw new PatientPortalConfigurationException(KEY + " must be off, demo or clinic");
        };
    }

    /**
     * The public base to use in {@code mode}, already canonical or refused. {@link Mode#OFF} has no acceptable base: a
     * caller that reaches this with the mode off has skipped the gate.
     */
    static String canonicalPublicBase(Mode mode, String raw) {
        return switch (mode) {
            case DEMO -> PortalMyCarlosStaffApprovalService.canonicalDemoPublicBase(raw);
            case CLINIC -> canonicalClinicPublicBase(raw);
            case OFF -> throw new PatientPortalConfigurationException(KEY + " is off");
        };
    }

    /**
     * A real clinic portal's public base: {@code https}, a lower-case public DNS name (two or more labels, an alphabetic top
     * label, not a reserved or private-network suffix, so no IP literal, no {@code localhost}, no {@code .local} or
     * {@code .lan} name), an optional port other than 443, and an optional path of canonical segments. No query, fragment,
     * user-info, {@code ..}, upper case, trailing slash or percent escape; at most 1024 bytes. The value must already be
     * canonical, because the exact string is bound into every approval and every queued delivery.
     */
    static String canonicalClinicPublicBase(String raw) {
        try {
            if (raw == null || raw.getBytes(StandardCharsets.UTF_8).length > MAX_BASE_BYTES) {
                throw new IllegalArgumentException();
            }
            var match = CLINIC_BASE.matcher(raw);
            if (!match.matches()) throw new IllegalArgumentException();
            String host = match.group(1);
            if (host.length() > 253 || reserved(host)) throw new IllegalArgumentException();
            URI uri = URI.create(raw);
            if (uri.getPort() == 443 || uri.getPort() > 65535) throw new IllegalArgumentException();
            return raw;
        } catch (IllegalArgumentException failure) {
            throw new PatientPortalConfigurationException(
                    "myCarlos clinic mode requires an already canonical HTTPS public base URL at a public DNS name");
        }
    }

    private static boolean reserved(String host) {
        String top = host.substring(host.lastIndexOf('.') + 1);
        if (RESERVED_SUFFIXES.contains(top)) return true;
        for (String domain : WILDCARD_IP_DOMAINS) {
            if (host.equals(domain) || host.endsWith("." + domain)) return true;
        }
        return DOTTED_QUAD_LABELS.matcher(host).find() || DASHED_QUAD.matcher(host).find();
    }

    /** {@code true} when {@code raw} is a valid public base for {@code mode} (never throws). */
    static boolean acceptable(Mode mode, String raw) {
        try {
            canonicalPublicBase(mode, raw);
            return true;
        } catch (PatientPortalConfigurationException refused) {
            return false;
        }
    }
}
