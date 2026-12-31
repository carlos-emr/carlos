/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.BindParam;

import io.github.carlos_emr.carlos.commn.model.View;

/**
 * The filters of the list of ticklers, the only view whose settings are kept.
 *
 * @param view the name of the view
 * @since 2026-12-31
 */
public record WorkViewForm(@BindParam("view_name") String view, String ticklerview, String providerview, String assignedTo,
        String mrpview) {

    boolean isKnown() {
        return View.TICKLER_VIEW.equals(view);
    }

    /** The settings that were sent, by name. The others stay as they are stored. */
    Map<String, String> settings() {
        Map<String, String> sent = new LinkedHashMap<>();
        sent.put("ticklerview", ticklerview);
        sent.put("providerview", providerview);
        sent.put("assignedTo", assignedTo);
        sent.put("mrpview", mrpview);
        sent.values().removeIf(value -> value == null);
        return sent;
    }
}
