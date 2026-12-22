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
package io.github.carlos_emr.carlos.form.structured.rourke;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.structured.persistence.TransactionalFormTables;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static io.github.carlos_emr.carlos.form.structured.rourke.RourkeSchema.*;

/**
 * One transaction-bound connection, no manual commit. The field dictionary is compiled into the host.
 * Read the persisted candidate back before commit to catch truncation even under permissive SQL modes.
 */
final class RourkeStore {
    private static final String FORM_ID = "form_id";
    private static final String DEMOGRAPHIC_NUMBER = "demographic_no";
    private static final String FORM_EDITED = "formEdited";
    private static final String NOTE_TABLE = "native_form_note";
    private static final String FOR_UPDATE = " FOR UPDATE";

    private static final String CHECK_TABLES = """
            SELECT t.TABLE_NAME,t.ENGINE,c.COLUMN_NAME,c.COLUMN_TYPE,c.COLUMN_KEY,c.EXTRA,c.IS_NULLABLE
            FROM information_schema.TABLES t JOIN information_schema.COLUMNS c
              ON c.TABLE_SCHEMA=t.TABLE_SCHEMA AND c.TABLE_NAME=t.TABLE_NAME
            WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN (?, 'form_boolean_value', ?)
            """;
    private static final Map<String, String> FLAGS = Map.of("form_name", "varchar(50)", FORM_ID, "int",
            "field_name", "varchar(50)", "value", "tinyint(1)");
    private static final Map<String, String> EXTENSIONS = Map.of("form_class", "varchar(64)", FORM_ID, "int",
            DEMOGRAPHIC_NUMBER, "int", "note_key", "varchar(64)", "note_text", "mediumtext",
            "lastUpdateUser", "varchar(100)", "lastUpdateDate", "timestamp");

    private static final String READ_FLAGS = """
            SELECT form_name, field_name, CAST(value AS SIGNED) FROM form_boolean_value
            WHERE form_name=? AND form_id=?""";
    private static final String LOCK_FLAGS = READ_FLAGS + FOR_UPDATE;
    private static final String READ_NOTES = """
            SELECT note_key, note_text FROM native_form_note
            WHERE form_class='Rourke2017' AND demographic_no=? AND form_id=?""";
    private static final String LOCK_NOTES = READ_NOTES + FOR_UPDATE;

    /** Compile once, exclusively from the two host dictionaries. The same ordered columns drive all binds. */
    private record StatementPlan(List<String> columns, String latest, String lockLatest,
                                 String read, String lockRead, String append) {
        static StatementPlan compile(RourkeEdition edition) {
            String table = edition.table;
            var columns = List.copyOf(edition.insert);
            var allowed = new HashSet<>(edition.types.keySet());
            allowed.remove("ID");
            allowed.remove(FORM_EDITED);
            if (!Set.of(TABLE, "formRourke2020").contains(table)
                    || !edition.types.keySet().containsAll(Set.of("ID", FORM_EDITED, DEMOGRAPHIC_NUMBER, "provider_no"))
                    || allowed.size() != columns.size() || !allowed.equals(Set.copyOf(columns))
                    || columns.stream().anyMatch(name -> !name.matches("[A-Za-z]\\w{0,63}"))) {
                throw new IllegalStateException("Invalid native Rourke schema");
            }
            String names = String.join(",", columns);
            String latest = "SELECT ID FROM " + table + " WHERE demographic_no=? ORDER BY ID DESC LIMIT 1";
            String read = "SELECT ID," + names + ",formEdited FROM " + table + " WHERE demographic_no=? AND ID=?";
            String append = "INSERT INTO " + table + " (" + names + ",formEdited) VALUES ("
                    + "?,".repeat(columns.size()) + "CURRENT_TIMESTAMP)";
            return new StatementPlan(columns, latest, latest + FOR_UPDATE, read, read + FOR_UPDATE, append);
        }
    }

    private static final Map<RourkeEdition, StatementPlan> PLANS = Map.of(
            RourkeEdition.GUIDE_2017, StatementPlan.compile(RourkeEdition.GUIDE_2017),
            RourkeEdition.GUIDE_2020, StatementPlan.compile(RourkeEdition.GUIDE_2020));

    private final Connection connection;
    private final RourkeEdition edition;
    private final StatementPlan plan;

    RourkeStore(Connection connection) {
        this(connection, RourkeEdition.GUIDE_2017);
    }

    RourkeStore(Connection connection, RourkeEdition edition) {
        this.edition = Objects.requireNonNull(edition);
        this.plan = Objects.requireNonNull(PLANS.get(edition));
        this.connection = Objects.requireNonNull(connection);
    }

    RourkeEdition edition() {
        return edition;
    }

    /** OSCAR source dumps can use MyISAM. They must never be targets of multi-table appends. */
    boolean transactional() throws SQLException {
        var remaining = new HashMap<String, Map<String, String>>();
        remaining.put(edition.table, new HashMap<>(edition.types));
        remaining.put("form_boolean_value", new HashMap<>(FLAGS));
        if (!edition.noteKeys.isEmpty()) remaining.put(NOTE_TABLE, new HashMap<>(EXTENSIONS));
        boolean atomic = true;
        try (var statement = connection.prepareStatement(CHECK_TABLES)) {
            statement.setString(1, edition.table);
            statement.setString(2, edition.noteKeys.isEmpty() ? null : NOTE_TABLE);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    String table = rows.getString(1);
                    String name = rows.getString(3);
                    String type = rows.getString(4);
                    if (TransactionalFormTables.isImportArchive(name, "YES".equals(rows.getString(7)))) continue;
                    var columns = remaining.get(table);
                    String expected = columns == null ? null : columns.remove(name);
                    boolean primary = switch (table) {
                        case TABLE, "formRourke2020" -> "ID".equals(name);
                        case "form_boolean_value" -> !"value".equals(name);
                        case NOTE_TABLE -> Set.of("form_class", DEMOGRAPHIC_NUMBER, FORM_ID, "note_key").contains(name);
                        default -> false;
                    };
                    if (expected == null || !type.replaceFirst("^int\\(\\d+\\)$", "int")
                            .equals(expected.replaceFirst("^int\\(\\d+\\)$", "int"))
                            || primary != "PRI".equals(rows.getString(5))
                            || ("ID".equals(name) && !"auto_increment".equals(rows.getString(6)))) {
                        throw new IllegalStateException("Unrecognized form storage layout");
                    }
                    atomic &= "InnoDB".equals(rows.getString(2));
                }
            }
        }
        if (remaining.values().stream().anyMatch(map -> !map.isEmpty())) {
            throw new IllegalStateException("Incomplete form storage");
        }
        return atomic;
    }

    /** Use a current read under the same patient lock as latest() on a confirmed append. */
    Demographic chartIdentity(int patient, boolean lock) throws SQLException {
        String select = """
                SELECT demographic_no,first_name,last_name,alias,year_of_birth,month_of_birth,date_of_birth,postal
                FROM demographic WHERE demographic_no=?
                """;
        try (var statement = connection.prepareStatement(lock ? select + FOR_UPDATE : select)) {
            statement.setInt(1, patient);
            try (var row = statement.executeQuery()) {
                if (!row.next() || row.getInt(1) != patient) throw new SecurityException("Chart unavailable");
                var chart = new Demographic(patient, row.getString(2), row.getString(3));
                chart.setAlias(row.getString(4));
                chart.setYearOfBirth(row.getString(5));
                chart.setMonthOfBirth(row.getString(6));
                chart.setDateOfBirth(row.getString(7));
                chart.setPostal(row.getString(8));
                if (row.next()) throw new IllegalStateException("Ambiguous chart");
                return chart;
            }
        }
    }

    int latest(int patient, boolean lock) throws SQLException {
        if (lock) {
            if (connection.getAutoCommit() || connection.isReadOnly()) {
                throw new IllegalStateException("Missing form write transaction");
            }
            try (var statement = connection.prepareStatement(
                    "SELECT demographic_no FROM demographic WHERE demographic_no=? FOR UPDATE")) {
                statement.setInt(1, patient);
                try (var row = statement.executeQuery()) {
                    if (!row.next() || row.getInt(1) != patient) throw new SecurityException("Chart unavailable");
                }
            }
        }
        try (var statement = connection.prepareStatement(lock ? plan.lockLatest() : plan.latest())) {
            statement.setInt(1, patient);
            try (var row = statement.executeQuery()) {
                return row.next() ? row.getInt(1) : 0;
            }
        }
    }

    RourkeSnapshot read(int patient, int id, int latest, boolean lock) throws SQLException {
        var columns = new HashMap<String, String>();
        var flags = new HashMap<String, Boolean>();
        var unusual = new HashMap<String, Integer>();
        var notes = new HashMap<String, String>();
        readColumns(patient, id, lock, columns);
        readFlags(id, lock, flags, unusual);
        if (!edition.noteKeys.isEmpty()) readNotes(patient, id, lock, notes);
        return new RourkeSnapshot(patient, id, latest, new LegacyFormValues(columns, flags, notes), unusual, edition);
    }

    private void readColumns(int patient, int id, boolean lock, Map<String, String> columns) throws SQLException {
        try (var statement = connection.prepareStatement(lock ? plan.lockRead() : plan.read())) {
            statement.setInt(1, patient);
            statement.setInt(2, id);
            try (var row = statement.executeQuery()) {
                if (!row.next() || row.getInt("ID") != id || row.getInt(DEMOGRAPHIC_NUMBER) != patient) {
                    throw new SecurityException("Exact form revision unavailable");
                }
                for (String key : edition.types.keySet()) {
                    columns.put(binding(key), display(edition.types, key, row.getString(key)));
                }
                if (row.next()) throw new IllegalStateException("Duplicate form revision");
            }
        }
    }

    private void readFlags(int id, boolean lock, Map<String, Boolean> flags, Map<String, Integer> unusual)
            throws SQLException {
        try (var statement = connection.prepareStatement(lock ? LOCK_FLAGS : READ_FLAGS)) {
            statement.setString(1, edition.table);
            statement.setInt(2, id);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    String key = rows.getString(2);
                    if (!edition.table.equals(rows.getString(1)) || key == null || flags.containsKey(key)) {
                        throw new IllegalStateException("Ambiguous native flag");
                    }
                    int value = rows.getInt(3);
                    boolean empty = rows.wasNull();
                    if (!empty && value != 0 && value != 1) unusual.put(key, value);
                    flags.put(key, empty ? null : value == 1);
                }
            }
        }
    }

    /**
     * A pre-migration database has neither child storage nor a release ledger. A view, a
     * nontransactional replacement, or a partial migration must never look like an empty visit.
     */
    boolean legacyNotesAvailable() throws SQLException {
        if (TransactionalFormTables.available(connection, Set.of(NOTE_TABLE))) return true;
        String sql = switch (connection.getMetaData().getDatabaseProductName()) {
            case "MariaDB", "MySQL" -> """
                    SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE()
                      AND TABLE_NAME IN ('native_form_note', 'native_form_ledger')
                    """;
            case "H2" -> """
                    SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = CURRENT_SCHEMA()
                      AND TABLE_NAME IN ('NATIVE_FORM_NOTE', 'NATIVE_FORM_LEDGER')
                    """;
            default -> throw new StorageUnavailable();
        };
        try (var query = connection.prepareStatement(sql); var rows = query.executeQuery()) {
            if (rows.next()) throw new StorageUnavailable();
        }
        return false;
    }

    void readNotes(int patient, int id, boolean lock, Map<String, String> notes) throws SQLException {
        try (var statement = connection.prepareStatement(lock ? LOCK_NOTES : READ_NOTES)) {
            statement.setInt(1, patient);
            statement.setInt(2, id);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    String key = rows.getString(1);
                    String value = rows.getString(2);
                    if (!edition.noteKeys.contains(key) || value == null || notes.put(key, value) != null) {
                        throw new IllegalStateException("Ambiguous native note");
                    }
                }
            }
        }
    }

    int append(RourkeSnapshot old, RourkeSnapshot.Revision revision, String provider)
            throws SQLException {
        if (connection.getAutoCommit() || connection.isReadOnly() || !transactional()) {
            throw new IllegalStateException("Atomic form storage unavailable");
        }
        int patient = old.patient();
        if (provider == null || provider.isBlank() || provider.length() > 6 || patient <= 0) {
            throw new IllegalArgumentException("Invalid native identity");
        }
        if (old.edition() != edition || edition.archived(old.values().columns())) {
            throw new IllegalArgumentException("Revision belongs to an unavailable edition");
        }
        var candidate = revision.values();
        if (!edition.noteKeys.containsAll(candidate.extensions().keySet())) {
            throw new IllegalArgumentException("Unexpected supplemental notes");
        }
        var columns = new HashMap<>(candidate.columns());
        columns.put("provider_no", provider);
        columns.put(DEMOGRAPHIC_NUMBER, Integer.toString(patient));
        int id = appendParent(old, columns);
        var unusual = revision.unusual();
        appendFlags(id, candidate, unusual);
        if (!edition.noteKeys.isEmpty()) appendNotes(patient, id, provider, candidate.extensions());
        var persisted = read(patient, id, id, true);
        columns.put("ID", Integer.toString(id));
        columns.put(FORM_EDITED, Objects.requireNonNull(persisted.values().columns().get(FORM_EDITED)));
        if (!new LegacyFormValues(columns, candidate.flags(), candidate.extensions()).equals(persisted.values())
                || !unusual.equals(persisted.unusual())) {
            throw new IllegalStateException("Form storage read-back differed from submission");
        }
        return id;
    }

    private int appendParent(RourkeSnapshot old, Map<String, String> columns) throws SQLException {
        int id;
        try (var statement = connection.prepareStatement(plan.append(), Statement.RETURN_GENERATED_KEYS)) {
            int index = 1;
            for (String column : plan.columns()) {
                String value = columns.get(binding(column));
                if (value != null && "date".equals(edition.types.get(column))) {
                    // Some historical rows contain a MySQL zero date. Preserve it only unchanged
                    // and let the exact read-back check reject any database coercion.
                    boolean historical = old.source() > 0 && value.equals(old.values().columns().get(binding(column)));
                    if (!historical || value.contains("/")) value = parseDate(value).toString();
                }
                statement.setString(index++, value);
            }
            if (statement.executeUpdate() != 1) throw new IllegalStateException("Missing native insert");
            try (var key = statement.getGeneratedKeys()) {
                if (!key.next() || (id = key.getInt(1)) <= old.latest() || key.next()) {
                    throw new IllegalStateException("Invalid generated form identity");
                }
            }
        }
        return id;
    }

    private void appendFlags(int id, LegacyFormValues candidate, Map<String, Integer> unusual) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO form_boolean_value(form_name,form_id,field_name,value)
                VALUES (?,?,?,?)""")) {
            if (!candidate.flags().isEmpty()) {
                statement.setString(1, edition.table);
                statement.setInt(2, id);
            }
            for (var entry : candidate.flags().entrySet()) {
                statement.setString(3, entry.getKey());
                if (entry.getValue() == null) statement.setNull(4, Types.TINYINT);
                else statement.setInt(4, unusual.getOrDefault(entry.getKey(), Boolean.TRUE.equals(entry.getValue()) ? 1 : 0));
                statement.addBatch();
            }
            verifyBatch(statement, candidate.flags().size());
        }
    }

    void appendNotes(int patient, int id, String provider, Map<String, String> notes) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO native_form_note(form_class,demographic_no,form_id,note_key,note_text,lastUpdateUser)
                VALUES ('Rourke2017',?,?,?,?,?)""")) {
            if (!notes.isEmpty()) {
                statement.setInt(1, patient);
                statement.setInt(2, id);
                statement.setString(5, provider);
            }
            for (var entry : notes.entrySet()) {
                statement.setString(3, entry.getKey());
                statement.setString(4, entry.getValue());
                statement.addBatch();
            }
            verifyBatch(statement, notes.size());
        }
    }

    private static void verifyBatch(PreparedStatement statement, int expected) throws SQLException {
        if (expected == 0) return;
        int[] counts = statement.executeBatch();
        if (counts.length != expected) throw new IllegalStateException("Incomplete native batch");
        for (int count : counts) {
            if (count != 1 && count != Statement.SUCCESS_NO_INFO) throw new IllegalStateException("Failed native insert");
        }
    }
}
