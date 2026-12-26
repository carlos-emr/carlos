/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.util;

import java.util.Arrays;
import java.util.List;

/**
 * The drug profile links a provider can choose to see on the prescription page, stored in the
 * preference {@link io.github.carlos_emr.carlos.commn.model.UserProperty#RX_PROFILE_VIEW} as the
 * chosen names with spaces between them.
 */
public final class RxProfileViews {

    /** Every link, in the order the preference page lists them. */
    public static final List<String> ALL = List.of("show_current", "show_all", "active", "inactive",
            "longterm_acute", "longterm_acute_inactive_external");

    private RxProfileViews() {
    }

    /**
     * The links to show for a stored preference.
     *
     * @param stored the stored value, or {@code null} when the provider never saved the preference
     * @return the chosen links; every link when the value names none, because a page without any link
     *         leaves the provider no way to change the drug list
     */
    public static List<String> shown(String stored) {
        List<String> names = stored == null ? List.of() : Arrays.asList(stored.trim().split("\\s+"));
        List<String> chosen = ALL.stream().filter(names::contains).toList();
        return chosen.isEmpty() ? ALL : chosen;
    }
}
