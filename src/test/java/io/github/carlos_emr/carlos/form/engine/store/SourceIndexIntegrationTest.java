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
package io.github.carlos_emr.carlos.form.engine.store;

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/** The history of a chart asks every source for one patient, so each of them needs an index that starts with the patient column. */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.TRADITIONAL})
class SourceIndexIntegrationTest {
    private static final String OURS = "idx_native_form_patient";
    private static final String LONGEST = "formFake" + "x".repeat(56);
    /** Relations whose own index served the question before the migration. */
    private static final Set<String> INDEXED_BEFORE = Set.of("formGrowth0_36", "formVTForm", "formRourke2017", "formRourke2020");
    private static final Set<String> IN_ONTARIO = Set.of("formLabReq07");
    private static final Set<String> IN_BC = Set.of("formBCBirthSumMo", "formBCBirthSumMo2008", "wcb");

    @Parameter
    String mode;
    private StoreDatabase database;

    @BeforeEach
    void open() {
        database = new StoreDatabase(mode);
    }

    @AfterEach
    void close() throws Exception {
        if (database == null) return;
        database.sql("DROP VIEW IF EXISTS formFakeView");
        database.sql("DELETE FROM native_form_source WHERE source_key LIKE 'FORMFAKE%'");
        database.close();
    }

    /** Names of the indexes that start with the patient column, by source. The GROUP BY lets the server read information_schema once and not once for each source. */
    private Map<String, List<String>> indexes(String sources) {
        return database.rows("""
                SELECT s.relation, GROUP_CONCAT(i.INDEX_NAME ORDER BY i.INDEX_NAME) AS names
                  FROM (SELECT DISTINCT JSON_VALUE(relations, '$.record.table') AS relation, JSON_VALUE(relations, '$.record.patient') AS patient FROM native_form_source WHERE """ + " " + sources + """
                ) s
                  JOIN information_schema.TABLES t ON t.TABLE_SCHEMA = DATABASE() AND BINARY t.TABLE_NAME = BINARY s.relation AND t.TABLE_TYPE = 'BASE TABLE'
                  LEFT JOIN (SELECT TABLE_NAME, COLUMN_NAME, INDEX_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND SEQ_IN_INDEX = 1 GROUP BY TABLE_NAME, COLUMN_NAME, INDEX_NAME) i
                         ON BINARY i.TABLE_NAME = BINARY s.relation AND BINARY i.COLUMN_NAME = BINARY s.patient
                 GROUP BY s.relation""").stream().collect(Collectors.toMap(row -> row.get("relation"), row -> row.get("names") == null ? List.of() : List.of(row.get("names").split(","))));
    }

    /** Fails for a source that a later migration or a later form adds without an index. */
    @Test
    void shouldFindPatientByIndex_inEverySource() {
        boolean ontario = !database.rows("SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'billing_on_cheader1'").isEmpty();
        var indexes = indexes("source_key NOT LIKE '%Fake%'");

        assertThat(indexes).hasSizeGreaterThan(40).allSatisfy((source, names) -> assertThat(names).as(source).hasSize(1));
        var before = new TreeSet<>(INDEXED_BEFORE);
        before.addAll(ontario ? IN_ONTARIO : IN_BC);
        assertThat(indexes.entrySet().stream().filter(entry -> !entry.getValue().contains(OURS)).map(Map.Entry::getKey)).as("no second index").containsExactlyInAnyOrderElementsOf(before);
    }

    /** An export of the clinic asks each of these tables once for every patient. */
    @Test
    void shouldFindPatientByIndex_inEveryTableOfTheEngineThatAnExportAsks() throws Exception {
        var scopes = new TreeMap<String, String>();
        try (var catalogue = getClass().getResourceAsStream("/cds-export/source-catalogue.json")) {
            new ObjectMapper().readTree(catalogue).get("patientScopes").properties().stream().filter(scope -> scope.getKey().startsWith("native_form_"))
                    .forEach(scope -> scopes.put(scope.getKey(), scope.getValue().get(0).asText()));
        }
        assertThat(scopes).containsOnlyKeys("native_form_answer", "native_form_note", "native_form_revision").containsValue("demographic_no");

        migrate();

        assertThat(scopes).allSatisfy((table, patient) -> assertThat(database.rows(
                "SELECT INDEX_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ? AND SEQ_IN_INDEX = 1", table, patient)).as(table).hasSize(1));
    }

    @Test
    void shouldIndexOnlyWhatIsMissing_withoutChangingRows() throws Exception {
        table("formFakePlain", "demographic_no int NOT NULL, zero date, formEdited timestamp NOT NULL DEFAULT current_timestamp() ON UPDATE current_timestamp()", "InnoDB");
        table("formFakeOld", "demographic_no int NOT NULL, zero date, formEdited timestamp NOT NULL DEFAULT current_timestamp() ON UPDATE current_timestamp()", "MyISAM");
        table("formFakeZero", "demographic_no int NOT NULL, zero datetime NOT NULL DEFAULT '0000-00-00 00:00:00'", "InnoDB");
        table("formFakeOwn", "demographic_no int NOT NULL, a int, KEY some_name (demographic_no, a)", "InnoDB");
        table("formFakeSecond", "demographic_no int NOT NULL, a int, KEY some_name (a, demographic_no)", "InnoDB");
        table("formFakeSuppressed", "patient int NOT NULL", "InnoDB");
        table("formFakeOther", "other int NOT NULL", "InnoDB");
        table(LONGEST, "demographic_no int NOT NULL", "InnoDB");
        database.sql("CREATE VIEW formFakeView AS SELECT * FROM formFakeOwn");
        for (String source : List.of("formFakePlain", "formFakeOld", "formFakeZero", "formFakeOwn", "formFakeSecond", "formFakeOther", "formFakeView", "formFakeGone", "FORMFAKEPLAIN", LONGEST)) source(source, "demographic_no", "listed");
        source("formFakeSuppressed", "patient", "suppressed");
        for (String filled : List.of("formFakePlain", "formFakeOld")) {
            database.sql("SET STATEMENT sql_mode='ALLOW_INVALID_DATES' FOR INSERT INTO " + filled + " (demographic_no, zero, formEdited) VALUES (?, '0000-00-00', '2019-11-03 10:00:00'), (?, '2020-02-31', '2019-11-04 10:00:00')", PATIENT, PATIENT);
        }
        String sums = "CHECKSUM TABLE formFakePlain, formFakeOld EXTENDED";
        var before = database.rows(sums);

        migrate();

        String fake = "source_key LIKE '%Fake%'";
        var indexes = indexes(fake);
        assertThat(indexes).containsOnly(Map.entry("formFakePlain", List.of(OURS)), Map.entry("formFakeOld", List.of(OURS)), Map.entry("formFakeZero", List.of(OURS)), Map.entry("formFakeSecond", List.of(OURS)),
                Map.entry("formFakeSuppressed", List.of(OURS)), Map.entry(LONGEST, List.of(OURS)), Map.entry("formFakeOwn", List.of("some_name")), Map.entry("formFakeOther", List.of()));
        assertThat(database.rows(sums)).isEqualTo(before);
        assertThat(database.rows("SELECT CAST(zero AS CHAR) AS z, CAST(formEdited AS CHAR) AS e FROM formFakeOld ORDER BY ID")).extracting(row -> row.get("z") + " " + row.get("e"))
                .containsExactly("0000-00-00 2019-11-03 10:00:00", "2020-02-31 2019-11-04 10:00:00");

        String definitions = "SELECT TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX, COLUMN_NAME FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() ORDER BY 1, 2, 3";
        var first = database.rows(definitions);
        migrate();
        assertThat(database.rows(definitions)).isEqualTo(first);
    }

    /** The server takes the first characters of such a column with a note. A clinic with a form table of its own can still upgrade. */
    @Test
    void shouldNotStopTheUpgrade_forPatientColumnWithText() throws Exception {
        table("formFakeText", "demographic_no text", "InnoDB");
        table("formFakeOldText", "demographic_no longtext", "MyISAM");
        table("formFakeWideText", "demographic_no varchar(4000) CHARACTER SET utf8mb4", "InnoDB");
        for (String table : List.of("formFakeText", "formFakeOldText", "formFakeWideText")) database.sql("INSERT INTO " + table + " (demographic_no) VALUES ('12')");

        // Repeated on a database that has it already.
        for (int i = 0; i < 2; i++) {
            migrate();
            assertThat(database.rows("SELECT TABLE_NAME AS name FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME LIKE 'formFake%Text' AND INDEX_NAME = ? AND SUB_PART > 100 ORDER BY 1", OURS))
                    .extracting(row -> row.get("name")).containsExactlyInAnyOrder("formFakeText", "formFakeOldText", "formFakeWideText");
        }
        assertThat(database.rows("SELECT demographic_no AS id FROM formFakeText UNION ALL SELECT demographic_no FROM formFakeOldText")).extracting(row -> row.get("id")).containsExactly("12", "12");
    }

    private void table(String name, String columns, String engine) {
        database.table("CREATE TABLE " + name + " (ID int AUTO_INCREMENT PRIMARY KEY, " + columns + ") ENGINE=" + engine);
    }

    private void source(String table, String patient, String listed) {
        database.sql("INSERT INTO native_form_source (source_key, label, form_names, origin, relations, access_policy, counts, listed, write_mode, lastUpdateUser) VALUES (?, 'FAKE', '[]', 'carlos', "
                + "JSON_OBJECT('record', JSON_OBJECT('table', ?, 'id', 'ID', 'patient', ?)), '{}', 'revisions', ?, 'none', 'test')", table, table, patient, listed);
    }

    /** Every save of an original page asks the ledger whether this engine has written into the same relation. */
    @Test
    void shouldFindReleaseByIndex_inTheLedger() throws Exception {
        String statement = "ALTER TABLE native_form_ledger ADD INDEX IF NOT EXISTS idx_native_form_release (manifest_sha256, native_table)";
        assertThat(migration("V1.0.59.106__index_releases_of_form_ledger.sql")).endsWith("\n" + statement + ";\n");
        var before = database.rows("SELECT COUNT(*), MAX(created_at) FROM native_form_ledger");

        // Again on a database that has it already.
        for (int i = 0; i < 2; i++) database.sql(statement);

        assertThat(database.rows("SELECT COLUMN_NAME AS name FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'native_form_ledger' AND INDEX_NAME = 'idx_native_form_release' "
                + "ORDER BY SEQ_IN_INDEX")).extracting(column -> column.get("name")).containsExactly("manifest_sha256", "native_table");
        assertThat(database.rows("SELECT COUNT(*), MAX(created_at) FROM native_form_ledger")).isEqualTo(before);
    }

    /** The study registry of the rehabilitation forms is asked for one patient too, but its name does not say that it belongs to a form. */
    @Test
    void shouldIndexPatient_ofRehabilitationStudy() throws Exception {
        String statement = "ALTER TABLE IF EXISTS rehabStudy2004 ADD INDEX IF NOT EXISTS idx_native_form_patient (demographic_no)";
        assertThat(migration("V1.0.59.107__index_patients_of_rehabilitation_study.sql")).endsWith("\n" + statement + ";\n");

        for (int i = 0; i < 2; i++) database.sql(statement);

        assertThat(database.rows("SELECT COLUMN_NAME AS name FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'rehabStudy2004' AND INDEX_NAME = ?", OURS))
                .extracting(column -> column.get("name")).containsExactly("demographic_no");
        // A site without the table.
        database.sql(statement.replace("rehabStudy2004", "formFakeNowhere"));
    }

    private String migration(String file) throws Exception {
        // The narrow test runner starts elsewhere and puts the test resources of the same tree on the class path.
        Path root = Path.of(getClass().getResource("/native-forms/samples/inventory.json").toURI());
        while (!Files.isDirectory(root.resolve("database/mysql/migration"))) root = root.getParent();
        return Files.readString(root.resolve("database/mysql/migration/common").resolve(file));
    }

    /** The statements of the migration file itself, under the mode of this test. DELIMITER belongs to the client and not to the server. */
    private void migrate() throws Exception {
        String text = migration("V1.0.59.105__index_patients_of_form_history.sql");
        int start = text.indexOf("DELIMITER $$"), end = text.indexOf("$$", start + 12);
        database.sql("SET SESSION sql_mode = ?", mode);
        try {
            for (String statement : List.of("ALTER TABLE native_form_answer ADD INDEX IF NOT EXISTS idx_native_form_patient (demographic_no)",
                    "ALTER TABLE native_form_note ADD INDEX IF NOT EXISTS idx_native_form_patient (demographic_no)", "DROP PROCEDURE IF EXISTS carlos_index_form_patients", text.substring(start + 12, end), "CALL carlos_index_form_patients()", "DROP PROCEDURE carlos_index_form_patients")) {
                assertThat(text).contains(statement);
                database.sql(statement);
            }
        } finally {
            database.sql("SET SESSION sql_mode = ''");
        }
    }
}
