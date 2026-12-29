/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.store;

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/** A part of a number that names a person is another number, so the columns of the forms hold what the chart holds. */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class PersonNumberColumnsIntegrationTest {
    private static final String MIGRATION = "V1.0.59.108__widen_person_numbers_of_forms.sql";
    /** The column of the chart, and the columns of the forms that it is copied into. */
    private static final Map<String, List<String>> COPIES = Map.of(
            "demographic.hin", List.of("formLabReq.healthNumber", "formLabReq07.healthNumber", "formLabReq10.healthNumber", "formConsult.p_healthcard"),
            "demographic.ver", List.of("formLabReq.version"),
            "demographic.hc_type", List.of("formLabReq10.hcType"),
            "demographic.chart_no", List.of("formLabReq07.patientChartNo", "formLabReq10.patientChartNo"),
            "provider.ohip_no", List.of("formLabReq.practitionerNo", "formLabReq07.practitionerNo", "formLabReq10.practitionerNo"),
            "clinic.clinic_phone", List.of("formConsult.cl_phone", "formCounseling.cl_phone"));

    @Parameter
    String mode;
    private StoreDatabase database;

    @BeforeEach
    void open() {
        database = new StoreDatabase(mode);
    }

    @AfterEach
    void close() throws Exception {
        if (database != null) database.close();
    }

    private List<Map<String, String>> columns(String table, String properties) {
        return database.rows("SELECT COLUMN_NAME AS name, " + properties + " FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION", table);
    }

    private int length(String column) {
        var name = column.split("\\.");
        return columns(name[0], "CHARACTER_MAXIMUM_LENGTH AS length").stream().filter(row -> row.get("name").equals(name[1])).mapToInt(row -> Integer.parseInt(row.get("length"))).findFirst().orElse(0);
    }

    @Test
    void shouldHoldNumberOfChart_inEveryForm() {
        var tooShort = COPIES.entrySet().stream().flatMap(copy -> {
            int needed = length(copy.getKey());
            assertThat(needed).as(copy.getKey()).isPositive();
            // A province lacks some of the tables.
            return copy.getValue().stream().filter(column -> length(column) > 0 && length(column) < needed);
        });
        assertThat(tooShort).isEmpty();
        assertThat(length("formConsult.p_healthcard")).as("in both provinces").isPositive();
        // The released import of OSCAR 19 data copies this table only between columns of the same type.
        assertThat(length("formInvoice.c_phn")).isEqualTo(20);
    }

    @Test
    void shouldChangeOnlyTheLength_ofShorterColumns() throws Exception {
        // The migration itself for tables of this test; the other tables of its list have the length already.
        String migration = StoreDatabase.migration(MIGRATION).replace("'formLabReq'", "'formFakeLab'").replace("'formLabReq07'", "'formFakeRequest'").replace("'formCounseling'", "'formFakeGone'")
                .replace("'formConsult'", "'formFakeConsult'");
        assertThat(migration).contains("'formFakeLab' AS relation, 'healthNumber' AS number, 20 AS characters", "'formFakeLab', 'version', 3", "'formFakeRequest', 'healthNumber', 40", "'formFakeConsult', 'cl_phone', 50")
                .doesNotContain("'wcb'", "'formInvoice'");
        database.table("CREATE TABLE formFakeLab (ID int AUTO_INCREMENT PRIMARY KEY, demographic_no int NOT NULL, day date NOT NULL DEFAULT '0000-00-00', healthNumber varchar(10) DEFAULT NULL, "
                + "version char(2) CHARACTER SET utf8mb3 DEFAULT NULL, practitionerNo varchar(14) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT 'it''s' COMMENT 'FAKE ''note''', other varchar(3) DEFAULT 'a') "
                + "ENGINE=MyISAM DEFAULT CHARSET=utf8mb4");
        database.table("CREATE TABLE formFakeRequest (ID int AUTO_INCREMENT PRIMARY KEY, healthNumber varchar(60) DEFAULT NULL)");
        database.table("CREATE TABLE formFakeConsult (ID int AUTO_INCREMENT PRIMARY KEY, p_healthcard text, cl_phone varchar(40) NOT NULL)");
        database.sql("SET STATEMENT sql_mode='ALLOW_INVALID_DATES' FOR INSERT INTO formFakeLab (demographic_no, day, healthNumber, version, practitionerNo) VALUES (?, '2020-02-31', '1234567890', 'AB', 'é-1'), "
                + "(?, '0000-00-00', NULL, NULL, '')", PATIENT, PATIENT);
        String kept = "CHARACTER_SET_NAME, COLLATION_NAME, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT";
        var rows = database.bytes("formFakeLab", "1 = 1");
        var before = columns("formFakeLab", kept);

        // Repeated on a database that has it already.
        for (int i = 0; i < 2; i++) {
            database.migrate(migration);

            assertThat(types("formFakeLab")).containsExactly("int(11)", "int(11)", "date", "varchar(20)", "char(3)", "varchar(40)", "varchar(3)");
            assertThat(types("formFakeRequest")).containsExactly("int(11)", "varchar(60)");
            assertThat(types("formFakeConsult")).containsExactly("int(11)", "text", "varchar(50)");
            assertThat(columns("formFakeLab", kept)).isEqualTo(before);
            assertThat(database.bytes("formFakeLab", "1 = 1")).isEqualTo(rows);
            assertThat(database.one("SELECT ENGINE FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'formFakeLab'")).isEqualTo("MyISAM");
        }
        assertThat(database.rows("SELECT 1 FROM information_schema.ROUTINES WHERE ROUTINE_SCHEMA = DATABASE() AND ROUTINE_NAME = 'carlos_widen_form_numbers'")).isEmpty();
    }

    private List<String> types(String table) {
        return columns(table, "COLUMN_TYPE AS type").stream().map(row -> row.get("type")).toList();
    }
}
