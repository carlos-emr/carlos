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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/** The antenatal record of 2003 kept 15 characters of a choice with 27 (migration 1.0.59.109). */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class BirthTypeColumnsIntegrationTest {
    private static final List<String> COLUMNS = IntStream.rangeClosed(1, 5).mapToObj(birth -> "pg1_deliType" + birth).toList();
    private static final String LONGEST = "FAKE birth of 27 characters";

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

    private List<String> types(String table) {
        return columns(table, "COLUMN_TYPE AS type").stream().filter(row -> row.get("name").startsWith("pg1_deliType")).map(row -> row.get("type")).toList();
    }

    private static String migration() throws Exception {
        return StoreDatabase.migration("bc/V1.0.59.109__widen_birth_types_of_antenatal_2003.sql").replace("formBCAR", "formFakeBirths");
    }

    @Test
    void shouldHoldTheLongestChoice_inEveryEditionOfBritishColumbia() {
        assumeTrue(!columns("formBCAR", "COLUMN_TYPE AS type").isEmpty(), "only British Columbia has this table");
        for (String table : List.of("formBCAR", "formBCAR2007", "formBCAR2012")) assertThat(types(table)).as(table).hasSize(5).containsOnly("varchar(30)");
    }

    /** The real table has 695 columns. A row in which every text is full still has to fit into a page of the server after it was widened. */
    @Test
    void shouldTakeAFullRow_afterTheRealTableWasWidened() throws Exception {
        assumeTrue(!columns("formBCAR", "COLUMN_TYPE AS type").isEmpty(), "only British Columbia has this table");
        database.table("CREATE TABLE formFakeBirths LIKE formBCAR");
        for (String column : COLUMNS) database.sql("ALTER TABLE formFakeBirths MODIFY COLUMN " + column + " varchar(15) DEFAULT NULL");
        int before = fullRow();
        var kept = columns("formFakeBirths", "CHARACTER_SET_NAME, COLLATION_NAME, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT");
        var row = database.bytes("formFakeBirths", "ID = " + before);

        database.migrate(migration());

        assertThat(types("formFakeBirths")).hasSize(5).containsOnly("varchar(30)");
        assertThat(columns("formFakeBirths", "CHARACTER_SET_NAME, COLLATION_NAME, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT")).isEqualTo(kept);
        assertThat(database.bytes("formFakeBirths", "ID = " + before)).isEqualTo(row);
        int after = fullRow();
        for (String column : COLUMNS) database.sql("UPDATE formFakeBirths SET " + column + " = ? WHERE ID = ?", LONGEST, after);
        for (String column : COLUMNS) assertThat(database.one("SELECT " + column + " FROM formFakeBirths WHERE ID = ?", after)).isEqualTo(LONGEST);
    }

    private int fullRow() {
        var texts = columns("formFakeBirths", "DATA_TYPE AS type, CHARACTER_MAXIMUM_LENGTH AS length").stream().filter(row -> row.get("type").contains("char")).toList();
        assertThat(texts).hasSizeGreaterThan(500);
        return database.sql("INSERT INTO formFakeBirths (demographic_no, " + String.join(", ", texts.stream().map(row -> "`" + row.get("name") + "`").toList()) + ") SELECT ?, "
                + String.join(", ", texts.stream().map(row -> "REPEAT('x', " + row.get("length") + ")").toList()), PATIENT);
    }

    @Test
    void shouldChangeOnlyTheLength_ofShorterColumns() throws Exception {
        String migration = migration();
        database.migrate(migration);
        assertThat(columns("formFakeBirths", "COLUMN_TYPE AS type")).as("a site without the table").isEmpty();
        database.table("CREATE TABLE formFakeBirths (ID int AUTO_INCREMENT PRIMARY KEY, demographic_no int NOT NULL, day date NOT NULL DEFAULT '0000-00-00', "
                + "pg1_deliType1 varchar(15) DEFAULT NULL, pg1_deliType2 varchar(15) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT 'it''s' COMMENT 'FAKE ''note''', "
                + "pg1_deliType3 char(15) CHARACTER SET utf8mb3 DEFAULT NULL, pg1_deliType4 varchar(60) DEFAULT 'a', pg1_deliType5 text, pg1_deliType6 varchar(3) DEFAULT NULL) ENGINE=MyISAM DEFAULT CHARSET=utf8mb4");
        database.sql("SET STATEMENT sql_mode='ALLOW_INVALID_DATES' FOR INSERT INTO formFakeBirths (demographic_no, day, pg1_deliType1, pg1_deliType2, pg1_deliType3) VALUES "
                + "(?, '2020-02-31', 'FAKE cut at 15c', 'é-1', 'AB'), (?, '0000-00-00', NULL, '', NULL)", PATIENT, PATIENT);
        String kept = "CHARACTER_SET_NAME, COLLATION_NAME, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT";
        var rows = database.bytes("formFakeBirths", "1 = 1");
        var before = columns("formFakeBirths", kept);

        // Repeated on a database that has it already.
        for (int i = 0; i < 2; i++) {
            database.migrate(migration);

            assertThat(types("formFakeBirths")).containsExactly("varchar(30)", "varchar(30)", "char(30)", "varchar(60)", "text", "varchar(3)");
            assertThat(columns("formFakeBirths", kept)).isEqualTo(before);
            assertThat(database.bytes("formFakeBirths", "1 = 1")).isEqualTo(rows);
        }
    }
}
