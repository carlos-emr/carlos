/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.Set;

import org.apache.commons.lang3.CharUtils;
import org.apache.commons.lang3.Strings;

/**
 * Which pages and addresses of this application an answer can lead to.
 *
 * <p>Inside the server a request can reach files that no browser can ask for, the configuration among
 * them. The names in an answer are constants of the program. They are checked all the same: one that
 * was put together from a value of the request by mistake must not open such a file.</p>
 *
 * @since 2026-12-29
 */
final class PageTarget {

    private static final String PAGES = "/WEB-INF/jsp/";
    private static final Set<String> PAGE_ENDINGS = Set.of("jsp", "jspf", "html", "htm");

    private PageTarget() {
    }

    /** Whether this names a page below {@code /WEB-INF/jsp/}, for example {@code admin/clinicAdmin}. */
    static boolean isPageName(String name) {
        return isPath("/" + name) && !name.endsWith("/");
    }

    /** Whether this is a page file, with or without a query: a JSP, or one of the few plain HTML files. */
    static boolean isPageFile(String location) {
        String path = path(location);
        return isPath(path) && PAGE_ENDINGS.contains(path.substring(path.lastIndexOf('.') + 1))
                && (path.startsWith(PAGES) || !isClosed(path));
    }

    /** Whether this is an address, with or without a query. */
    static boolean isAddress(String location) {
        String path = path(location);
        return isPath(path) && !isClosed(path);
    }

    /** What stands before the query; nothing if the query has characters that belong in no address. */
    private static String path(String location) {
        int query = location.indexOf('?');
        boolean plain = query < 0 || location.chars().skip(query).allMatch(c -> c > ' ' && c < 0x7F && c != '#');
        return plain ? location.substring(0, query < 0 ? location.length() : query) : "";
    }

    /**
     * Names, each after one slash; after the last one there can be another slash. Our names need no other
     * characters than these. The container would give some of them a meaning: it decodes escapes, leaves
     * out what follows a semicolon, and follows dots to the directory above.
     */
    private static boolean isPath(String text) {
        if (text.length() < 2 || text.charAt(0) != '/') {
            return false;
        }
        for (int i = 1; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean inName = CharUtils.isAsciiAlphanumeric(c) || c == '_' || c == '-';
            if (!inName && (text.charAt(i - 1) == '/' || c != '/' && c != '.')) {
                return false;
            }
        }
        return true;
    }

    /** The two directories at the top that the container opens to nobody outside, in whatever case. */
    private static boolean isClosed(String path) {
        int end = path.indexOf('/', 1);
        return Strings.CI.equalsAny(path.substring(1, end < 0 ? path.length() : end), "WEB-INF", "META-INF");
    }
}
