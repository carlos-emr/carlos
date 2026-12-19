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

import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercise JDBC projection and sparse edits on two synthetic OSCAR-style revisions.
 * The separate MariaDB suite verifies the native schema, atomic append and read-back.
 */
@Tag("integration")
@Tag("form")
class NativeFormRourkeHistoryIntegrationTest {
    private static final String GROUP = "p1_stoolUrine1w";
    private static final String OK = GROUP + "Ok";
    private static final String CONCERNS = GROUP + "OkConcerns";
    private static final String UNDISCUSSED = GROUP + "NotDiscussed";
    private static final FormBindings BINDINGS = new FormBindings("rourke-2017", "2017", List.of(
            new Field("c_birthDate", Kind.TEXT, 1, true, null, List.of()),
            new Field("c_startOfGestation", Kind.TEXT, 1, false, null, List.of()),
            new Field("p3_immunization", Kind.TEXTAREA, 3, false, null, List.of()),
            new Field("p4_immunization", Kind.TEXTAREA, 4, false, null, List.of()),
            new Field(OK, Kind.RADIO, 1, false, GROUP, List.of()),
            new Field(CONCERNS, Kind.RADIO, 1, false, GROUP, List.of()),
            new Field(UNDISCUSSED, Kind.RADIO, 1, false, GROUP, List.of()),
            new Field("p1_alcohol", Kind.CHECKBOX, 1, false, null, List.of())),
            List.of(Set.of(OK, CONCERNS, UNDISCUSSED)), List.of(), 2,
            List.of(FormBindings.Action.SAVE), new FormBindings.Completion(0, 0));

    private Connection connection;
    private RourkeStore store;

    @BeforeEach
    void createHistory() throws SQLException {
        connection = DriverManager.getConnection("jdbc:h2:mem:;MODE=MariaDB;NON_KEYWORDS=VALUE");
        store = new RourkeStore(connection);
        try (var sql = connection.createStatement()) {
            var columns = RourkeSchema.TYPES.entrySet().stream()
                    .map(entry -> entry.getKey() + " " + entry.getValue()).collect(Collectors.joining(","));
            sql.execute("CREATE TABLE formRourke2017 (" + columns + ")");
            sql.execute("""
                    CREATE TABLE form_boolean_value
                    (form_name VARCHAR(50), form_id INT, field_name VARCHAR(50), value TINYINT)
                    """);
            sql.execute("""
                    CREATE TABLE native_form_note
                    (form_class VARCHAR(64), demographic_no INT, form_id INT, note_key VARCHAR(64), note_text TEXT,
                     lastUpdateUser VARCHAR(100) NOT NULL, lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP)
                    """);
            sql.execute("""
                    INSERT INTO formRourke2017
                    (ID, demographic_no, c_birthDate, start_of_gestation, c_APGAR1min, c_riskFactors, p4_physical48m)
                    VALUES (3, 17, '2026-01-16', '2025-04-11', 0, 'Historical', ''),
                           (5, 17, '2026-01-16', NULL, -1, NULL, 'Latest')
                    """);
            sql.execute("""
                    INSERT INTO form_boolean_value VALUES
                    ('formRourke2017', 3, 'p1_stoolUrine1wOk', 1),
                    ('formRourke2017', 3, 'p1_stoolUrine1wOkConcerns', 0),
                    ('formRourke2017', 3, 'p1_stoolUrine1wNotDiscussed', NULL),
                    ('formRourke2017', 3, 'p1_alcohol', -2),
                    ('formRourke2017', 3, 'submit', 7),
                    ('formRourke2017', 3, 'HistoricalFlag', 1),
                    ('formRourke2020', 3, 'OtherEdition', 1),
                    ('formRourke2017', 5, 'p1_stoolUrine1wNotDiscussed', 1)
                    """);
            sql.execute("""
                    INSERT INTO native_form_note(form_class, demographic_no, form_id, note_key, note_text, lastUpdateUser) VALUES
                    ('Rourke2017', 17, 3, 'p3_immunization', 'First note', '999997'),
                    ('Rourke2017', 17, 5, 'p4_immunization', 'Later note', '999997'),
                    ('Rourke2017', 18, 3, 'p4_immunization', 'Other patient', '999997'),
                    ('Rourke2020', 17, 3, 'p4_immunization', 'Other edition', '999997')
                    """);
        }
    }

    @AfterEach
    void closeDatabase() throws SQLException {
        if (connection != null) connection.close();
    }

    private static Map<String, String> submission() {
        return new HashMap<>(Map.of("formCreated", "", "studyID", "", "confirmedIncomplete", "", "submit", "save"));
    }

    @Test
    void noteEditRetainsAllParentValuesAndDistinguishesEveryFlagState() throws SQLException {
        var selected = store.read(17, 3, store.latest(17, false), false);
        assertEquals(5, selected.latest());
        var values = selected.values();
        assertEquals(161, values.columns().size());
        assertEquals("11/04/2025", values.columns().get("c_startOfGestation"));
        assertFalse(values.columns().containsKey("start_of_gestation"));
        assertEquals("Historical", values.columns().get("c_riskFactors"));
        assertEquals("", values.columns().get("p4_physical48m"));
        assertEquals("0", values.columns().get("c_APGAR1min"));
        assertNull(values.columns().get("c_APGAR5min"));
        assertEquals(Map.of("p3_immunization", "First note"), values.extensions());
        assertEquals(true, values.flags().get(OK));
        assertEquals(false, values.flags().get(CONCERNS));
        assertTrue(values.flags().containsKey(UNDISCUSSED));
        assertNull(values.flags().get(UNDISCUSSED));
        assertEquals(true, values.flags().get("HistoricalFlag"));
        assertFalse(values.flags().containsKey("OtherEdition"));
        assertEquals(Map.of("submit", 7, "p1_alcohol", -2), selected.unusual());

        var edited = submission();
        edited.put("p4_immunization", "Follow-up\nDose II");
        var candidate = selected.patch(BINDINGS, selected.fingerprint(), edited);
        assertEquals(values.columns(), candidate.values().columns());
        assertEquals(values.flags(), candidate.values().flags());
        assertEquals(selected.unusual(), candidate.unusual());
        assertEquals(Map.of("p3_immunization", "First note", "p4_immunization", "Follow-up\nDose II"),
                candidate.values().extensions());
        assertEquals(selected, store.read(17, 3, 5, false));
        assertEquals(Map.of("p4_immunization", "Later note"), store.read(17, 5, 5, false).values().extensions());
        var report = selected.report(BINDINGS);
        assertEquals("40 weeks", report.getProperty("c_gestationalAge"));
        assertFalse(report.containsKey("HistoricalFlag"));
        assertFalse(report.containsKey("submit"));
    }

    @Test
    void explicitFalseReplacesOnlyTheBoundRawFlagAndClearingAnAliasPreservesOtherDates() throws SQLException {
        var selected = store.read(17, 3, 5, false);
        var edits = submission();
        edits.put("p1_alcohol", "");
        edits.put("c_startOfGestation", "");
        edits.put("p3_immunization", "");
        var candidate = selected.patch(BINDINGS, selected.fingerprint(), edits);
        assertEquals(Map.of("submit", 7), candidate.unusual());
        assertEquals(false, candidate.values().flags().get("p1_alcohol"));
        assertNull(candidate.values().columns().get("c_startOfGestation"));
        assertEquals("16/01/2026", candidate.values().columns().get("c_birthDate"));
        assertEquals(Map.of("p3_immunization", ""), candidate.values().extensions());
        assertEquals(-2, selected.unusual().get("p1_alcohol"));
    }

    @Test
    void rawFlagChangesInvalidateAnEditorEvenWhenTheBooleanProjectionIsUnchanged() throws SQLException {
        var selected = store.read(17, 3, 5, false);
        try (var sql = connection.createStatement()) {
            assertEquals(1, sql.executeUpdate("""
                    UPDATE form_boolean_value SET value = 2
                    WHERE form_name = 'formRourke2017' AND form_id = 3 AND field_name = 'p1_alcohol'
                    """));
        }
        var current = store.read(17, 3, 5, false);
        assertEquals(selected.values(), current.values());
        assertThrows(RehabSubmission.Stale.class,
                () -> current.patch(BINDINGS, selected.fingerprint(), submission()));
    }
}
