/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import jakarta.servlet.http.HttpServletRequest;

import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Takes away the ticks that somebody has removed on the page of a form.
 *
 * <p>A browser sends nothing for an empty tick box. Saving and printing begin with a copy of the last saved record and lay the
 * sent answers over it, so without more information an old tick stays. {@code js/formTicks.js} therefore sends the names of the
 * tick boxes and radio groups that the page has shown. An answer on that list which the request does not carry was shown and
 * is empty now. An answer that is not on the list was not shown, for example because it belongs to another page, and stays.
 */
public final class ShownTicks {
    /** Sent by {@code js/formTicks.js}: names separated by commas. A page without that script does not send it. */
    static final String PARAMETER = "carlosShownTicks";

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]+");
    /** They say whose record it is and where it belongs, and are never an answer. */
    private static final Pattern NEVER_CLEARED = Pattern.compile("id|form_?id|form_class|form_link|formname|demographic_?no|provider_?no"
            + "|prov_?no|appointment_?no|formCreated|formEdited|c_lastVisited|commonField|submit", Pattern.CASE_INSENSITIVE);

    private ShownTicks() {
    }

    /**
     * Removes the answers that were on the page and are empty now. Call it after the last record was read and before the sent
     * answers are written over it.
     *
     * @param lastRecord the answers of the last saved record by name, changed in place
     * @param request    the request of the page. When it does not say what was shown, nothing is removed.
     */
    public static void clearAbsent(Properties lastRecord, HttpServletRequest request) {
        String shown = request.getParameter(PARAMETER);
        if (shown == null) return;
        for (String name : shown.split(",")) {
            if (NAME.matcher(name).matches() && !NEVER_CLEARED.matcher(name).matches()
                    && request.getParameter(name) == null) {
                lastRecord.remove(name);
            }
        }
    }
}
