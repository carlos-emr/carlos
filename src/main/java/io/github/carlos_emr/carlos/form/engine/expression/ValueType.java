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
package io.github.carlos_emr.carlos.form.engine.expression;

/**
 * Type of an expression. Values are {@link String}, {@link java.math.BigDecimal}, {@link Boolean},
 * {@link java.time.LocalDate}, an unmodifiable {@link java.util.List} of one of these (missing entries are {@code null}),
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
