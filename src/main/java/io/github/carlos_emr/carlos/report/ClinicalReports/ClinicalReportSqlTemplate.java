/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.ClinicalReports;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Turns a {@code ClinicalReports.xml} query into a statement with JDBC bind markers.
 *
 * <p>The queries were written for OSCAR's textual substitution, which pasted the value of
 * {@code ${demographic_no}} or {@code ${provider_no}} into the SQL. The shipped file, and any clinic copy
 * named by {@code CLINICAL_REPORT_CONFIG_FILE}, therefore writes them inside quotes:
 * {@code m.demographicNo = '${demographic_no}'}. Replacing only the placeholder with {@code ?} leaves
 * {@code '?'}, a string with no bind marker in it, so every SQL clinical report counted 0 (#6942).</p>
 *
 * <p>A quoted literal that holds a placeholder is bound whole: the literal, quotes included, becomes one
 * {@code ?}, and its text with the placeholders filled in becomes the value, which is the string OSCAR's
 * substitution gave the database. A placeholder outside quotes becomes a {@code ?} bound to its value. A
 * placeholder whose key has no value is left as written, as OSCAR left it. Comments and backtick
 * identifiers are copied untouched (the report validator refuses comments).</p>
 */
final class ClinicalReportSqlTemplate {

    /**
     * A statement and the values for its bind markers.
     *
     * @param sql the statement, with a {@code ?} for each bound placeholder or quoted literal
     * @param parameters the values, in the order of the bind markers
     */
    record Bound(String sql, List<Object> parameters) {
        Bound {
            parameters = Collections.unmodifiableList(new ArrayList<>(parameters));
        }

        Object[] parameterArray() {
            return parameters.toArray();
        }
    }

    private ClinicalReportSqlTemplate() {
    }

    /**
     * Binds the placeholders of a report query.
     *
     * @param template the query as configured, with {@code ${key}} placeholders
     * @param values the value of each key; a key that is absent leaves its placeholder as written
     * @return the statement and its values, in bind-marker order
     */
    static Bound bind(String template, Map<?, ?> values) {
        StringBuilder sql = new StringBuilder(template.length());
        List<Object> parameters = new ArrayList<>();
        int i = 0;
        while (i < template.length()) {
            char c = template.charAt(i);
            if (c == '\'' || c == '"') {
                int close = closingQuote(template, i);
                if (close < 0) {
                    // An unterminated literal is the database's to refuse; bind nothing inside it.
                    sql.append(template, i, template.length());
                    break;
                }
                String text = template.substring(i + 1, close);
                if (holdsKnownPlaceholder(text, values)) {
                    sql.append('?');
                    parameters.add(fill(unescape(text, c), values));
                } else {
                    sql.append(template, i, close + 1);
                }
                i = close + 1;
            } else if (c == '`' || startsComment(template, i)) {
                int end = endOfQuietSection(template, i);
                sql.append(template, i, end);
                i = end;
            } else if (template.startsWith("${", i)) {
                int end = template.indexOf('}', i + 2);
                if (end < 0) {
                    sql.append(template, i, template.length());
                    break;
                }
                String key = template.substring(i + 2, end);
                if (values.containsKey(key)) {
                    sql.append('?');
                    parameters.add(text(values.get(key)));
                } else {
                    sql.append(template, i, end + 1);
                }
                i = end + 1;
            } else {
                sql.append(c);
                i++;
            }
        }
        return new Bound(sql.toString(), parameters);
    }

    /**
     * Finds the quote that closes the literal opened at {@code open}: a doubled quote or a backslash
     * escape stays inside it, as in MariaDB.
     *
     * @return the index of the closing quote, or -1 if the literal is not closed
     */
    private static int closingQuote(String sql, int open) {
        char quote = sql.charAt(open);
        int i = open + 1;
        while (i < sql.length()) {
            char c = sql.charAt(i);
            if (c == '\\' && i + 1 < sql.length()) {
                i += 2;
            } else if (c == quote && i + 1 < sql.length() && sql.charAt(i + 1) == quote) {
                i += 2;
            } else if (c == quote) {
                return i;
            } else {
                i++;
            }
        }
        return -1;
    }

    private static boolean startsComment(String sql, int i) {
        char c = sql.charAt(i);
        return c == '#'
                || c == '-' && sql.startsWith("--", i)
                || c == '/' && sql.startsWith("/*", i);
    }

    /** The end of the backtick identifier or comment that starts at {@code start}. */
    private static int endOfQuietSection(String sql, int start) {
        char c = sql.charAt(start);
        int end;
        if (c == '`') {
            end = sql.indexOf('`', start + 1);
            return end < 0 ? sql.length() : end + 1;
        }
        if (c == '/') {
            end = sql.indexOf("*/", start + 2);
            return end < 0 ? sql.length() : end + 2;
        }
        end = sql.indexOf('\n', start);
        return end < 0 ? sql.length() : end + 1;
    }

    private static boolean holdsKnownPlaceholder(String text, Map<?, ?> values) {
        int i = text.indexOf("${");
        while (i >= 0) {
            int end = text.indexOf('}', i + 2);
            if (end < 0) {
                return false;
            }
            if (values.containsKey(text.substring(i + 2, end))) {
                return true;
            }
            i = text.indexOf("${", end + 1);
        }
        return false;
    }

    /** The text of a literal with its known placeholders replaced by their values. */
    private static String fill(String text, Map<?, ?> values) {
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            int start = text.indexOf("${", i);
            int end = start < 0 ? -1 : text.indexOf('}', start + 2);
            if (end < 0) {
                out.append(text, i, text.length());
                break;
            }
            String key = text.substring(start + 2, end);
            out.append(text, i, start);
            if (values.containsKey(key)) {
                out.append(text(values.get(key)));
            } else {
                out.append(text, start, end + 1);
            }
            i = end + 1;
        }
        return out.toString();
    }

    /**
     * The string MariaDB reads from the inside of a quoted literal: a doubled quote is one quote, and a
     * backslash escape is the character it names. {@code \%} and {@code \_} keep their backslash, as
     * MariaDB keeps it, so a LIKE pattern still matches them literally.
     */
    private static String unescape(String text, char quote) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == quote && i + 1 < text.length() && text.charAt(i + 1) == quote) {
                out.append(quote);
                i++;
            } else if (c == '\\' && i + 1 < text.length()) {
                char next = text.charAt(++i);
                switch (next) {
                    case '0' -> out.append('\0');
                    case 'b' -> out.append('\b');
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case 'Z' -> out.append((char) 26);
                    case '%', '_' -> out.append('\\').append(next);
                    default -> out.append(next);
                }
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString();
    }
}
