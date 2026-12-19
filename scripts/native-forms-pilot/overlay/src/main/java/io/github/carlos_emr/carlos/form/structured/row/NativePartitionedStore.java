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

import io.github.carlos_emr.carlos.form.structured.persistence.NativePartition;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Transaction-bound access to a fixed, verified wide table. An immutable archive and
 * an append-only header plus child tables expose the same ordered logical schema.
 * Names come exclusively from the compiled host profile. A missing record, metadata
 * mismatch, missing partition or missing ledger pin fails instead of returning a blank.
 *
 * @since 2026-12-19
 */
record NativePartitionedStore(Connection connection, Contract contract, String release) {
    record Column(String name, String type, boolean nullable) {}
    record Contract(NativePartition partition, String fingerprint, Map<String, Column> columns,
                    List<List<String>> insert, String projection) {
        Contract {
            columns = Collections.unmodifiableMap(new LinkedHashMap<>(columns));
            insert = insert.stream().map(List::copyOf).toList();
        }
        static Contract load(NativePartition partition, String resource, String fingerprint) {
            try (var stream = NativePartitionedStore.class.getResourceAsStream(resource)) {
                if (stream == null) throw new StorageUnavailable();
                var bytes = stream.readNBytes(128 * 1024);
                if (stream.read() != -1 || !HexFormat.of().formatHex(
                        MessageDigest.getInstance("SHA-256").digest(bytes)).equals(fingerprint)) throw new StorageUnavailable();
                var columns = new LinkedHashMap<String, Column>();
                var insert = new ArrayList<List<String>>();
                for (int i = 0; i < partition.tables().size(); i++) {
                    var group = new ArrayList<String>();
                    if (i != 0) group.add("ID");
                    insert.add(group);
                }
                for (String row : new String(bytes, StandardCharsets.UTF_8).lines().toList()) {
                    if (row.startsWith("#")) continue;
                    String[] fields = row.split("\t");
                    if (fields.length != 3 || !fields[0].matches("[A-Za-z][A-Za-z0-9_]{0,63}")
                            || !Set.of("YES", "NO").contains(fields[2])) throw new StorageUnavailable();
                    String name = fields[0];
                    var column = new Column(name, fields[1], "YES".equals(fields[2]));
                    if (columns.put(name, column) != null) throw new StorageUnavailable();
                    int part = name.matches("p[1-9]_.*") ? name.charAt(1) - '0' : 0;
                    if (!"ID".equals(name)) insert.get(part).add(name);
                }
                String projection = columns.keySet().stream()
                        .map(key -> "CAST(" + quote(key) + " AS CHAR CHARACTER SET utf8mb4)")
                        .collect(Collectors.joining(","));
                return new Contract(partition, fingerprint, columns, insert, projection);
            } catch (IOException | NoSuchAlgorithmException error) {
                throw new StorageUnavailable();
            }
        }
    }

    record Source(Map<String, String> raw, boolean oscar) {
        Source { raw = Collections.unmodifiableMap(new LinkedHashMap<>(raw)); }
        @Override public String toString() { return "PartitionedSource[redacted]"; }
    }

    private static String quote(String key) { return "\u0060" + key + "\u0060"; }

    private static final String PROFILE = """
            SELECT p.schema_sha256,p.archive_max,p.archive_rows
              FROM native_form_partition_profile p JOIN information_schema.VIEWS v
              ON v.TABLE_SCHEMA=DATABASE() AND v.TABLE_NAME=p.logical_name
             WHERE p.logical_name=? AND p.phase='READY' AND v.SECURITY_TYPE='INVOKER'
               AND v.IS_UPDATABLE='NO' AND p.projection_sha256=SHA2(v.VIEW_DEFINITION,256)
            """;
    private static final String COLUMNS = """
            SELECT c.COLUMN_NAME,c.COLUMN_TYPE,c.IS_NULLABLE,c.COLUMN_KEY,c.EXTRA,c.CHARACTER_SET_NAME
              FROM information_schema.COLUMNS c JOIN information_schema.TABLES t
                ON c.TABLE_SCHEMA=t.TABLE_SCHEMA AND c.TABLE_NAME=t.TABLE_NAME
             WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=? AND t.TABLE_TYPE='BASE TABLE'
               AND t.ENGINE=? ORDER BY c.ORDINAL_POSITION
            """;

    private void verifyColumns(String table, List<String> names, boolean archive, boolean generated) throws SQLException {
        try (var query = connection.prepareStatement(COLUMNS)) {
            query.setString(1, table);
            query.setString(2, archive ? "Aria" : "InnoDB");
            try (var rows = query.executeQuery()) {
                for (String key : names) {
                    if (!rows.next()) throw new StorageUnavailable();
                    var c = contract.columns.get(key);
                    boolean primary = "ID".equals(key);
                    String extra = Objects.toString(rows.getString(5), "");
                    String charset = rows.getString(6);
                    if (!key.equals(rows.getString(1)) || !c.type.equals(rows.getString(2))
                            || c.nullable != "YES".equals(rows.getString(3))
                            || primary != "PRI".equals(rows.getString(4))
                            || primary && generated != extra.contains("auto_increment")
                            || extra.contains("GENERATED") || charset != null && !"utf8mb4".equals(charset))
                        throw new StorageUnavailable();
                }
                if (rows.next()) throw new StorageUnavailable();
            }
        }
    }

    int verify() throws SQLException {
        if (connection.getAutoCommit() || !"MariaDB".equals(connection.getMetaData().getDatabaseProductName()))
            throw new StorageUnavailable();
        var partition = contract.partition;
        int high;
        long count;
        try (var query = connection.prepareStatement(PROFILE)) {
            query.setString(1, partition.projection());
            try (var rows = query.executeQuery()) {
                if (!rows.next() || !contract.fingerprint.equals(rows.getString(1))) throw new StorageUnavailable();
                high = rows.getInt(2);
                count = rows.getLong(3);
                if (high < 0 || count < 0 || rows.next()) throw new StorageUnavailable();
            }
        }
        verifyColumns(partition.archive(), List.copyOf(contract.columns.keySet()), true, true);
        var expected = new HashSet<String>();
        expected.add(partition.archive() + "_insert");
        for (String table : partition.tables()) {
            int i = partition.tables().indexOf(table);
            var names = new ArrayList<>(contract.insert.get(i));
            if (i == 0) names.addFirst("ID");
            verifyColumns(table, names, false, i == 0);
        }
        for (String table : List.of(partition.archive(), partition.tables().getFirst())) {
            expected.add(table + "_update");
            expected.add(table + "_delete");
        }
        for (String table : partition.tables()) {
            expected.add(table + "_update");
            expected.add(table + "_delete");
        }
        try (var query = connection.prepareStatement("""
                SELECT EVENT_OBJECT_TABLE, LOWER(EVENT_MANIPULATION) FROM information_schema.TRIGGERS
                 WHERE TRIGGER_SCHEMA=DATABASE() AND ACTION_TIMING='BEFORE'
                   AND ACTION_STATEMENT LIKE 'SIGNAL SQLSTATE %Immutable form revision%'
                """); var rows = query.executeQuery()) {
            while (rows.next()) expected.remove(rows.getString(1) + "_" + rows.getString(2));
            if (!expected.isEmpty()) throw new StorageUnavailable();
        }
        try (var query = connection.createStatement();
             var rows = query.executeQuery("SELECT COUNT(*),COALESCE(MAX(ID),0) FROM " + partition.archive())) {
            if (!rows.next() || rows.getLong(1) != count || rows.getInt(2) != high) throw new StorageUnavailable();
        }
        return high;
    }

    int latest(int patient, boolean lock, int high) throws SQLException {
        var shape = contract.partition;
        var root = shape.tables().getFirst();
        if (lock) {
            try (var query = connection.prepareStatement("SELECT demographic_no FROM demographic WHERE demographic_no=? FOR UPDATE")) {
                query.setInt(1, patient);
                try (var rows = query.executeQuery()) {
                    if (!rows.next() || rows.getInt(1) != patient || rows.next()) throw new SecurityException("Unknown chart");
                }
            }
        }
        // Current reads on the header detect concurrent appends even with REPEATABLE READ.
        int latest = 0;
        try (var query = connection.prepareStatement("SELECT ID FROM " + root
                + " WHERE demographic_no=? ORDER BY ID DESC LIMIT 1" + (lock ? " FOR UPDATE" : ""))) {
            query.setInt(1, patient);
            try (var rows = query.executeQuery()) {
                if (rows.next()) {
                    latest = rows.getInt(1);
                    if (latest <= high) throw new StorageUnavailable();
                }
            }
        }
        String coverage = "SELECT COALESCE(MAX(v.ID),0),COUNT(*),COUNT(l.record_id),"
                + "(SELECT COUNT(*) FROM " + root + " WHERE demographic_no=?),"
                + "(SELECT COUNT(*) FROM " + shape.archive() + " WHERE demographic_no=?)"
                + " FROM " + shape.projection() + " v LEFT JOIN native_form_ledger l"
                + " ON v.ID=l.record_id AND v.demographic_no=l.demographic_no AND l.native_table=?"
                + " AND l.manifest_sha256=UNHEX(?) WHERE v.demographic_no=?";
        try (var query = connection.prepareStatement(coverage)) {
            query.setInt(1, patient);
            query.setInt(2, patient);
            query.setString(3, shape.projection());
            query.setString(4, release);
            query.setInt(5, patient);
            try (var rows = query.executeQuery()) {
                if (!rows.next() || rows.getLong(2) != rows.getLong(3)
                        || rows.getLong(2) != rows.getLong(4) + rows.getLong(5)) throw new StorageUnavailable();
                int visible = rows.getInt(1);
                if (latest > 0 && visible != latest) throw new java.util.ConcurrentModificationException("Chart changed");
                return visible;
            }
        }
    }

    Source read(int patient, int id, int high) throws SQLException {
        var raw = readPhysical(patient, id);
        try (var query = connection.prepareStatement("""
                SELECT origin FROM native_form_ledger
                 WHERE native_table=? AND demographic_no=? AND record_id=? AND manifest_sha256=UNHEX(?)
                """)) {
            query.setString(1, contract.partition.projection());
            query.setInt(2, patient);
            query.setInt(3, id);
            query.setString(4, release);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new StorageUnavailable();
                String origin = rows.getString(1);
                if (rows.next() || (id > high ? !"MOUNTED".equals(origin) : !Set.of("OSCAR19", "CARLOS").contains(origin)))
                    throw new StorageUnavailable();
                return new Source(raw, "OSCAR19".equals(origin));
            }
        }
    }

    private Map<String, String> readPhysical(int patient, int id) throws SQLException {
        try (var query = connection.prepareStatement("SELECT " + contract.projection + " FROM "
                + contract.partition.projection() + " WHERE demographic_no=? AND ID=?")) {
            query.setInt(1, patient);
            query.setInt(2, id);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new SecurityException("Unavailable clinical revision");
                var raw = new LinkedHashMap<String, String>();
                int i = 0;
                for (String key : contract.columns.keySet()) raw.put(key, rows.getString(++i));
                if (rows.next() || !Integer.toString(patient).equals(raw.get("demographic_no"))
                        || !Integer.toString(id).equals(raw.get("ID"))) throw new StorageUnavailable();
                return raw;
            }
        }
    }

    /** Caller supplies the Spring ledger transaction and already holds this patient's write lock. */
    int append(int patient, int floor, Map<String, String> candidate) throws SQLException {
        if (connection.getAutoCommit() || connection.isReadOnly() || !candidate.keySet().equals(contract.columns.keySet())
                || !Integer.toString(patient).equals(candidate.get("demographic_no"))) throw new StorageUnavailable();
        var values = new HashMap<>(candidate);
        try (var statement = connection.createStatement(); var rows = statement.executeQuery("SELECT CAST(CURRENT_TIMESTAMP AS CHAR)")) {
            if (!rows.next()) throw new StorageUnavailable();
            values.put("formEdited", rows.getString(1));
        }
        int id = 0;
        for (int part = 0; part < contract.insert.size(); ++part) {
            var names = contract.insert.get(part);
            String fields = names.stream().map(NativePartitionedStore::quote).collect(Collectors.joining(","));
            String sql = "INSERT INTO " + contract.partition.tables().get(part) + " (" + fields
                    + ") VALUES (" + "?,".repeat(names.size() - 1) + "?)";
            try (var insert = connection.prepareStatement(sql, part == 0 ? Statement.RETURN_GENERATED_KEYS : Statement.NO_GENERATED_KEYS)) {
                int index = 0;
                for (String name : names) insert.setString(++index, values.get(name));
                if (insert.executeUpdate() != 1 || insert.getWarnings() != null) throw new StorageUnavailable();
                if (part == 0) try (var keys = insert.getGeneratedKeys()) {
                    if (!keys.next()) throw new StorageUnavailable();
                    id = keys.getInt(1);
                    if (id <= floor || keys.next()) throw new StorageUnavailable();
                    values.put("ID", Integer.toString(id));
                }
            }
        }
        if (id <= 0 || !readPhysical(patient, id).equals(values)) throw new StorageUnavailable();
        return id;
    }
}
