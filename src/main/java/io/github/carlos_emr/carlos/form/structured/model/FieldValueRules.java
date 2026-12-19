/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.model;

import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Semantics;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.regex.Pattern;

/** Evaluate declared scalar rules without consulting or changing the rendered controls. */
public final class FieldValueRules {
    private static final Pattern LOCAL = Pattern.compile("[0-9]{1,2}/[0-9]{1,2}/[0-9]{4}");
    private static final Pattern YEAR_FIRST = Pattern.compile("[0-9]{4}/[0-9]{1,2}/[0-9]{1,2}");
    private static final DateTimeFormatter YEAR_FIRST_DATE = DateTimeFormatter.ofPattern("uuuu/M/d", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern ISO = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
    private static final Pattern NUMBER = Pattern.compile("[+-]?(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)");
    private static final Pattern FIXED = Pattern.compile("[0-9]+[.][0-9]+");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private FieldValueRules() {}

    public static boolean valid(Field field, String value) {
        if (field.kind().flag()) throw new IllegalArgumentException("Expected a scalar field");
        var semantics = field.semantics();
        if (value == null) return !semantics.required();
        if (field.kind() == Kind.SELECT) return field.optionValues().contains(value);
        if (value.isEmpty()) return !semantics.required();
        if (semantics.maxLength() > 0 && value.length() > semantics.maxLength()) return false;
        return switch (semantics.valueType()) {
            case PLAIN -> !semantics.required() || hasText(value);
            case DATE -> date(semantics, value);
            case DECIMAL -> decimal(semantics, value);
        };
    }

    public static boolean decimal(Semantics semantics, String value) {
        if (value == null) return false;
        if (semantics.integerDigits() == 0) return number(value);
        int separator = value.indexOf('.');
        return separator > 0 && separator <= semantics.integerDigits()
                && value.length() - separator - 1 == semantics.scale()
                && FIXED.matcher(value).matches();
    }

    /** Use the same whitespace set as JavaScript String.trim(), including non-breaking spaces. */
    private static boolean whitespace(int c) {
        return Character.isSpaceChar(c) || (c >= 9 && c <= 13) || c == 0xfeff;
    }

    public static boolean hasText(String value) {
        return value != null && value.codePoints().anyMatch(c -> !whitespace(c));
    }

    public static boolean number(String value) {
        if (value == null) return false;
        int start = 0, end = value.length();
        while (start < end && whitespace(value.charAt(start))) start++;
        while (end > start && whitespace(value.charAt(end - 1))) end--;
        String number = value.substring(start, end);
        return NUMBER.matcher(number).matches() && Double.isFinite(Double.parseDouble(number));
    }

    public static boolean date(String value) {
        return date(Semantics.PLAIN, value);
    }

    public static boolean date(Semantics semantics, String value) {
        if (value == null) return false;
        try {
            LocalDate parsed;
            if (semantics.dateOrder() == FormBindings.DateOrder.YEAR_FIRST) {
                if (!YEAR_FIRST.matcher(value).matches()) return false;
                parsed = LocalDate.parse(value, YEAR_FIRST_DATE);
            } else if (LOCAL.matcher(value).matches()) {
                parsed = LocalDate.parse(value, DATE);
            } else if (ISO.matcher(value).matches()) {
                parsed = LocalDate.parse(value);
            } else {
                return false;
            }
            return parsed.getYear() >= semantics.minYear() && parsed.getYear() <= semantics.maxYear();
        } catch (DateTimeParseException _) {
            // The parser's own message contains submitted data.
        }
        return false;
    }
}
