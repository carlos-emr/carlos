/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import com.google.common.base.Ascii;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/**
 * Sort keys for the JSTL tables that replaced displaytag (#5472), exposed to JSPs as the
 * {@code carlos:tableSortValue} and {@code carlos:tableSortType} EL functions.
 *
 * <p>displaytag sorted a column by the bean property's own value: numbers and dates through
 * {@link Comparable}, strings through a collator. A JSP cell renders that value as text (a date in
 * its display format), so the cell carries the raw key in {@code data-sort-value} and its kind in
 * {@code data-sort-type}, and {@code carlos-tables.js} compares them the same way without
 * changing what the cell shows. The EL functions keep strings as {@code text} so codes such as
 * {@code 00123} retain their textual order. Reports can opt into {@link #reportKey(Object)}
 * when the query returns numbers and dates as strings.
 *
 * @since 2026-11-02
 */
public final class TableSortValues {
    private static final DateTimeFormatter DAY_FIRST = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    private TableSortValues() { }

    /**
     * Returns the browser comparison kind for a property value.
     *
     * @param value Object the bean property shown in the cell, possibly {@code null}
     * @return String {@code number} for a {@link Number}, {@code date} for a {@link java.util.Date}
     *     (including SQL dates and timestamps), otherwise {@code text}
     */
    public static String type(Object value) {
        if (value instanceof Number) return "number";
        if (value instanceof java.util.Date) return "date";
        return "text";
    }

    /**
     * Returns the sort key for a property value.
     *
     * @param value Object the bean property shown in the cell, possibly {@code null}
     * @return String empty for {@code null} (sorted first, as displaytag sorted nulls), epoch
     *     milliseconds for a date, otherwise {@link Object#toString()}
     */
    public static String value(Object value) {
        if (value == null) return "";
        if (value instanceof java.util.Date date) return Long.toString(date.getTime());
        return value.toString();
    }

    /**
     * A comparison key for a report cell whose JDBC type may have been lost.
     *
     * @param type String the browser comparison kind, one of {@code number}, {@code date} or {@code text}
     * @param value String the raw comparison value, empty for a missing cell
     */
    public record Key(String type, String value) { }

    /**
     * Infers a type only for complete numbers and supported dates. Zero-padded identifiers and
     * measurements with units stay textual. Display and export retain the original value.
     *
     * @param value Object the report cell value, possibly {@code null}
     * @return TableSortValues.Key the comparison type and value, with an empty value for
     *     {@code null}, blank strings and the ASCII label {@code Unknown} in any case
     */
    public static Key reportKey(Object value) {
        if (!(value instanceof String text)) {
            return new Key(type(value), value(value));
        }
        String key = text.replace('\u00a0', ' ').strip();
        if (key.isEmpty() || Ascii.equalsIgnoreCase("Unknown", key)) return new Key("text", "");
        if (isReportNumber(key)) return new Key("number", key);
        String date = dateValue(key);
        return date.isEmpty() ? new Key("text", text) : new Key("date", date);
    }

    /** Scan the decimal syntax accepted by carlos-tables.js once, without converting or rounding the key. */
    private static boolean isReportNumber(String key) {
        int start = skipSign(key, 0);
        int end = skipDigits(key, start);
        int digits = end - start;
        if (digits > 1 && key.charAt(start) == '0') return false; // Zero-padded identifier.
        if (key.startsWith(".", end)) {
            int fraction = end + 1;
            end = skipDigits(key, fraction);
            digits += end - fraction;
        }
        if (digits == 0) return false;
        if (key.startsWith("e", end) || key.startsWith("E", end)) {
            int exponent = skipSign(key, end + 1);
            end = skipDigits(key, exponent);
            if (end == exponent) return false;
        }
        return end == key.length();
    }

    private static int skipSign(String key, int start) {
        return key.startsWith("+", start) || key.startsWith("-", start) ? start + 1 : start;
    }

    private static int skipDigits(String key, int start) {
        for (int i = start; i < key.length(); i++) {
            char digit = key.charAt(i);
            if (digit < '0' || digit > '9') return i;
        }
        return key.length();
    }

    /**
     * Converts a calendar date or local timestamp to a common UTC scale for comparison.
     * Date-only values use midnight so the sort order is independent of the server time zone.
     *
     * @param text String an ISO date, a local ISO or SQL timestamp, a {@code dd/MM/uuuu} or
     *     {@code dd-MM-uuuu} date, or {@code null}
     * @return String UTC epoch milliseconds, or an empty string for missing, invalid or unsupported input
     */
    public static String dateValue(String text) {
        if (text == null || text.length() < 10) return "";
        try {
            LocalDateTime date;
            if (text.charAt(4) == '-' && text.charAt(7) == '-') {
                date = text.length() == 10 ? LocalDate.parse(text).atStartOfDay()
                        : LocalDateTime.parse(text.replace(' ', 'T'));
            } else if (text.length() == 10 && text.charAt(2) == text.charAt(5)
                    && (text.charAt(2) == '/' || text.charAt(2) == '-')) {
                date = LocalDate.parse(text.replace('-', '/'), DAY_FIRST).atStartOfDay();
            } else {
                return "";
            }
            return Long.toString(date.toInstant(ZoneOffset.UTC).toEpochMilli());
        } catch (DateTimeParseException invalidDate) {
            return "";
        }
    }
}
