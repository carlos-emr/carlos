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

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/** The laboratory knows the patient by the name on its requisition and answers to the address there, so the columns hold what the chart holds (migration 1.0.59.110). */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class RequisitionColumnsIntegrationTest {
    private static final String FAKE = "formFakeRequisition";
    private static final String KEPT = "CHARACTER_SET_NAME, COLLATION_NAME, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT";

    private static final String PATIENT_NAME = "{demographic.last_name}, {demographic.first_name}";
    private static final String PROVIDER_NAME = "{provider.last_name}, {provider.first_name}";

    /**
     * @param before length of the column before the migration
     * @param text what the form writes, with the columns of the chart in braces
     */
    private record Copy(int before, String text) { }

    private static final Map<String, Copy> OF_2007 = Map.of("patientName", new Copy(40, PATIENT_NAME), "patientLastName", new Copy(40, "{demographic.last_name}"),
            "patientFirstName", new Copy(40, "{demographic.first_name}"), "patientCity", new Copy(40, "{demographic.city}"), "provName", new Copy(60, PROVIDER_NAME), "reqProvName", new Copy(60, PROVIDER_NAME),
            "clinicName", new Copy(60, "{clinic.clinic_name}"), "clinicPC", new Copy(10, "{clinic.clinic_postal}"));
    private static final Map<String, Copy> OF_2010 = with(OF_2007, Map.of("provName", new Copy(60, "MRP: " + PROVIDER_NAME), "clinicCity", new Copy(40, "{clinic.clinic_city} {clinic.clinic_province}"),
            "clinicAddress", new Copy(100, "{program.address}")));
    private static final Map<String, Map<String, Copy>> COPIES = Map.of("formLabReq07", OF_2007, "formLabReq10", OF_2010, "formLabReq", Map.of(
            "patientName", new Copy(40, PATIENT_NAME), "patientAddress", new Copy(20, "{demographic.address}"), "patientCity", new Copy(20, "{demographic.city}"), "province", new Copy(15, "{demographic.province}"),
            "patientPC", new Copy(7, "{demographic.postal}"), "provName", new Copy(60, PROVIDER_NAME), "reqProvName", new Copy(60, PROVIDER_NAME), "clinicAddress", new Copy(30, "{clinic.clinic_address}"),
            "clinicCity", new Copy(20, "{clinic.clinic_city}"), "clinicPC", new Copy(7, "{clinic.clinic_postal}")));
    private static final Map<String, String> ORDINARY = Map.of("patientAddress", "1234 Rue Sainte-Catherine Ouest", "patientName", "FAKE-Featherstonehaugh, FAKE-Marie-Antoinette");

    private static Map<String, Copy> with(Map<String, Copy> base, Map<String, Copy> others) {
        var result = new HashMap<>(base);
        result.putAll(others);
        return result;
    }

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

    private Map<String, String> columns(String table, String property) {
        var found = new LinkedHashMap<String, String>();
        database.rows("SELECT COLUMN_NAME AS name, " + property + " AS property FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION", table)
                .forEach(row -> found.put(row.get("name"), row.get("property")));
        return found;
    }

    /** The longest text that the form can write: each column of the chart is full. */
    private String longest(Copy copy) {
        return Pattern.compile("\\{(\\w+)\\.(\\w+)}").matcher(copy.text()).replaceAll(found -> {
            int length = Integer.parseInt(columns(found.group(1), "CHARACTER_MAXIMUM_LENGTH").get(found.group(2)));
            return "FAKE-\u00c9milie-".repeat(length).substring(0, length - 1) + "Z";
        });
    }

    private int length(Copy copy) {
        return longest(copy).length();
    }

    /** British Columbia has only the oldest of the three. */
    private List<String> tables() {
        var present = COPIES.keySet().stream().filter(table -> !columns(table, "COLUMN_TYPE").isEmpty()).sorted().toList();
        assertThat(present).contains("formLabReq");
        return present;
    }

    /** The migration for a table of this test in place of the real one, and for no other. */
    private static String migration(String table) throws Exception {
        String text = StoreDatabase.migration("V1.0.59.110__widen_chart_copies_of_laboratory_requisitions.sql");
        assertThat(text).contains("'" + table + "'");
        return text.replace("'" + table + "'", "'" + FAKE + "'").replaceAll("'formLabReq\\d*'", "'formFakeGone'");
    }

    @Test
    void shouldHoldCopyOfChart_inEveryRequisition() {
        for (String table : tables()) {
            var types = columns(table, "COLUMN_TYPE");
            COPIES.get(table).forEach((column, copy) -> assertThat(types.get(column)).as(table + "." + column).isEqualTo("varchar(" + length(copy) + ")"));
        }
    }

    /**
     * The real tables with their columns as they were. A row in which every text is full still has to fit into a page of the server
     * afterwards, also in a table whose format is older than the one of a new installation.
     */
    @Test
    void shouldTakeAFullRow_inEveryRowFormat() throws Exception {
        for (String table : tables()) {
            for (String format : List.of("DYNAMIC", "COMPACT", "REDUNDANT")) {
                old(table);
                // The older formats come from servers whose texts had one byte for each character. They keep all of a text of this length in the row.
                String character = format.equals("DYNAMIC") ? "\uD83D\uDE00" : "x";
                if (!format.equals("DYNAMIC")) database.sql("ALTER TABLE " + FAKE + " CONVERT TO CHARACTER SET latin1, ROW_FORMAT=" + format);
                database.sql("SET SESSION innodb_strict_mode = ON");
                try {
                    int before = fullRow(character);
                    var kept = columns(FAKE, "CONCAT_WS('|', " + KEPT + ")");
                    var types = columns(FAKE, "COLUMN_TYPE");
                    var row = database.bytes(FAKE, "ID = " + before);

                    database.migrate(migration(table));

                    var expected = new LinkedHashMap<>(types);
                    COPIES.get(table).forEach((column, copy) -> expected.put(column, "varchar(" + length(copy) + ")"));
                    assertThat(columns(FAKE, "COLUMN_TYPE")).as(table + " " + format).isEqualTo(expected).isNotEqualTo(types);
                    assertThat(columns(FAKE, "CONCAT_WS('|', " + KEPT + ")")).isEqualTo(kept);
                    assertThat(database.bytes(FAKE, "ID = " + before)).isEqualTo(row);
                    assertThat(database.one("SELECT ROW_FORMAT FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?", FAKE)).isEqualToIgnoringCase(format);
                    int after = fullRow(character);
                    for (var column : COPIES.get(table).entrySet()) {
                        assertThat(database.one("SELECT CHAR_LENGTH(" + column.getKey() + ") FROM " + FAKE + " WHERE ID = ?", after)).isEqualTo("" + length(column.getValue()));
                    }
                } finally {
                    database.sql("SET SESSION innodb_strict_mode = DEFAULT");
                }
            }
        }
    }

    private void old(String table) {
        database.table("CREATE TABLE " + FAKE + " LIKE " + table);
        COPIES.get(table).forEach((column, copy) -> database.sql("ALTER TABLE " + FAKE + " MODIFY COLUMN " + column + " varchar(" + copy.before() + ") DEFAULT NULL"));
        database.tables.forget();
    }

    private int fullRow(String character) {
        var lengths = columns(FAKE, "IF(DATA_TYPE IN ('char', 'varchar'), CHARACTER_MAXIMUM_LENGTH, 0)");
        var texts = lengths.keySet().stream().filter(column -> !lengths.get(column).equals("0")).toList();
        assertThat(texts).hasSizeGreaterThan(15);
        return database.sql("INSERT INTO " + FAKE + " (demographic_no, `" + String.join("`, `", texts) + "`) SELECT ?, "
                + String.join(", ", texts.stream().map(column -> "REPEAT('" + character + "', " + lengths.get(column) + ")").toList()), PATIENT);
    }

    /** With the store itself: an old record keeps its cut texts, also when it is continued, and a new one has all of the chart. */
    @Test
    void shouldReadBackWholeTexts_afterTheMigration() throws Exception {
        int first = 1;
        for (String table : tables()) {
            old(table);
            database.sql("ALTER TABLE " + FAKE + " AUTO_INCREMENT = " + first);
            first += 100;
            var whole = new LinkedHashMap<>(ORDINARY);
            COPIES.get(table).forEach((column, copy) -> whole.put(column, longest(copy)));
            var cut = new LinkedHashMap<String, Answer>();
            whole.forEach((column, text) -> cut.put(column, Answer.of(COPIES.get(table).containsKey(column) ? text.substring(0, COPIES.get(table).get(column).before()) : text)));
            int old = database.sql("INSERT INTO " + FAKE + " (demographic_no, " + String.join(", ", cut.keySet()) + ") VALUES (?" + ", ?".repeat(cut.size()) + ")",
                    Stream.concat(Stream.of(PATIENT), cut.values().stream().map(Answer::text)).toArray());
            database.migrate(migration(table));
            database.tables.forget();
            database.grant(FakePlans.source("fakeRequisition", FAKE, "append"));
            var plan = plan(whole.keySet());

            var stored = database.mapped.read(plan, PATIENT, new RecordRef("fakeRequisition", old)).orElseThrow();
            assertThat(stored.answers().values()).as(table).containsAllEntriesOf(cut).containsEntry("phoneNumber", Answer.NULL);
            var answers = new LinkedHashMap<>(stored.answers().values());
            answers.put("phoneNumber", Answer.of("555-0100"));
            var continued = save(plan, stored, answers);
            assertThat(texts(continued, whole.keySet())).isEqualTo(texts(stored, whole.keySet()));

            var ordinary = new LinkedHashMap<>(whole);
            ordinary.putAll(ORDINARY);
            for (var texts : List.of(whole, ordinary)) {
                var sent = new LinkedHashMap<String, Answer>();
                texts.forEach((column, text) -> sent.put(column, Answer.of(text)));
                var added = save(plan, null, sent);
                assertThat(added.answers().values()).containsAllEntriesOf(sent);
                assertThat(database.mapped.read(plan, PATIENT, added.ref()).orElseThrow()).isEqualTo(added);
                assertThat(texts(added, texts.keySet())).as(table).isEqualTo(texts);
            }
        }
    }

    /** What is in the table, without the classes under test. */
    private Map<String, String> texts(StoredRecord record, Set<String> columns) {
        return database.rows("SELECT " + String.join(", ", columns) + " FROM " + FAKE + " WHERE ID = ?", record.ref().id()).getFirst();
    }

    private StoredRecord save(FormPlan plan, StoredRecord base, Map<String, Answer> answers) {
        return database.save(database.mapped, plan, StoreDatabase.revision(base, new Answers(answers, Map.of()), Map.of(), LocalDateTime.of(2026, 3, 4, 10, 20, 30)));
    }

    private static FormPlan plan(Set<String> columns) {
        var fields = new LinkedHashMap<String, Storage.Field>();
        for (String column : columns) fields.put(column, FakePlans.field(column, Codec.TEXT, null, null));
        fields.put("phoneNumber", FakePlans.field("phoneNumber", Codec.TEXT, null, null));
        return FakePlans.with(SamplePackage.plan("shape-map"), "ce".repeat(32), fields.keySet().stream().map(column -> FakePlans.question(column, Type.STRING)).toList(),
                new Storage(Storage.Backend.MAPPED, "fakeRequisition", FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, null), null), Map.of(), fields, Map.of(), List.of(), false));
    }

    @Test
    void shouldChangeOnlyTheLength_ofShorterColumns() throws Exception {
        String migration = migration("formLabReq");
        database.migrate(migration);
        assertThat(columns(FAKE, "COLUMN_TYPE")).as("a site without the table").isEmpty();
        database.table("CREATE TABLE " + FAKE + " (ID int AUTO_INCREMENT PRIMARY KEY, demographic_no int NOT NULL, day date NOT NULL DEFAULT '0000-00-00', patientAddress varchar(20) DEFAULT NULL, "
                + "patientCity varchar(20) CHARACTER SET latin1 COLLATE latin1_bin NOT NULL DEFAULT 'it''s' COMMENT 'FAKE ''note''', province char(15) CHARACTER SET utf8mb3 DEFAULT NULL, "
                + "clinicAddress text, clinicCity varchar(90) DEFAULT 'a', patientName varchar(40) DEFAULT 'null', other varchar(3) DEFAULT NULL) ENGINE=MyISAM DEFAULT CHARSET=utf8mb4");
        database.sql("SET STATEMENT sql_mode='ALLOW_INVALID_DATES' FOR INSERT INTO " + FAKE + " (demographic_no, day, patientAddress, patientCity, province) VALUES "
                + "(?, '2020-02-31', 'FAKE cut at 20 chars', 'é-1', 'AB'), (?, '0000-00-00', NULL, '', NULL)", PATIENT, PATIENT);
        var rows = database.bytes(FAKE, "1 = 1");
        var before = columns(FAKE, "CONCAT_WS('|', " + KEPT + ")");

        // Repeated on a database that has it already.
        for (int i = 0; i < 2; i++) {
            database.migrate(migration);

            assertThat(columns(FAKE, "COLUMN_TYPE").values()).containsExactly("int(11)", "int(11)", "date", "varchar(60)", "varchar(80)", "char(20)", "text", "varchar(90)", "varchar(102)", "varchar(3)");
            assertThat(columns(FAKE, "CONCAT_WS('|', " + KEPT + ")")).isEqualTo(before);
            assertThat(database.bytes(FAKE, "1 = 1")).isEqualTo(rows);
            assertThat(database.one("SELECT ENGINE FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?", FAKE)).isEqualTo("MyISAM");
        }
    }
}
