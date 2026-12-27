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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The laboratory knows the patient by the name on its requisition and answers to the address there (migration 1.0.59.110), and a form of
 * British Columbia could not be saved for a patient with a hyphenated name, and others cut it (migration 1.0.59.111). So the columns hold
 * what the form writes from the chart, the clinic and the clinicians.
 */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class ChartCopyColumnsIntegrationTest {
    private static final String FAKE = "formFakeCopies";
    private static final String KEPT = "CHARACTER_SET_NAME, COLLATION_NAME, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT";

    private static final String PATIENT_NAME = "{demographic.last_name}, {demographic.first_name}";
    private static final String PATIENT_NAME_AND_ALIAS = PATIENT_NAME + " ({demographic.alias})";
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
    private static final Map<String, Map<String, Copy>> REQUISITIONS = Map.of("formLabReq07", OF_2007, "formLabReq10", OF_2010, "formLabReq", Map.of(
            "patientName", new Copy(40, PATIENT_NAME), "patientAddress", new Copy(20, "{demographic.address}"), "patientCity", new Copy(20, "{demographic.city}"), "province", new Copy(15, "{demographic.province}"),
            "patientPC", new Copy(7, "{demographic.postal}"), "provName", new Copy(60, PROVIDER_NAME), "reqProvName", new Copy(60, PROVIDER_NAME), "clinicAddress", new Copy(30, "{clinic.clinic_address}"),
            "clinicCity", new Copy(20, "{clinic.clinic_city}"), "clinicPC", new Copy(7, "{clinic.clinic_postal}")));
    private static final Map<String, Copy> CHART = with(names("c_surname", "c_givenName"), Map.of("c_city", new Copy(60, "{demographic.city}"), "c_postal", new Copy(8, "{demographic.postal}")));
    private static final Copy CLINICIAN = new Copy(60, "{provider.first_name} {provider.last_name}");
    private static final Map<String, Copy> BIRTH = with(CHART, Map.of("c_phyMid", CLINICIAN));
    private static final Map<String, Copy> ANTENATAL = with(CHART, with(whole("pg1_moName", 60), Map.of("pg1_priCare", CLINICIAN)));
    private static final Map<String, Map<String, Copy>> OF_BRITISH_COLUMBIA = Map.of("formBCAR", with(ANTENATAL, BIRTH), "formBCAR2007", ANTENATAL, "formBCAR2012", ANTENATAL, "formBCBirthSumMo", BIRTH, "formBCBirthSumMo2008", BIRTH,
            "formBCNewBorn", with(BIRTH, whole("c_motherName", 80)), "formBCNewBorn2008", with(whole("MothersName", 70), Map.of("c_city", new Copy(70, "{demographic.city}"))), "formBCClientChartChecklist", names("c_surname", "c_givenName"));
    private static final Map<String, Map<String, Copy>> OF_BOTH = Map.ofEntries(Map.entry("formLabReq", REQUISITIONS.get("formLabReq")), Map.entry("formAdfV2", whole("c_patientname", 60)), Map.entry("formAlpha", whole("pName", 60)),
            Map.entry("formBPMH", Map.of("familyDrName", new Copy(55, "{Contact.lastName},{Contact.firstName}"))),
            Map.entry("formConsult", with(whole("p_name", 60), Map.of("cl_name", new Copy(60, "{clinic.clinic_name}"), "doc_name", new Copy(60, "Dr. {provider.first_name} {provider.last_name}"),
                    "t_name", new Copy(60, "Dr. {professionalSpecialists.fName} {professionalSpecialists.lName}"), "t_address1", new Copy(170, "{professionalSpecialists.address}")))),
            Map.entry("formCounseling", Map.of("p_name", new Copy(60, PATIENT_NAME_AND_ALIAS), "cl_name", new Copy(60, "{clinic.clinic_name}"), "doc_name", CLINICIAN)),
            Map.entry("formDischargeSummary", with(whole("clientName", 60), Map.of("providerName", new Copy(60, PROVIDER_NAME)))), Map.entry("formGrowth0_36", whole("patientName", 80)),
            Map.entry("formMentalHealth", with(whole("c_pName", 60), Map.of("c_referredBy", new Copy(30, PROVIDER_NAME),
                    "c_address", new Copy(80, "{demographic.address}, {demographic.city}, {demographic.province} {demographic.postal}")))),
            Map.entry("formMentalHealthForm1", whole("clientName", 60)), Map.entry("formMentalHealthForm14", whole("clientName", 60)),
            Map.entry("formRhImmuneGlobulin", with(names("motherSurname", "motherFirstname"), Map.of("motherCity", new Copy(60, "{demographic.city}")))),
            Map.entry("formRourke2006", whole("c_pName", 60)), Map.entry("formRourke2009", Map.of("c_pName", new Copy(60, PATIENT_NAME_AND_ALIAS))), Map.entry("formchf", whole("pName", 60)));
    private static final Map<String, Map<String, Copy>> COPIES = with(with(REQUISITIONS, OF_BRITISH_COLUMBIA), OF_BOTH);
    /** The first two stay shorter, because the import of OSCAR 19 data copies them only between columns of the same type. The form does not fill the others. */
    private static final Set<String> SHORTER = Set.of("formInvoice.patientName", "formRourke2017.c_pName", "formBCClientChartChecklist.patientName", "formCounseling.t_name", "formCounseling.t_address1");
    private static final Map<String, String> ORDINARY = Map.of("patientAddress", "1234 Rue Sainte-Catherine Ouest", "patientName", "FAKE-Featherstonehaugh, FAKE-Marie-Antoinette",
            "c_surname", "FAKE-Montgomery-Featherstonehaugh", "c_givenName", "FAKE-Marie-Antoinette-Wilhelmina");

    private static final Set<String> LONGER = Set.of("formBCNewBorn", "formBCNewBorn2008", "formBCClientChartChecklist");

    /** The most columns of a table of InnoDB. One form has more, so its table never belongs to that engine. */
    private static final int INNODB_COLUMNS = 1017;

    /** A table that holds a full row, and how full: older tables have one byte for each character. */
    private record Format(String engine, String rows, String characters, String text) {
        static List<Format> of(String table, int columns) {
            var aria = new Format("Aria", "PAGE", "utf8mb4", "\uD83D\uDE00");
            if (columns > INNODB_COLUMNS) return List.of(aria, new Format("MyISAM", "DYNAMIC", "utf8mb4", "\uD83D\uDE00"));
            return List.of(new Format("InnoDB", "DYNAMIC", "utf8mb4", REQUISITIONS.containsKey(table) ? "\uD83D\uDE00" : "\u00c9"), new Format("InnoDB", "COMPACT", "latin1", "x"),
                    new Format("InnoDB", "REDUNDANT", "latin1", "x"), aria);
        }
    }

    private static Map<String, Copy> whole(String name, int before) {
        return Map.of(name, new Copy(before, PATIENT_NAME));
    }

    private static Map<String, Copy> names(String surname, String given) {
        return Map.of(surname, new Copy(30, "{demographic.last_name}"), given, new Copy(30, "{demographic.first_name}"));
    }

    private static <T> Map<String, T> with(Map<String, T> base, Map<String, T> others) {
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

    private LinkedHashMap<String, String> columns(String table, String property) {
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

    /** Ontario has three requisitions, British Columbia the oldest of them and the forms of its own. */
    private List<String> tables() {
        var present = COPIES.keySet().stream().filter(table -> !columns(table, "COLUMN_TYPE").isEmpty()).sorted().toList();
        assertThat(present).containsExactlyInAnyOrderElementsOf(with(OF_BOTH, present.contains("formBCAR") ? OF_BRITISH_COLUMBIA : REQUISITIONS).keySet());
        return present;
    }

    /** The migration for a table of this test in place of the real one, and for no other. */
    private static String migration(String table) throws Exception {
        String file = REQUISITIONS.containsKey(table) ? "V1.0.59.110__widen_chart_copies_of_laboratory_requisitions.sql"
                : LONGER.contains(table) ? "V1.0.59.112__widen_form_texts_to_oscar_19_lengths.sql"
                : "V1.0.59.111__widen_chart_copies_of_forms.sql";
        String text = StoreDatabase.migration(file);
        assertThat(text).contains("'" + table + "'");
        return text.replace("'" + table + "'", "'" + FAKE + "'").replaceAll("'form(?!Fake)\\w+'", "'formFakeGone'");
    }

    @Test
    void shouldHoldCopyOfChart_inEveryForm() {
        for (String table : tables()) {
            var types = columns(table, "COLUMN_TYPE");
            // Three forms have more room in every text since migration 1.0.59.112.
            COPIES.get(table).forEach((column, copy) -> assertThat(types.get(column)).as(table + "." + column).isEqualTo(LONGER.contains(table) ? "mediumtext" : "varchar(" + length(copy) + ")"));
        }
    }

    /** A form that writes the same text to a column of the same name in a table that nobody thought of. */
    @Test
    void shouldFindNoShorterCopy_inAnyOtherForm() {
        var lengths = new HashMap<String, Integer>();
        COPIES.values().forEach(copies -> copies.forEach((column, copy) -> lengths.merge(column, length(copy), Math::min)));
        // The whole address in one line is only in one table; in the others this column holds the street.
        lengths.remove("c_address");
        var columns = database.rows("SELECT TABLE_NAME AS relation, COLUMN_NAME AS name, CHARACTER_MAXIMUM_LENGTH AS length FROM information_schema.COLUMNS "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME LIKE 'form%' AND TABLE_NAME NOT LIKE 'formFake%' AND DATA_TYPE IN ('char', 'varchar')");
        var present = columns.stream().map(row -> row.get("relation") + "." + row.get("name")).toList();
        assertThat(columns.stream().filter(row -> Integer.parseInt(row.get("length")) < lengths.getOrDefault(row.get("name"), 0)).map(row -> row.get("relation") + "." + row.get("name")))
                .containsExactlyInAnyOrderElementsOf(SHORTER.stream().filter(present::contains).toList());
    }

    /**
     * The real tables with their columns as they were. A row as full as the table takes, with the copies of the chart whole, still has to
     * fit into a page of the server afterwards, also in a table whose format is older than the one of a new installation.
     */
    @Test
    void shouldTakeAFullRow_inEveryRowFormat() throws Exception {
        for (String table : tables()) {
            if (LONGER.contains(table)) continue;
            for (Format format : Format.of(table, columns(table, "COLUMN_TYPE").size())) {
                // A server whose InnoDB is strict refuses to make four of the tables of British Columbia. The migration has to run on it.
                database.sql("SET SESSION innodb_strict_mode = OFF");
                old(table);
                database.sql("ALTER TABLE " + FAKE + " CONVERT TO CHARACTER SET " + format.characters() + ", ENGINE=" + format.engine() + " ROW_FORMAT=" + format.rows());
                database.sql("SET SESSION innodb_strict_mode = ON");
                try {
                    int before = 0;
                    int part = 0;
                    while (before == 0) {
                        // Some tables of British Columbia never had room for a row with every text full.
                        assertThat(++part).as(table + " " + format).isLessThan(5);
                        try {
                            before = row(table, format.text(), part);
                        } catch (IllegalStateException refused) {
                            assertThat(refused).rootCause().hasMessageContaining("Row size too large");
                        }
                    }
                    var kept = columns(FAKE, "CONCAT_WS('|', " + KEPT + ")");
                    var types = columns(FAKE, "COLUMN_TYPE");
                    var row = database.bytes(FAKE, "ID = " + before);

                    database.migrate(migration(table));

                    var expected = new LinkedHashMap<>(types);
                    COPIES.get(table).forEach((column, copy) -> expected.put(column, "varchar(" + length(copy) + ")"));
                    assertThat(columns(FAKE, "COLUMN_TYPE")).as(table + " " + format).isEqualTo(expected).isNotEqualTo(types);
                    assertThat(columns(FAKE, "COLUMN_TYPE").sequencedKeySet()).as("order of the columns").containsExactlyElementsOf(types.sequencedKeySet());
                    assertThat(columns(FAKE, "CONCAT_WS('|', " + KEPT + ")")).isEqualTo(kept);
                    assertThat(database.bytes(FAKE, "ID = " + before)).isEqualTo(row);
                    assertThat(database.one("SELECT CONCAT(ENGINE, ' ', ROW_FORMAT) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?", FAKE)).isEqualToIgnoringCase(format.engine() + " " + format.rows());
                    int after = row(table, format.text(), part);
                    for (var column : COPIES.get(table).entrySet()) {
                        assertThat(database.one("SELECT CHAR_LENGTH(" + column.getKey() + ") FROM " + FAKE + " WHERE ID = ?", after)).isEqualTo("" + length(column.getValue()));
                    }
                } finally {
                    database.sql("SET SESSION innodb_strict_mode = DEFAULT");
                }
            }
        }
    }

    /**
     * A strict InnoDB refuses to rebuild a table whose full row does not fit into a page, whatever is changed. The migration needs the
     * other setting while it runs; the session has the value it began with afterwards, also when the server refuses the change.
     */
    @Test
    void shouldKeepStrictModeOfTheSession_afterSuccessAndFailure() throws Exception {
        String setting = "SELECT @@SESSION.innodb_strict_mode";
        for (var column : Map.of("formLabReq10", "patientName", "formConsult", "p_name").entrySet()) {
            for (String strict : List.of("1", "0")) {
                String as = column.getKey() + ", session began with " + strict;
                database.sql("SET SESSION innodb_strict_mode = 0");
                database.table("CREATE TABLE " + FAKE + " (ID int AUTO_INCREMENT PRIMARY KEY, " + column.getValue() + " varchar(60) CHARACTER SET utf8mb4, other varchar(200), "
                        + String.join(", ", IntStream.range(0, 40).mapToObj(i -> "text" + i + " varchar(700)").toList()) + ") ENGINE=InnoDB ROW_FORMAT=COMPACT DEFAULT CHARSET=latin1");
                database.sql("INSERT INTO " + FAKE + " (" + column.getValue() + ") VALUES ('FAKE-Name')");
                database.sql("SET SESSION innodb_strict_mode = " + strict);
                String migration = migration(column.getKey());
                if (strict.equals("1")) assertThatThrownBy(() -> database.sql("ALTER TABLE " + FAKE + " MODIFY COLUMN other varchar(300)")).as("the reason for the setting").rootCause().hasMessageContaining("Row size too large");
                try (var other = DriverManager.getConnection(System.getProperty(StoreDatabase.PROPERTY)); var lock = other.createStatement()) {
                    lock.execute("LOCK TABLES " + FAKE + " READ");
                    database.sql("SET SESSION lock_wait_timeout = 1");
                    assertThatThrownBy(() -> database.migrate(migration)).as(as).rootCause().hasMessageContaining("Lock wait timeout");
                } finally {
                    database.sql("SET SESSION lock_wait_timeout = DEFAULT");
                }
                assertThat(database.one(setting)).as(as + ", refused").isEqualTo(strict);
                assertThat(columns(FAKE, "COLUMN_TYPE")).containsEntry(column.getValue(), "varchar(60)");

                database.migrate(migration);

                assertThat(database.one(setting)).as(as + ", done").isEqualTo(strict);
                assertThat(columns(FAKE, "COLUMN_TYPE")).containsEntry(column.getValue(), "varchar(102)").containsEntry("other", "varchar(200)");
                assertThat(database.one("SELECT " + column.getValue() + " FROM " + FAKE)).isEqualTo("FAKE-Name");
            }
        }
        database.sql("SET SESSION innodb_strict_mode = DEFAULT");
    }

    private void old(String table) throws Exception {
        if (LONGER.contains(table)) database.original(StoreDatabase.BRITISH_COLUMBIA, table, FAKE);
        else database.table("CREATE TABLE " + FAKE + " LIKE " + table);
        COPIES.get(table).forEach((column, copy) -> database.sql("ALTER TABLE " + FAKE + " MODIFY COLUMN " + column + " varchar(" + copy.before() + ") DEFAULT NULL"));
        database.tables.forget();
    }

    /** The copies of the chart are full, every other text has this part of its length: all of it, a half, a third, a quarter. */
    private int row(String table, String character, int part) {
        var lengths = columns(FAKE, "IF(DATA_TYPE IN ('char', 'varchar'), CHARACTER_MAXIMUM_LENGTH, 0)");
        var texts = lengths.keySet().stream().filter(column -> !lengths.get(column).equals("0")).toList();
        assertThat(texts).as(table).containsAll(COPIES.get(table).keySet());
        boolean hasAuthor = "0".equals(lengths.get("provider_no"));
        return database.sql("INSERT INTO " + FAKE + " (demographic_no, " + (hasAuthor ? "provider_no, " : "") + "`" + String.join("`, `", texts) + "`) SELECT ?, " + (hasAuthor ? StoreDatabase.PROVIDER + ", " : "")
                + String.join(", ", texts.stream().map(column -> "REPEAT('" + character + "', "
                + (COPIES.get(table).containsKey(column) ? lengths.get(column) : "CEIL(" + lengths.get(column) + " / " + part + ")") + ")").toList()), PATIENT);
    }

    /** With the store itself: an old record keeps its cut texts, also when it is continued, and a new one has all of the chart. */
    @Test
    void shouldReadBackWholeTexts_afterTheMigration() throws Exception {
        int first = 1;
        for (String table : tables()) {
            old(table);
            // Some of the forms spell the number in another way or do not say who saved them. The plan of this test is the same for all.
            if (columns(FAKE, "COLUMN_TYPE").containsKey("id")) database.sql("ALTER TABLE " + FAKE + " RENAME COLUMN id TO ID");
            if (!columns(FAKE, "COLUMN_TYPE").containsKey("provider_no")) database.sql("ALTER TABLE " + FAKE + " ADD COLUMN provider_no varchar(10) DEFAULT NULL");
            database.tables.forget();
            database.sql("ALTER TABLE " + FAKE + " AUTO_INCREMENT = " + first);
            first += 100;
            var ordinary = new LinkedHashMap<>(ORDINARY);
            ordinary.keySet().retainAll(columns(FAKE, "COLUMN_TYPE").keySet());
            var whole = new LinkedHashMap<>(ordinary);
            COPIES.get(table).forEach((column, copy) -> whole.put(column, longest(copy)));
            var lengths = columns(FAKE, "IF(DATA_TYPE = 'varchar', CHARACTER_MAXIMUM_LENGTH, 0)");
            String other = lengths.keySet().stream().filter(column -> !whole.containsKey(column) && Integer.parseInt(lengths.get(column)) >= 8).findFirst().orElseThrow();
            var cut = new LinkedHashMap<String, Answer>();
            whole.forEach((column, text) -> cut.put(column, Answer.of(COPIES.get(table).containsKey(column) ? text.substring(0, COPIES.get(table).get(column).before()) : text)));
            int old = database.sql("INSERT INTO " + FAKE + " (demographic_no, provider_no, " + String.join(", ", cut.keySet()) + ") VALUES (?, ?" + ", ?".repeat(cut.size()) + ")",
                    Stream.concat(Stream.of(PATIENT, StoreDatabase.PROVIDER), cut.values().stream().map(Answer::text)).toArray());
            database.migrate(migration(table));
            database.tables.forget();
            if (!database.one("SELECT ENGINE FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?", FAKE).equals("InnoDB")) {
                // The engine never writes to such a table; the original page does.
                String chosen = "SELECT " + String.join(", ", whole.keySet()) + " FROM " + FAKE + " WHERE ID = ?";
                assertThat(database.rows(chosen, old).getFirst()).isEqualTo(cut.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, one -> one.getValue().text())));
                int added = database.sql("INSERT INTO " + FAKE + " (demographic_no, " + String.join(", ", whole.keySet()) + ") VALUES (?" + ", ?".repeat(whole.size()) + ")", Stream.concat(Stream.of(PATIENT), whole.values().stream()).toArray());
                assertThat(database.rows(chosen, added).getFirst()).as(table).isEqualTo(whole);
                continue;
            }
            database.grant(FakePlans.source("fakeRequisition", FAKE, "append"));
            var plan = plan(Stream.concat(whole.keySet().stream(), Stream.of(other)).toList());

            var stored = database.mapped.read(plan, PATIENT, new RecordRef("fakeRequisition", old)).orElseThrow();
            assertThat(stored.answers().values()).as(table).containsAllEntriesOf(cut).containsEntry(other, Answer.NULL);
            var answers = new LinkedHashMap<>(stored.answers().values());
            answers.put(other, Answer.of("555-0100"));
            var continued = save(plan, stored, answers);
            assertThat(texts(continued, whole.keySet())).isEqualTo(texts(stored, whole.keySet()));

            for (var texts : List.of(whole, with(whole, ordinary))) {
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

    private static FormPlan plan(List<String> columns) {
        var fields = new LinkedHashMap<String, Storage.Field>();
        for (String column : columns) fields.put(column, FakePlans.field(column, Codec.TEXT, null, null));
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
