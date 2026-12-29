/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.util.Locale;
import java.util.Set;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * The type a browser states for a form or an uploaded file. It is a statement and no proof: whoever
 * needs to be sure has to look into the file.
 *
 * @since 2026-12-29
 */
public final class ContentType {

    private ContentType() {
    }

    /**
     * Whether the stated type is one of these, in any case and with any parameter behind it.
     *
     * @param stated as the browser sent it, or {@code null}
     * @param types  in lower case, without parameters
     */
    // FindSecBugs IMPROPER_UNICODE: the result is compared with fixed ASCII names; no other letter folds to one of them unnoticed.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "compared with fixed ASCII names")
    public static boolean isOneOf(String stated, Set<String> types) {
        if (stated == null) {
            return false;
        }
        int end = stated.indexOf(';');
        return types.contains((end < 0 ? stated : stated.substring(0, end)).strip().toLowerCase(Locale.ROOT));
    }
}
