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
package io.github.carlos_emr.carlos.form.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBooleanValueDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2020Dao;
import io.github.carlos_emr.carlos.form.FormStorageUnavailableException;
import io.github.carlos_emr.carlos.form.RourkeVisitWriter;
import io.github.carlos_emr.carlos.form.LegacyRourkeRevision;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormNote;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

/** Exercise the uninstalled editors through transactional DAO proxies and independent H2 connections. */
@Tag("integration")
@Tag("form")
class LegacyRourkeRevisionIntegrationTest {
    private static final String PATIENT = "demographic_no";
    private static final String ID = "formId";
    private static final String NOTE = "p1_immunization1w";
    private static final String OK = "p1_breastFeeding1wOk";
    private static final String NO = "p1_breastFeeding1wNo";
    private static final String CLEAR = "__clearedChoices";
    private static final String VERSION = "__choiceHistoryVersion";
    private static final String FIRST = "Original note";
    private static final String SECOND = "Updated note";
    private static final String PAGE3 = "p3_immunization";
    private static final String PAGE4 = "p4_immunization";
    private static final String BOUND = "__rourke2017NotesVersion";
    private static final String PROVIDER = "provider_no";
    private static final String AUTHOR = "111111";
    private static final String INSERT_NOTE = """
            INSERT INTO native_form_note(form_class, demographic_no, form_id, note_key, note_text, lastUpdateUser)
            VALUES (?, ?, ?, ?, ?, ?)
            """;
    private static final String ALL_FLAGS = "SELECT field_name FROM form_boolean_value ORDER BY form_id, field_name";

    private DriverManagerDataSource database;
    private JdbcTemplate jdbc;
    private SessionFactory factory;
    private JpaTransactionManager manager;
    private OriginalFormTable originals;
    private MockedStatic<SpringUtils> spring;

    @BeforeEach
    void setUp() {
        String url = "jdbc:h2:mem:legacy_rbr_" + UUID.randomUUID() + ";NON_KEYWORDS=VALUE;LOCK_TIMEOUT=250";
        database = new DriverManagerDataSource(url, "sa", "");
        jdbc = new JdbcTemplate(database);
        factory = new Configuration()
                .addAnnotatedClass(FormRourke2017.class)
                .addAnnotatedClass(FormRourke2020.class)
                .addAnnotatedClass(FormBooleanValue.class)
                .addAnnotatedClass(NativeFormNote.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.username", "sa")
                .setProperty("hibernate.connection.password", "")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
        jdbc.execute("DROP TABLE IF EXISTS native_form_note");
        jdbc.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)");
        jdbc.update("INSERT INTO demographic VALUES (7), (8)");
        jdbc.execute("ALTER TABLE formRourke2020 ADD archived TINYINT DEFAULT 0");
        manager = new JpaTransactionManager(factory);
        spring = mockStatic(SpringUtils.class);
        originals = mock(OriginalFormTable.class);
        spring.when(() -> SpringUtils.getBean(OriginalFormTable.class)).thenReturn(originals);
        var booleans = register(FormBooleanValueDao.class, new FormBooleanValueDao());
        var rourke2017 = new Rourke2017Dao();
        ReflectionTestUtils.setField(rourke2017, "formBooleanValueDao", booleans);
        ReflectionTestUtils.setField(rourke2017, "originalFormTable", originals);
        register(Rourke2017Dao.class, rourke2017);
        var rourke2020 = new Rourke2020Dao();
        ReflectionTestUtils.setField(rourke2020, "formBooleanValueDao", booleans);
        ReflectionTestUtils.setField(rourke2020, "originalFormTable", originals);
        register(Rourke2020Dao.class, rourke2020);
    }

    private <T> T register(Class<T> type, T target) {
        ReflectionTestUtils.setField(target, "entityManager",
                SharedEntityManagerCreator.createSharedEntityManager(factory));
        var advice = new TransactionInterceptor();
        advice.setTransactionManager(manager);
        advice.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(advice);
        T bean = type.cast(proxy.getProxy());
        spring.when(() -> SpringUtils.getBean(type)).thenReturn(bean);
        return bean;
    }

    @AfterEach
    void tearDown() {
        if (spring != null) spring.close();
        if (factory != null) factory.close();
    }

    private static RourkeVisitWriter editor(int year) {
        return RourkeVisitWriter.edition(year);
    }

    private static Properties post(int source, String note) {
        var post = new Properties();
        post.setProperty(ID, Integer.toString(source));
        post.setProperty(PATIENT, "7");
        post.setProperty(NOTE, note);
        post.setProperty(OK, "on");
        post.setProperty(VERSION, "2");
        post.setProperty(CLEAR, "");
        return post;
    }

    private List<String> notes(int year) {
        return jdbc.queryForList(year == 2017
                ? "SELECT p1_immunization1w FROM formRourke2017 ORDER BY ID"
                : "SELECT p1_immunization1w FROM formRourke2020 ORDER BY ID", String.class);
    }

    @Test
    void shouldRequireAnActiveWritableContextForThePatientLock() {
        var em = SharedEntityManagerCreator.createSharedEntityManager(factory);
        var draft = new FormRourke2017();
        draft.setDemographicNo(7);
        assertThatThrownBy(() -> LegacyRourkeRevision.requireCurrent(em, draft, "0"))
                .isInstanceOf(IllegalStateException.class).hasMessage("Missing form write transaction");
        var readOnly = new TransactionTemplate(manager);
        readOnly.setReadOnly(true);
        assertThatThrownBy(() -> readOnly.executeWithoutResult(status -> LegacyRourkeRevision.requireCurrent(em, draft, "0")))
                .isInstanceOf(IllegalStateException.class).hasMessage("Missing form write transaction");
        new TransactionTemplate(manager).executeWithoutResult(status -> {
            LegacyRourkeRevision.requireCurrent(em, draft, "0");
            var locked = LegacyRourkeRevision.lock2017(em, draft, post(0, FIRST), originals);
            assertThatThrownBy(() -> locked.appendNotes(em, draft)).isInstanceOf(SecurityException.class);
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldNeverLoadAChoiceSourceDifferentFromTheLockedRevision(int year) {
        var request = new Properties() {
            private int revisionsRead;

            @Override public String getProperty(String name) {
                if (ID.equals(name)) return revisionsRead++ == 0 ? "0" : "42";
                return super.getProperty(name);
            }
        };
        request.putAll(post(0, FIRST));
        if (year == 2017) {
            var earlier = new FormRourke2017();
            earlier.setDemographicNo(7);
            assertThatThrownBy(() -> SpringUtils.getBean(Rourke2017Dao.class).appendRevision(earlier, request))
                    .isInstanceOf(SecurityException.class);
        } else {
            var later = new FormRourke2020();
            later.setDemographicNo(7);
            assertThatThrownBy(() -> SpringUtils.getBean(Rourke2020Dao.class).appendRevision(later, request))
                    .isInstanceOf(SecurityException.class);
        }
        assertThat(notes(year)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldRejectOtherWindowAndContinueFromAcknowledgedRevision(int year) throws SQLException {
        // Given two windows viewing the same committed revision
        var first = editor(year);
        var other = editor(year);
        int original = first.saveFormRecord(post(0, FIRST));
        var current = post(original, SECOND);
        var stale = post(original, "Losing edit");
        current.remove(OK);
        current.setProperty(NO, "on");
        current.setProperty(CLEAR, OK);

        // When one window receives a save acknowledgement, the old full post cannot supersede it.
        int acknowledged = first.saveFormRecord(current);
        assertThatThrownBy(() -> other.saveFormRecord(stale)).isInstanceOf(StaleFormRevisionException.class);
        assertThat(notes(year)).containsExactly(FIRST, SECOND);
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK, NO);

        // Then an acknowledged edit can clear the newly saved choice, and a new visit remains independent.
        current.setProperty(ID, Integer.toString(acknowledged));
        current.setProperty(NOTE, "Follow-up");
        current.remove(NO);
        current.setProperty(CLEAR, NO);
        assertThat(first.saveFormRecord(current)).isGreaterThan(acknowledged);
        var nextVisit = post(-1, "Independent visit");
        nextVisit.remove(OK);
        assertThat(first.saveFormRecord(nextVisit)).isPositive();
        assertThat(first.saveFormRecord(post(0, "Another visit"))).isPositive();
        assertThat(notes(year)).containsExactly(FIRST, SECOND, "Follow-up", "Independent visit", "Another visit");
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK, NO, OK);
    }

    @ParameterizedTest
    @CsvSource({"2017,7", "2020,8", "2020,"})
    void shouldLeaveChoicesUntouchedWhenTheRevisionBelongsToAnotherEditionOrChart(
            int sourceYear, Integer targetPatient) throws SQLException {
        int id = editor(sourceYear).saveFormRecord(post(0, FIRST));
        BooleanValueForm source = sourceYear == 2017
                ? SpringUtils.getBean(Rourke2017Dao.class).find(id)
                : SpringUtils.getBean(Rourke2020Dao.class).find(id);
        assertThat(source.getId()).isEqualTo(id);
        assertThat(source.choiceOwner()).isEqualTo(7);
        assertThat(source.getBooleanValueMap()).containsOnlyKeys(OK);

        var target = new FormRourke2020();
        target.setDemographicNo(targetPatient);
        var request = post(id, SECOND);
        assertThatThrownBy(() -> target.preserveBooleanValues(request, _ -> source,
                FormRourke2020Constants.BOOLEAN_FIELD_NAMES, FormRourke2020Constants.BOOLEAN_FIELD_SUFFIXES))
                .isInstanceOf(SecurityException.class);
        assertThat(target.getBooleanValueMap()).isEmpty();
        assertThat(notes(sourceYear)).containsExactly(FIRST);
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK);
    }

    private void insertChoice(int year, int source, String field, Boolean value) {
        jdbc.update("INSERT INTO form_boolean_value (form_name, form_id, field_name, value) VALUES (?, ?, ?, ?)",
                "formRourke" + year, source, field, value);
    }

    private List<Boolean> storedChoices(String field) {
        return jdbc.queryForList("SELECT value FROM form_boolean_value WHERE field_name = ? ORDER BY form_id",
                Boolean.class, field);
    }

    @ParameterizedTest
    @CsvSource({"2017,p1_alcoholNotDiscussed", "2020,p1_alcoholNotDiscussed", "2020,p2_liquids6mOk"})
    void shouldRejectAnAmbiguousOmissionWithoutLosingAnUnrenderedChoice(int year, String hidden) throws SQLException {
        // Given a stored positive with a recognized name but no control on the old page
        var writer = editor(year);
        int original = writer.saveFormRecord(post(0, FIRST));
        insertChoice(year, original, hidden, true);
        var edit = post(original, SECOND);
        edit.remove(CLEAR);
        edit.remove(VERSION);

        // When a previous editor posts only its visible controls, refuse before either table changes.
        assertThatThrownBy(() -> writer.saveFormRecord(edit)).isInstanceOf(StaleFormRevisionException.class);
        assertThat(notes(year)).containsExactly(FIRST);
        assertThat(storedChoices(hidden)).containsExactly(true);
        assertThat(storedChoices(OK)).containsExactly(true);

        // Then a reopened editor can explicitly clear a visible answer and retain the hidden selection.
        edit.setProperty(VERSION, "2");
        edit.remove(OK);
        edit.setProperty(CLEAR, OK);
        assertThat(writer.saveFormRecord(edit)).isGreaterThan(original);
        assertThat(notes(year)).containsExactly(FIRST, SECOND);
        assertThat(storedChoices(hidden)).containsExactly(true, true);
        assertThat(storedChoices(OK)).containsExactly(true);
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldAcceptAnUnambiguousEarlierPostWithUnansweredAndAncillaryChoices(int year) throws SQLException {
        // Given one visible positive, explicit false and SQL NULL, and an unrelated imported key
        var writer = editor(year);
        int original = writer.saveFormRecord(post(0, FIRST));
        String empty = "p1_drugs";
        String ancillary = "c_pName";
        insertChoice(year, original, NO, false);
        insertChoice(year, original, empty, null);
        insertChoice(year, original, ancillary, true);

        // When a markerless note edit includes the visible positive and a new selection
        var edit = post(original, SECOND);
        edit.remove(CLEAR);
        edit.remove(VERSION);
        String selected = "p1_alcohol";
        edit.setProperty(selected, "on");
        assertThat(writer.saveFormRecord(edit)).isGreaterThan(original);

        // Then both visits retain their raw choices. Only the new visit has the new selection.
        assertThat(notes(year)).containsExactly(FIRST, SECOND);
        assertThat(storedChoices(OK)).containsExactly(true, true);
        assertThat(storedChoices(NO)).containsExactly(false, false);
        assertThat(storedChoices(empty)).containsExactly(null, null);
        assertThat(storedChoices(ancillary)).containsExactly(true, true);
        assertThat(storedChoices(selected)).containsExactly(true);
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldRequireExplicitRevisionAndMatchingChart(int year) throws SQLException {
        // Given valid ownership of the source only on chart seven
        var writer = editor(year);
        int source = writer.saveFormRecord(post(0, FIRST));
        var edited = post(source, SECOND);
        edited.setProperty(PATIENT, "8");
        assertThatThrownBy(() -> writer.saveFormRecord(edited)).isInstanceOf(SecurityException.class);

        // When a submitted formId is missing or malformed, the legacy hidden ID cannot start a new visit.
        edited.setProperty(PATIENT, "7");
        edited.setProperty("ID", "0");
        edited.remove(ID);
        assertThatThrownBy(() -> writer.saveFormRecord(edited)).isInstanceOf(StaleFormRevisionException.class);
        for (String invalid : List.of("", "  ", "-2", "00", "01", "2147483648", "1x")) {
            edited.setProperty(ID, invalid);
            assertThatThrownBy(() -> writer.saveFormRecord(edited)).isInstanceOf(StaleFormRevisionException.class);
        }

        // Then the chart is unchanged.
        assertThat(notes(year)).containsExactly(FIRST);
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK);
    }

    @ParameterizedTest
    @CsvSource({"2017,demographic", "2017,formRourke2017", "2017,form_boolean_value",
                "2020,demographic", "2020,formRourke2020", "2020,form_boolean_value"})
    void shouldRequireAllThreeBaseTablesForEditsAndNewVisits(int year, String table) throws SQLException {
        // Given a committed visit on a legacy schema without native_form_note or a ledger
        var writer = editor(year);
        int source = writer.saveFormRecord(post(0, FIRST));

        // When a participating table is missing or replaced by a readable view, no append may begin.
        jdbc.execute("ALTER TABLE " + table + " RENAME TO preserved");
        expectStorageRejection(writer, source);
        jdbc.execute("CREATE VIEW " + table + " AS SELECT * FROM preserved");
        expectStorageRejection(writer, source);

        // Then every original row survives, and the same revision is still editable after restoration.
        jdbc.execute("DROP VIEW " + table);
        jdbc.execute("ALTER TABLE preserved RENAME TO " + table);
        assertThat(notes(year)).containsExactly(FIRST);
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK);
        assertThat(writer.saveFormRecord(post(source, SECOND))).isGreaterThan(source);
    }

    private static void expectStorageRejection(RourkeVisitWriter writer, int source) {
        for (int revision : List.of(source, 0, -1)) {
            var submission = post(revision, SECOND);
            assertThatThrownBy(() -> writer.saveFormRecord(submission))
                    .isInstanceOf(FormStorageUnavailableException.class);
        }
    }

    private void installNotes() {
        jdbc.execute("""
                CREATE TABLE native_form_note (
                    form_class VARCHAR(64) NOT NULL, demographic_no INT NOT NULL, form_id INT NOT NULL,
                    note_key VARCHAR(64) NOT NULL, note_text CLOB NOT NULL, lastUpdateUser VARCHAR(100) NOT NULL,
                    PRIMARY KEY (form_class, demographic_no, form_id, note_key))
                """);
    }

    private static Properties bound(int source) {
        var posted = post(source, SECOND);
        posted.setProperty(PROVIDER, AUTHOR);
        posted.setProperty(BOUND, "1");
        return posted;
    }

    private static Map<String, String> reopen(int id) {
        return SpringUtils.getBean(Rourke2017Dao.class).supplementalNotes(7, id);
    }

    @Test
    void shouldReopen2017NotesCarryOmissionsAndRetainTheExactOriginalAfterAClear() throws SQLException {
        installNotes();
        var writer = editor(2017);
        var submitted = bound(-1);
        String raw = "\n  1 < 2 & </textarea> \r\nÉ–✓  ";
        submitted.setProperty(PAGE3, raw);
        submitted.setProperty(PAGE4, "");
        int first = writer.saveFormRecord(submitted);
        assertThat(reopen(first)).isEqualTo(Map.of(PAGE3, raw));
        jdbc.update(INSERT_NOTE, "Rourke2017", 8, first, PAGE4, "different patient", AUTHOR);
        jdbc.update(INSERT_NOTE, "Rourke2020", 7, first, PAGE4, "different edition", AUTHOR);
        assertThat(reopen(first)).isEqualTo(Map.of(PAGE3, raw));

        var edit = bound(first);
        edit.setProperty(PAGE3, raw.replace("\r\n", "\n"));
        edit.setProperty(PAGE4, "  ");
        edit.setProperty(PROVIDER, "222222");
        int next = writer.saveFormRecord(edit);
        assertThat(reopen(next)).isEqualTo(Map.of(PAGE3, raw, PAGE4, "  "));
        assertThat(jdbc.queryForList("SELECT lastUpdateUser FROM native_form_note WHERE form_id=?", String.class, next))
                .containsExactly("222222", "222222");

        var clear = bound(next);
        clear.setProperty(PAGE3, "");
        int last = writer.saveFormRecord(clear);
        assertThat(reopen(last)).isEqualTo(Map.of(PAGE3, "", PAGE4, "  "));
        assertThat(reopen(first)).isEqualTo(Map.of(PAGE3, raw));
        assertThat(reopen(next)).isEqualTo(Map.of(PAGE3, raw, PAGE4, "  "));
        assertThatThrownBy(() -> writer.saveFormRecord(clear)).isInstanceOf(StaleFormRevisionException.class);
        int independent = writer.saveFormRecord(bound(0));
        assertThat(reopen(independent)).isEmpty();
    }

    @Test
    void shouldRefuseAmbiguousCached2017EditsButAllowAFirstNoteAndAnAbsentControl() throws SQLException {
        installNotes();
        var writer = editor(2017);
        var old = post(0, FIRST);
        old.setProperty(PROVIDER, AUTHOR);
        old.setProperty(PAGE4, FIRST);
        int first = writer.saveFormRecord(old);
        assertThat(reopen(first)).isEqualTo(Map.of(PAGE4, FIRST));
        var edit = bound(first);
        edit.remove(BOUND);
        for (String cached : List.of("", SECOND)) {
            edit.setProperty(PAGE4, cached);
            assertThatThrownBy(() -> writer.saveFormRecord(edit)).isInstanceOf(StaleFormRevisionException.class);
        }
        edit.remove(PAGE4);
        edit.setProperty(BOUND, "unknown");
        assertThatThrownBy(() -> writer.saveFormRecord(edit)).isInstanceOf(StaleFormRevisionException.class);
        edit.remove(BOUND);
        int retained = writer.saveFormRecord(edit);
        assertThat(reopen(retained)).isEqualTo(Map.of(PAGE4, FIRST));
        assertThat(notes(2017)).containsExactly(FIRST, SECOND);
    }

    @Test
    void shouldPreserveAbsentAndBlankOnAPreMigration2017SchemaAndRefuseAnyNote() throws SQLException {
        var writer = editor(2017);
        var empty = bound(0);
        empty.setProperty(PAGE3, "");
        empty.setProperty(PAGE4, "");
        int first = writer.saveFormRecord(empty);
        assertThat(reopen(first)).isEmpty();
        for (int id : new int[]{0, first}) {
            var attempt = bound(id);
            attempt.setProperty(PAGE3, " ");
            assertThatThrownBy(() -> writer.saveFormRecord(attempt)).isInstanceOf(FormStorageUnavailableException.class);
        }
        assertThat(notes(2017)).containsExactly(SECOND);
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK);
    }

    @Test
    void shouldRefuseAViewOrRemovedNoteTableOnAMigrated2017Schema() throws SQLException {
        installNotes();
        var writer = editor(2017);
        var submission = bound(0);
        submission.setProperty(PAGE4, FIRST);
        int first = writer.saveFormRecord(submission);
        jdbc.execute("ALTER TABLE native_form_note RENAME TO preserved");
        jdbc.execute("CREATE VIEW native_form_note AS SELECT * FROM preserved");
        assertThatThrownBy(() -> writer.saveFormRecord(bound(first))).isInstanceOf(FormStorageUnavailableException.class);
        assertThatThrownBy(() -> reopen(first)).isInstanceOf(FormStorageUnavailableException.class);
        jdbc.execute("DROP VIEW native_form_note");
        jdbc.execute("CREATE TABLE native_form_ledger (record_id INT)");
        assertThatThrownBy(() -> writer.saveFormRecord(bound(first))).isInstanceOf(FormStorageUnavailableException.class);
        assertThatThrownBy(() -> reopen(first)).isInstanceOf(FormStorageUnavailableException.class);
        jdbc.execute("ALTER TABLE preserved RENAME TO native_form_note");
        assertThat(reopen(first)).isEqualTo(Map.of(PAGE4, FIRST));
        assertThat(notes(2017)).hasSize(1);
    }

    @Test
    void shouldRejectBad2017SourceOrNoteMetadataBeforeAppending() throws SQLException {
        installNotes();
        var writer = editor(2017);
        int first = writer.saveFormRecord(post(0, FIRST));
        var edit = bound(first);
        edit.setProperty(PAGE3, "a\0b");
        assertThatThrownBy(() -> writer.saveFormRecord(edit)).isInstanceOf(IllegalArgumentException.class);
        edit.setProperty(PAGE3, SECOND);
        edit.setProperty(PATIENT, "8");
        assertThatThrownBy(() -> writer.saveFormRecord(edit)).isInstanceOf(SecurityException.class);
        edit.setProperty(PATIENT, "7");
        edit.remove(PROVIDER);
        assertThatThrownBy(() -> writer.saveFormRecord(edit)).isInstanceOf(IllegalArgumentException.class);
        jdbc.update(INSERT_NOTE, "Rourke2017", 7, first, "unknown", FIRST, AUTHOR);
        assertThatThrownBy(() -> writer.saveFormRecord(bound(first))).isInstanceOf(IllegalStateException.class);
        assertThat(notes(2017)).containsExactly(FIRST);
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK);
    }

    @Test
    void shouldRollBack2017ParentFlagsAndNotesIfTheSecondNoteIsRefused() throws SQLException {
        installNotes();
        var writer = editor(2017);
        var original = bound(0);
        original.setProperty(PAGE3, FIRST);
        int first = writer.saveFormRecord(original);
        jdbc.execute("ALTER TABLE native_form_note ADD CONSTRAINT refuse_page4 CHECK (note_key <> 'p4_immunization')");
        var edit = bound(first);
        edit.setProperty(PAGE4, SECOND);
        assertThatThrownBy(() -> writer.saveFormRecord(edit)).hasRootCauseInstanceOf(SQLException.class);
        assertThat(reopen(first)).isEqualTo(Map.of(PAGE3, FIRST));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM native_form_note", Integer.class)).isOne();
        assertThat(notes(2017)).hasSize(1);
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK);
    }

    @Test
    void shouldRefuseAttachingAnOrphaned2017NoteToANewGeneratedRevision() {
        installNotes();
        jdbc.update(INSERT_NOTE, "Rourke2017", 7, 1, PAGE4, FIRST, AUTHOR);
        var writer = editor(2017);
        assertThatThrownBy(() -> writer.saveFormRecord(bound(0))).isInstanceOf(FormStorageUnavailableException.class);
        assertThat(notes(2017)).isEmpty();
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM native_form_note", Integer.class)).isOne();
    }

    @Test
    void shouldPreserveExactUndisplayed2017ColumnsWithoutReassigningThem() throws SQLException {
        var writer = editor(2017);
        int first = writer.saveFormRecord(post(0, FIRST));
        jdbc.update("UPDATE formRourke2017 SET c_lastVisited=NULL, c_riskFactors=' retained ' WHERE ID=?", first);
        for (String field : List.of("c_lastVisited", "c_riskFactors")) {
            for (int id : new int[]{0, first}) {
                var edit = post(id, SECOND);
                edit.setProperty(field, "unexpected");
                assertThatThrownBy(() -> writer.saveFormRecord(edit)).isInstanceOf(StaleFormRevisionException.class);
            }
        }
        assertThat(writer.saveFormRecord(post(first, SECOND))).isGreaterThan(first);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM formRourke2017 WHERE c_lastVisited IS NULL AND c_riskFactors=' retained '
                """, Integer.class)).isEqualTo(2);
        int independent = writer.saveFormRecord(post(0, "New visit"));
        assertThat(jdbc.queryForObject("SELECT c_riskFactors FROM formRourke2017 WHERE ID=?", String.class, independent))
                .isEmpty();
    }

    @Test
    void shouldCarryForwardOnlyUnrenderedColumnsFromLocked2020Source() throws SQLException {
        var writer = editor(2020);
        int first = writer.saveFormRecord(post(0, FIRST));
        assertThat(jdbc.update("""
                UPDATE formRourke2020
                   SET c_lastVisited='p5', c_riskFactors='prior', p5_1GiveDtRota=DATE '2024-01-02',
                       p5_1ExpDtRota=NULL, p5_1InjeRota=NULL, p5_2InjeRota='second', p5_3InjeRota='third',
                       p5_4CommentsPneu='prior comment', p4_immunization='formerly entered'
                 WHERE ID=?
                """, first)).isOne();

        var edit = post(first, SECOND);
        edit.setProperty("p4_immunization", "");
        int next = writer.saveFormRecord(edit);
        assertThat(next).isGreaterThan(first);
        assertThat(notes(2020)).containsExactly(FIRST, SECOND);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM formRourke2020
                 WHERE c_lastVisited='p5' AND c_riskFactors='prior' AND p5_1GiveDtRota=DATE '2024-01-02'
                   AND p5_1ExpDtRota IS NULL AND p5_1InjeRota IS NULL
                   AND p5_2InjeRota='second' AND p5_3InjeRota='third' AND p5_4CommentsPneu='prior comment'
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT p4_immunization FROM formRourke2020 ORDER BY ID", String.class))
                .containsExactly("formerly entered", "");

        assertThatThrownBy(() -> writer.saveFormRecord(edit)).isInstanceOf(StaleFormRevisionException.class);
        int independent = writer.saveFormRecord(post(0, "New visit"));
        assertThat(jdbc.queryForObject("SELECT p5_3InjeRota FROM formRourke2020 WHERE ID=?", String.class, independent))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"p5_1GiveDtRota", "p5_3InjeRota", "c_lastVisited", "c_riskFactors"})
    void shouldRejectUndisplayed2020FieldsOnNewAndExistingVisits(String key) throws SQLException {
        var writer = editor(2020);
        int first = writer.saveFormRecord(post(0, FIRST));
        for (int id : new int[]{0, first}) {
            var edit = post(id, SECOND);
            edit.setProperty(key, "unexpected");
            assertThatThrownBy(() -> writer.saveFormRecord(edit)).isInstanceOf(StaleFormRevisionException.class);
        }
        assertThat(notes(2020)).containsExactly(FIRST);
    }

    @Test
    void shouldRejectArchivedLatestAndEarlier2020Rows() throws SQLException {
        // Given an archived newest visit and an earlier active one
        var writer = editor(2020);
        int original = writer.saveFormRecord(post(0, FIRST));
        int newest = writer.saveFormRecord(post(original, SECOND));
        assertThat(jdbc.update("UPDATE formRourke2020 SET archived=1 WHERE ID=?", newest)).isOne();

        // When either window saves, then neither visit becomes current through a new append.
        assertThatThrownBy(() -> writer.saveFormRecord(post(original, "Old"))).isInstanceOf(StaleFormRevisionException.class);
        assertThatThrownBy(() -> writer.saveFormRecord(post(newest, "Hidden"))).isInstanceOf(StaleFormRevisionException.class);
        assertThat(jdbc.update("UPDATE formRourke2020 SET archived=NULL WHERE ID=?", newest)).isOne();
        assertThatThrownBy(() -> writer.saveFormRecord(post(newest, "Unknown"))).isInstanceOf(StaleFormRevisionException.class);
        assertThat(notes(2020)).containsExactly(FIRST, SECOND);
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK, OK);
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldRetainLockAndJoinOuterTransaction(int year) throws SQLException {
        // Given the first save is committed and a second JDBC connection can observe the chart
        var writer = editor(year);
        int source = writer.saveFormRecord(post(0, FIRST));
        try (var observer = database.getConnection();
             var lock = observer.prepareStatement("SELECT demographic_no FROM demographic WHERE demographic_no=7 FOR UPDATE")) {
            observer.setAutoCommit(false);
            // When the outer transaction keeps the writer open, the observer cannot acquire the chart.
            new TransactionTemplate(manager).executeWithoutResult(status -> {
                assertThatCode(() -> writer.saveFormRecord(post(source, SECOND))).doesNotThrowAnyException();
                assertThatThrownBy(lock::executeQuery)
                        .isInstanceOfSatisfying(SQLException.class, sql -> assertThat(sql.getErrorCode()).isEqualTo(50200));
                status.setRollbackOnly();
            });

            // Then rollback releases the chart and removes only the uncommitted revision.
            try (var rows = lock.executeQuery()) {
                assertThat(rows.next()).isTrue();
            }
            observer.rollback();
        }
        assertThat(notes(year)).containsExactly(FIRST);
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK);
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldRollBackParentAndChildrenWhenChoiceInsertFails(int year) throws SQLException {
        // Given a real child-table failure after allocating the new parent identity
        var writer = editor(year);
        int source = writer.saveFormRecord(post(0, FIRST));
        jdbc.execute("ALTER TABLE form_boolean_value ADD CONSTRAINT refuse_no CHECK (field_name <> 'p1_breastFeeding1wNo')");
        var edited = post(source, SECOND);
        edited.remove(OK);
        edited.setProperty(NO, "on");
        edited.setProperty(CLEAR, OK);

        // When the insert fails, then the original answers and text remain the only rows.
        assertThatThrownBy(() -> writer.saveFormRecord(edited)).hasRootCauseInstanceOf(SQLException.class);
        assertThat(notes(year)).containsExactly(FIRST);
        assertThat(jdbc.queryForList(ALL_FLAGS, String.class)).containsExactly(OK);
    }
}
