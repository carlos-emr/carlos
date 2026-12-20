/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.managers.model.QuickLink;
import java.util.Collection;
import java.util.regex.Pattern;

/** Shared validation for stored appointment links and expanded destinations. */
public final class AppointmentQuickLinks {
    // URI schemes are ASCII. Pattern.CASE_INSENSITIVE preserves that alphabet.
    private static final Pattern WEB_SCHEME = Pattern.compile("https?", Pattern.CASE_INSENSITIVE);

    private AppointmentQuickLinks() { }

    public static boolean valid(Collection<QuickLink> links) {
        return links != null && links.stream().allMatch(link -> link != null && allowed(link.getUrl()));
    }

    /** Validate the template at save time and the expanded destination at display time. */
    public static boolean allowed(String url) {
        if (url == null || url.isBlank() || !url.equals(url.strip()) || url.startsWith("//") || url.contains("\\")) {
            return false;
        }
        String template = url.replace("${contextPath}", "/carlos")
                .replaceAll("\\$\\{(?:demographicId|appointmentId|providerId|providerOhip|demographicHin|demographicVer)\\}", "1");
        try {
            java.net.URI link = new java.net.URI(template);
            if (link.isOpaque() || link.getRawUserInfo() != null) return false;
            if (!link.isAbsolute()) return link.getRawAuthority() == null && !template.startsWith("//");
            return WEB_SCHEME.matcher(link.getScheme()).matches()
                    && link.getHost() != null && link.getPort() <= 65535;
        } catch (java.net.URISyntaxException invalid) {
            return false;
        }
    }
}
