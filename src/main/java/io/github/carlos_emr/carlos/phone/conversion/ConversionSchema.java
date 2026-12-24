/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Resolve physical table names, storage limits and automatic stamps on this connection. */
final class ConversionSchema {
    private final Map<String, Table> tables = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    record Column(String name, long characters, long bytes, String charset) {
        boolean fits(String text) {
            if (text == null) {
                return true;
            }
            if (text.codePointCount(0, text.length()) > characters || charset == null) {
                return false;
            }
            Charset encoding = switch (charset) {
                case "utf8", "utf8mb3", "utf8mb4" -> StandardCharsets.UTF_8;
                case "latin1" -> Charset.forName("windows-1252");
                case "ascii" -> StandardCharsets.US_ASCII;
                default -> Charset.forName(charset);
            };
            if (("utf8".equals(charset) || "utf8mb3".equals(charset))
                    && text.codePoints().anyMatch(Character::isSupplementaryCodePoint)) {
                return false;
            }
            return (encoding == StandardCharsets.UTF_8 || encoding.newEncoder().canEncode(text))
                    && text.getBytes(encoding).length <= bytes;
        }
    }

    record Table(String from, String engine, Map<String, Column> columns, List<String> keys, List<String> stamps) {
        boolean has(String name) {
            return columns.containsKey(name);
        }

        String column(String name) {
            return quote(columns.get(name).name);
        }

        String pk() {
            return column(keys.getFirst());
        }

        String holdStamps() {
            StringBuilder sql = new StringBuilder();
            for (String stamp : stamps) {
                sql.append(',').append(column(stamp)).append('=').append(column(stamp));
            }
            return sql.toString();
        }
    }

    Table table(String name) {
        return tables.get(name);
    }

    static ConversionSchema read(Connection db, String schema) throws SQLException {
        String prefix = schema == null ? "" : quote(schema) + ".";
        var catalogue = new ConversionSchema();
        try (var query = db.prepareStatement("""
                SELECT c.TABLE_NAME,c.COLUMN_NAME,c.CHARACTER_MAXIMUM_LENGTH,c.CHARACTER_OCTET_LENGTH,
                       c.CHARACTER_SET_NAME,c.COLUMN_KEY,c.EXTRA,t.ENGINE
                FROM information_schema.COLUMNS c JOIN information_schema.TABLES t
                ON c.TABLE_SCHEMA=t.TABLE_SCHEMA AND CAST(c.TABLE_NAME AS BINARY)=CAST(t.TABLE_NAME AS BINARY)
                WHERE c.TABLE_SCHEMA=COALESCE(?,DATABASE())
                  AND t.TABLE_TYPE='BASE TABLE'
                """)) {
            query.setString(1, schema);
            try (var result = query.executeQuery()) {
                while (result.next()) {
                    String name = result.getString(1);
                    String physical = prefix + quote(name);
                    var table = catalogue.table(name);
                    if (table == null) {
                        table = new Table(physical, result.getString(8), new TreeMap<>(String.CASE_INSENSITIVE_ORDER),
                                new ArrayList<>(), new ArrayList<>());
                        catalogue.tables.put(name, table);
                    } else if (!table.from.equals(physical)) {
                        throw new SQLException("Ambiguous table spelling in conversion schema");
                    }
                    String field = result.getString(2);
                    table.columns.put(field, new Column(field, result.getLong(3), result.getLong(4), result.getString(5)));
                    if ("PRI".equals(result.getString(6))) {
                        table.keys.add(field);
                    }
                    if (result.getString(7).toLowerCase(java.util.Locale.ROOT).contains("on update")) {
                        table.stamps.add(field);
                    }
                }
            }
        }
        return catalogue;
    }

    private static String quote(String name) {
        return "`" + name.replace("`", "``") + "`";
    }
}
