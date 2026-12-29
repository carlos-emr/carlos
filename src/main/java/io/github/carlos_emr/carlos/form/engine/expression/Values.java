/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.expression;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Conversion between the values of the expression language and their text, for code that reads stored text or stores a
 * result. Every method answers null for null and for a text that is not such a value.
 */
public final class Values {
    private Values() { }

    /** Optional sign, digits, optional decimal point and digits, surrounding blanks. Keeps the decimals as written. */
    public static BigDecimal number(String text) {
        return text == null ? null : DecimalArithmetic.parse(trim(text));
    }

    /** @param order {@code year-first}, {@code day-first} or {@code month-first}, with {@code -} or {@code /} */
    public static LocalDate date(String text, String order) {
        return text == null ? null : CivilDates.parse(trim(text), order);
    }

    /** {@code true}, {@code 2026-01-31}, or a number in plain notation. */
    public static String text(Object value) {
        return switch (value) {
            case null -> null;
            case BigDecimal number -> number.toPlainString();
            default -> value.toString();
        };
    }

    /** Language whose month names {@code format} writes for a language tag: English for a language without names. */
    public static String monthLanguage(String tag) {
        var language = Locale.forLanguageTag(tag).getLanguage();
        return CivilDates.LANGUAGES.contains(language) ? language : CivilDates.LANGUAGES.getFirst();
    }

    /** @param pattern built from {@code yyyy yy MM M MMM MMMM dd d} and separators */
    public static String format(LocalDate date, String pattern, Locale locale) {
        return date == null ? null : CivilDates.format(date, pattern, locale);
    }

    /**
     * Whether a value answers a question. A text of blanks, tabs and line breaks does not: the earlier pages stored that for every
     * empty text box. This is for conditions, checks and paper. What is stored, compared, exported or shown as history stays as it is.
     */
    public static boolean isAnswer(Object value) {
        return value != null && !(value instanceof String text && trim(text).isEmpty());
    }

    /** Removes the same blanks as the browser, which counts no-break spaces and the byte order mark. */
    public static String trim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isBlank(text.charAt(start))) start++;
        while (end > start && isBlank(text.charAt(end - 1))) end--;
        return text.substring(start, end);
    }

    private static boolean isBlank(char c) {
        return c >= '\t' && c <= '\r' || c == ' ' || c == '\u00a0' || c == '\u1680' || c >= '\u2000' && c <= '\u200a'
                || c == '\u2028' || c == '\u2029' || c == '\u202f' || c == '\u205f' || c == '\u3000' || c == '\ufeff';
    }
}
