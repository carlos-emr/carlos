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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Exercise the legacy writer with updatable result sets. Simulate the read-only flag H2 ignores. */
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
        transactions = new DataSourceTransactionManager(source);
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
        spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
        var records = mock(RecordDirectory.class);
        spring.when(() -> SpringUtils.getBean(RecordDirectory.class)).thenReturn(records);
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
        keeper.close();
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

    private void assertAppend(Properties post, int selected, int alternative, int hint) throws SQLException {
        var original = jdbc.queryForMap(SELECT, 42);
        new FrmRourke2009Record().saveFormRecord(post);
        // H2 stores the legacy explicit ID=0 instead of allocating MySQL's next sequence value.
        assertThat(jdbc.queryForMap(SELECT, 0))
                .containsEntry(PATIENT, 7).containsEntry("c_birthRemarks", "updated")
                .containsEntry(OK, selected).containsEntry(NO, alternative)
                .containsEntry("p1_breastFeeding1wNotDiscussed", null)
                .containsEntry(HINT, hint).containsEntry(HIDDEN, 1)
                .containsEntry(UNKNOWN, 7).containsEntry("importedFlag", null)
                .containsEntry(CEREAL, 1).containsEntry(MILK, 0).containsEntry(MILK_CONCERNS, 1);
        assertThat(jdbc.queryForMap(SELECT, 42)).isEqualTo(original);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(4);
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

        new FrmRourke2009Record().saveFormRecord(post);

        assertThat(jdbc.queryForMap(query, 0)).isEqualTo(original);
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
        new FrmRourke2009Record().saveFormRecord(post);

        // Then there is no inheritance from an earlier visit
        assertThat(jdbc.queryForMap(SELECT, 0)).containsEntry(OK, 0)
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
        assertAppend(post, 1, 0, 0);

        // Then both answers remain available for review
        assertThat(jdbc.queryForMap(SELECT, 0)).containsEntry(VACCINE_OK, 1).containsEntry(VACCINE_NO, 1);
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
        assertAppend(post, 1, 0, 0);

        // Then the source stays intact and only the selected option remains on the new revision
        assertThat(jdbc.queryForMap(SELECT, 0)).containsEntry(VACCINE_OK, 0).containsEntry(VACCINE_NO, 1);
    }

    @Test
    void shouldRejectSupersededSave_whenAnotherConnectionCommitsFirst() throws SQLException {
        // Given a different connection holding only the chart lock, with the original revision still current
        keeper.setAutoCommit(false);
        lockPatientOnKeeper();
        var formRecord = new FrmRourke2009Record();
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
        assertThatThrownBy(() -> formRecord.saveFormRecord(post)).isInstanceOf(RehabSubmission.Stale.class);
        assertThat(jdbc.queryForMap(SELECT, 44)).containsEntry(NO, 1);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(4);
    }

    @Test
    void shouldHoldChartLockUntilCallerFinishes_whenJoiningAnExistingTransaction() throws SQLException {
        // Given an independent connection that can test the lock after the legacy helper returns
        keeper.setAutoCommit(false);
        var formRecord = new FrmRourke2009Record();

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
    void shouldRollBackTransactionalInsert_whenReadingGeneratedIdFails() {
        // Given a checked SQL error after the updatable result set inserts its row
        when(CarlosProperties.getInstance().getProperty("db_type", "")).thenReturn("unknown");
        var formRecord = new FrmRourke2009Record();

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
    void shouldRefuseAManualConnectionWithoutASpringTransaction() throws SQLException {
        // A local JDBC transaction alone must not satisfy the Spring transaction guard.
        keeper.setAutoCommit(false);
        assertThatThrownBy(() -> Rourke2009ChoiceHistory.retained(keeper, submitted()))
                .isInstanceOf(SQLException.class).hasMessageContaining("writable transaction");
    }

    @Test
    void shouldRefuseAnAutoCommitConnectionEvenInsideASpringTransaction() throws SQLException {
        assertThat(keeper.getAutoCommit()).isTrue();
        new TransactionTemplate(transactions).executeWithoutResult(status ->
                assertThatThrownBy(() -> Rourke2009ChoiceHistory.retained(keeper, submitted()))
                        .isInstanceOf(SQLException.class).hasMessageContaining("writable transaction"));
    }

    @Test
    void shouldRefuseAReadOnlyConnectionInsideASpringTransaction() throws SQLException {
        // H2 ignores setReadOnly. Isolate this condition from both transaction checks.
        var readOnly = mock(Connection.class);
        when(readOnly.getAutoCommit()).thenReturn(false);
        when(readOnly.isReadOnly()).thenReturn(true);
        new TransactionTemplate(transactions).executeWithoutResult(status ->
                assertThatThrownBy(() -> Rourke2009ChoiceHistory.retained(readOnly, submitted()))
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
        var form = new FrmRourke2009Record();
        assertThatThrownBy(() -> form.saveFormRecord(post)).isInstanceOf(RehabSubmission.Stale.class);
        assertThat(jdbc.queryForObject(COUNT, Integer.class)).isEqualTo(3);
    }
}
