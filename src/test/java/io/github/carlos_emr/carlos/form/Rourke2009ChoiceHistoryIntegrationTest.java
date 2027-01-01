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
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2009DAO;
import io.github.carlos_emr.carlos.form.engine.FormJpa;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import javax.xml.parsers.ParserConfigurationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Exercise the JPA writer and check the physical history through an independent connection. */
@DisplayName("Rourke 2009 full-post history")
@Tag("integration")
@Tag("form")
class Rourke2009ChoiceHistoryIntegrationTest {
    private static final String CLEARED = "__clearedChoices";
    private static final String VACCINE_OK = "p1_hepatitisVaccine1mOk";
    private static final String VACCINE_NO = "p1_hepatitisVaccine1mNo";
    private static final String OK = "p1_breastFeeding1wOk";
    private static final String NO = "p1_breastFeeding1wNo";
    private static final String HINT = "p1_formulaFeeding1wNotDiscussed";
    private static final String HIDDEN = "p2_liquids6mNo";
    private static final String UNKNOWN = "p1_formulaFeeding1wNo";
    private static final String CEREAL = "p3_cereal9mOk";
    private static final String MILK = "p3_introCowMilk9mOk";
    private static final String MILK_CONCERNS = "p3_introCowMilk9mOkConcerns";
    private static final String ID = "ID";
    private static final String VERSION = "__choiceHistoryVersion";
    private static final String FORM_ID = "formId";
    private static final String PATIENT = "demographic_no";
    private static final String SELECT = """
            SELECT ID, demographic_no, c_birthRemarks,
                CAST(p1_breastFeeding1wOk AS INTEGER) AS p1_breastFeeding1wOk,
                CAST(p1_breastFeeding1wNo AS INTEGER) AS p1_breastFeeding1wNo,
                CAST(p1_breastFeeding1wNotDiscussed AS INTEGER) AS p1_breastFeeding1wNotDiscussed,
                CAST(p1_formulaFeeding1wNotDiscussed AS INTEGER) AS p1_formulaFeeding1wNotDiscussed,
                CAST(p2_liquids6mNo AS INTEGER) AS p2_liquids6mNo,
                CAST(p1_formulaFeeding1wNo AS INTEGER) AS p1_formulaFeeding1wNo,
                CAST(p1_hepatitisVaccine1mOk AS INTEGER) AS p1_hepatitisVaccine1mOk,
                CAST(p1_hepatitisVaccine1mNo AS INTEGER) AS p1_hepatitisVaccine1mNo,
                CAST(importedFlag AS INTEGER) AS importedFlag,
                CAST(p3_cereal9mOk AS INTEGER) AS p3_cereal9mOk,
                CAST(p3_introCowMilk9mOk AS INTEGER) AS p3_introCowMilk9mOk,
                CAST(p3_introCowMilk9mOkConcerns AS INTEGER) AS p3_introCowMilk9mOkConcerns
            FROM formRourke2009 WHERE ID = ?
            """;
    private static final String COUNT = "SELECT COUNT(*) FROM formRourke2009";
    private static final String SOURCE = "42";
    private static final String CHECKED = "on";

    private Connection keeper;
    private FormJpa jpa;
    private JdbcTemplate jdbc;
    private PlatformTransactionManager transactions;
    private MockedStatic<SpringUtils> spring;
    private MockedStatic<CarlosProperties> properties;

    @BeforeEach
    void setUp() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:r09_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false;LOCK_TIMEOUT=250", "sa", "");
        keeper = source.getConnection();
        jdbc = new JdbcTemplate(source);
        jpa = FormJpa.h2(source);
        transactions = jpa.transactions;
        jdbc.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)");
        jdbc.update("INSERT INTO demographic VALUES (7), (8)");
        jdbc.execute("""
                CREATE TABLE formRourke2009 (
                    ID INT AUTO_INCREMENT PRIMARY KEY, demographic_no INT, c_birthRemarks VARCHAR(80),
                    p1_breastFeeding1wOk TINYINT, p1_breastFeeding1wNo TINYINT, p1_breastFeeding1wNotDiscussed TINYINT,
                    p1_formulaFeeding1wNotDiscussed TINYINT, p2_liquids6mNo TINYINT, p1_formulaFeeding1wNo TINYINT,
                    p1_hepatitisVaccine1mOk TINYINT, p1_hepatitisVaccine1mNo TINYINT,
                    importedFlag TINYINT, p3_cereal9mOk TINYINT, p3_cereal9mOkConcerns TINYINT,
                    p3_introCowMilk9mOk TINYINT, p3_introCowMilk9mOkConcerns TINYINT)
                """);
        jdbc.execute("""
                INSERT INTO formRourke2009 VALUES
                    (41,7,'previous',0,0,0,0,0,0,0,0,0,0,0,0,0),
                    (42,7,'original',1,0,NULL,0,1,7,1,0,NULL,1,0,0,1),
                    (43,8,'other',1,1,1,1,1,1,1,1,1,1,1,1,1)
                """);
        spring = mockStatic(SpringUtils.class);
        var writer = new Rourke2009DAO();
        ReflectionTestUtils.setField(writer, "entityManager", jpa.em);
        spring.when(() -> SpringUtils.getBean(Rourke2009DAO.class)).thenReturn(writer);
        var originals = mock(OriginalFormTable.class);
        ReflectionTestUtils.setField(writer, "originalFormTable", originals);
        spring.when(() -> SpringUtils.getBean(OriginalFormTable.class)).thenReturn(originals);
        spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(transactions);
        var manager = mock(DemographicManager.class);
        var dao = mock(DemographicExtDao.class);
        spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(manager);
        spring.when(() -> SpringUtils.getBean(DemographicExtDao.class)).thenReturn(dao);
        var config = mock(CarlosProperties.class);
        when(config.getProperty("db_type", "")).thenReturn("mysql");
        when(config.getProperty("save_as_xml", "false")).thenReturn("false");
        properties = mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(config);
    }

    @AfterEach
    void tearDown() throws SQLException {
        properties.close();
        spring.close();
        if (!keeper.getAutoCommit()) keeper.rollback();
        jpa.close();
        keeper.close();
    }

    @Test
    void shouldCheckOnlyLatestVisitFlagsBeforeLegacyExport() {
        var dao = SpringUtils.getBean(Rourke2009DAO.class);
        assertThat(dao.missingExportColumns()).isTrue();
        var columns = Rourke2009ChoiceHistory.mappedColumns(false).stream()
                .filter(name -> !List.of("ID", "demographic_no", "formCreated").contains(name))
                .map(name -> LegacyFormColumns.quote(name) + " TINYINT DEFAULT 0").toList();
        jdbc.execute("ALTER TABLE formRourke2009 RENAME TO otherForm");
        jdbc.execute("CREATE TABLE formRourke2009 (ID INT PRIMARY KEY, demographic_no INT, formCreated VARCHAR(10), " + String.join(",", columns) + ")");
        assertThat(dao.missingExportColumns()).isFalse();
        jdbc.update("""
                INSERT INTO formRourke2009 (ID, demographic_no, formCreated, p1_2ndSmokeNotDiscussed) VALUES
                    (1, 7, '2012-05-23', NULL), (2, 8, '2012-05-23', 1), (3, 9, '2012-05-23', 7)
                """);
        assertThat(dao.hasUnexportableVisit(7)).isTrue();
        assertThat(dao.hasUnexportableVisit(8)).isFalse();
        assertThat(dao.hasUnexportableVisit(9)).isTrue();
        jdbc.update("INSERT INTO formRourke2009 (ID, demographic_no, formCreated) VALUES (4, 7, '2012-05-23')");
        assertThat(dao.hasUnexportableVisit(7)).isFalse();
        jdbc.update("INSERT INTO formRourke2009 (ID, demographic_no) VALUES (5, 7)");
        assertThat(dao.hasUnexportableVisit(7)).isTrue();
        jdbc.update("UPDATE formRourke2009 SET formCreated = '0000-00-00' WHERE ID = 5");
        assertThat(dao.hasUnexportableVisit(7)).isTrue();
    }

    private static Properties submitted() {
        var post = new Properties();
        post.setProperty(PATIENT, "7");
        post.setProperty(FORM_ID, SOURCE);
        post.setProperty(ID, SOURCE);
        post.setProperty("c_birthRemarks", "updated");
        post.setProperty(CLEARED, "");
        post.setProperty(VERSION, "2");
        post.setProperty(CEREAL, CHECKED);
        post.setProperty(MILK_CONCERNS, CHECKED);
        return post;
    }

    private int assertAppend(Properties post, int selected, int alternative, int hint) throws SQLException {
        var original = jdbc.queryForMap(SELECT, 42);
        int saved = RourkeVisitWriter.edition(2009).saveFormRecord(post);
        assertThat(saved).isGreaterThan(43);
        assertThat(jdbc.queryForMap(SELECT, saved))
                .containsEntry(PATIENT, 7).containsEntry("c_birthRemarks", "updated")
                .containsEntry(OK, selected).containsEntry(NO, alternative)
                .containsEntry("p1_breastFeeding1wNotDiscussed", null)
                .containsEntry(HINT, hint).containsEntry(HIDDEN, 1)
                .containsEntry(UNKNOWN, 7).containsEntry("importedFlag", null)
                .containsEntry(CEREAL, 1).containsEntry(MILK, 0).containsEntry(MILK_CONCERNS, 1);
        assertThat(jdbc.queryForMap(SELECT, 42)).isEqualTo(original);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(4);
        return saved;
    }

    @ParameterizedTest
    @CsvSource({"'  unedited history  ',p2", "'',p3", ","})
    void shouldPreserveUnrenderedText_whenAppendingNotes(String history, String page) throws SQLException {
        jdbc.execute("ALTER TABLE formRourke2009 ADD c_famHistory TEXT");
        jdbc.execute("ALTER TABLE formRourke2009 ADD c_lastVisited CHAR(3)");
        jdbc.update("UPDATE formRourke2009 SET c_famHistory=?, c_lastVisited=? WHERE ID=42", history, page);
        String query = "SELECT c_famHistory, c_lastVisited FROM formRourke2009 WHERE ID=?";
        var original = jdbc.queryForMap(query, 42);
        var post = submitted();
        // A stray value in an obsolete client must not replace information it cannot display.
        post.setProperty("c_famHistory", "other");

        int saved = RourkeVisitWriter.edition(2009).saveFormRecord(post);

        assertThat(jdbc.queryForMap(query, saved)).isEqualTo(original);
        assertThat(jdbc.queryForMap(query, 42)).isEqualTo(original);
    }

    @ParameterizedTest
    @CsvSource({",on", "1,on", "unknown,on"})
    void shouldRejectUnconfirmedHint_whenOnlyClearListIsRecognized(String version, String value) {
        var post = submitted();
        if (version == null) post.remove(VERSION);
        else post.setProperty(VERSION, version);
        post.setProperty(HINT, value);
        assertRejected(post);
    }

    @Test
    void shouldRejectThePreviousVisitAndAllowTheLatestAcrossAnIdDigitBoundary() throws SQLException {
        jdbc.execute("ALTER TABLE formRourke2009 ALTER COLUMN ID RESTART WITH 100");
        var form = RourkeVisitWriter.edition(2009);
        var post = submitted();
        assertThat(form.saveFormRecord(post)).isEqualTo(100);
        assertThatThrownBy(() -> form.saveFormRecord(post)).isInstanceOf(StaleFormRevisionException.class);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(4);
        post.setProperty(ID, "100");
        post.setProperty(FORM_ID, "100");
        assertThat(form.saveFormRecord(post)).isEqualTo(101);
    }

    @Test
    void shouldAcceptAnAlreadyRecordedNotDiscussedAnswerFromAnOlderWindow() throws SQLException {
        jdbc.update("UPDATE formRourke2009 SET p1_formulaFeeding1wNotDiscussed = 1 WHERE ID = 42");
        var post = submitted();
        post.remove(VERSION);
        post.setProperty(HINT, CHECKED);
        assertAppend(post, 1, 0, 1);
    }

    @Test
    void shouldKeepRawCodesAndUnrenderedFields_whenOnlyNotesChange() throws SQLException {
        // Given an appointment number unrelated to the revision and a blank group displayed as a hint
        var post = submitted();
        post.setProperty("appointmentNo", "43");
        post.setProperty(OK, CHECKED);

        // When the note is saved, then the authorized form row alone supplies the physical flags
        assertAppend(post, 1, 0, 0);
    }

    @Test
    void shouldRetainCheckedFlag_whenMarkedPostOmitsControlWithoutClear() throws SQLException {
        // Given an omitted control with an empty list of changes
        var post = submitted();

        // When the post is saved, then the missing control is preserved
        assertAppend(post, 1, 0, 0);
    }

    @Test
    void shouldApplyClearAndConfirmedHint_whenClinicianChangesAnswers() throws SQLException {
        // Given an explicit clear and a deliberate Not Discussed selection
        var post = submitted();
        post.setProperty(CLEARED, OK);
        post.setProperty(HINT, CHECKED);

        // When the post is saved, then the two changes are recorded
        assertAppend(post, 0, 0, 1);
    }

    @Test
    void shouldReplaceSelectedAnswer_whenAnotherControlIsChosen() throws SQLException {
        // Given a replacement in a full post
        var post = submitted();
        post.setProperty(CLEARED, OK);
        post.setProperty(NO, CHECKED);

        // When the post is saved, then the opening answer is cleared
        assertAppend(post, 0, 1, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "42"})
    void shouldAcceptUnambiguousLegacyChanges_whenAlreadyOpenPageHasNoMarker(String selected) throws SQLException {
        // Given an older page that supplies the original row ID
        var post = submitted();
        post.remove(CLEARED);
        post.setProperty(FORM_ID, selected);
        post.setProperty(NO, "checked='checked'");

        // When the post is saved, then the rendered clear and replacement both apply
        assertAppend(post, 0, 1, 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    void shouldKeepFirstSaveDefaults_whenOpeningANewFormOnAChartWithHistory(String source) throws SQLException {
        // Given a new form with the JSP's default ID and two checked hints
        var post = submitted();
        post.setProperty(FORM_ID, source);
        post.setProperty(ID, "0");
        post.remove(CEREAL);
        post.remove(MILK_CONCERNS);
        post.setProperty("p1_breastFeeding1wNotDiscussed", CHECKED);
        post.setProperty(HINT, CHECKED);

        // When a genuine first revision is saved
        int saved = RourkeVisitWriter.edition(2009).saveFormRecord(post);

        // Then there is no inheritance from an earlier visit
        assertThat(jdbc.queryForMap(SELECT, saved)).containsEntry(OK, 0)
                .containsEntry(HIDDEN, 0).containsEntry(HINT, 1)
                .containsEntry("p1_breastFeeding1wNotDiscussed", 1);
    }

    @ParameterizedTest
    @CsvSource({"8,42,42", "7,41,41", "7,43,43", "7,42,41", "7,0,42", "7,-1,42", "7,42,0",
            "0,0,0", "-1,42,42", "7,2147483648,2147483648", "7,9x,42", "7,,", "7,-2,0"})
    void shouldRejectWithoutAppend_whenChartOrRevisionIsAmbiguous(String patient, String selected, String id) {
        // Given an inconsistent identity or a superseded row
        var post = submitted();
        post.setProperty(PATIENT, patient);
        if (selected == null) post.remove(FORM_ID);
        else post.setProperty(FORM_ID, selected);
        if (id == null) post.remove(ID);
        else post.setProperty(ID, id);

        // When the writer checks its source, then it refuses before inserting
        assertRejected(post);
    }

    @ParameterizedTest
    @CsvSource({"p2_liquids6mNo,on,''", "p1_formulaFeeding1wNo,on,''", "p1_formulaFeeding1wNotDiscussed,on,",
            "p1_breastFeeding1wOk,on,p1_breastFeeding1wOk", "p1_breastFeeding1wOk,other,''",
            "p1_breastFeeding1wOk,on,p1_breastFeeding1wNo", "p1_breastFeeding1wOk,on,missing",
            "p1_breastFeeding1wOk,on,p2_liquids6mNo", "p1_breastFeeding1wOkConcerns,on,''"})
    void shouldRejectWithoutAppend_whenChoiceIntentIsAmbiguous(String key, String value, String cleared) {
        // Given an ambiguous pre-upgrade hint, contradictory clear, or unsupported physical field
        var post = submitted();
        if (cleared == null) post.remove(CLEARED);
        else post.setProperty(CLEARED, cleared);
        post.setProperty(key, value);

        // When the writer checks the full post, then it refuses before inserting
        assertRejected(post);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseUnreviewedCerealProjection_whenAnOlderWindowWouldAlterMilkAnswers(boolean duplicated) {
        // Given a pre-upgrade screen showing cereal in place of milk
        var post = submitted();
        post.remove(CLEARED);
        if (duplicated) post.setProperty(MILK, CHECKED);
        else post.remove(MILK_CONCERNS);

        // When the legacy screen submits, then neither copied nor hidden choices are silently recorded
        assertRejected(post);
    }

    @Test
    void shouldAcceptDeliberateSelection_whenMarkerlessChangeDiffersFromOldDisplay() throws SQLException {
        // Given a pre-upgrade screen showing neither concern, and an intentional new selection
        jdbc.update("UPDATE formRourke2009 SET p3_introCowMilk9mOkConcerns = 0 WHERE ID = 42");
        var post = submitted();
        post.remove(CLEARED);
        post.setProperty(OK, CHECKED);

        // When the legacy screen submits, then the confirmed change survives
        assertAppend(post, 1, 0, 0);
    }

    @ParameterizedTest
    @CsvSource({"-1,false", "0,true", "42,false", "42,true"})
    void shouldRefuseNewVaccineConflict_whenBothOptionsArePosted(String source, boolean marked) {
        // Given a new visit or a previously unambiguous one-month hepatitis answer
        var post = submitted();
        post.setProperty(FORM_ID, source);
        if (!SOURCE.equals(source)) post.setProperty(ID, "0");
        if (!marked) post.remove(CLEARED);
        post.setProperty(VACCINE_OK, CHECKED);
        post.setProperty(VACCINE_NO, "checked='checked'");

        // When either version of the editor posts both options, then no row is inserted
        assertRejected(post);
    }

    @Test
    void shouldRefuseNewVaccineConflict_whenAnOmittedAnswerIsRetained() {
        // Given a marked post missing the explicit clear of the previous selection
        var post = submitted();
        post.setProperty(VACCINE_NO, CHECKED);

        // When merging the posted and retained flags, then the writer refuses the conflict
        assertRejected(post);
    }

    @Test
    void shouldRefuseNewVaccineConflict_whenThePreviousAnswerWasNo() {
        // Given a negative answer on the original revision
        jdbc.update("UPDATE formRourke2009 SET p1_hepatitisVaccine1mOk = 0, p1_hepatitisVaccine1mNo = 1 WHERE ID = 42");
        var post = submitted();
        post.setProperty(VACCINE_OK, CHECKED);

        // When an unmarked replacement would create a conflict, then no row is inserted
        assertRejected(post);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRetainHistoricalConflict_whenNeitherAnswerChanges(boolean marked) throws SQLException {
        // Given a source with both physical flags set
        jdbc.update("UPDATE formRourke2009 SET p1_hepatitisVaccine1mNo = 1 WHERE ID = 42");
        var post = submitted();
        if (!marked) post.remove(CLEARED);
        post.setProperty(VACCINE_OK, CHECKED);
        post.setProperty(VACCINE_NO, CHECKED);
        post.setProperty(OK, CHECKED);

        // When only the note changes
        int saved = assertAppend(post, 1, 0, 0);

        // Then both answers remain available for review
        assertThat(jdbc.queryForMap(SELECT, saved)).containsEntry(VACCINE_OK, 1).containsEntry(VACCINE_NO, 1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAllowExplicitVaccineCorrection_whenOneAnswerIsSelected(boolean marked) throws SQLException {
        // Given an ambiguous original and a deliberate single selection
        jdbc.update("UPDATE formRourke2009 SET p1_hepatitisVaccine1mNo = 1 WHERE ID = 42");
        var post = submitted();
        if (marked) post.setProperty(CLEARED, VACCINE_OK);
        else post.remove(CLEARED);
        post.setProperty(VACCINE_NO, CHECKED);
        post.setProperty(OK, CHECKED);

        // When the correction is saved
        int saved = assertAppend(post, 1, 0, 0);

        // Then the source stays intact and only the selected option remains on the new revision
        assertThat(jdbc.queryForMap(SELECT, saved)).containsEntry(VACCINE_OK, 0).containsEntry(VACCINE_NO, 1);
    }

    @Test
    void shouldRejectSupersededSave_whenAnotherConnectionCommitsFirst() throws SQLException {
        // Given a different connection holding only the chart lock, with the original revision still current
        keeper.setAutoCommit(false);
        lockPatientOnKeeper();
        var formRecord = RourkeVisitWriter.edition(2009);
        var post = submitted();

        // When the competing writer attempts an append, it cannot pass the chart lock.
        assertThatThrownBy(() -> formRecord.saveFormRecord(post))
                .isInstanceOfSatisfying(SQLException.class, failure -> assertThat(failure.getErrorCode()).isEqualTo(50200));
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(3);
        try (var winner = keeper.prepareStatement("""
                INSERT INTO formRourke2009 (ID, demographic_no, c_birthRemarks, p1_breastFeeding1wNo)
                VALUES (44, 7, 'concurrent visit', 1)
                """)) {
            assertThat(winner.executeUpdate()).isEqualTo(1);
        }
        keeper.commit();

        // Then retrying the original post refuses the now stale source, preserving the other clinician's edit.
        assertThatThrownBy(() -> formRecord.saveFormRecord(post)).isInstanceOf(StaleFormRevisionException.class);
        assertThat(jdbc.queryForMap(SELECT, 44)).containsEntry(NO, 1);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(4);
    }

    @Test
    void shouldHoldChartLockUntilCallerFinishes_whenJoiningAnExistingTransaction() throws SQLException {
        // Given an independent connection that can test the lock after the legacy helper returns
        keeper.setAutoCommit(false);
        var formRecord = RourkeVisitWriter.edition(2009);

        // When the calling transaction owns the append, the other connection still cannot lock the chart.
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertThatCode(() -> formRecord.saveFormRecord(submitted())).doesNotThrowAnyException();
            assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(4);
            assertThatThrownBy(this::lockPatientOnKeeper)
                    .isInstanceOfSatisfying(SQLException.class, failure -> assertThat(failure.getErrorCode()).isEqualTo(50200));
            status.setRollbackOnly();
        });

        // Then the caller's rollback releases the lock and undoes the insert on transactional H2.
        lockPatientOnKeeper();
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(3);
    }

    @Test
    void shouldReadActualVisitDatesAndRetainUntrimmedArchiveValues(@TempDir Path archive) throws Exception {
        jdbc.execute("ALTER TABLE formRourke2009 ADD formCreated DATE");
        jdbc.execute("ALTER TABLE formRourke2009 ADD c_birthDate DATE");
        jdbc.execute("ALTER TABLE formRourke2009 ADD formEdited TIMESTAMP");
        jdbc.execute("ALTER TABLE formRourke2009 ADD otherTime TIMESTAMP");
        jdbc.execute("UPDATE formRourke2009 SET formEdited = CURRENT_TIMESTAMP + INTERVAL '2' SECOND WHERE ID = 42");
        var config = CarlosProperties.getInstance();
        when(config.getProperty("save_as_xml", "false")).thenReturn("true");
        when(config.getProperty("form_record_path", "/root")).thenReturn(archive.toString());
        var post = submitted();
        post.setProperty("formCreated", "2026-01-02");
        post.setProperty("c_birthDate", "29/02/2024");
        post.setProperty("otherTime", "20260304101112");
        post.setProperty("c_birthRemarks", "  FAKE narrative  ");
        var form = RourkeVisitWriter.edition(2009);
        int saved = form.saveFormRecord(post);
        var dao = SpringUtils.getBean(Rourke2009DAO.class);
        var visit = dao.readVisit(7, saved);
        assertThat(visit).containsEntry("c_birthRemarks", "FAKE narrative").containsEntry("formCreated", "02/01/2026")
                .containsEntry("c_birthDate", "29/02/2024").containsEntry("otherTime", "2026/03/04 10:11:12")
                .containsEntry(OK, "checked='checked'").containsEntry(NO, "");
        assertThat(dao.readVisit(7, 41)).containsEntry("c_birthDate", "").containsEntry("otherTime", "");
        assertThatThrownBy(() -> dao.readVisit(8, saved)).isInstanceOf(SecurityException.class);
        try (var files = Files.list(archive)) {
            var snapshots = files.toList();
            assertThat(snapshots).hasSize(1);
            assertThat(Files.readString(snapshots.getFirst())).contains("  FAKE narrative  ", "sourceSha256");
        }

        post.setProperty(ID, Integer.toString(saved));
        post.setProperty(FORM_ID, Integer.toString(saved));
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertThatCode(() -> form.saveFormRecord(post)).doesNotThrowAnyException();
            status.setRollbackOnly();
        });
        try (var files = Files.list(archive)) {
            assertThat(files.toList()).hasSize(1);
        }
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(4);
    }

    @ParameterizedTest
    @ValueSource(strings = {"29/02/2023", "2024-02-30", "1/3/2025extra"})
    void shouldRejectInvalidDatesWithoutChangingTheVisit(String invalid) {
        jdbc.execute("ALTER TABLE formRourke2009 ADD p1_date1w DATE");
        var post = submitted();
        post.setProperty("p1_date1w", invalid);
        assertThatThrownBy(() -> RourkeVisitWriter.edition(2009).saveFormRecord(post))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid Rourke visit date or time");
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(3);
    }

    @Test
    void shouldKeepBlankDateAndTimeNullAndStampDateOnlyEditColumns() throws SQLException {
        jdbc.execute("ALTER TABLE formRourke2009 ADD formEdited DATE");
        jdbc.execute("ALTER TABLE formRourke2009 ADD p1_date1w DATE");
        jdbc.execute("ALTER TABLE formRourke2009 ADD otherTime TIMESTAMP");
        var post = submitted();
        post.setProperty("p1_date1w", " ");
        post.setProperty("otherTime", "");
        int saved = RourkeVisitWriter.edition(2009).saveFormRecord(post);
        assertThat(jdbc.queryForMap("SELECT formEdited, p1_date1w, otherTime FROM formRourke2009 WHERE ID = ?", saved))
                .containsEntry("p1_date1w", null).containsEntry("otherTime", null).doesNotContainEntry("formEdited", null);
    }

    @Test
    void shouldReserveAfterBothHibernateTimestampRepresentations(@TempDir Path archive) throws SQLException {
        jdbc.execute("ALTER TABLE formRourke2009 ADD formEdited TIMESTAMP");
        jdbc.execute("ALTER TABLE formRourke2009 ADD otherTime TIMESTAMP");
        when(CarlosProperties.getInstance().getProperty("save_as_xml", "false")).thenReturn("true");
        when(CarlosProperties.getInstance().getProperty("form_record_path", "/root")).thenReturn(archive.toString());
        var context = mock(EntityManager.class, delegatesTo(jpa.em));
        var occupied = mock(Query.class, RETURNS_SELF);
        doReturn(occupied).when(context).createNativeQuery(startsWith("SELECT formEdited FROM formRourke2009"));
        var now = Timestamp.valueOf("2026-04-05 12:14:16");
        when(occupied.getResultList()).thenReturn(List.of(now, now.toLocalDateTime().plusSeconds(1)));
        ReflectionTestUtils.setField(SpringUtils.getBean(Rourke2009DAO.class), "entityManager", context);
        try (var clock = mockStatic(NativeFormArchive.class, CALLS_REAL_METHODS)) {
            clock.when(NativeFormArchive::currentSecond).thenReturn(now);
            int id = RourkeVisitWriter.edition(2009).saveFormRecord(submitted());
            assertThat(jdbc.queryForObject("SELECT formEdited FROM formRourke2009 WHERE ID = ?", Timestamp.class, id))
                    .isEqualTo(Timestamp.valueOf(now.toLocalDateTime().plusSeconds(2)));
        }
    }

    public static class ChangeEditTime implements org.h2.api.Trigger {
        @Override
        public void fire(Connection connection, Object[] before, Object[] after) {
            after[after.length - 1] = "missing".equals(after[2]) ? null : Timestamp.valueOf("2001-02-03 04:05:06");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "changed"})
    void shouldRollBackATransactionalVisitIfTheReservedArchiveTimeChanges(String condition, @TempDir Path archive) {
        jdbc.execute("ALTER TABLE formRourke2009 ADD formEdited TIMESTAMP");
        jdbc.execute("CREATE TRIGGER changedTime BEFORE INSERT ON formRourke2009 FOR EACH ROW CALL '" + ChangeEditTime.class.getName() + "'");
        when(CarlosProperties.getInstance().getProperty("save_as_xml", "false")).thenReturn("true");
        when(CarlosProperties.getInstance().getProperty("form_record_path", "/root")).thenReturn(archive.toString());
        var post = submitted();
        post.setProperty("c_birthRemarks", condition);
        assertThatThrownBy(() -> RourkeVisitWriter.edition(2009).saveFormRecord(post))
                .isInstanceOf(FormStorageUnavailableException.class);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(3);
        assertThat(archive).isEmptyDirectory();
    }

    @Test
    void shouldRollBackOnXmlConstructionFailure(@TempDir Path archive) {
        jdbc.execute("ALTER TABLE formRourke2009 ADD formEdited TIMESTAMP");
        when(CarlosProperties.getInstance().getProperty("save_as_xml", "false")).thenReturn("true");
        when(CarlosProperties.getInstance().getProperty("form_record_path", "/root")).thenReturn(archive.toString());
        try (var xml = mockStatic(JDBCUtil.class)) {
            xml.when(() -> JDBCUtil.formDocument(anyMap())).thenThrow(new ParserConfigurationException());
            assertThatThrownBy(() -> RourkeVisitWriter.edition(2009).saveFormRecord(submitted()))
                    .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(ParserConfigurationException.class);
        }
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseMissingInsertAcknowledgementOrGeneratedIdentity(boolean missingId) {
        var context = mock(EntityManager.class, delegatesTo(jpa.em));
        var result = mock(Query.class, RETURNS_SELF);
        if (missingId) {
            doReturn(result).when(context).createNativeQuery("SELECT LAST_INSERT_ID()");
            when(result.getSingleResult()).thenReturn(0);
        } else {
            doReturn(result).when(context).createNativeQuery(startsWith("INSERT INTO formRourke2009"));
            when(result.executeUpdate()).thenReturn(0);
        }
        ReflectionTestUtils.setField(SpringUtils.getBean(Rourke2009DAO.class), "entityManager", context);
        assertThatThrownBy(() -> RourkeVisitWriter.edition(2009).saveFormRecord(submitted()))
                .isInstanceOf(FormStorageUnavailableException.class);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(3);
    }

    @Test
    void shouldRollBackTransactionalInsert_whenReadingGeneratedIdFails() {
        // Given a checked SQL error after the native insert
        when(CarlosProperties.getInstance().getProperty("db_type", "")).thenReturn("unknown");
        var formRecord = RourkeVisitWriter.edition(2009);

        // When the insert fails to return an ID, then the writer preserves the checked error and rolls back.
        assertThatThrownBy(() -> formRecord.saveFormRecord(submitted()))
                .isInstanceOf(SQLException.class).hasMessageContaining("unrecognized");
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(3);
    }

    @Test
    void shouldRejectNewVisit_whenTheChartIsMissing() {
        // Given a valid new visit identity for a patient who no longer exists
        var post = submitted();
        post.setProperty(PATIENT, "9");
        post.setProperty(FORM_ID, "0");
        post.setProperty(ID, "0");

        // When the writer tries to acquire the chart lock, then no row is appended.
        assertRejected(post);
    }

    @Test
    void shouldRefuseAManualTransactionWithoutASpringTransaction() throws SQLException {
        // A local JDBC transaction alone must not satisfy the Spring transaction guard.
        keeper.setAutoCommit(false);
        assertThatThrownBy(() -> Rourke2009ChoiceHistory.retained(jpa.em, List.of(), submitted()))
                .isInstanceOf(SQLException.class).hasMessageContaining("writable transaction");
    }

    @Test
    void shouldRefuseAnUnjoinedEntityManagerEvenInsideASpringTransaction() {
        try (var other = jpa.em.getEntityManagerFactory().createEntityManager()) {
            new TransactionTemplate(transactions).executeWithoutResult(status ->
                    assertThatThrownBy(() -> Rourke2009ChoiceHistory.retained(other, List.of(), submitted()))
                            .isInstanceOf(SQLException.class).hasMessageContaining("writable transaction"));
        }
    }

    @Test
    void shouldRefuseAReadOnlySpringTransaction() {
        var readOnly = new TransactionTemplate(transactions);
        readOnly.setReadOnly(true);
        readOnly.executeWithoutResult(status ->
                assertThatThrownBy(() -> Rourke2009ChoiceHistory.retained(jpa.em, List.of(), submitted()))
                        .isInstanceOf(SQLException.class).hasMessageContaining("writable transaction"));
    }

    @Test
    void shouldRejectAVisitForAnExistingChartThatHasNoRourkeHistory() {
        assertThat(jdbc.update("INSERT INTO demographic VALUES (9)")).isOne();
        var post = submitted();
        post.setProperty(PATIENT, "9");
        assertRejected(post);
    }

    @Test
    void shouldNeverUseANewVisitSentinelAsThePatientIdentifier() {
        // Even a matching chart and a request for a new visit must not admit patient zero.
        assertThat(jdbc.update("INSERT INTO demographic VALUES (0)")).isOne();
        var post = submitted();
        post.setProperty(PATIENT, "0");
        post.setProperty(FORM_ID, "0");
        post.setProperty(ID, "0");
        assertRejected(post);
    }

    private void lockPatientOnKeeper() throws SQLException {
        try (var query = keeper.prepareStatement(
                "SELECT demographic_no FROM demographic WHERE demographic_no = 7 FOR UPDATE");
             var row = query.executeQuery()) {
            assertThat(row.next()).isTrue();
        }
    }

    private void assertRejected(Properties post) {
        var form = RourkeVisitWriter.edition(2009);
        assertThatThrownBy(() -> form.saveFormRecord(post)).isInstanceOf(StaleFormRevisionException.class);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(3);
    }
}
