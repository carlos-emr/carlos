/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;

/**
 * Date bounds shared by the BC billing and reconciliation queries.
 * MSP stores service dates and Teleplan payment dates as compact yyyyMMdd strings.
 *
 * @since 2026-12-25
 */
public final class BcBillingDates {
    /** Year, month and day in that order. A year of two digits could as well be the day. */
    private static final Pattern TYPED_DATE = Pattern.compile("([0-9]{4})([-/.])([0-9]{1,2})\\2([0-9]{1,2})");

    /** All that eight characters hold of 2026/1/1, but also of 2026/1/15. */
    private static final Pattern CUT_DAY = Pattern.compile("[0-9]{4}[-/.][0-9][-/.][1-3]");

    private BcBillingDates() {
    }

    /**
     * @param raw an ISO or compact date from a report filter
     * @return the MSP yyyyMMdd bound, or null to retain MariaDB's legacy TO_DAYS comparison
     */
    public static String compactOrNull(String raw) {
        LocalDate date = parseOrNull(raw);
        return date == null ? null : date.format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    /**
     * Brings a typed service date into the form MSP stores. A text that is no date, or that leaves open which
     * part is the day, is not guessed at.
     *
     * @param typed a date such as 20260105, 2026-01-05, 2026/1/5 or 2026.1.5
     * @return the yyyyMMdd date, or null when the text does not name one certain day
     */
    public static String typedOrNull(String typed) {
        if (typed == null) {
            return null;
        }
        Matcher parts = TYPED_DATE.matcher(typed.trim());
        return compactOrNull(parts.matches()
                ? parts.group(1) + "-" + StringUtils.leftPad(parts.group(3), 2, '0')
                        + "-" + StringUtils.leftPad(parts.group(4), 2, '0')
                : typed);
    }

    /**
     * Brings the service date of a stored bill into the standard form. Bills corrected in earlier versions hold
     * the date as it was typed, and the column kept its first eight characters.
     *
     * @param stored the text in the service date column
     * @return the yyyyMMdd date, or null when it is not certain which day was typed
     */
    public static String storedOrNull(String stored) {
        if (stored == null) {
            return null;
        }
        String trimmed = stored.trim();
        return CUT_DAY.matcher(trimmed).matches() ? null : typedOrNull(trimmed);
    }

    /**
     * The day a report prints for a stored service date: the one under which {@link #serviceDateCondition} finds
     * the bill. Both have to read a text in the same way, so change them together.
     *
     * @param stored the text in the service date column
     * @param invoiceDate the date of the invoice as yyyy-MM-dd, or null
     * @return the yyyyMMdd date, or the stored text when it names no certain day
     */
    public static String reportDay(String stored, String invoiceDate) {
        if (StringUtils.isBlank(stored)) {
            return stored;
        }
        String text = stored.trim();
        if (invoiceDate != null
                && normalizeDatePrefix(invoiceDate).startsWith(normalizeDatePrefix(text))) {
            return invoiceDate.replace("-", "");
        }
        String day = typedOrNull(text);
        if (day == null) {
            // MariaDB reads a year of two digits as 1970 to 2069.
            day = typedOrNull((text.compareTo("70") < 0 ? "20" : "19") + text);
        }
        return day == null ? stored : day;
    }

    private static String normalizeDatePrefix(String value) {
        return value.replace('-', '/').replace('.', '/').replace("/0", "/");
    }

    /**
     * The date for a report template, which formats it for its column.
     *
     * @param compact a yyyyMMdd date
     * @return the date, or null for a blank cell when the text is no real day, such as 00000000 or 20260230
     */
    public static Date dateOrNull(String compact) {
        LocalDate date = parseOrNull(compact);
        return date == null ? null : java.sql.Date.valueOf(date);
    }

    /**
     * The service date condition of a bill query. The column holds text: compact dates sort by day, so a plain
     * range finds them through the index. Bills corrected in earlier versions can hold the date as it was typed,
     * such as 2026/1/5 or 260105, which sorts elsewhere. Small extra ranges fetch those, and TO_DAYS decides on
     * the fetched rows only. It also drops impossible dates such as 20260230. The column cut 2026/01/05 to
     * 2026/01/, but the same save gave the invoice the whole date.
     *
     * @param column the service date column, never request text
     * @param invoiceDate the date column of the invoice, never request text
     * @param start the first bound, or blank for none
     * @param end the last bound, or blank for none
     * @param inclusive whether the bounds belong to the period
     * @param bind stores a value and returns its placeholder, called in the order of the placeholders
     * @return the condition with a leading "and", or an empty string without bounds
     */
    public static String serviceDateCondition(String column, String invoiceDate, String start, String end,
                                              boolean inclusive, UnaryOperator<String> bind) {
        if (StringUtils.isAllBlank(start, end)) {
            return "";
        }
        LocalDate from = Objects.requireNonNullElse(parseOrNull(start), LocalDate.of(1, 1, 1));
        LocalDate to = Objects.requireNonNullElse(parseOrNull(end), LocalDate.of(9999, 12, 31));
        String first = from.format(DateTimeFormatter.BASIC_ISO_DATE);
        String last = to.format(DateTimeFormatter.BASIC_ISO_DATE);
        String year = first.substring(0, 4);
        StringBuilder sql = new StringBuilder(" and ((").append(column).append(" >= ").append(bind.apply(first))
                .append(" and ").append(column).append(" <= ").append(bind.apply(last)).append(")")
                // Each separator sorts before the digits, so 2026/1/5 stands before 20260101.
                .append(textRange(column, year, year + "0", bind))
                .append(shortYears(column, Math.max(from.getYear(), 1970), Math.min(to.getYear(), 1999), bind))
                .append(shortYears(column, Math.max(from.getYear(), 2000), Math.min(to.getYear(), 2069), bind))
                .append(")");
        String day = "to_days(" + wholeDate(column, invoiceDate) + ")";
        String equal = inclusive ? "=" : "";
        if (StringUtils.isNotBlank(start)) {
            String bound = Objects.toString(compactOrNull(start), start.trim());
            sql.append(" and ").append(day).append(" >").append(equal)
                    .append(" to_days(").append(bind.apply(bound)).append(")");
        }
        if (StringUtils.isNotBlank(end)) {
            String bound = Objects.toString(compactOrNull(end), end.trim());
            sql.append(" and ").append(day).append(" <").append(equal)
                    .append(" to_days(").append(bind.apply(bound)).append(")");
        }
        return sql.append(" ").toString();
    }

    /**
     * The bills with a year of two digits, such as 26/1/5 and 260105. MariaDB reads those years as 1970 to 2069.
     * The digits that follow are a month, so none of them sorts from 13 on.
     */
    private static String shortYears(String column, int first, int last, UnaryOperator<String> bind) {
        return first > last ? "" : textRange(column, String.valueOf(first).substring(2),
                String.valueOf(last).substring(2) + "13", bind);
    }

    /** The date of the invoice where the stored text is its beginning, with or without zeros. The text otherwise. */
    private static String wholeDate(String column, String invoiceDate) {
        String normalizedInvoice = "replace(replace(replace(" + invoiceDate + ", '-', '/'), '.', '/'), '/0', '/')";
        String normalizedColumn = "replace(replace(replace(trim(" + column + "), '-', '/'), '.', '/'), '/0', '/')";
        return "case when trim(" + column + ") <> '' and " + normalizedInvoice + " like concat("
                + normalizedColumn + ", '%') then replace(" + invoiceDate + ", '-', '') else " + column + " end";
    }

    private static String textRange(String column, String from, String before, UnaryOperator<String> bind) {
        return " or (" + column + " >= " + bind.apply(from) + " and " + column + " < " + bind.apply(before) + ")";
    }

    static LocalDate parseOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        try {
            LocalDate date = switch (value.length()) {
                case 8 -> LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE);
                case 10 -> LocalDate.parse(value);
                default -> null;
            };
            return date != null && date.getYear() > 0 ? date : null;
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }
}
