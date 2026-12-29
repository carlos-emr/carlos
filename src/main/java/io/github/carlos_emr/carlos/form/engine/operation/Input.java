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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Typed access to the checked inputs of one call. Blank text counts as missing. */
record Input(Map<String, Object> values) {
    String text(String name) {
        return Row.blankToNull((String) values.get(name));
    }

    /** The text of an input that every call must have. {@link Contract#check} has already refused a call without it. */
    String needed(String name) throws OperationFailure {
        return present(name, text(name));
    }

    LocalDate date(String name) {
        return (LocalDate) values.get(name);
    }

    LocalDate neededDate(String name) throws OperationFailure {
        return present(name, date(name));
    }

    private static <T> T present(String name, T value) throws OperationFailure {
        if (value == null) throw OperationFailure.unanswered(name);
        return value;
    }

    boolean flag(String name, boolean absent) {
        return values.get(name) instanceof Boolean value ? value : absent;
    }

    /** Every entry, including missing ones, so that lists of several questions stay aligned. */
    @SuppressWarnings("unchecked")
    List<String> column(String name) {
        return values.get(name) instanceof List<?> list ? (List<String>) list : List.of();
    }

    /** Distinct entries that are not blank, in the given order. */
    List<String> texts(String name) {
        return column(name).stream().map(Row::blankToNull).filter(Objects::nonNull).distinct().toList();
    }

    /** Values under {@code prefix.} by their suffix, without empty ones. */
    Map<String, String> group(String prefix) {
        var group = new TreeMap<String, String>();
        values.forEach((name, value) -> {
            var text = name.startsWith(prefix + ".") ? Row.blankToNull((String) value) : null;
            if (text != null) group.put(name.substring(prefix.length() + 1), text);
        });
        return group;
    }

    /** A whole number within the limits, or {@code absent} when it is not given. */
    int whole(String name, int least, int most, int absent) throws OperationFailure {
        var value = (BigDecimal) values.get(name);
        if (value == null) return absent;
        if (value.stripTrailingZeros().scale() > 0 || value.compareTo(BigDecimal.valueOf(least)) < 0
                || value.compareTo(BigDecimal.valueOf(most)) > 0) {
            throw new OperationFailure("number");
        }
        return value.intValueExact();
    }

    /** One of the listed words of the package. */
    String word(String name, String absent, String... allowed) {
        return text(name) == null ? absent : choice(name, allowed);
    }

    /** The same for an input that every call must have. */
    String choice(String name, String... allowed) {
        var value = text(name);
        if (value == null || !List.of(allowed).contains(value)) throw new IllegalArgumentException("Unknown value for " + name);
        return value;
    }
}
