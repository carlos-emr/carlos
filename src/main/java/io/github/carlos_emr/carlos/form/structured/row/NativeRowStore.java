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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.form.NativeFormArchive;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import javax.xml.parsers.ParserConfigurationException;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.stream.Collectors;

/** One connection owned by the host ledger transaction. Every physical identifier comes from NativeRowForm. */
record NativeRowStore(Connection connection, Schema form) {
    /** SQL identifiers always come from compiled column contracts. Preserve physical column order. */
    record Schema(String table, String primary, Map<String, NativeRowForm.Column> columns,
                  java.util.List<NativeRowForm.Column> insert) {
        Schema {
            columns = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(columns));
            insert = java.util.List.copyOf(insert);
        }
    }

    NativeRowStore(Connection connection, NativeRowForm form) {
        this(connection, new Schema(form.table, form.primary, form.columns, form.insert));
    }

    private static final String INSPECT = """
            SELECT c.COLUMN_NAME, c.COLUMN_TYPE, c.IS_NULLABLE, c.COLUMN_KEY, c.EXTRA, c.CHARACTER_SET_NAME
            FROM information_schema.COLUMNS c JOIN information_schema.TABLES t
            ON t.TABLE_SCHEMA = c.TABLE_SCHEMA AND t.TABLE_NAME = c.TABLE_NAME
            WHERE c.TABLE_SCHEMA = DATABASE() AND c.TABLE_NAME = ?
              AND t.TABLE_TYPE = 'BASE TABLE' AND t.ENGINE = 'InnoDB'
            """;

    void verify() throws SQLException {
        if (connection.getAutoCommit()) throw new IllegalStateException("Native transaction required");
        var remaining = new HashSet<>(form.columns.keySet());
        String database = connection.getMetaData().getDatabaseProductName();
        if ("H2".equals(database)) {
            // Embedded transactional integration fixtures use H2's normalized SQL type names.
            try (var query = connection.prepareStatement("SELECT * FROM " + form.table + " WHERE 1=0");
                 var rows = query.executeQuery()) {
                var columns = rows.getMetaData();
                for (int i = 1; i <= columns.getColumnCount(); i++) {
                    String name = columns.getColumnName(i);
                    if (!remaining.removeIf(key -> key.equalsIgnoreCase(name))) throw new StorageUnavailable();
                }
            }
        } else {
            if (!"MariaDB".equals(database) && !"MySQL".equals(database)) throw new StorageUnavailable();
            try (var query = connection.prepareStatement(INSPECT)) {
                query.setString(1, form.table);
                try (var rows = query.executeQuery()) {
                    while (rows.next()) {
                        String name = rows.getString(1);
                        var column = form.columns.get(name);
                        boolean primary = form.primary.equals(name);
                        String extra = rows.getString(5);
                        String charset = rows.getString(6);
                        if (!remaining.remove(name) || column == null
                                || !compatibleType(column.type(), rows.getString(2))
                                || column.nullable() != "YES".equals(rows.getString(3))
                                || primary != "PRI".equals(rows.getString(4))
                                || primary != extra.contains("auto_increment")
                                || extra.contains("GENERATED") && !extra.contains("DEFAULT_GENERATED")
                                || charset != null && !"utf8mb4".equals(charset)) throw new StorageUnavailable();
                    }
                }
            }
        }
        if (!remaining.isEmpty()) throw new StorageUnavailable();
    }

    static boolean compatibleType(String expected, String actual) {
        return expected.equals(actual)
                || expected.matches("(?:big)?int[(][0-9]+[)]") && expected.startsWith(actual + "(");
    }

    private static IllegalStateException incompatible() {
        return new IllegalStateException("Incomplete or incompatible native form storage");
    }

    int latest(int patient, boolean lock) throws SQLException {
        if (patient <= 0 || connection.getAutoCommit() || lock && connection.isReadOnly()) {
            throw new IllegalArgumentException("Invalid patient transaction");
        }
        // Use the ledger's lock order even for patients with no previous form.
        if (lock) {
            try (var query = connection.prepareStatement(
                    "SELECT demographic_no FROM demographic WHERE demographic_no=? FOR UPDATE")) {
                query.setInt(1, patient);
                try (var rows = query.executeQuery()) {
                    if (!rows.next() || rows.getInt(1) != patient || rows.next()) {
                        throw new SecurityException("Unavailable patient");
                    }
                }
            }
        }
        String sql = "SELECT " + form.primary + " FROM " + form.table + " WHERE demographic_no=? ORDER BY "
                + form.primary + " DESC LIMIT 1" + (lock ? " FOR UPDATE" : "");
        try (var query = connection.prepareStatement(sql)) {
            query.setInt(1, patient);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) return 0;
                int latest = rows.getInt(1);
                if (latest <= 0) throw incompatible();
                return latest;
            }
        }
    }

    Map<String, String> read(int patient, int source, boolean lock) throws SQLException {
        if (source <= 0 || patient <= 0) throw new IllegalArgumentException("Invalid native revision");
        // A driver can expose TINYINT(1) as boolean. Widening on read preserves noncanonical legacy values.
        String selected = form.columns.values().stream().map(c -> "tinyint(1)".equals(c.type())
                ? "CAST(" + c.quoted() + " AS DECIMAL(4,0))" : c.quoted()).collect(Collectors.joining(","));
        String sql = "SELECT " + selected + " FROM " + form.table + " WHERE demographic_no=? AND "
                + form.primary + "=?" + (lock ? " FOR UPDATE" : "");
        try (var query = connection.prepareStatement(sql)) {
            query.setInt(1, patient);
            query.setInt(2, source);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new SecurityException("Unavailable native revision");
                var raw = new HashMap<String, String>();
                int index = 1;
                for (var key : form.columns.keySet()) raw.put(key, rows.getString(index++));
                if (!Integer.toString(patient).equals(raw.get("demographic_no"))
                        || !Integer.toString(source).equals(raw.get(form.primary)) || rows.next()) throw incompatible();
                return raw;
            }
        }
    }

    private NativeFormArchive reserveArchive(int patient) throws SQLException {
        if (!NativeFormArchive.enabled()) return null;
        var now = NativeFormArchive.currentSecond();
        var occupied = new java.util.ArrayList<java.util.Date>();
        try (var query = connection.prepareStatement("SELECT formEdited FROM " + form.table
                + " WHERE demographic_no=? AND formEdited>=? FOR UPDATE")) {
            query.setInt(1, patient);
            query.setTimestamp(2, now);
            try (var rows = query.executeQuery()) {
                while (rows.next()) occupied.add(rows.getTimestamp(1));
            }
        }
        return NativeFormArchive.reserve(form.table, patient, now, occupied);
    }

    private void stageArchive(NativeFormArchive archive, int patient, int id) {
        // Snapshot the exact inserted JDBC row, preserving column order and legacy XML spelling.
        try (var query = connection.prepareStatement("SELECT * FROM " + form.table
                + " WHERE demographic_no=? AND " + form.primary + "=?")) {
            query.setInt(1, patient);
            query.setInt(2, id);
            try (var rows = query.executeQuery()) {
                var snapshot = JDBCUtil.toDocument(rows);
                if (snapshot.getElementsByTagName("Row").getLength() != 1) throw incompatible();
                archive.afterCommit(snapshot);
            }
        } catch (SQLException | ParserConfigurationException | RuntimeException failure) {
            MiscUtils.getLogger().error("Unable to stage native form XML ({}); continuing without XML copy",
                    failure.getClass().getSimpleName());
        }
    }

    int append(int patient, int latest, Map<String, String> candidate) throws SQLException {
        if (connection.getAutoCommit() || connection.isReadOnly() || patient <= 0 || latest < 0
                || !Integer.toString(patient).equals(candidate.get("demographic_no"))
                || !form.columns.keySet().equals(candidate.keySet())) throw incompatible();
        var archive = reserveArchive(patient);
        String columns = form.insert.stream().map(NativeRowForm.Column::quoted).collect(Collectors.joining(","));
        String sql = "INSERT INTO " + form.table + " (" + columns + ",formEdited) VALUES ("
                + "?,".repeat(form.insert.size()) + (archive == null ? "CURRENT_TIMESTAMP)" : "?)");
        int id;
        try (var query = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            int i = 1;
            for (var column : form.insert) {
                String value = candidate.get(column.name());
                if (value == null && !column.nullable()) throw incompatible();
                query.setString(i++, value);
            }
            if (archive != null) query.setTimestamp(i, archive.timestamp());
            if (query.executeUpdate() != 1) throw incompatible();
            try (var keys = query.getGeneratedKeys()) {
                if (!keys.next() || (id = keys.getInt(1)) <= latest || keys.next()) throw incompatible();
            }
        }
        // Executed before the receipt commits. This also catches permissive SQL mode truncation.
        var stored = read(patient, id, true);
        for (var column : form.insert) {
            String key = column.name();
            if (!java.util.Objects.equals(candidate.get(key), stored.get(key))) {
                throw new IllegalStateException("Native answer changed during storage");
            }
        }
        if (archive != null) stageArchive(archive, patient, id);
        return id;
    }
}
