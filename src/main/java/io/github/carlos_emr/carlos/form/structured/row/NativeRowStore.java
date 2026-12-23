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

import io.github.carlos_emr.carlos.form.structured.persistence.TransactionalFormTables;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.ArchiveTimeMismatch;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import javax.xml.parsers.ParserConfigurationException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** One connection owned by the host ledger transaction. Every physical identifier comes from NativeRowForm. */
record NativeRowStore(Connection connection, Schema form) {
    private static final String DEMOGRAPHIC_NUMBER = "demographic_no";
    private static final String SELECT = "SELECT ";
    private static final String FOR_UPDATE = " FOR UPDATE";
    private static final Pattern TEXT_TYPE = Pattern.compile("((?:var)?char)\\((\\d{1,5})\\)");
    private static final long UTF8MB4_BYTES = 4;
    /** The most bytes of each type that may stand for a varchar. A tinytext never may, its 255 bytes are too few for most of them. */
    private static final Map<String, Long> TEXT_BYTES = Map.of("text", 65_535L, "mediumtext", 16_777_215L, "longtext", 4_294_967_295L);

    /**
     * Compile once, exclusively from the physical schema declared by the host.
     * The read projection and insert parameters share the same immutable column order.
     * No package property, answer or request supplies a statement or an identifier.
     */
    static final class Schema {
        private static final Pattern TABLE_NAME_PATTERN = Pattern.compile("form\\w+");
        private static final Pattern COLUMN_NAME_PATTERN = Pattern.compile("\\w+");
        private final String table;
        private final String primary;
        private final Map<String, NativeRowForm.Column> columns;
        private final List<NativeRowForm.Column> insert;
        private final String inspect;
        private final String latest;
        private final String lockLatest;
        private final String read;
        private final String lockRead;
        private final String readReserved;
        private final String reserve;
        private final String archive;
        private final String append;
        private final String appendReserved;

        Schema(String table, String primary, Map<String, NativeRowForm.Column> declared,
               List<NativeRowForm.Column> bindings) {
            this.table = table;
            this.primary = primary;
            columns = Collections.unmodifiableMap(new LinkedHashMap<>(declared));
            insert = List.copyOf(bindings);
            if (!TABLE_NAME_PATTERN.matcher(table).matches() || !"ID".equalsIgnoreCase(primary)
                    || !columns.keySet().containsAll(List.of(primary, "formEdited", DEMOGRAPHIC_NUMBER))) {
                throw new IllegalArgumentException("Invalid native row identity");
            }
            columns.forEach((key, column) -> {
                if (!key.equals(column.name()) || !COLUMN_NAME_PATTERN.matcher(key).matches()) {
                    throw new IllegalArgumentException("Invalid native column");
                }
            });
            if (!columns.values().stream().filter(c -> !primary.equals(c.name()) && !"formEdited".equals(c.name()))
                    .toList().equals(insert)) {
                throw new IllegalArgumentException("Unordered or incomplete native bindings");
            }

            // Widen tinyint(1) before the driver can convert noncanonical historical values to boolean.
            String projection = columns.values().stream().map(c -> "tinyint(1)".equals(c.type())
                    ? "CAST(" + c.quoted() + " AS DECIMAL(4,0))" : c.quoted()).collect(Collectors.joining(","));
            String chart = " FROM " + table + " WHERE demographic_no=?";
            String revision = chart + " AND " + primary + "=?";
            inspect = "SELECT * FROM " + table + " WHERE 1=0";
            latest = SELECT + primary + chart + " ORDER BY " + primary + " DESC LIMIT 1";
            lockLatest = latest + FOR_UPDATE;
            read = SELECT + projection + revision;
            lockRead = read + FOR_UPDATE;
            readReserved = SELECT + projection + ",UNIX_TIMESTAMP(formEdited),CAST(formEdited AS CHAR(19))"
                    + revision + FOR_UPDATE;
            reserve = "SELECT formEdited" + chart + " AND formEdited>=? FOR UPDATE";
            archive = "SELECT *" + revision;
            String names = insert.stream().map(NativeRowForm.Column::quoted).collect(Collectors.joining(","));
            String values = "INSERT INTO " + table + " (" + names + ",formEdited) VALUES (" + "?,".repeat(insert.size());
            append = values + "CURRENT_TIMESTAMP)";
            appendReserved = values + "?)";
        }

        String table() { return table; }
        String primary() { return primary; }
        Map<String, NativeRowForm.Column> columns() { return columns; }
    }

    NativeRowStore(Connection connection, NativeRowForm form) {
        this(connection, form.schema);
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
            verifyEmbedded(remaining);
        } else {
            verifyPhysical(database, remaining);
        }
        if (!remaining.isEmpty()) throw new StorageUnavailable();
    }

    private void verifyEmbedded(Set<String> remaining) throws SQLException {
        // Embedded transactional integration fixtures use H2's normalized SQL type names.
        try (var query = connection.prepareStatement(form.inspect);
             var rows = query.executeQuery()) {
            var columns = rows.getMetaData();
            for (int i = 1; i <= columns.getColumnCount(); i++) {
                String name = columns.getColumnName(i);
                if (TransactionalFormTables.isImportArchive(name, columns.isNullable(i) == ResultSetMetaData.columnNullable)) continue;
                if (!remaining.removeIf(key -> key.equalsIgnoreCase(name))) throw new StorageUnavailable();
            }
        }
    }

    private void verifyPhysical(String database, Set<String> remaining) throws SQLException {
        if (!"MariaDB".equals(database) && !"MySQL".equals(database)) throw new StorageUnavailable();
        try (var query = connection.prepareStatement(INSPECT)) {
            query.setString(1, form.table);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    verifyColumn(remaining, rows);
                }
            }
        }
    }

    private void verifyColumn(Set<String> remaining, ResultSet rows) throws SQLException {
        String name = rows.getString(1);
        if (TransactionalFormTables.isImportArchive(name, "YES".equals(rows.getString(3)))) return;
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

    /**
     * The site may have a longer char or varchar column (migration 1.0.59.108), or a text column that holds every value of the declared varchar
     * (migration 1.0.59.112), but no other type: char treats blanks at the end differently from varchar and text.
     */
    static boolean compatibleType(String expected, String actual) {
        if (expected.equals(actual) || expected.matches("(?:big)?int\\(\\d+\\)") && expected.startsWith(actual + "(")) return true;
        var declared = TEXT_TYPE.matcher(expected);
        if (!declared.matches()) return false;
        String kind = declared.group(1);
        int length = Integer.parseInt(declared.group(2));
        var found = TEXT_TYPE.matcher(actual);
        if (found.matches()) return kind.equals(found.group(1)) && length <= Integer.parseInt(found.group(2));
        // The length of a varchar counts characters, the limit of a text column counts bytes.
        return "varchar".equals(kind) && length * UTF8MB4_BYTES <= TEXT_BYTES.getOrDefault(actual, 0L);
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
        try (var query = connection.prepareStatement(lock ? form.lockLatest : form.latest)) {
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
        return read(patient, source, lock, null);
    }

    private Map<String, String> read(int patient, int source, boolean lock, NativeFormArchive archive) throws SQLException {
        if (source <= 0 || patient <= 0) throw new IllegalArgumentException("Invalid native revision");
        String sql = lock ? form.lockRead : form.read;
        if (archive != null) sql = form.readReserved;
        try (var query = connection.prepareStatement(sql)) {
            query.setInt(1, patient);
            query.setInt(2, source);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new SecurityException("Unavailable native revision");
                var raw = new HashMap<String, String>();
                int index = 1;
                for (var key : form.columns.keySet()) raw.put(key, rows.getString(index++));
                // A trigger may rewrite the reserved second. Refuse it before staging any XML or receipt.
                if (archive != null) verifyArchiveTime(archive, rows, index);
                if (!Integer.toString(patient).equals(raw.get(DEMOGRAPHIC_NUMBER))
                        || !Integer.toString(source).equals(raw.get(form.primary)) || rows.next()) throw incompatible();
                return raw;
            }
        }
    }

    private static final DateTimeFormatter ARCHIVE_SECOND =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT);

    /**
     * Test the exact reserved second on the connection that will store it. A shifted instant
     * can make the latest shortcut select the wrong revision. A shifted wall time breaks
     * duplicate detection on XML restore, even when the instant itself is correct.
     */
    private void verifyArchiveTime(NativeFormArchive archive) throws SQLException {
        var timestamp = archive.timestamp();
        try (var query = connection.prepareStatement("SELECT UNIX_TIMESTAMP(?), CAST(? AS CHAR(19))")) {
            query.setTimestamp(1, timestamp);
            query.setTimestamp(2, timestamp);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new ArchiveTimeMismatch();
                verifyArchiveTime(archive, rows, 1);
            }
        }
    }

    private static void verifyArchiveTime(NativeFormArchive archive, ResultSet rows, int index) throws SQLException {
        var timestamp = archive.timestamp();
        if (rows.getLong(index) != timestamp.toInstant().getEpochSecond()
                || !ARCHIVE_SECOND.format(timestamp.toLocalDateTime()).equals(rows.getString(index + 1))) {
            MiscUtils.getLogger().error("Cannot store an unambiguous native form edit time. "
                    + "Check CARLOS_TZ, JDBC and MariaDB session time zones, clock transitions and insert triggers.");
            throw new ArchiveTimeMismatch();
        }
    }

    private NativeFormArchive reserveArchive(int patient) throws SQLException {
        if (!NativeFormArchive.enabled()) return null;
        var now = NativeFormArchive.currentSecond();
        var occupied = new java.util.ArrayList<java.util.Date>();
        try (var query = connection.prepareStatement(form.reserve)) {
            query.setInt(1, patient);
            query.setTimestamp(2, now);
            try (var rows = query.executeQuery()) {
                while (rows.next()) occupied.add(rows.getTimestamp(1));
            }
        }
        var archive = NativeFormArchive.reserve(form.table, patient, now, occupied);
        verifyArchiveTime(archive);
        return archive;
    }

    private void stageArchive(NativeFormArchive archive, int patient, int id) {
        // Snapshot the exact inserted JDBC row, preserving column order and legacy XML spelling.
        try (var query = connection.prepareStatement(form.archive)) {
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
                || !Integer.toString(patient).equals(candidate.get(DEMOGRAPHIC_NUMBER))
                || !form.columns.keySet().equals(candidate.keySet())) throw incompatible();
        var archive = reserveArchive(patient);
        int id;
        try (var query = connection.prepareStatement(archive == null ? form.append : form.appendReserved,
                Statement.RETURN_GENERATED_KEYS)) {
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
        var stored = read(patient, id, true, archive);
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
