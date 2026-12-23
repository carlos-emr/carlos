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

import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** Separate in-memory database per case. All definitions are trusted host contracts. */
@Tag("integration")
@Tag("form")
class NativeRowStorageIntegrationTest {
    @Test
    void schemaRequiresTheExactHostOrderAndRevisionFields() {
        var form = NativeRowForm.ANNUAL;
        var reversed = form.insert.reversed();
        var missingKey = new HashMap<>(form.columns);
        missingKey.remove(form.primary);
        var mismatch = new HashMap<>(form.columns);
        mismatch.put("formEdited", form.columns.get("formCreated"));
        assertThrows(IllegalArgumentException.class,
                () -> new NativeRowStore.Schema(form.table, form.primary, form.columns, reversed));
        assertThrows(IllegalArgumentException.class,
                () -> new NativeRowStore.Schema(form.table, form.primary, missingKey, form.insert));
        assertThrows(IllegalArgumentException.class,
                () -> new NativeRowStore.Schema(form.table, form.primary, mismatch, form.insert));
        var columns = form.schema.columns();
        assertThrows(UnsupportedOperationException.class, columns::clear);
    }

    private static String definition(NativeRowForm form, NativeRowForm.Column column) {
        if (column.name().equals(form.primary)) return column.quoted() + " INT AUTO_INCREMENT PRIMARY KEY";
        String type = switch (column.type()) {
            case "int(1)", "int(2)", "int(5)", "int(10)", "int(11)" -> "INT";
            case "bigint(11)" -> "BIGINT";
            case "tinyint(1)" -> "TINYINT";
            case "mediumtext", "longtext", "text" -> "VARCHAR";
            case "char(1)" -> "VARCHAR(1)";
            case "char(2)" -> "VARCHAR(2)";
            case "char(3)" -> "VARCHAR(3)";
            default -> column.type();
        };
        return column.quoted() + " " + type + (column.nullable() ? "" : " NOT NULL");
    }

    static void install(Connection db, NativeRowForm form) throws SQLException {
        try (var q = db.createStatement()) {
            q.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)");
            q.execute("INSERT INTO demographic VALUES(22), (23)");
        }
        installTable(db, form);
        db.setAutoCommit(false);
    }

    static void installTable(Connection db, NativeRowForm form) throws SQLException {
        String schema = form.columns.values().stream().map(c -> definition(form, c)).collect(Collectors.joining(","));
        try (var q = db.createStatement()) {
            q.execute("CREATE TABLE " + form.table + " (" + schema + ")");
        }
    }

    static Connection database() throws SQLException {
        return DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL;DATABASE_TO_UPPER=false");
    }

    static FormBindings bindings(NativeRowForm form) {
        var fields = form.controls.entrySet().stream().map(entry -> {
            String key = entry.getKey();
            return new FormBindings.Field(key, entry.getValue().kind(), form.controlPages.get(key),
                    form.readOnly(key), form.group(key), form.choices(key));
        }).toList();
        return new FormBindings(form.id, "legacy", fields, form.groups());
    }

    static Map<String, String> imported(NativeRowForm form) {
        var row = new HashMap<String, String>();
        int index = 0;
        for (var c : form.columns.values()) {
            String value = switch (c.type()) {
                case "tinyint(1)" -> switch (index++ % 4) { case 0 -> null; case 1 -> "2"; case 2 -> "1"; default -> "0"; };
                case "int(1)", "int(2)", "int(5)", "int(10)", "int(11)", "bigint(11)" -> "5";
                case "date" -> "2019-02-24";
                case "time" -> "19:01:47";
                case "timestamp" -> null;
                case "varchar(1)", "char(1)", "char(2)" -> "X";
                default -> c.fits("café") ? "café" : "X";
            };
            row.put(c.name(), value);
        }
        row.put(form.primary, null);
        row.put("demographic_no", "22");
        return row;
    }

    @ParameterizedTest
    @EnumSource(NativeRowForm.class)
    void sparseAppendIsIsolatedToItsChartAndOriginalRevision(NativeRowForm form) throws Exception {
        try (var db = database()) {
            install(db, form);
            var store = new NativeRowStore(db, form);
            store.verify();
            assertEquals(0, store.latest(22, true));
            int old = store.append(22, 0, imported(form));
            db.commit();
            var original = store.read(22, old, false);
            assertThrows(SecurityException.class, () -> store.read(23, old, false));
            assertThrows(SecurityException.class, () -> store.latest(999, true));
            var snapshot = new NativeRowSnapshot(form, 22, old, old, original, NativeRowPrefill.details(form, original));
            var edit = form.controls.values().stream().filter(c -> form.controlPages.get(c.key()) == 1 && !c.flag() && !form.readOnly(c.key())
                    && !NativeRowReferral.KEY.equals(c.key()) && !form.dates.containsKey(c.key())).findFirst().orElseThrow();
            var changed = snapshot.apply(bindings(form), Map.of(edit.key(), "Z"), "123");
            int next = store.append(22, store.latest(22, true), changed);
            assertTrue(next > old);
            assertEquals(next, store.latest(22, true));
            assertEquals(0, store.latest(23, false));
            var actual = store.read(22, next, false);
            assertEquals("Z", actual.get(edit.name()));
            for (var c : form.insert) {
                String expected = c.name().equals(edit.name()) ? "Z"
                        : "c_lastVisited".equals(c.name()) && form.paged() ? form.markers().getFirst()
                        : "provider_no".equals(c.name()) && form != NativeRowForm.LETTERHEAD ? "123" : original.get(c.name());
                assertEquals(expected, actual.get(c.name()), c.name());
            }
            assertEquals(original, store.read(22, old, false));
            var stale = new NativeRowSnapshot(form, 22, old, next, original, snapshot.details());
            assertNotEquals(snapshot.fingerprint(), stale.fingerprint());
            db.rollback();
            assertEquals(old, store.latest(22, true));
            assertThrows(SecurityException.class, () -> store.read(22, next, false));
        }
    }

    @Test
    void incompatibleStorageAndDetachedTransactionsStopBeforeWriting() throws SQLException {
        var form = NativeRowForm.MENTAL_1;
        try (var db = database()) {
            var store = new NativeRowStore(db, form);
            assertThrows(IllegalStateException.class, store::verify);
            install(db, form);
            var importedValues = imported(form);
            assertThrows(IllegalStateException.class, () -> store.append(23, 0, importedValues));
            try (var query = db.createStatement()) {
                query.execute("ALTER TABLE " + form.table + " ADD unrelated VARCHAR(9)");
            }
            assertThrows(IllegalStateException.class, store::verify);
            assertEquals(0, store.latest(22, false));
            assertTrue(NativeRowStore.compatibleType("int(11)", "int"));
            assertFalse(NativeRowStore.compatibleType("tinyint(1)", "int"));
            assertFalse(NativeRowStore.compatibleType("varchar(60)", "varchar(30)"));
        }
    }

    /** The OSCAR 19 import keeps a column that CARLOS has no place for beside the live ones. */
    @Test
    void shouldSaveWithoutTheImportedColumn_whenTheImportKeptOne() throws SQLException {
        var form = NativeRowForm.MENTAL_1;
        try (var db = database()) {
            install(db, form);
            var store = new NativeRowStore(db, form);
            int old = store.append(22, 0, imported(form));
            var original = store.read(22, old, false);
            try (var query = db.createStatement()) {
                query.execute("ALTER TABLE " + form.table + " ADD import_archived_extra VARCHAR(9)");
                query.execute("UPDATE " + form.table + " SET import_archived_extra='FAKE'");
            }

            store.verify();
            assertEquals(original, store.read(22, old, false));
            int next = store.append(22, old, original);

            try (var query = db.createStatement();
                 var rows = query.executeQuery("SELECT import_archived_extra FROM " + form.table + " ORDER BY " + form.primary)) {
                assertTrue(rows.next());
                assertEquals("FAKE", rows.getString(1));
                assertTrue(rows.next());
                assertEquals(null, rows.getString(1));
            }
            assertTrue(next > old);
        }
    }

    @Test
    void shouldAcceptLongerColumn_ofTheSameTypeOnly() {
        assertTrue(NativeRowStore.compatibleType("varchar(10)", "varchar(20)"));
        assertTrue(NativeRowStore.compatibleType("char(2)", "char(3)"));
        assertFalse(NativeRowStore.compatibleType("char(3)", "char(2)"));
        // char and varchar treat blanks at the end differently, so neither stands for the other.
        assertFalse(NativeRowStore.compatibleType("char(2)", "varchar(3)"));
        assertFalse(NativeRowStore.compatibleType("varchar(10)", "char(20)"));
        assertFalse(NativeRowStore.compatibleType("varchar(10)", "tinytext"));
        assertFalse(NativeRowStore.compatibleType("mediumtext", "longtext"));
    }
}
