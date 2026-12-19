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

import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import static io.github.carlos_emr.carlos.form.structured.rourke.RourkeSchema.*;

/**
 * One transaction-bound connection, no manual commit. The field dictionary is compiled into the host.
 * Read the persisted candidate back before commit to catch truncation even under permissive SQL modes.
 */
final class RourkeStore {
    private static final String APPEND = "INSERT INTO formRourke2017 (" + String.join(",", INSERT)
            + ",formEdited) VALUES (" + String.join(",", Collections.nCopies(INSERT.size(), "?"))
            + ",CURRENT_TIMESTAMP)";
    private static final String CHECK_TABLES = """
            SELECT t.TABLE_NAME,t.ENGINE,c.COLUMN_NAME,c.COLUMN_TYPE,c.COLUMN_KEY,c.EXTRA
            FROM information_schema.TABLES t JOIN information_schema.COLUMNS c
              ON c.TABLE_SCHEMA=t.TABLE_SCHEMA AND c.TABLE_NAME=t.TABLE_NAME
            WHERE t.TABLE_SCHEMA=DATABASE() AND t.TABLE_NAME IN ('formRourke2017','form_boolean_value','native_form_note')
            """;
    private static final Map<String, String> FLAGS = Map.of("form_name", "varchar(50)", "form_id", "int",
            "field_name", "varchar(50)", "value", "tinyint(1)");
    private static final Map<String, String> EXTENSIONS = Map.of("form_class", "varchar(64)", "form_id", "int",
            "demographic_no", "int", "note_key", "varchar(64)", "note_text", "mediumtext");

    private final Connection connection;

    RourkeStore(Connection connection) {
        this.connection = Objects.requireNonNull(connection);
    }

    /** OSCAR source dumps can use MyISAM. They must never be targets of multi-table appends. */
    boolean transactional() throws SQLException {
        var remaining = Map.of(TABLE, new HashMap<>(TYPES), "form_boolean_value", new HashMap<>(FLAGS),
                "native_form_note", new HashMap<>(EXTENSIONS));
        boolean atomic = true;
        try (var statement = connection.prepareStatement(CHECK_TABLES); var rows = statement.executeQuery()) {
            while (rows.next()) {
                String table = rows.getString(1);
                String name = rows.getString(3);
                String type = rows.getString(4);
                var columns = remaining.get(table);
                String expected = columns == null ? null : columns.remove(name);
                boolean primary = switch (table) {
                    case TABLE -> "ID".equals(name);
                    case "form_boolean_value" -> !"value".equals(name);
                    case "native_form_note" -> !"note_text".equals(name);
                    default -> false;
                };
                if (expected == null || !type.replaceFirst("^int[(][0-9]+[)]$", "int")
                        .equals(expected.replaceFirst("^int[(][0-9]+[)]$", "int"))
                        || primary != "PRI".equals(rows.getString(5))
                        || ("ID".equals(name) && !"auto_increment".equals(rows.getString(6)))) {
                    throw new IllegalStateException("Unrecognized form storage layout");
                }
                atomic &= "InnoDB".equals(rows.getString(2));
            }
        }
        if (remaining.values().stream().anyMatch(map -> !map.isEmpty())) {
            throw new IllegalStateException("Incomplete form storage");
        }
        return atomic;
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
        String query = "SELECT ID FROM formRourke2017 WHERE demographic_no=? ORDER BY ID DESC LIMIT 1";
        try (var statement = connection.prepareStatement(lock ? query + " FOR UPDATE" : query)) {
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
        String suffix = lock ? " FOR UPDATE" : "";
        try (var statement = connection.prepareStatement(
                "SELECT * FROM formRourke2017 WHERE demographic_no=? AND ID=?" + suffix)) {
            statement.setInt(1, patient);
            statement.setInt(2, id);
            try (var row = statement.executeQuery()) {
                if (!row.next() || row.getInt("ID") != id || row.getInt("demographic_no") != patient) {
                    throw new SecurityException("Exact form revision unavailable");
                }
                for (String key : TYPES.keySet()) columns.put(binding(key), display(key, row.getString(key)));
                if (row.next()) throw new IllegalStateException("Duplicate form revision");
            }
        }
        try (var statement = connection.prepareStatement("""
                SELECT form_name, field_name, CAST(value AS SIGNED) FROM form_boolean_value
                WHERE form_name='formRourke2017' AND form_id=?""" + suffix)) {
            statement.setInt(1, id);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    String key = rows.getString(2);
                    if (!TABLE.equals(rows.getString(1)) || key == null || flags.containsKey(key)) {
                        throw new IllegalStateException("Ambiguous native flag");
                    }
                    int value = rows.getInt(3);
                    boolean empty = rows.wasNull();
                    if (!empty && value != 0 && value != 1) unusual.put(key, value);
                    flags.put(key, empty ? null : value == 1);
                }
            }
        }
        try (var statement = connection.prepareStatement("""
                SELECT note_key, note_text FROM native_form_note
                WHERE form_class='Rourke2017' AND demographic_no=? AND form_id=?""" + suffix)) {
            statement.setInt(1, patient);
            statement.setInt(2, id);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    String key = rows.getString(1);
                    String value = rows.getString(2);
                    if (!NOTES.contains(key) || value == null || notes.put(key, value) != null) {
                        throw new IllegalStateException("Ambiguous native note");
                    }
                }
            }
        }
        return new RourkeSnapshot(patient, id, latest, new LegacyFormValues(columns, flags, notes), unusual);
    }

    int append(RourkeSnapshot old, LegacyFormValues candidate, String provider, Map<String, String> edits)
            throws SQLException {
        if (connection.getAutoCommit() || connection.isReadOnly() || !transactional()) {
            throw new IllegalStateException("Atomic form storage unavailable");
        }
        int patient = old.patient();
        if (provider == null || provider.isBlank() || provider.length() > 6 || patient <= 0) {
            throw new IllegalArgumentException("Invalid native identity");
        }
        var columns = new HashMap<>(candidate.columns());
        columns.put("provider_no", provider);
        columns.put("demographic_no", Integer.toString(patient));
        int id;
        try (var statement = connection.prepareStatement(APPEND, Statement.RETURN_GENERATED_KEYS)) {
            int index = 1;
            for (String column : INSERT) {
                String value = columns.get(binding(column));
                if (value != null && "date".equals(TYPES.get(column))) {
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
        var unusual = new HashMap<>(old.unusual());
        unusual.keySet().removeAll(edits.keySet());
        try (var statement = connection.prepareStatement("""
                INSERT INTO form_boolean_value(form_name,form_id,field_name,value)
                VALUES ('formRourke2017',?,?,?)""")) {
            for (var entry : candidate.flags().entrySet()) {
                statement.setInt(1, id);
                statement.setString(2, entry.getKey());
                if (entry.getValue() == null) statement.setNull(3, Types.TINYINT);
                else statement.setInt(3, unusual.getOrDefault(entry.getKey(), entry.getValue() ? 1 : 0));
                statement.addBatch();
            }
            verifyBatch(statement, candidate.flags().size());
        }
        try (var statement = connection.prepareStatement("""
                INSERT INTO native_form_note(form_class,demographic_no,form_id,note_key,note_text)
                VALUES ('Rourke2017',?,?,?,?)""")) {
            for (var entry : candidate.extensions().entrySet()) {
                statement.setInt(1, patient);
                statement.setInt(2, id);
                statement.setString(3, entry.getKey());
                statement.setString(4, entry.getValue());
                statement.addBatch();
            }
            verifyBatch(statement, candidate.extensions().size());
        }
        var persisted = read(patient, id, id, true);
        columns.put("ID", Integer.toString(id));
        columns.put("formEdited", Objects.requireNonNull(persisted.values().columns().get("formEdited")));
        if (!new LegacyFormValues(columns, candidate.flags(), candidate.extensions()).equals(persisted.values())
                || !unusual.equals(persisted.unusual())) {
            throw new IllegalStateException("Form storage read-back differed from submission");
        }
        return id;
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
