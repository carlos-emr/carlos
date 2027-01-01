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
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PROVIDER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import io.github.carlos_emr.carlos.commn.dao.forms.RehabStudyFormDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.form.OriginalFormFixture;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.form.model.clinical.FormBCClientChartChecklist;
import io.github.carlos_emr.carlos.form.FrmBCNewBorn2008Record;
import io.github.carlos_emr.carlos.form.FrmBCNewBornRecord;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordHelp;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import io.github.carlos_emr.carlos.form.model.rehab.FormIntakeInfo;
import io.github.carlos_emr.carlos.form.model.rehab.FormInternetAccess;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyAssessment;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyColumn;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Table;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.hibernate.jpa.HibernatePersistenceConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * OSCAR 19 for British Columbia has {@code TINYTEXT} and {@code TEXT} in five forms where CARLOS had 1 to 255 characters (migration
 * 1.0.59.112). What fits there has to fit here, in the original pages, in the new forms and for the import.
 */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class TextLengthsOfOscar19IntegrationTest {
    private static final String MIGRATION = "V1.0.59.112__widen_form_texts_to_oscar_19_lengths.sql";
    private static final String KEPT = "CONCAT_WS('|', CHARACTER_SET_NAME, COLLATION_NAME, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT, EXTRA)";
    /** Counted in a new database of OSCAR 19 build 5040: its text columns that are longer than the ones of CARLOS were. */
    private static final Map<String, Integer> OF_BRITISH_COLUMBIA = Map.of("formBCNewBorn", 152, "formBCNewBorn2008", 172, "formBCClientChartChecklist", 219);
    private static final Map<String, Integer> OF_BOTH = Map.of("formIntakeInfo", 10, "formInternetAccess", 4);
    /** {@code TEXT} in OSCAR 19. The others of these two forms are {@code TINYTEXT}, 255 bytes. */
    private static final List<String> LONG = List.of("ethnoCulturalGr", "anyHealthPb", "internetOtherTx");
    private static final String TINYTEXT = full("FAKE \u00c9t\u00e9 'quoted' <b>&amp;</b> \u2265 2.5 h; ".repeat(4));
    private static final LocalDateTime SAVED = LocalDateTime.of(2026, 3, 4, 10, 20, 30);

    private static String full(String text) {
        return text + "x".repeat(255 - text.getBytes(StandardCharsets.UTF_8).length);
    }

    /** Row formats that a clinic may have: the one of a new installation, the older ones of InnoDB, and the engines of OSCAR. */
    private record Format(String engine, String rows, String characters) { }

    private static final List<Format> FORMATS = List.of(new Format("InnoDB", "DYNAMIC", "utf8mb4"), new Format("InnoDB", "COMPACT", "utf8mb4"), new Format("InnoDB", "REDUNDANT", "latin1"),
            new Format("MyISAM", "DYNAMIC", "utf8mb3"), new Format("Aria", "PAGE", "utf8mb4"));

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

    private static List<String> all() {
        return Stream.of(OF_BRITISH_COLUMBIA, OF_BOTH).flatMap(tables -> tables.keySet().stream()).sorted().toList();
    }

    private static int count(String table) {
        return OF_BRITISH_COLUMBIA.containsKey(table) ? OF_BRITISH_COLUMBIA.get(table) : OF_BOTH.get(table);
    }

    private static String fake(String table) {
        return table.replace("form", "formFake");
    }

    /** The type that a shorter column gets. */
    private static String type(String table, String column) {
        return OF_BRITISH_COLUMBIA.containsKey(table) || LONG.contains(column) ? "mediumtext" : "varchar(255)";
    }

    /** The table as migrations before this one made it, in both provinces. */
    private List<String> old(String table) throws Exception {
        String fake = fake(table);
        database.original(OF_BOTH.containsKey(table) ? "V1__baseline_schema.sql" : StoreDatabase.BRITISH_COLUMBIA, table, fake);
        // They hold copies of the chart and are longer since the migration before this one.
        for (String copy : List.of("c_surname", "c_givenName", "c_city", "c_motherName", "MothersName")) {
            if (columns(fake, "COLUMN_TYPE").containsKey(copy)) database.sql("ALTER TABLE " + fake + " MODIFY COLUMN " + copy + " varchar(102) DEFAULT NULL");
        }
        database.tables.forget();
        return columns(fake, "DATA_TYPE").entrySet().stream().filter(column -> column.getValue().equals("varchar")).map(Map.Entry::getKey).toList();
    }

    /** The migration for the tables of this test in place of the real ones. */
    private static String migration() throws Exception {
        String text = StoreDatabase.migration(MIGRATION);
        assertThat(all()).allSatisfy(table -> assertThat(text).contains("'" + table + "'"));
        return text.replaceAll("'form(\\w+)'", "'formFake$1'");
    }

    @Test
    void shouldHoldEveryTextOfOscar19_inEveryForm() {
        var present = all().stream().filter(table -> !columns(table, "COLUMN_TYPE").isEmpty()).toList();
        assertThat(present).containsExactlyInAnyOrderElementsOf(present.size() == 2 ? OF_BOTH.keySet() : all());
        for (String table : present) {
            var types = columns(table, "COLUMN_TYPE");
            assertThat(types.entrySet().stream().filter(column -> column.getValue().startsWith("varchar")))
                    .as(table).hasSize(OF_BOTH.containsKey(table) ? (int) (count(table) - types.keySet().stream().filter(LONG::contains).count()) : 0).allMatch(column -> column.getValue().equals("varchar(255)"));
            assertThat(types.keySet().stream().filter(LONG::contains)).allSatisfy(column -> assertThat(types).containsEntry(column, "mediumtext"));
        }
    }

    /** The forms as they were, in every row format, with rows as full as the table takes. */
    @Test
    void shouldKeepEveryRowAndProperty_inEveryRowFormat() throws Exception {
        for (String table : all()) {
            for (Format format : FORMATS) {
                String as = table + " " + format;
                String fake = fake(table);
                var shorter = old(table);
                assertThat(shorter).as(as).hasSize(count(table));
                database.sql("ALTER TABLE " + fake + " CONVERT TO CHARACTER SET " + format.characters() + ", ENGINE=" + format.engine() + " ROW_FORMAT=" + format.rows());
                fill(fake, shorter);
                database.sql("SET SESSION innodb_strict_mode = ON");
                try {
                    var rows = database.bytes(fake, "1 = 1 ORDER BY ID");
                    var kept = columns(fake, KEPT);
                    var expected = columns(fake, "COLUMN_TYPE");
                    shorter.forEach(column -> expected.put(column, type(table, column)));
                    String made = "SELECT CONCAT(ENGINE, ' ', ROW_FORMAT, ' ', TABLE_COLLATION) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?";
                    String before = database.one(made, fake);
                    assertThat(before).startsWithIgnoringCase(format.engine() + " " + format.rows());
                    String afterFormat = format.engine().equalsIgnoreCase("InnoDB") && !format.rows().equalsIgnoreCase("DYNAMIC")
                            ? before.replaceFirst("(?i)^InnoDB (Compact|Redundant) ", "InnoDB Dynamic ")
                            : before;

                    // Repeated on a database that has it already.
                    for (int i = 0; i < 2; i++) {
                        database.migrate(migration());

                        assertThat(columns(fake, "COLUMN_TYPE")).as(as).isEqualTo(expected);
                        assertThat(columns(fake, "COLUMN_TYPE").sequencedKeySet()).as("order of the columns").containsExactlyElementsOf(expected.sequencedKeySet());
                        assertThat(columns(fake, KEPT)).as(as).isEqualTo(kept);
                        assertThat(database.bytes(fake, "1 = 1 ORDER BY ID")).as(as).isEqualTo(rows);
                        assertThat(database.one(made, fake)).as(as).isEqualTo(afterFormat);
                    }

                    int empty = database.sql("INSERT INTO " + fake + " (demographic_no) VALUES (?)", PATIENT);
                    for (String column : shorter) {
                        // A full TEXT of a latin1 database takes twice as many bytes here. One of them for each table is enough.
                        boolean text = column.equals(shorter.getLast()) && type(table, column).equals("mediumtext");
                        String longest = text ? "\u00c9".repeat(65_535) : "x".repeat(255);
                        database.sql("UPDATE " + fake + " SET " + column + " = ? WHERE ID = ?", longest, empty);
                        assertThat(database.one("SELECT " + column + " FROM " + fake + " WHERE ID = ?", empty)).as(as + " " + column).isEqualTo(longest);
                        database.sql("UPDATE " + fake + " SET " + column + " = DEFAULT WHERE ID = ?", empty);
                    }
                    // Simultaneous write across all 152-219 MEDIUMTEXT columns proves COMPACT/REDUNDANT tables upgraded
                    // to ROW_FORMAT=DYNAMIC never fail with InnoDB ERROR 1118 (Row size too large > 8126).
                    if (!OF_BOTH.containsKey(table)) {
                        String payload = "x".repeat(1000);
                        int simultaneous = database.sql(
                                "INSERT INTO " + fake + " (demographic_no, `" + String.join("`, `", shorter) + "`) VALUES (?" + ", ?".repeat(shorter.size()) + ")",
                                Stream.concat(Stream.of((Object) PATIENT), shorter.stream().map(unused -> (Object) payload)).toArray());
                        assertThat(database.one("SELECT CHAR_LENGTH(`" + shorter.getFirst() + "`) + CHAR_LENGTH(`" + shorter.getLast() + "`) FROM " + fake + " WHERE ID = ?", simultaneous))
                                .as(as + " simultaneous write").isEqualTo("2000");
                    }
                } finally {
                    database.sql("SET SESSION innodb_strict_mode = DEFAULT");
                }
            }
        }
    }

    /** No answers, blanks, texts with blanks at both ends, and every text full or as full as the format allows. */
    private void fill(String table, List<String> texts) {
        var lengths = columns(table, "CHARACTER_MAXIMUM_LENGTH");
        database.sql("INSERT INTO " + table + " (demographic_no) VALUES (?)", PATIENT);
        database.sql("INSERT INTO " + table + " (demographic_no, " + String.join(", ", texts) + ") VALUES (?" + ", ''".repeat(texts.size()) + ")", PATIENT);
        database.sql("INSERT INTO " + table + " (demographic_no, " + String.join(", ", texts) + ") SELECT ?" + texts.stream().map(column -> ", LEFT(' \u00c9 1  ', " + lengths.get(column) + ")").collect(Collectors.joining()), PATIENT);
        for (int part = 1; ; part++) {
            int divisor = part;
            try {
                database.sql("INSERT INTO " + table + " (demographic_no, " + String.join(", ", texts) + ") SELECT ?"
                        + texts.stream().map(column -> ", REPEAT('\u00c9', CEIL(" + lengths.get(column) + " / " + divisor + "))").collect(Collectors.joining()), PATIENT);
                return;
            } catch (IllegalStateException refused) {
                assertThat(part).isLessThan(9);
                assertThat(refused).rootCause().hasMessageContaining("Row size too large");
            }
        }
    }

    /** One table is locked by another session: the migration says so, keeps the setting of the session, and completes when it is repeated. */
    @Test
    void shouldCompleteWhatWasInterrupted_whenItIsRepeated() throws Exception {
        for (String strict : List.of("1", "0")) {
            var shorter = new HashMap<String, List<String>>();
            for (String table : all()) {
                shorter.put(table, old(table));
                fill(fake(table), shorter.get(table));
            }
            var rows = all().stream().collect(Collectors.toMap(table -> table, table -> database.bytes(fake(table), "1 = 1 ORDER BY ID")));
            database.sql("SET SESSION innodb_strict_mode = " + strict);
            String locked = "formInternetAccess";
            try (var other = DriverManager.getConnection(System.getProperty(StoreDatabase.PROPERTY)); var lock = other.createStatement()) {
                lock.execute("LOCK TABLES " + fake(locked) + " READ");
                database.sql("SET SESSION lock_wait_timeout = 1");
                assertThatThrownBy(() -> database.migrate(migration())).rootCause().hasMessageContaining("Lock wait timeout");
            } finally {
                database.sql("SET SESSION lock_wait_timeout = DEFAULT");
            }
            assertThat(database.one("SELECT @@SESSION.innodb_strict_mode")).as("refused").isEqualTo(strict);
            assertThat(columns(fake(locked), "COLUMN_TYPE")).containsEntry("timeDaily", "varchar(2)");

            database.migrate(migration());

            assertThat(database.one("SELECT @@SESSION.innodb_strict_mode")).as("done").isEqualTo(strict);
            for (String table : all()) {
                var types = columns(fake(table), "COLUMN_TYPE");
                assertThat(shorter.get(table)).allSatisfy(column -> assertThat(types).containsEntry(column, type(table, column)));
                assertThat(database.bytes(fake(table), "1 = 1 ORDER BY ID")).as(table).isEqualTo(rows.get(table));
            }
        }
        database.sql("SET SESSION innodb_strict_mode = DEFAULT");
    }

    @Test
    void shouldLeaveOtherColumnsAlone_whenTheSiteHasItsOwn() throws Exception {
        database.migrate(migration());
        assertThat(columns("formFakeBCNewBorn", "COLUMN_TYPE")).as("a site without the tables").isEmpty();
        database.table("CREATE TABLE formFakeBCNewBorn (ID int AUTO_INCREMENT PRIMARY KEY, demographic_no int NOT NULL, day date NOT NULL DEFAULT '0000-00-00', c_phone varchar(60) CHARACTER SET latin1 COLLATE latin1_bin "
                + "NOT NULL DEFAULT 'it''s' COMMENT 'FAKE ''note''', c_fsa char(3) DEFAULT NULL, c_city longtext, import_archived_c_old varchar(20) DEFAULT NULL) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci");
        database.table("CREATE TABLE formFakeInternetAccess (ID int AUTO_INCREMENT PRIMARY KEY, demographic_no int NOT NULL, studyID varchar(300) DEFAULT 'N/A', timeDaily tinytext, timeWeekly varchar(3) NOT NULL DEFAULT '', "
                + "internetOtherTx varchar(400), other varchar(3)) DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci");
        database.sql("SET STATEMENT sql_mode='ALLOW_INVALID_DATES' FOR INSERT INTO formFakeBCNewBorn (demographic_no, day, c_phone) VALUES (?, '2020-02-31', '\u00e9 555-0100 ')", PATIENT);
        var rows = database.bytes("formFakeBCNewBorn", "1 = 1");
        var kept = columns("formFakeBCNewBorn", KEPT);

        database.migrate(migration());

        assertThat(columns("formFakeBCNewBorn", "COLUMN_TYPE").values()).containsExactly("int(11)", "int(11)", "date", "mediumtext", "char(3)", "longtext", "varchar(20)");
        // The server writes the same default in another way for a MEDIUMTEXT.
        kept.computeIfPresent("c_phone", (column, properties) -> properties.replace("'it''s'", "'it\\'s'"));
        assertThat(columns("formFakeBCNewBorn", KEPT)).isEqualTo(kept);
        assertThat(database.bytes("formFakeBCNewBorn", "1 = 1")).isEqualTo(rows);
        int next = database.sql("INSERT INTO formFakeBCNewBorn (demographic_no, day) VALUES (?, '2026-03-04')", PATIENT);
        assertThat(database.one("SELECT c_phone FROM formFakeBCNewBorn WHERE ID = ?", next)).isEqualTo("it's");
        assertThat(columns("formFakeInternetAccess", "COLUMN_TYPE").values()).containsExactly("int(11)", "int(11)", "varchar(300)", "tinytext", "varchar(255)", "mediumtext", "varchar(3)");
        assertThat(columns("formFakeInternetAccess", KEPT)).containsEntry("timeWeekly", "utf8mb4|utf8mb4_general_ci|NO|''||");
    }

    /** The new form stores a text of the full length of OSCAR 19 in every one of the questions at once, also after an old record. */
    @Test
    void shouldReadBackLongestTexts_throughTheMappedStore() throws Exception {
        for (String table : all()) {
            var texts = old(table);
            database.sql("INSERT INTO " + fake(table) + " (demographic_no, provider_no, " + texts.getLast() + ") VALUES (?, ?, 'x')", PATIENT, PROVIDER);
            database.migrate(migration());
            database.tables.forget();
            String source = "fakeLengths" + table;
            database.grant(FakePlans.source(source, fake(table), "append"));
            var fields = new LinkedHashMap<String, Storage.Field>();
            for (String column : texts) fields.put(column, FakePlans.field(column, Codec.TEXT, null, null));
            var plan = FakePlans.with(SamplePackage.plan("shape-map"), "cf".repeat(32), fields.keySet().stream().map(column -> FakePlans.question(column, Type.STRING)).toList(),
                    new Storage(Storage.Backend.MAPPED, source, FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, null), null), Map.of(), fields, Map.of(), List.of(), false));
            var old = database.mapped.read(plan, PATIENT, new RecordRef(source, Integer.parseInt(database.one("SELECT MAX(ID) FROM " + fake(table))))).orElseThrow();
            assertThat(old.answers().values()).as(table).containsEntry(texts.getLast(), Answer.of("x"));
            for (StoredRecord base : new StoredRecord[] {null, old}) {
                var answers = texts.stream().collect(Collectors.toMap(column -> column, column -> Answer.of(TINYTEXT)));

                var saved = save(plan, base, answers);

                assertThat(saved.answers().values()).as(table).isEqualTo(answers);
                assertThat(database.mapped.read(plan, PATIENT, saved.ref()).orElseThrow()).isEqualTo(saved);
                assertThat(stored(fake(table), texts, saved.ref().id())).containsOnly(TINYTEXT);
            }
        }
    }

    private StoredRecord save(FormPlan plan, StoredRecord base, Map<String, Answer> answers) {
        return database.save(database.mapped, plan, StoreDatabase.revision(base, new Answers(answers, Map.of()), Map.of(), SAVED));
    }

    /** What is in the table, without the classes under test. */
    private Collection<String> stored(String table, List<String> columns, int id) {
        return database.rows("SELECT " + String.join(", ", columns) + " FROM " + table + " WHERE ID = ?", id).getFirst().values();
    }

    /** The original page posts the same texts to the class that has always saved the form. */
    @Test
    void shouldReadBackLongestTexts_throughTheOriginalForm() throws Exception {
        var records = Map.<String, Supplier<FrmRecord>>of("formBCNewBorn", FrmBCNewBornRecord::new, "formBCNewBorn2008", FrmBCNewBorn2008Record::new,
                "formBCClientChartChecklist", () -> new FrmRecordFactory().factory("BCClientChartChecklist"));
        for (var record : records.entrySet()) {
            String table = record.getKey();
            if (columns(table, "COLUMN_TYPE").isEmpty()) continue;
            var texts = columns(table, "DATA_TYPE").entrySet().stream().filter(column -> column.getValue().equals("mediumtext")).map(Map.Entry::getKey).toList();
            assertThat(texts.size()).as(table).isGreaterThanOrEqualTo(count(table));
            var posted = new Properties();
            posted.setProperty("demographic_no", Integer.toString(PATIENT));
            posted.setProperty("provider_no", PROVIDER);
            // An empty time is refused by a strict server, in every version of this form.
            columns(table, "DATA_TYPE").forEach((column, kind) -> { if (kind.equals("time")) posted.setProperty(column, "10:00:00"); });
            texts.forEach(column -> posted.setProperty(column, TINYTEXT));
            try (var beans = mockStatic(SpringUtils.class)) {
                beans.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(database.dataSource());
                var originalTables = OriginalFormFixture.writableTables();
                beans.when(() -> SpringUtils.getBean(OriginalFormTable.class)).thenReturn(originalTables);
                if (table.equals("formBCClientChartChecklist")) {
                    checkClinicalChecklist(record.getValue(), posted, texts, beans);
                    continue;
                }
                int id = record.getValue().get().saveFormRecord(posted);

                assertThat(stored(table, texts, id)).as(table).hasSize(texts.size()).containsOnly(TINYTEXT);
                var shown = new FrmRecordHelp().getFormRecord("SELECT * FROM " + table + " WHERE demographic_no = ? AND ID = ?", PATIENT, id);
                assertThat(texts).allSatisfy(column -> assertThat(shown.getProperty(column)).as(table + " " + column).isEqualTo(TINYTEXT));
            } finally {
                database.sql("DELETE FROM " + table + " WHERE demographic_no = ?", PATIENT);
            }
        }
    }

    private void checkClinicalChecklist(Supplier<FrmRecord> routed, Properties posted, List<String> texts,
            org.mockito.MockedStatic<SpringUtils> beans) throws Exception {
        var configuration = new HibernatePersistenceConfiguration("checklist").managedClasses(FormBCClientChartChecklist.class)
                .property("hibernate.connection.datasource", database.dataSource());
        try (var factory = configuration.createEntityManagerFactory(); var manager = factory.createEntityManager()) {
            var dao = new ClinicalFormDao();
            ReflectionTestUtils.setField(dao, "entityManager", manager);
            ReflectionTestUtils.setField(dao, "originals", SpringUtils.getBean(OriginalFormTable.class));
            var security = mock(SecurityInfoManager.class);
            var actor = mock(LoggedInInfo.class);
            when(actor.getLoggedInProviderNo()).thenReturn(PROVIDER);
            when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
            var service = new ClinicalFormService(dao, mock(DemographicManager.class), security, mock(ClinicDAO.class),
                    mock(ProviderDataDao.class), mock(ProfessionalSpecialistDao.class), mock(DemographicDao.class),
                    mock(ProgramDao.class), mock(AdmissionDao.class), mock(AllergyDao.class), mock(CaseManagementIssueDAO.class), mock(DrugDao.class));
            beans.when(() -> SpringUtils.getBean(ClinicalFormService.class)).thenReturn(service);
            var record = routed.get();
            manager.getTransaction().begin();
            int id = record.saveFormRecord(actor, posted);
            manager.getTransaction().commit();
            manager.clear();
            assertThat(stored("formBCClientChartChecklist", texts, id)).hasSize(texts.size()).containsOnly(TINYTEXT);
            var shown = record.getFormRecord(actor, PATIENT, id);
            assertThat(texts).allSatisfy(column -> assertThat(shown.getProperty(column)).as(column).isEqualTo(TINYTEXT));
        }
    }

    @Test
    void shouldReadBackLongestTexts_throughTheOriginalQuestionnaire() {
        var configuration = new HibernatePersistenceConfiguration("fake").managedClasses(RehabStudyAssessment.class, FormIntakeInfo.class, FormInternetAccess.class).property("hibernate.connection.datasource", database.dataSource());
        try (var factory = configuration.createEntityManagerFactory(); var manager = factory.createEntityManager()) {
            questionnaire(manager, FormIntakeInfo.class, new FormIntakeInfo(), FormIntakeInfo.columns());
            questionnaire(manager, FormInternetAccess.class, new FormInternetAccess(), FormInternetAccess.columns());
        }
    }

    private <E extends RehabStudyAssessment> void questionnaire(EntityManager manager, Class<E> type, E form, List<RehabStudyColumn<E>> columns) {
        String table = type.getAnnotation(Table.class).name();
        var kinds = columns(table, "DATA_TYPE");
        var texts = columns.stream().filter(column -> List.of("varchar", "mediumtext").contains(kinds.get(column.name()))).map(column -> (RehabStudyColumn.Text<E>) column).toList();
        // The number of the study is not an answer.
        assertThat(texts).as(table).hasSize(OF_BOTH.get(table) - 1);
        form.setDemographicNo(PATIENT);
        form.setProviderNo(Integer.valueOf(PROVIDER));
        form.setFormCreated(new Date());
        form.setFormEdited(new Date());
        form.setStudyId(TINYTEXT);
        texts.forEach(column -> column.writer().accept(form, TINYTEXT));
        var dao = new RehabStudyFormDao();
        ReflectionTestUtils.setField(dao, "entityManager", manager);
        manager.getTransaction().begin();
        try {
            dao.persist(form);
            dao.flush();
            manager.clear();
            E read = dao.findForPatient(type, PATIENT, form.getId());
            assertThat(read).isNotSameAs(form);
            assertThat(read.getStudyId()).isEqualTo(TINYTEXT);
            assertThat(texts).allSatisfy(column -> assertThat(column.reader().apply(read)).as(table + " " + column.name()).isEqualTo(TINYTEXT));
        } finally {
            manager.getTransaction().rollback();
        }
    }
}
