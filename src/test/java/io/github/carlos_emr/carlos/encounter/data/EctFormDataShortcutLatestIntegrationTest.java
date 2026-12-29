/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.data;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.StudyDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.form.data.FrmData;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.util.ReflectionTestUtils;
import jakarta.persistence.EntityManager;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

/**
 * Pins the contract behind the eChart Forms module item (issue #4678): the row the item is
 * dated from, {@link EctFormData#getShortcutLatestPatientForm(String, String)}, is the row its
 * {@code formId=latest} link opens, {@link FrmData#getShortcutFormValue(String, String)}.
 *
 * <p>Both lookups run against an isolated H2 database owned by each test: the form registry
 * through the real {@code EncounterFormDaoImpl}, and the Growth rows through the real Growth JPA
 * DAO. Only the thread-scoped Spring bean lookup is mocked. The table has just its headers, which
 * proves that the list and shortcut projections do not load every form field. Each test owns the
 * registry and database, so reused forks cannot retain another test's mock DAO.</p>
 */
@Tag("integration")
@Tag("form")
@Tag("encounter")
@DisplayName("Forms module item row agrees with the latest form shortcut")
@ExtendWith(MockInvocationReleaseExtension.class)
class EctFormDataShortcutLatestIntegrationTest {
    private static final String FORM_NAME = "Growth 0-36m";
    private static final String FORM_TABLE = "formGrowth0_36";
    private static final String FORM_PATH = "../form/formGrowth0_36.jsp?demographic_no=";
    private static final String PATIENT = "101";
    private static final String OTHER_PATIENT = "202";

    private io.github.carlos_emr.carlos.test.base.NativeDaoTestDatabase nativeDatabase;
    private Connection keeper;
    private JdbcTemplate jdbc;
    private MockedStatic<SpringUtils> spring;
    private LocalContainerEntityManagerFactoryBean persistence;
    private EntityManager entityManager;

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:form_item_latest_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        // Closing the final connection destroys this test's database, including on failure.
        keeper = source.getConnection();
        jdbc = new JdbcTemplate(source);
        jdbc.execute("CREATE TABLE " + FORM_TABLE + " (ID INT PRIMARY KEY, demographic_no INT NOT NULL,"
                + " formCreated DATE NULL, formEdited TIMESTAMP NULL)");
        persistence = new LocalContainerEntityManagerFactoryBean();
        persistence.setDataSource(source);
        persistence.setPackagesToScan("io.github.carlos_emr.carlos.form.model");
        persistence.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        persistence.setJpaPropertyMap(java.util.Map.of("hibernate.hbm2ddl.auto", "none"));
        persistence.afterPropertiesSet();
        entityManager = persistence.getObject().createEntityManager();
        FormGrowth0To36Dao growth = new FormGrowth0To36Dao();
        ReflectionTestUtils.setField(growth, "entityManager", entityManager);

        var registration = new EncounterForm();
        registration.setFormName(FORM_NAME);
        registration.setFormTable(FORM_TABLE);
        registration.setFormValue(FORM_PATH);
        nativeDatabase = new io.github.carlos_emr.carlos.test.base.NativeDaoTestDatabase(source);
        var forms = nativeDatabase.dao(io.github.carlos_emr.carlos.commn.dao.EncounterFormDaoImpl.class);
        nativeDatabase.transaction(() -> forms.persist(registration));
        spring = mockStatic(SpringUtils.class);
        spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
        spring.when(() -> SpringUtils.getBean(EncounterFormDao.class)).thenReturn(forms);
        spring.when(() -> SpringUtils.getBean(StudyDao.class)).thenReturn(nativeDatabase.dao(StudyDao.class));
        spring.when(() -> SpringUtils.getBean(FormGrowth0To36Dao.class)).thenReturn(growth);
    }

    @AfterEach
    void closeOwnedDatabase() throws SQLException {
        try {
            LegacyJdbcQuery.releaseThreadResources();
        } finally {
            try {
                if (entityManager != null) entityManager.close();
                if (persistence != null) persistence.destroy();
                if (spring != null) spring.close();
            } finally {
                if (nativeDatabase != null) nativeDatabase.close();
                if (keeper != null) keeper.close();
            }
        }
    }

    @Test
    @DisplayName("should date the item from the row the shortcut opens when creation and edit order disagree")
    void shouldSelectShortcutRow_whenOlderCreatedRowWasEditedLater() throws SQLException {
        // Row 10 was created first but updated in place after row 20 was created.
        insert(10, PATIENT, "2026-01-05", "2026-03-09 14:00:00");
        insert(20, PATIENT, "2026-02-10", "2026-02-10 09:00:00");

        EctFormData.PatientForm selected = assertAgreesWithShortcut(PATIENT, "10");

        assertThat(selected.getEdited()).isEqualTo("09-03-2026 14:00:00");
        // The creation-ordered list the module used before #4678 leads with the other row.
        assertThat(Arrays.stream(EctFormData.getPatientForms(PATIENT, FORM_TABLE))
                .min(EctFormData.PatientForm.CREATED_DATE_COMPARATOR).orElseThrow().getFormId()).isEqualTo("20");
    }

    @Test
    void shouldPreserveLegacyXmlFormDates_whenHistoryUsesFormNumbers() {
        jdbc.execute("CREATE TABLE form (form_no INT PRIMARY KEY, demographic_no INT, form_date TIMESTAMP)");
        jdbc.update("INSERT INTO form VALUES (21,101,'2026-03-09 14:00:00'),(22,202,'2026-04-01 09:00:00')");
        var forms = EctFormData.getPatientFormsAsArrayList(PATIENT, "XML", "form");
        assertThat(forms).hasSize(1);
        assertThat(forms.get(0).getFormId()).isEqualTo("21");
        assertThat(forms.get(0).getTable()).isEqualTo("form");
        assertThat(forms.get(0).getCreated()).isEqualTo("09-03-2026");
        assertThat(forms.get(0).getEdited()).isEqualTo("09-03-2026 00:00:00");
        assertThat(EctFormData.getGroupedPatientFormsAsArrayList(PATIENT, "XML", "form", null))
                .extracting(EctFormData.PatientForm::getFormId).containsExactly("21");
    }

    @Test
    void shouldKeepBpmhFormsWithMissingDates_whenReadingAndSortingPatientHistory() {
        String table = "formBPMH";
        var registration = new EncounterForm();
        registration.setFormName("BPMH");
        registration.setFormTable(table);
        registration.setFormValue("../formBPMH.do?demographic_no=");
        var forms = nativeDatabase.dao(io.github.carlos_emr.carlos.commn.dao.EncounterFormDaoImpl.class);
        nativeDatabase.transaction(() -> forms.persist(registration));
        jdbc.execute("CREATE TABLE formBPMH (ID INT PRIMARY KEY, demographic_no INT, formCreated DATE, formEdited DATE)");
        jdbc.update("INSERT INTO formBPMH VALUES (23,101,NULL,NULL),(24,101,'2026-03-09',NULL),"
                + "(25,101,NULL,'2026-03-10'),(26,202,NULL,'2026-03-11')");

        var history = Arrays.stream(EctFormData.getPatientForms(PATIENT, table))
                .sorted(EctFormData.PatientForm.EDITED_DATE_COMPARATOR).toList();
        assertThat(history).extracting(EctFormData.PatientForm::getFormId).containsExactly("25", "24", "23");
        assertThat(history).extracting(EctFormData.PatientForm::getEdited)
                .containsExactly("10-03-2026 00:00:00", null, null);
        assertThat(history).extracting(EctFormData.PatientForm::getCreated)
                .containsExactly(null, "09-03-2026", null);

        // Check the separate registered-table lookup for forms without a dedicated DAO.
        jdbc.update("INSERT INTO formBPMH VALUES (27,101,NULL,'2026-03-10'),(28,101,NULL,NULL)");
        var shortcut = EctFormData.getShortcutLatestPatientForm(PATIENT, table);
        assertThat(shortcut.getFormId()).isEqualTo("27");
        assertThat(shortcut.getTable()).isEqualTo(table);
        assertThat(shortcut.getEdited()).isEqualTo("10-03-2026 00:00:00");
        assertThat(EctFormData.getShortcutLatestPatientForm("303", table)).isNull();
    }

    @Test
    void shouldReadOnlyOneGrowthVersion_whenResolvingTheLatestShortcut() {
        insert(10, PATIENT, null, "2026-03-09 14:00:00");
        insert(20, PATIENT, null, "2026-03-09 14:00:00");
        insert(30, PATIENT, "2026-04-01", null);
        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            stats.clear();
            var selected = EctFormData.getShortcutLatestPatientForm(PATIENT, " " + FORM_TABLE + " ");
            assertThat(selected.getFormId()).isEqualTo("20");
            assertThat(selected.getTable()).isEqualTo(FORM_TABLE);
            assertThat(selected.getCreated()).isNull();
            assertThat(stats.getQueryExecutionCount()).isOne();
            assertThat(stats.getQueries()).singleElement().satisfies(query ->
                    assertThat(stats.getQueryStatistics(query).getExecutionRowCount()).isOne());
        } finally {
            stats.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    @DisplayName("should agree with the shortcut when the newest row is also the most recently edited")
    void shouldSelectNewestRow_whenRowsAreInsertedPerSave() throws SQLException {
        insert(10, PATIENT, "2026-01-05", "2026-01-05 08:00:00");
        insert(20, PATIENT, "2026-02-10", "2026-02-10 09:00:00");

        assertAgreesWithShortcut(PATIENT, "20");
    }

    @ParameterizedTest(name = "newest inserted first: {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("should choose the highest ID when edit times tie, whatever the insertion order")
    void shouldSelectHighestId_whenEditTimesTie(boolean newestFirst) throws SQLException {
        insert(newestFirst ? 20 : 10, PATIENT, newestFirst ? "2026-01-05" : "2026-02-10", "2026-03-04 10:20:30");
        insert(newestFirst ? 10 : 20, PATIENT, newestFirst ? "2026-02-10" : "2026-01-05", "2026-03-04 10:20:30");

        assertAgreesWithShortcut(PATIENT, "20");
    }

    @Test
    @DisplayName("should compare sub-second edit precision the way the database does")
    void shouldSelectLaterFraction_whenEditsShareTheSameSecond() throws SQLException {
        insert(10, PATIENT, "2026-01-05", "2026-03-04 10:20:30.900");
        insert(20, PATIENT, "2026-02-10", "2026-03-04 10:20:30.100");

        assertAgreesWithShortcut(PATIENT, "10");
    }

    @Test
    @DisplayName("should prefer a dated row over a higher ID that has no edit time")
    void shouldSelectDatedRow_whenHigherIdHasNoEditTime() throws SQLException {
        insert(900, PATIENT, "2026-04-01", null);
        insert(10, PATIENT, "2026-01-05", "2026-03-04 10:20:30");

        assertAgreesWithShortcut(PATIENT, "10");
    }

    @Test
    @DisplayName("should choose the highest ID when no row has an edit time")
    void shouldSelectHighestId_whenNoRowHasAnEditTime() throws SQLException {
        insert(30, PATIENT, "2026-04-01", null);
        insert(40, PATIENT, "2026-01-05", null);

        assertAgreesWithShortcut(PATIENT, "40");
    }

    @Test
    @DisplayName("should ignore another patient's later and higher-numbered rows")
    void shouldSelectOwnRow_whenAnotherPatientHasLaterRows() throws SQLException {
        insert(10, PATIENT, "2026-01-05", "2026-03-04 10:20:30");
        insert(20, PATIENT, "2026-02-10", "2026-02-10 09:00:00");
        insert(900, OTHER_PATIENT, "2030-01-02", "2030-01-02 12:00:00");

        EctFormData.PatientForm selected = assertAgreesWithShortcut(PATIENT, "10");
        assertThat(selected.getDemoNo()).isEqualTo(PATIENT);
        assertAgreesWithShortcut(OTHER_PATIENT, "900");
    }

    @Test
    @DisplayName("should report no started form when only another patient has rows")
    void shouldReturnNull_whenPatientHasNoRows() throws SQLException {
        insert(900, OTHER_PATIENT, "2030-01-02", "2030-01-02 12:00:00");

        assertThat(EctFormData.getShortcutLatestPatientForm(PATIENT, FORM_TABLE)).isNull();
        assertThat(new FrmData().getShortcutFormValue(PATIENT, FORM_NAME)).containsExactly(FORM_PATH, "0");
    }

    @Test
    void shouldUseTypedHistoryForStudyAndListReads_whenGrowthIsRegistered() throws SQLException {
        // The Growth registration persisted in setUp is the encounterForm row the study joins to.
        jdbc.execute("CREATE TABLE study (study_no VARCHAR(20), form_name VARCHAR(100))");
        jdbc.update("INSERT INTO study VALUES (?, ?)", "growth-study", FORM_NAME);
        insert(10, PATIENT, "2026-01-05", "2026-03-09 14:00:00");
        insert(20, PATIENT, "2026-02-10", "2026-02-10 09:00:00");
        insert(900, OTHER_PATIENT, "2030-01-02", "2030-01-02 12:00:00");
        FrmData data = new FrmData();
        assertThat(data.getPatientForms(PATIENT, FORM_TABLE)).extracting(FrmData.PatientForm::getFormId)
                .containsExactly("20", "10");
        var current = data.getCurrentPatientForm(PATIENT, "growth-study");
        assertThat(current.getFormId()).isEqualTo("20");
        assertThat(current.getCreated()).isEqualTo("26/02/10");
        assertThat(current.getEdited()).isEqualTo("26/02/10");
        assertThat(data.getCurrentPatientForm("303", "growth-study")).isNull();
        assertAgreesWithShortcut(PATIENT, "10");
    }

    private EctFormData.PatientForm assertAgreesWithShortcut(String patient, String expectedId) throws SQLException {
        String[] shortcut = new FrmData().getShortcutFormValue(patient, FORM_NAME);
        EctFormData.PatientForm selected = EctFormData.getShortcutLatestPatientForm(patient, FORM_TABLE);

        assertThat(shortcut).containsExactly(FORM_PATH, expectedId);
        assertThat(selected).isNotNull();
        assertThat(selected.getFormId()).isEqualTo(expectedId);
        return selected;
    }

    private void insert(int id, String patient, String created, String edited) {
        jdbc.update("INSERT INTO " + FORM_TABLE + " (ID, demographic_no, formCreated, formEdited) VALUES (?, ?, ?, ?)",
                id, Integer.valueOf(patient), created == null ? null : Date.valueOf(created),
                edited == null ? null : Timestamp.valueOf(edited));
    }
}
