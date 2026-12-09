/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import java.util.regex.Pattern;

/**
 * Plain text of a Struts action message for pages that print it as encoded text.
 *
 * <p>Several shared bundle messages carry their own list-item markup, for example
 * {@code errors.invalid=<li>{0} is invalid</li>}. That markup was written for pages that
 * printed the message raw, which also printed the user-supplied argument raw. A page that
 * encodes the message instead (so the argument cannot inject markup) would show the
 * literal tags, so this removes only the one {@code <li>...</li>} wrapper around the whole
 * message and leaves everything inside it, including any markup a user typed, to be
 * encoded by the caller.</p>
 *
 * @since 2026-12-07
 */
public final class ActionMessageText {

    private static final Pattern LIST_ITEM_WRAPPER =
            Pattern.compile("^\\s*<li>(.*)</li>\\s*$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private ActionMessageText() {
    }

    /**
     * Returns the message without the bundle's surrounding list-item element.
     *
     * @param message the formatted action message; may be {@code null}
     * @return the message text to encode, or an empty string for {@code null}
     */
    public static String withoutListItem(String message) {
        if (message == null) {
            return "";
        }
        var matcher = LIST_ITEM_WRAPPER.matcher(message);
        return matcher.matches() ? matcher.group(1) : message;
    }
}
