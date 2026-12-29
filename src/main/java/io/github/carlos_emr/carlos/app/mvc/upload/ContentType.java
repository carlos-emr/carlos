/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.util.Locale;
import java.util.Set;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;

/**
 * The type a browser states for a form or an uploaded file. It is a statement and no proof: whoever
 * needs to be sure has to look into the file.
 *
 * @since 2026-12-29
 */
public final class ContentType {

    private static final Set<String> FORM_WITH_FILES = Set.of("multipart/form-data");

    private ContentType() {
    }

    /** What a request states about its body, or {@code null}. */
    // FindSecBugs SERVLET_CONTENT_TYPE: it only decides how the body is read, and the filters read it as the controller does.
    @SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE", justification = "only decides how the body is read, and the filters "
            + "read it as the controller does")
    static String of(HttpServletRequest request) {
        return request.getContentType();
    }

    /**
     * Whether a request of this type carries the fields and files of a form. No other multipart body
     * does: a firewall in front of the application would not look for fields in it.
     */
    public static boolean isFormWithFiles(String stated) {
        return isOneOf(stated, FORM_WITH_FILES);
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
