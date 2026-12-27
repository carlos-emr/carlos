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
import java.util.List;
import java.util.Map;

/**
 * Type of an expression. Values are {@link String}, {@link BigDecimal}, {@link Boolean},
 * {@link LocalDate}, an unmodifiable {@link List} of one of these (missing entries are {@code null}),
 * or a list of {@code Map<String, Object>} for {@link #ROWS}. {@code null} always means missing.
 */
public enum ValueType {
    TEXT, DECIMAL, BOOLEAN, DATE, TEXTS, DECIMALS, BOOLEANS, DATES, ROWS,
    /** Literal {@code null}: compatible with every type. */
    MISSING;

    public boolean isList() {
        return ordinal() >= TEXTS.ordinal() && ordinal() <= ROWS.ordinal();
    }

    /** Type of one entry of a list of plain values. */
    public ValueType element() {
        return switch (this) {
            case TEXTS -> TEXT;
            case DECIMALS -> DECIMAL;
            case BOOLEANS -> BOOLEAN;
            case DATES -> DATE;
            default -> throw new IllegalStateException("Not a list of values");
        };
    }

    /** Whether a value that is not null has the Java type of this value type. */
    public boolean accepts(Object value) {
        return switch (this) {
            case TEXT -> value instanceof String;
            case DECIMAL -> value instanceof BigDecimal;
            case BOOLEAN -> value instanceof Boolean;
            case DATE -> value instanceof LocalDate;
            case TEXTS, DECIMALS, BOOLEANS, DATES -> value instanceof List<?> list
                    && list.stream().allMatch(entry -> entry == null || element().accepts(entry));
            case ROWS -> value instanceof List<?> list && list.stream().allMatch(Map.class::isInstance);
            case MISSING -> false;
        };
    }

    public ValueType list() {
        return switch (this) {
            case TEXT -> TEXTS;
            case DECIMAL -> DECIMALS;
            case BOOLEAN -> BOOLEANS;
            case DATE -> DATES;
            default -> throw new IllegalStateException("Not a plain value");
        };
    }
}
