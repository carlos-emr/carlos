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
package io.github.carlos_emr.carlos.form.engine.store;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One relation as the database describes it now. It is the only place where the name of a table or column becomes SQL
 * text, and every such name comes from {@code information_schema}, never from a package.
 *
 * @param transactional an InnoDB base table; anything else can be read but not written
 */
record LiveTable(String name, boolean transactional, Map<String, Column> columns) {

    LiveTable {
        columns = Collections.unmodifiableMap(new LinkedHashMap<>(columns));
    }

    enum Kind { TEXT, BINARY, INTEGER, DECIMAL, FLOAT, DATE, DATETIME, TIME, OTHER }

    /**
     * @param type data type without its length, lower case
     * @param characters greatest number of characters of a text column, 0 when unlimited or not text
     * @param bytes greatest number of bytes of a text or binary column
     * @param precision digits, or fractional seconds for a time
     * @param scale fractional digits, -1 when the column has no fixed scale
     * @param defaultValue its default as SQL, null when it has none
     */
    record Column(String name, String type, boolean unsigned, boolean nullable, String defaultValue, boolean automatic, boolean generated,
                  String charset, long characters, long bytes, int precision, int scale) {
        /** @param isKnown false for an expression, whose value only the database can give */
        record Initial(boolean isKnown, String text) { }

        /** What a new row gets in this column when no value is given. */
        Initial initial() {
            if (!defaulted()) return new Initial(true, null);
            if (AnswerText.isDecimal(defaultValue)) return new Initial(true, defaultValue);
            boolean literal = defaultValue.length() > 1 && defaultValue.startsWith("'") && defaultValue.endsWith("'") && defaultValue.indexOf('\\') < 0;
            return literal ? new Initial(true, defaultValue.substring(1, defaultValue.length() - 1).replace("''", "'")) : new Initial(false, null);
        }

        boolean defaulted() {
            return defaultValue != null && !defaultValue.equals("NULL");
        }

        Kind kind() {
            return switch (type) {
                case "char", "varchar", "tinytext", "text", "mediumtext", "longtext", "enum", "set" -> Kind.TEXT;
                case "binary", "varbinary", "tinyblob", "blob", "mediumblob", "longblob" -> Kind.BINARY;
                case "tinyint", "smallint", "mediumint", "int", "bigint", "bit", "year" -> Kind.INTEGER;
                case "decimal" -> Kind.DECIMAL;
                case "float", "double" -> Kind.FLOAT;
                case "date" -> Kind.DATE;
                case "datetime", "timestamp" -> Kind.DATETIME;
                case "time" -> Kind.TIME;
                default -> Kind.OTHER;
            };
        }

        String quoted() {
            return quote(name);
        }

        /** Exact text of the value: no driver conversion of zero dates or tinyint(1), bytes as hexadecimal digits. */
        String text() {
            return switch (kind()) {
                case TEXT -> quoted();
                case BINARY -> "HEX(" + quoted() + ")";
                case FLOAT -> "CAST(CAST(" + quoted() + " AS DOUBLE) AS CHAR)";
                default -> type.equals("bit") ? "CAST(" + quoted() + "+0 AS CHAR)" : "CAST(" + quoted() + " AS CHAR)";
            };
        }

        /** Text of a value that {@link #text} has read. A FLOAT has the shortest number that means the same stored value, not its binary expansion. */
        String exact(String read) {
            return read == null || !type.equals("float") ? read : new BigDecimal(Float.toString(Float.parseFloat(read))).stripTrailingZeros().toPlainString();
        }

        /** Null-safe equality of the stored bytes of this column in two rows of the same table. */
        String same(String one, String other) {
            String left = one + "." + quoted();
            String right = other + "." + quoted();
            return kind() == Kind.TEXT || kind() == Kind.BINARY ? "CAST(" + left + " AS BINARY) <=> CAST(" + right + " AS BINARY)" : left + " <=> " + right;
        }

        /** Exact comparison with one bound text, without the collation's case and accent folding or blank padding. */
        String is() {
            return kind() == Kind.TEXT ? "(" + quoted() + " = ? AND CAST(CONVERT(" + quoted() + " USING utf8mb4) AS BINARY) = CAST(CONVERT(? USING utf8mb4) AS BINARY))"
                    : "(" + quoted() + " = ?)";
        }

        List<Object> isValues(String value) {
            return kind() == Kind.TEXT ? List.of(value, value) : List.of(value);
        }

        boolean holds(BigInteger value) {
            int bits = switch (type) {
                case "tinyint" -> 8;
                case "smallint" -> 16;
                case "mediumint" -> 24;
                case "int" -> 32;
                default -> 64;
            };
            BigInteger limit = BigInteger.ONE.shiftLeft(unsigned ? bits : bits - 1);
            return value.compareTo(limit) < 0 && value.compareTo(unsigned ? BigInteger.ZERO : limit.negate()) >= 0;
        }

        /** Whether a statement may give it a value. */
        boolean writable() {
            return !automatic && !generated;
        }
    }

    String quoted() {
        return quote(name);
    }

    List<Column> writable() {
        return columns.values().stream().filter(Column::writable).toList();
    }

    String selectList() {
        return String.join(",", columns.values().stream().map(Column::text).toList());
    }

    private static String quote(String identifier) {
        return "`" + identifier.replace("`", "``") + "`";
    }

    static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
