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

import io.github.carlos_emr.carlos.commn.model.Demographic;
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

    record Source(Map<String, String> raw, boolean oscar, NativeWideArchive.Supplement supplement) {
        Source(Map<String, String> raw, boolean oscar) {
            this(raw, oscar, NativeWideArchive.Supplement.NONE);
        }
        Source {
            raw = Collections.unmodifiableMap(new LinkedHashMap<>(raw));
            Objects.requireNonNull(supplement);
        }
        @Override public String toString() { return "PartitionedSource[redacted]"; }
    }

    static String quote(String key) { return "\u0060" + key + "\u0060"; }

    private static final String PROFILE = """
            SELECT p.schema_sha256,p.archive_max,p.archive_rows
              FROM native_form_partition_profile p JOIN information_schema.VIEWS v
              ON v.TABLE_SCHEMA=DATABASE() AND v.TABLE_NAME=p.logical_name
             WHERE p.logical_name=? AND p.phase='READY' AND v.SECURITY_TYPE='INVOKER'
               AND v.IS_UPDATABLE='NO' AND p.projection_sha256=SHA2(v.VIEW_DEFINITION,256)
            """;
    private static final String COLUMNS = """
            SELECT c.COLUMN_NAME,c.COLUMN_TYPE,c.IS_NULLABLE,c.COLUMN_KEY,c.EXTRA,c.COLLATION_NAME
              FROM information_schema.COLUMNS c JOIN information_schema.TABLES t
                ON c.TABLE_SCHEMA=t.TABLE_SCHEMA AND c.TABLE_NAME=t.TABLE_NAME
             WHERE c.TABLE_SCHEMA=DATABASE() AND c.TABLE_NAME=? AND t.TABLE_TYPE='BASE TABLE'
               AND t.ENGINE=? ORDER BY c.ORDINAL_POSITION
            """;

    private void verifyColumns(String table, List<String> names, NativeWideArchive archive, boolean generated) throws SQLException {
        try (var query = connection.prepareStatement(COLUMNS)) {
            query.setString(1, table);
            query.setString(2, archive == null ? "InnoDB" : archive.engine);
            var columns = archive == null ? contract.columns : archive.columns(contract);
            String collation = archive == null ? "utf8mb4_general_ci" : archive.collation;
            try (var rows = query.executeQuery()) {
                for (String key : names) {
                    if (!rows.next()) throw new StorageUnavailable();
                    var c = columns.get(key);
                    String type = archive == null ? c.type : archive.sourceType(c.type);
                    boolean text = type.contains("char") || type.endsWith("text");
                    boolean primary = "ID".equals(key);
                    String extra = Objects.toString(rows.getString(5), "");
                    String expectedExtra = primary && generated ? "auto_increment"
                            : archive != null && "formEdited".equals(key) ? "on update current_timestamp()" : "";
                    String actualCollation = rows.getString(6);
                    if (!key.equals(rows.getString(1)) || !type.equals(rows.getString(2))
                            || c.nullable != "YES".equals(rows.getString(3))
                            || primary != "PRI".equals(rows.getString(4))
                            || !expectedExtra.equals(extra)
                            || !Objects.equals(text ? collation : null, actualCollation))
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
        var archive = NativeWideArchive.identify(connection, partition);
        verifyColumns(partition.archive(), List.copyOf(archive.columns(contract).keySet()), archive, true);
        var expected = new HashSet<String>();
        expected.add(partition.archive() + "_insert");
        for (String table : partition.tables()) {
            int i = partition.tables().indexOf(table);
            var names = new ArrayList<>(contract.insert.get(i));
            if (i == 0) names.addFirst("ID");
            verifyColumns(table, names, null, i == 0);
        }
        var children = new HashSet<>(partition.tables());
        String header = partition.tables().getFirst();
        children.remove(header);
        try (var query = connection.prepareStatement("""
                SELECT TABLE_NAME FROM information_schema.KEY_COLUMN_USAGE
                 WHERE TABLE_SCHEMA=DATABASE() AND REFERENCED_TABLE_SCHEMA=DATABASE()
                   AND REFERENCED_TABLE_NAME=? AND COLUMN_NAME='ID' AND REFERENCED_COLUMN_NAME='ID'
                """)) {
            query.setString(1, header);
            try (var rows = query.executeQuery()) {
                while (rows.next()) children.remove(rows.getString(1));
                if (!children.isEmpty()) throw new StorageUnavailable();
            }
        }
        expected.add(partition.archive() + "_update");
        expected.add(partition.archive() + "_delete");
        for (String table : partition.tables()) {
            expected.add(table + "_update");
            expected.add(table + "_delete");
        }
        try (var query = connection.prepareStatement("""
                SELECT EVENT_OBJECT_TABLE, LOWER(EVENT_MANIPULATION),
                       ACTION_TIMING='BEFORE' AND BINARY ACTION_STATEMENT =
                          'SIGNAL SQLSTATE ''45000'' SET MESSAGE_TEXT=''Immutable form revision'''
                  FROM information_schema.TRIGGERS
                 WHERE TRIGGER_SCHEMA=DATABASE()
                """); var rows = query.executeQuery()) {
            while (rows.next()) {
                String table = rows.getString(1);
                if ((partition.archive().equals(table) || partition.tables().contains(table))
                        && (!rows.getBoolean(3) || !expected.remove(table + "_" + rows.getString(2))))
                    throw new StorageUnavailable();
            }
            if (!expected.isEmpty()) throw new StorageUnavailable();
        }
        try (var query = connection.createStatement();
             var rows = query.executeQuery("SELECT COUNT(*),COALESCE(MAX(ID),0) FROM " + partition.archive())) {
            if (!rows.next() || rows.getLong(1) != count || rows.getInt(2) != high) throw new StorageUnavailable();
        }
        return high;
    }

    /** Read the proposed fields on the authorized connection. A confirmed append needs a current read. */
    Demographic chartIdentity(int patient, boolean lock) throws SQLException {
        if (connection.getAutoCommit() || lock && connection.isReadOnly()) throw new StorageUnavailable();
        String sql = """
                SELECT demographic_no, first_name, last_name, alias, year_of_birth, month_of_birth, date_of_birth, postal
                FROM demographic WHERE demographic_no=?
                """;
        try (var query = connection.prepareStatement(lock ? sql + " FOR UPDATE" : sql)) {
            query.setInt(1, patient);
            try (var row = query.executeQuery()) {
                if (!row.next() || row.getInt(1) != patient) throw new SecurityException("Unknown chart");
                var chart = new Demographic(patient, row.getString(2), row.getString(3));
                chart.setAlias(row.getString(4));
                chart.setYearOfBirth(row.getString(5));
                chart.setMonthOfBirth(row.getString(6));
                chart.setDateOfBirth(row.getString(7));
                chart.setPostal(row.getString(8));
                if (row.next()) throw new StorageUnavailable();
                return chart;
            }
        }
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
                + "(SELECT COUNT(*) FROM " + shape.archive() + " WHERE demographic_no=?),"
                + "(SELECT COUNT(*) FROM native_form_ledger WHERE native_table=? AND demographic_no=?)"
                + " FROM " + shape.projection() + " v LEFT JOIN native_form_ledger l"
                + " ON v.ID=l.record_id AND v.demographic_no=l.demographic_no AND l.native_table=?"
                + " AND l.form_key='rourke-2009' AND l.edition='2009'"
                + " AND l.manifest_sha256=UNHEX(?) WHERE v.demographic_no=?";
        try (var query = connection.prepareStatement(coverage)) {
            query.setInt(1, patient);
            query.setInt(2, patient);
            query.setString(3, shape.projection());
            query.setInt(4, patient);
            query.setString(5, shape.projection());
            query.setString(6, release);
            query.setInt(7, patient);
            try (var rows = query.executeQuery()) {
                if (!rows.next() || rows.getLong(2) != rows.getLong(3) || rows.getLong(2) != rows.getLong(6)
                        || rows.getLong(2) != rows.getLong(4) + rows.getLong(5)) throw new StorageUnavailable();
                int visible = rows.getInt(1);
                if (latest > 0 && visible != latest) throw new java.util.ConcurrentModificationException("Chart changed");
                return visible;
            }
        }
    }

    Source read(int patient, int id, int high) throws SQLException {
        var raw = readPhysical(patient, id);
        var archive = NativeWideArchive.identify(connection, contract.partition);
        // Consume the chain in one round trip. Never guess a source using demographic alone.
        String sql = """
                SELECT record_id,origin,source_id
                  FROM native_form_ledger
                 WHERE native_table=? AND demographic_no=? AND manifest_sha256=UNHEX(?)
                   AND form_key='rourke-2009' AND edition='2009' AND record_id<=?
                 ORDER BY record_id DESC
                """;
        int ancestor = id;
        boolean original = false;
        try (var query = connection.prepareStatement(sql)) {
            query.setString(1, contract.partition.projection());
            query.setInt(2, patient);
            query.setString(3, release);
            query.setInt(4, id);
            try (var rows = query.executeQuery()) {
                boolean found = false;
                while (rows.next()) {
                    if (rows.getInt(1) != ancestor) continue;
                    String origin = rows.getString(2);
                    int parent = rows.getInt(3);
                    boolean imported = rows.wasNull();
                    if (ancestor <= high) {
                        if (!imported || !Set.of("OSCAR19", "CARLOS").contains(origin)
                                || archive.oscarOnly() && !"OSCAR19".equals(origin)) throw new StorageUnavailable();
                        original = ancestor == id && "OSCAR19".equals(origin);
                        found = true;
                        break;
                    }
                    if (!"MOUNTED".equals(origin) || imported || parent < 0 || parent >= ancestor)
                        throw new StorageUnavailable();
                    ancestor = parent;
                    if (ancestor == 0) {
                        found = true;
                        break;
                    }
                }
                if (!found) throw new StorageUnavailable();
            }
        }
        return new Source(raw, original, archive.readSupplement(connection, contract.partition, patient, ancestor));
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
        long timestamp;
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT CAST(CURRENT_TIMESTAMP AS CHAR),UNIX_TIMESTAMP()")) {
            if (!rows.next()) throw new StorageUnavailable();
            values.put("formEdited", rows.getString(1));
            timestamp = rows.getLong(2);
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
        // A repeated local time during the autumn DST transition can have two different UTC instants.
        try (var query = connection.prepareStatement("SELECT UNIX_TIMESTAMP(formEdited) FROM "
                + contract.partition.tables().getFirst() + " WHERE ID=? AND demographic_no=?")) {
            query.setInt(1, id);
            query.setInt(2, patient);
            try (var rows = query.executeQuery()) {
                if (!rows.next() || rows.getLong(1) != timestamp || rows.next()) throw new StorageUnavailable();
            }
        }
        return id;
    }
}
