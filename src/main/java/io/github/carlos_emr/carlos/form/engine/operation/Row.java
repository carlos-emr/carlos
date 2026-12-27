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
package io.github.carlos_emr.carlos.form.engine.operation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.commons.text.WordUtils;

/** One result row. A missing or blank value gets no entry, so it can never be taken for an answer. */
final class Row {
    private static final Pattern BREAK = Pattern.compile("\\R");
    private static final DateTimeFormatter SECOND = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);
    private final Map<String, Object> values = new LinkedHashMap<>();

    Row put(String name, Object value) {
        if (value instanceof String text) return text(name, text);
        if (value != null) values.put(name, value);
        return this;
    }

    Row text(String name, String value) {
        var text = blankToNull(value);
        if (text != null) values.put(name, text);
        return this;
    }

    Row date(String name, Date value) {
        return put(name, day(value));
    }

    Row number(String name, Number value) {
        return put(name, value == null ? null : new BigDecimal(value.toString()));
    }

    Map<String, Object> map() {
        return Collections.unmodifiableMap(values);
    }

    static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    /** Text without line breaks, or null. {@code capitals} writes every word with a capital letter, as the consultation letter imports it. */
    static String oneLine(String text, boolean capitals) {
        var line = text == null ? null : blankToNull(BREAK.splitAsStream(text).map(String::strip).filter(part -> !part.isEmpty()).collect(Collectors.joining(" ")));
        return line == null || !capitals ? line : WordUtils.capitalizeFully(line);
    }

    /** Calendar day of a stored date. The database driver builds dates in the zone of the JVM, whatever the clinic zone is. */
    static LocalDate day(Date value) {
        if (value == null) return null;
        return value instanceof java.sql.Date day ? day.toLocalDate() : value.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    /** Time of day of a stored moment. The tables keep whole seconds. */
    static String time(Date value) {
        return value == null ? null : SECOND.format(value.toInstant().atZone(ZoneId.systemDefault()));
    }

    static Date stored(LocalDate day) {
        return day == null ? null : Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }
}
