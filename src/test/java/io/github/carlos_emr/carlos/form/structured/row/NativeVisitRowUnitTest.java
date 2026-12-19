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
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.DriverManager;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** Exercise both historical route families against the complete, same-width in-memory table. */
@Tag("form")
class NativeVisitRowUnitTest {
    private static final int PATIENT = 22;
    private static final NativeVisitTable TABLE = NativeVisitTable.ORIGINAL;

    @Test
    void onlyRegisteredPageMarkersAreUsed() {
        assertEquals(7, TABLE.routes.size());
        assertEquals(425, TABLE.schema.columns().size());
        assertEquals(400, TABLE.schema.columns().keySet().stream().filter(k -> TABLE.visible(k, false)).count());
        assertEquals(419, TABLE.schema.columns().keySet().stream().filter(k -> TABLE.visible(k, true)).count());
        for (var view : TABLE.routes.subList(1, TABLE.routes.size())) {
            assertEquals(view, TABLE.page(TABLE.marker(view)));
        }
        assertThrows(IllegalArgumentException.class, () -> TABLE.marker(TABLE.entry));
        assertThrows(IllegalArgumentException.class, () -> TABLE.marker("formrourkep9"));
        assertEquals("formrourkep1", TABLE.page(null));
        assertEquals("formrourkep1", TABLE.page("unrecognized"));
        var adapter = NativeVisitRowAdapter.original();
        assertTrue(adapter.supports(TABLE.entry, TABLE.formClass, TABLE.schema.table()));
        assertFalse(adapter.supports("formrourke2006", TABLE.formClass, TABLE.schema.table()));
        assertFalse(adapter.supports(TABLE.entry, "Rourke2006", TABLE.schema.table()));
        assertFalse(adapter.supports(TABLE.entry, TABLE.formClass, "formRourke2006"));
    }

    private static String ddl(NativeRowForm.Column c) {
        if (c.name().equals("ID")) return c.quoted() + " INTEGER AUTO_INCREMENT PRIMARY KEY";
        return c.quoted() + " " + switch (c.type()) {
            case "int(10)" -> "INTEGER";
            case "mediumtext", "text" -> "CLOB";
            case "tinyint(1)" -> "TINYINT";
            default -> c.type();
        };
    }

    private static Map<String, String> imported(String marker) {
        var row = new HashMap<String, String>();
        int i = 0;
        for (var c : TABLE.schema.columns().values()) {
            String value = switch (c.name()) {
                case "ID", "formEdited" -> null;
                case "demographic_no" -> Integer.toString(PATIENT);
                case "provider_no" -> "17";
                case "c_lastVisited" -> marker;
                case "c_birthDate" -> "2020-02-29";
                case "formCreated" -> "2021-01-01";
                case "p1_date1w" -> "2024-02-29";
                case "p1_hib2m" -> "2";
                case "c_birthRemarks" -> "Clinique — français";
                case "c_riskFactors" -> "";
                default -> switch (c.type()) {
                    case "date" -> null;
                    case "tinyint(1)" -> ++i % 2 == 0 ? "0" : null;
                    default -> ++i % 2 == 0 ? "" : null;
                };
            };
            row.put(c.name(), value);
        }
        return row;
    }

    private static Field field(String name, Kind kind) {
        return new Field(name, kind, 1, name.equals("c_birthDate"), null, List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"p1", "1"})
    void sparseSavePreservesRawValuesAcrossPageFamiliesAndProtectsRecordOwnership(String marker) throws Exception {
        var bindings = new FormBindings("rourke-2000", "2000", List.of(
                field("c_birthDate", Kind.TEXT), field("c_birthRemarks", Kind.TEXTAREA),
                field("c_riskFactors", Kind.TEXTAREA), field("p1_date1w", Kind.TEXT),
                field("p1_hib2m", Kind.CHECKBOX)), List.of());
        try (var db = DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL;DATABASE_TO_UPPER=FALSE")) {
            try (var statement = db.createStatement()) {
                statement.execute("CREATE TABLE demographic (demographic_no INTEGER PRIMARY KEY)");
                statement.execute("INSERT INTO demographic VALUES (22), (23)");
                var ddl = TABLE.schema.columns().values().stream().map(NativeVisitRowUnitTest::ddl)
                        .collect(Collectors.joining(","));
                statement.execute("CREATE TABLE formRourke (" + ddl + ")");
            }
            db.setAutoCommit(false);
            var store = new NativeRowStore(db, TABLE.schema);
            store.verify();
            int old = store.append(PATIENT, 0, imported(marker));
            db.commit();
            var original = store.read(PATIENT, old, false);
            assertThrows(SecurityException.class, () -> store.read(23, old, false));
            var view = TABLE.page(marker);
            var snapshot = new NativeVisitSnapshot(TABLE, view, PATIENT, old, old, original, "Female");
            var shown = snapshot.opening(bindings).values().columns();
            assertEquals("2024/02/29", shown.get("p1_date1w"));
            assertEquals("2020/02/29", shown.get("c_birthDate"));
            assertEquals("Clinique — français", shown.get("c_birthRemarks"));
            assertEquals("", shown.get("c_riskFactors"));
            assertEquals("2", original.get("p1_hib2m"));
            for (String field : List.of("c_birthDate", "p1_date1w", "c_lastVisited", "ID")) {
                assertThrows(IllegalArgumentException.class,
                        () -> snapshot.apply(bindings, Map.of(field, "2023/02/29"), "18"));
            }
            if (marker.equals("p1")) {
                assertThrows(IllegalArgumentException.class,
                        () -> snapshot.apply(bindings, Map.of("p1_hib2m", "on"), "18"));
            } else {
                assertEquals("1", snapshot.apply(bindings, Map.of("p1_hib2m", "on"), "18").get("p1_hib2m"));
            }
            var edited = snapshot.apply(bindings, Map.of("p1_date1w", "2024/03/01", "c_riskFactors", "Révision"), "18");
            int revision = store.append(PATIENT, old, edited);
            db.commit();
            var saved = store.read(PATIENT, revision, false);
            assertEquals("2024-03-01", saved.get("p1_date1w"));
            assertEquals("18", saved.get("provider_no"));
            assertEquals("Révision", saved.get("c_riskFactors"));
            assertEquals(original, store.read(PATIENT, old, false));
            var modified = Set.of("ID", "provider_no", "formEdited", "p1_date1w", "c_riskFactors");
            original.forEach((key, value) -> {
                if (!modified.contains(key)) assertEquals(value, saved.get(key), key);
            });
            var stale = new NativeVisitSnapshot(TABLE, view, PATIENT, old, revision, original, "Female");
            assertNotEquals(snapshot.fingerprint(), stale.fingerprint());
            var last = marker.equals("p1") ? "p3" : "3";
            var mirror = new NativeVisitSnapshot(TABLE, TABLE.page(last), PATIENT, revision, revision, saved, "Female");
            assertThrows(IllegalArgumentException.class,
                    () -> mirror.apply(bindings, Map.of("p1_date1w", ""), "18"));
            var corrected = mirror.apply(bindings, Map.of("c_riskFactors", "Correction"), "18");
            assertEquals("Correction", corrected.get("c_riskFactors"));
            assertEquals(last, corrected.get("c_lastVisited"));
            store.append(PATIENT, revision, corrected);
            db.rollback();
            assertEquals(revision, store.latest(PATIENT, false));
        }
    }
}
