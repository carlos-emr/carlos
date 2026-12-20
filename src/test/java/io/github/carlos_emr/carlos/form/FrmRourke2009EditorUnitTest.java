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

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2009DAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.sql.SQLException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
@Tag("read")
@DisplayName("Rourke 2009 identity in the legacy editor and reports")
class FrmRourke2009EditorUnitTest extends CarlosUnitTestBase {
    private static final int PATIENT = 7;
    private static final int SOURCE = 42;
    private static final String NAME = "c_pName";
    private static final String BIRTH = "c_birthDate";
    private static final String POSTAL = "c_fsa";
    private static final String START = "__startDate";
    private static final String UPDATED = "updated";
    private static final String STORED_NAME = "Historic";
    private static final String STORED_DATE = "01/03/2018";
    private static final String CURRENT_NAME = "Example, Sam (Sammy)";
    private static final String CURRENT_DATE = "29/02/2020";
    private static final String CURRENT_PREFIX = "K1A";
    private static final String UNCHANGED = "false";
    private static final String READ = "SELECT * FROM formRourke2009 WHERE demographic_no = ? AND ID = ?";
    private final LoggedInInfo actor = mock(LoggedInInfo.class);

    @Test
    @DisplayName("should select the latest revision for this patient regardless of creation date")
    @SuppressWarnings("unchecked")
    void shouldFindLatestRevision_forSelectedChart() {
        // Given a patient with visits, then one without visits
        var manager = mock(EntityManager.class);
        TypedQuery<Integer> query = mock(TypedQuery.class);
        String jpql = "select max(r.id) from FormRourke2009 r where r.demographicNo = :patient";
        when(manager.createQuery(jpql, Integer.class)).thenReturn(query);
        when(query.setParameter("patient", PATIENT)).thenReturn(query);
        when(query.getSingleResult()).thenReturn(43, (Integer) null);
        var dao = new Rourke2009DAO() {
            { entityManager = manager; }
        };

        // When only the revision identifier is selected
        var latest = dao.latestRevision(PATIENT);
        var absent = dao.latestRevision(PATIENT);

        // Then no historical flags need to be converted into primitives
        assertThat(latest).isEqualTo(43);
        assertThat(absent).isNull();
    }

    @ParameterizedTest
    @CsvSource({"42,true,true,true", "43,true,true,false", "42,false,true,false", "42,true,false,false"})
    @DisplayName("should suggest chart changes only in an authorized editor for the latest visit")
    void shouldLimitChartChanges_toWritableLatestRevision(int latest, boolean writable, boolean readable,
                                                          boolean refresh) throws SQLException {
        // Given a chart whose name, birth date and postal prefix have changed since the visit
        var form = recordWithCurrentChart();
        editorAccess(writable, readable);
        if (writable && readable) {
            when(createAndRegisterMock(Rourke2009DAO.class).latestRevision(PATIENT)).thenReturn(latest);
        }
        var stored = new Properties();
        stored.setProperty(NAME, STORED_NAME);
        stored.setProperty(BIRTH, STORED_DATE);
        stored.setProperty(POSTAL, "H0H");
        try (var readers = visits(stored)) {
            // When the same revision is opened for editing and for a historical report
            var edit = form.getEditorRecord(actor, PATIENT, SOURCE);
            var report = form.getFormRecord(actor, PATIENT, SOURCE);

            // Then the report and its age axis always retain the recorded identity
            assertThat(edit).containsEntry(UPDATED, Boolean.toString(refresh))
                    .containsEntry(NAME, refresh ? CURRENT_NAME : STORED_NAME)
                    .containsEntry(BIRTH, refresh ? CURRENT_DATE : STORED_DATE)
                    .containsEntry(POSTAL, refresh ? CURRENT_PREFIX : "H0H")
                    .containsEntry(START, refresh ? "28/02/2022" : "01/03/2020");
            assertThat(report).containsAllEntriesOf(stored).containsEntry(UPDATED, UNCHANGED)
                    .containsEntry(START, "01/03/2020");
            assertThat(readers.constructed()).hasSize(2);
        }
    }

    @Test
    @DisplayName("should preserve a blank recorded birth date in a historical report")
    void shouldKeepBirthDateAbsent_whenSavedVisitHasNoDate() throws SQLException {
        // Given a historical visit with no recorded birth date
        var form = recordWithCurrentChart();
        var stored = new Properties();
        stored.setProperty(NAME, STORED_NAME);
        try (var readers = visits(stored)) {
            // When the report opens
            var report = form.getFormRecord(actor, PATIENT, SOURCE);

            // Then the chart cannot silently supply a date or its derived age axis
            assertThat(report).containsEntry(NAME, STORED_NAME).doesNotContainKeys(BIRTH, START);
            verify(readers.constructed().getFirst()).getFormRecord(READ, PATIENT, SOURCE);
        }
    }

    @Test
    @DisplayName("should refuse a missing visit instead of creating an apparent record from the chart")
    void shouldRejectMissingVisit_forSelectedPatient() {
        // Given no matching row for this chart
        var form = recordWithCurrentChart();
        try (var readers = visits(new Properties())) {
            // When history is requested, then the absent visit is visible to the caller
            assertThatThrownBy(() -> form.getFormRecord(actor, PATIENT, SOURCE))
                    .isInstanceOf(SecurityException.class);
            assertThat(readers.constructed()).hasSize(1);
        }
    }

    @Test
    @DisplayName("should prefill a genuinely new visit from the chart")
    void shouldUseChartIdentity_forNewVisit() throws SQLException {
        // Given a current chart with a preferred name
        var form = recordWithCurrentChart();

        // When starting a new record
        var fresh = form.getEditorRecord(actor, PATIENT, 0);

        // Then the original prefill is retained without an update prompt
        assertThat(fresh).containsEntry(NAME, CURRENT_NAME).containsEntry(BIRTH, CURRENT_DATE)
                .containsEntry(POSTAL, CURRENT_PREFIX).containsEntry(UPDATED, UNCHANGED).containsEntry(START, "28/02/2022");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = 8)
    @DisplayName("should keep recorded details when the chart is unavailable or belongs to another patient")
    void shouldSkipRefresh_withoutMatchingChart(Integer returnedPatient) throws SQLException {
        // Given a visit for patient 7 and no matching chart
        var other = returnedPatient == null ? null : new Demographic(returnedPatient, "Other", "Example");
        var form = recordWithChart(other);
        editorAccess(true, true);
        var stored = new Properties();
        stored.setProperty(NAME, STORED_NAME);
        stored.setProperty(BIRTH, STORED_DATE);
        try (var readers = visits(stored)) {
            // When the editor opens the selected visit
            var edit = form.getEditorRecord(actor, PATIENT, SOURCE);

            // Then the visit retains its own identity and no replacement is offered
            assertThat(edit).containsAllEntriesOf(stored).containsEntry(UPDATED, UNCHANGED)
                    .doesNotContainKey(POSTAL);
            verify(readers.constructed().getFirst()).getFormRecord(READ, PATIENT, SOURCE);
        }
    }

    @Test
    @DisplayName("should avoid an unnecessary update prompt when the chart matches the latest visit")
    void shouldKeepCurrentDetails_whenLatestVisitMatchesChart() throws SQLException {
        // Given the same name, birth date and postal prefix on the visit and chart
        var form = recordWithCurrentChart();
        editorAccess(true, true);
        when(createAndRegisterMock(Rourke2009DAO.class).latestRevision(PATIENT)).thenReturn(SOURCE);
        var stored = new Properties();
        stored.setProperty(NAME, CURRENT_NAME);
        stored.setProperty(BIRTH, CURRENT_DATE);
        stored.setProperty(POSTAL, CURRENT_PREFIX);
        try (var readers = visits(stored)) {
            // When the clinician opens the latest revision
            var edit = form.getEditorRecord(actor, PATIENT, SOURCE);

            // Then no update banner is requested
            assertThat(edit).containsAllEntriesOf(stored).containsEntry(UPDATED, UNCHANGED);
            verify(readers.constructed().getFirst()).getFormRecord(READ, PATIENT, SOURCE);
        }
    }

    @Test
    @DisplayName("should leave new visit details absent when the chart is unavailable")
    void shouldLeaveNewVisitUnpopulated_withoutChart() throws SQLException {
        // Given no demographic returned for the selected patient
        var form = recordWithChart(null);

        // When a new visit opens
        var fresh = form.getEditorRecord(actor, PATIENT, 0);

        // Then no patient details or dates are manufactured
        assertThat(fresh).doesNotContainKeys(NAME, BIRTH, POSTAL, START, "demographic_no", "formCreated")
                .containsEntry(UPDATED, UNCHANGED);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"K1A", "K1    "})
    @DisplayName("should leave the postal prefix blank when a new chart has incomplete postal information")
    void shouldOmitPostalPrefix_whenCodeIsIncomplete(String postal) throws SQLException {
        // Given a missing, short or whitespace-padded postal code
        var chart = currentChart();
        chart.setPostal(postal);
        var form = recordWithChart(chart);

        // When the clinician begins a visit
        var fresh = form.getEditorRecord(actor, PATIENT, 0);

        // Then the remaining identity is still present
        assertThat(fresh).containsEntry(POSTAL, "").containsEntry(NAME, CURRENT_NAME).containsEntry(BIRTH, CURRENT_DATE);
    }

    @Test
    @Tag("create")
    @DisplayName("should append a new revision using the original date format and patient binding")
    void shouldPreserveLegacyAppend_whenSavingReviewedDetails() throws SQLException {
        // Given reviewed details for the selected patient
        var form = recordWithCurrentChart();
        var draft = form.getEditorRecord(actor, PATIENT, 0);
        var transactions = createAndRegisterMock(PlatformTransactionManager.class);
        var status = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenReturn(status);
        String append = "SELECT * FROM formRourke2009 WHERE demographic_no=? AND ID=0";
        try (var writers = mockConstruction(FrmRecordHelp.class, (writer, _) ->
                when(writer.saveFormRecord(draft, append, "7")).thenReturn(43))) {
            // When the legacy editor saves
            int saved = form.saveFormRecord(draft);

            // Then a new identifier is returned without changing how dates or patient identity are bound
            assertThat(saved).isEqualTo(43);
            var writer = writers.constructed().getFirst();
            verify(writer).setDateFormat("dd/MM/yyyy");
            verify(writer).saveFormRecord(draft, append, "7");
            verify(transactions).commit(status);
            assertThat(draft).containsEntry(BIRTH, CURRENT_DATE).containsEntry("demographic_no", "7");
        }
    }

    private void editorAccess(boolean writable, boolean readable) {
        var access = createAndRegisterMock(SecurityInfoManager.class);
        when(access.hasPrivilege(actor, "_form", "w", "7")).thenReturn(writable);
        if (writable) when(access.hasPrivilege(actor, "_demographic", "r", "7")).thenReturn(readable);
    }

    private FrmRourke2009Record recordWithCurrentChart() {
        return recordWithChart(currentChart());
    }

    private static Demographic currentChart() {
        var chart = new Demographic(PATIENT, "Sam", "Example");
        chart.setAlias("Sammy");
        chart.setYearOfBirth("2020");
        chart.setMonthOfBirth("02");
        chart.setDateOfBirth("29");
        chart.setPostal("K1A 1A1");
        return chart;
    }

    private FrmRourke2009Record recordWithChart(Demographic chart) {
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        when(charts.getDemographic(actor, PATIENT)).thenReturn(chart);
        return new FrmRourke2009Record();
    }

    private static MockedConstruction<FrmRecordHelp> visits(Properties stored) {
        return mockConstruction(FrmRecordHelp.class, (reader, _) ->
                when(reader.getFormRecord(READ, PATIENT, SOURCE)).thenAnswer(_ -> stored.clone()));
    }
}
