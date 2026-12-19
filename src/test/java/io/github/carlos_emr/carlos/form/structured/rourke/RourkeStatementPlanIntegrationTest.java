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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

@Tag("form")
@Tag("integration")
class RourkeStatementPlanIntegrationTest {
    private static String createParent(RourkeEdition edition) {
        var fields = edition.types.entrySet().stream()
                .map(entry -> "ID".equals(entry.getKey()) ? "ID INT AUTO_INCREMENT PRIMARY KEY"
                        : entry.getKey() + " " + entry.getValue())
                .collect(Collectors.joining(","));
        return "CREATE TABLE " + edition.table + " (" + fields + ")";
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void bothReadModesRecoverTheAppendedRevisionInColumnOrder(RourkeEdition edition) throws SQLException {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:;MODE=MariaDB;NON_KEYWORDS=VALUE");
             var sql = connection.createStatement()) {
            sql.execute(createParent(edition));
            sql.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)");
            sql.execute("INSERT INTO demographic VALUES (42)");
            sql.execute("""
                    CREATE TABLE form_boolean_value
                    (form_name VARCHAR(50), form_id INT, field_name VARCHAR(50), value TINYINT)
                    """);
            if (edition == RourkeEdition.GUIDE_2017) {
                sql.execute("""
                        CREATE TABLE native_form_note
                        (form_class VARCHAR(64), demographic_no INT, form_id INT, note_key VARCHAR(64),
                         note_text TEXT, lastUpdateUser VARCHAR(100))
                        """);
            }
            connection.setAutoCommit(false);
            // H2 lacks MariaDB engine metadata. Only this metadata check is supplied by the fixture.
            // The SQL, bind parameters, generated ID, batches and read-back all use the actual connection.
            var store = spy(new RourkeStore(connection, edition));
            doReturn(true).when(store).transactional();
            var columns = new HashMap<String, String>();
            edition.insert.forEach(column -> columns.put(RourkeSchema.binding(column), null));
            columns.put("c_pName", "Sam Demo");
            columns.put("c_startOfGestation", "11/04/2025");
            columns.put("p1_pConcern1w", "Parent’s question\nO'Brien");
            columns.put("p2_pConcern2m", "");
            columns.put("p4_bmi48m", "17.1");
            var notes = Map.of("p3_immunization", "Dose 1", "p4_immunization", "Dose 2");
            if (edition == RourkeEdition.GUIDE_2020) {
                columns.put("archived", "0");
                columns.put("p5_2LotNHib", "Hib 2");
                columns.putAll(notes);
                notes = Map.of();
            }
            var flags = new HashMap<String, Boolean>();
            flags.put("present", true);
            flags.put("blank", null);
            flags.put("historical", false);
            var values = new LegacyFormValues(columns, flags, notes);
            var unusual = Map.of("historical", 7);
            var initial = new RourkeSnapshot(42, 0, 0, values, unusual, edition);
            int id = store.append(initial, new RourkeSnapshot.Revision(values, unusual), "999998");
            var saved = store.read(42, id, store.latest(42, false), false);
            assertEquals(id, saved.latest());
            assertEquals(saved, store.read(42, id, store.latest(42, true), true));
            assertEquals(edition.types.size(), saved.values().columns().size());
            assertEquals("999998", saved.values().columns().get("provider_no"));
            assertEquals("11/04/2025", saved.values().columns().get("c_startOfGestation"));
            assertEquals(notes, saved.values().extensions());
            assertEquals(flags, saved.values().flags());
            assertEquals(unusual, saved.unusual());
            assertThrows(SecurityException.class, () -> store.read(43, id, id, false));
            connection.rollback();
            assertEquals(0, store.latest(42, false));
        }
    }
}
