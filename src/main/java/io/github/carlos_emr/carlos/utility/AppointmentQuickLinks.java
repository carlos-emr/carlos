/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

import com.google.common.collect.HashMultiset;
import com.google.common.net.InetAddresses;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.model.QuickLink;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collection;
import java.util.Locale;
import java.util.regex.Pattern;

/** Shared validation for stored appointment links and expanded destinations. */
public final class AppointmentQuickLinks {
    // URI schemes are ASCII. Pattern.CASE_INSENSITIVE preserves that alphabet.
    private static final Pattern WEB_SCHEME = Pattern.compile("https?", Pattern.CASE_INSENSITIVE);

    // Browsers can interpret a single decimal or hexadecimal label as an IPv4 address.
    private static final Pattern NUMERIC_HOST = Pattern.compile("[0-9]+|0[xX][0-9a-fA-F]*");

    public enum Validation { VALID, INVALID, HTTPS_REQUIRED }

    private AppointmentQuickLinks() { }

    /** Validate a new list with no previously saved entries. */
    public static boolean valid(Collection<QuickLink> links) {
        return validFormat(links) && !requiresHttps(links, null);
    }

    /** Check the replacement list before loading stored preferences for the HTTPS check. */
    public static boolean validFormat(Collection<QuickLink> links) {
        return links != null && links.stream().allMatch(link ->
                link != null && fits(link.getName(), link.getUrl()) && validate(link.getUrl()) != Validation.INVALID);
    }

    /**
     * A settings update can round-trip an existing HTTP address, but cannot add another copy.
     * Compare the unexpanded URLs, never the patient details or the order of the links.
     */
    public static boolean requiresHttps(Collection<QuickLink> submitted, Collection<ProviderPreference.QuickLink> stored) {
        var existing = HashMultiset.<String>create();
        if (stored != null) {
            stored.forEach(link -> existing.add(link.getUrl()));
        }
        for (QuickLink link : submitted) {
            if (validate(link.getUrl()) == Validation.HTTPS_REQUIRED && !existing.remove(link.getUrl())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the columns can hold the whole link. Only what is stored is limited: the destination
     * that {@link #allowed} checks at display time may be longer.
     */
    public static boolean fits(String name, String url) {
        return length(name) <= ProviderPreference.QuickLink.NAME_MAX_LENGTH
                && length(url) <= ProviderPreference.QuickLink.URL_MAX_LENGTH;
    }

    private static int length(String value) {
        return value == null ? 0 : value.codePointCount(0, value.length());
    }

    public static boolean exposesHealthNumber(String url) {
        return url != null && (url.contains("${demographicHin}") || url.contains("${demographicVer}"));
    }

    public static boolean allowed(String url) {
        return validate(url) == Validation.VALID;
    }

    public static Validation validate(String url) {
        return validate(url, exposesHealthNumber(url));
    }

    /** Recheck the destination after substitution, retaining the sensitivity of the original template. */
    public static Validation validate(String url, boolean exposesHealthNumber) {
        if (url == null || url.isBlank() || !url.equals(url.strip()) || url.startsWith("//") || url.contains("\\")) {
            return Validation.INVALID;
        }
        String template = url.replace("${contextPath}", "/carlos")
                .replaceAll("\\$\\{(?:demographicId|appointmentId|providerId|providerOhip|demographicHin|demographicVer)\\}", "1");
        try {
            URI link = new URI(template);
            if (link.isOpaque() || link.getRawUserInfo() != null) return Validation.INVALID;
            if (!link.isAbsolute()) {
                return link.getRawAuthority() == null && !template.startsWith("//") ? Validation.VALID : Validation.INVALID;
            }
            if (!WEB_SCHEME.matcher(link.getScheme()).matches() || link.getHost() == null || link.getPort() > 65535) {
                return Validation.INVALID;
            }
            if (exposesHealthNumber && "http".equals(link.getScheme().toLowerCase(Locale.ROOT)) && !localHost(link.getHost())) {
                return Validation.HTTPS_REQUIRED;
            }
            return Validation.VALID;
        } catch (URISyntaxException invalid) {
            return Validation.INVALID;
        }
    }

    /** Literal addresses only: never look up a clinic hostname in DNS or accept ambiguous octal IPv4. */
    private static boolean localHost(String host) {
        if (host.indexOf('.') < 0 && host.indexOf(':') < 0) {
            return !NUMERIC_HOST.matcher(host).matches();
        }
        if (!InetAddresses.isUriInetAddress(host)) {
            return false;
        }
        InetAddress address = InetAddresses.forUriString(host);
        return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                || (address instanceof Inet6Address && (address.getAddress()[0] & 0xfe) == 0xfc); // IPv6 ULA fc00::/7
    }
}
