/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.regex.Pattern;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Which pages and addresses of this application an answer can lead to.
 *
 * <p>Inside the server a request can reach files that no browser can ask for, the configuration among
 * them. The names in an answer are constants of the program. They are checked all the same: one that
 * was put together from a value of the request by mistake must not open such a file.</p>
 *
 * @since 2026-12-29
 */
// FindSecBugs REDOS: linear by construction. Every repetition is possessive, so none gives anything back to try again.
@SuppressFBWarnings(value = "REDOS", justification = "linear by construction: every repetition is possessive")
final class PageTarget {

    /**
     * Names, each after one slash. Ours need no other characters than these. The container would give some of the
     * others a meaning: it decodes escapes, leaves out what follows a semicolon, and follows dots to the directory above.
     */
    private static final String NAMES = "(?:/[\\w-][\\w.-]*+)++";

    /** Not in one of the two directories at the top that the container opens to nobody outside, in whatever case. */
    private static final String OPEN = "(?!(?i:/(?:WEB|META)-INF)(?![\\w.-]))";

    /** Without the characters that belong in no address. */
    private static final String QUERY = "(?:\\?[!-~&&[^#]]*+)?";

    private static final Pattern PAGE_NAME = Pattern.compile(NAMES);
    private static final Pattern PAGE_FILE = Pattern.compile(
            "(?:(?=/WEB-INF/jsp/)|" + OPEN + ")" + NAMES + "(?<=\\.(?:jspf?|html?))" + QUERY);
    private static final Pattern ADDRESS = Pattern.compile(OPEN + NAMES + "/?" + QUERY);

    private PageTarget() {
    }

    /** Whether this names a page below {@code /WEB-INF/jsp/}, for example {@code admin/clinicAdmin}. */
    static boolean isPageName(String name) {
        return PAGE_NAME.matcher("/" + name).matches();
    }

    /** Whether this is a page file, with or without a query: a JSP, or one of the few plain HTML files. */
    static boolean isPageFile(String location) {
        return PAGE_FILE.matcher(location).matches();
    }

    /** Whether this is an address, with or without a query. */
    static boolean isAddress(String location) {
        return ADDRESS.matcher(location).matches();
    }
}
