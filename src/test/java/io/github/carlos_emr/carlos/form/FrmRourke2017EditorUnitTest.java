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
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.model.FormBooleanValue;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormValuePK;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeAdapter;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeReport;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.util.Rourke2017PdfReport;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.OutputStream;
import java.sql.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class FrmRourke2017EditorUnitTest extends CarlosUnitTestBase {
    private static final int PATIENT = 7;
    private static final int SOURCE = 42;
    private static final String NAME = "c_pName";
    private static final String DATE = "c_birthDate";
    private static final String FSA = "c_fsa";

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"K1A 1A1", "K1"})
    void newVisitUsesOnlyAvailableChartDetails(String postal) {
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var patient = new Demographic(PATIENT, "Sam", "Example");
        patient.setYearOfBirth("2020");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("29");
        patient.setPostal(postal);
        when(charts.getDemographic(null, PATIENT)).thenReturn(patient);
        assertThat(new FrmRourke2017Record().getEditorRecord(null, PATIENT, -1))
                .containsEntry(FSA, postal != null && postal.length() >= 6 ? "K1A" : "")
                .containsEntry(DATE, "29/02/2020").containsEntry("updated", "false");
    }

    @Test
    void ordinaryTimestampsAndSqlDatesUseTheSameCivilDayForGestation() {
        var start = Date.valueOf("2019-05-25");
        var birth = new java.util.Date(Date.valueOf("2020-02-29").getTime());
        assertThat(FrmRourke2017Record.gestationalAgeInWeeks(start, birth)).isEqualTo(40);
    }

    @Test
    void legacyRecordsRequireAnAvailableChartForTheSelectedPatient() {
        var actor = mock(LoggedInInfo.class);
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var dao = createAndRegisterMock(Rourke2017Dao.class);
        when(charts.getDemographic(actor, PATIENT))
                .thenReturn(null, new Demographic(PATIENT + 1, "Sam", "Example"));
        try (var selection = mockStatic(RourkeAdapter.class)) {
            selection.when(() -> RourkeAdapter.selected(actor, PATIENT, SOURCE)).thenReturn(Optional.empty());
            var legacy = new FrmRourke2017Record();
            assertThatThrownBy(() -> legacy.getFormRecord(actor, PATIENT, SOURCE))
                    .isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> legacy.getFormRecord(actor, PATIENT, SOURCE))
                    .isInstanceOf(SecurityException.class);
            verify(dao, never()).find(SOURCE);
        }
    }

    @Test
    void missingAndForeignRevisionsNeverBecomeNewRecords() {
        var actor = mock(LoggedInInfo.class);
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        when(charts.getDemographic(actor, PATIENT)).thenReturn(new Demographic(PATIENT, "Sam", "Example"));
        var dao = createAndRegisterMock(Rourke2017Dao.class);
        var other = new FormRourke2017();
        other.setDemographicNo(PATIENT + 1);
        when(dao.find(SOURCE)).thenReturn(null, other, new FormRourke2017());
        try (var selection = mockStatic(RourkeAdapter.class)) {
            selection.when(() -> RourkeAdapter.selected(actor, PATIENT, SOURCE)).thenReturn(Optional.empty());
            var legacy = new FrmRourke2017Record();
            for (int attempt = 0; attempt < 3; attempt++) {
                assertThatThrownBy(() -> legacy.getFormRecord(actor, PATIENT, SOURCE))
                        .isInstanceOf(SecurityException.class);
            }
        }
    }

    @Test
    void matchingPatientRetainsGestationAndPDFWithoutAnyProposedEdits() {
        var actor = mock(LoggedInInfo.class);
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var patient = new Demographic(PATIENT, "Sam", "Example");
        patient.setYearOfBirth("2020");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("29");
        when(charts.getDemographic(actor, PATIENT)).thenReturn(patient);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", "7")).thenReturn(true);
        when(security.hasPrivilege(actor, "_demographic", "r", "7")).thenReturn(true);
        var dao = createAndRegisterMock(Rourke2017Dao.class);
        var form = new FormRourke2017();
        form.setDemographicNo(PATIENT);
        when(dao.supplementalNotes(PATIENT, SOURCE))
                .thenReturn(Map.of("p3_immunization", "   raw </textarea>", "p4_immunization", "\nA & B"));
        form.setC_pName(patient.getFormattedName());
        form.setC_birthDate(Date.valueOf("2020-02-29"));
        form.setStartOfGestation(Date.valueOf("2019-05-25"));
        when(dao.find(SOURCE)).thenReturn(form);
        when(dao.latestRevision(PATIENT)).thenReturn(SOURCE);
        try (var selection = mockStatic(RourkeAdapter.class);
             var report = mockStatic(Rourke2017PdfReport.class)) {
            selection.when(() -> RourkeAdapter.selected(actor, PATIENT, SOURCE)).thenReturn(Optional.empty());
            var editor = new FrmRourke2017Record();
            var fields = editor.getEditorRecord(actor, PATIENT, SOURCE);
            assertThat(fields).containsEntry("updated", "false").containsEntry("c_gestationalAge", "40 weeks");
            assertThat(fields).containsEntry("p3_immunization", "   raw </textarea>")
                    .containsEntry("p4_immunization", "\nA & B");
            var out = OutputStream.nullOutputStream();
            var pages = List.of(1);
            editor.PrintJasperPdf(out, actor, PATIENT, SOURCE, pages);
            report.verify(() -> Rourke2017PdfReport.write(out, fields, pages));
            patient.setDemographicNo(PATIENT + 1);
            patient.setFirstName("Different");
            assertThatThrownBy(() -> editor.getEditorRecord(actor, PATIENT, SOURCE))
                    .isInstanceOf(SecurityException.class);
            patient.setDemographicNo(PATIENT);
            var invalid = new FormValuePK(form.getFormTable(), SOURCE, "p1_breastFeeding1wNo");
            form.getBooleanValueMap().put(invalid.getFieldName(), FormBooleanValue.recorded(invalid, 7));
            assertThat(editor.getEditorRecord(actor, PATIENT, SOURCE))
                    .containsEntry(NAME, "Example, Sam").containsEntry("__unavailableChoices", "true");
            verify(dao, never()).saveEntity(form);
        }
    }

    @Test
    void installedPrintingUsesExactlyTheSelectedDefinitionAndRecordedFields() {
        var actor = mock(LoggedInInfo.class);
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var out = OutputStream.nullOutputStream();
        var pages = List.of(3, 4);
        var edition = mock(Definition.class);
        var recorded = new Properties();
        recorded.setProperty(NAME, "Historic");
        try (var release = mockStatic(RourkeAdapter.class);
             var pdf = mockStatic(RourkeReport.class);
             var fallback = mockStatic(Rourke2017PdfReport.class)) {
            release.when(() -> RourkeAdapter.selected(actor, PATIENT, SOURCE)).thenReturn(Optional.of(edition));
            release.when(() -> RourkeAdapter.report(actor, edition, PATIENT, SOURCE)).thenReturn(recorded);
            var legacy = new FrmRourke2017Record();
            assertThat(legacy.getFormRecord(actor, PATIENT, SOURCE)).isSameAs(recorded);
            legacy.PrintJasperPdf(out, actor, PATIENT, SOURCE, pages);
            pdf.verify(() -> RourkeReport.write(out, edition, recorded, pages));
            fallback.verifyNoInteractions();
            verify(charts, never()).getDemographic(actor, PATIENT);
        }
    }

    @Test
    void missingPrintIdentityCannotRenderAPatientRecord() {
        createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var report = new FrmRourke2017Record();
        var out = OutputStream.nullOutputStream();
        var pages = List.of(1);
        assertThatThrownBy(() -> report.PrintJasperPdf(out, null, null, SOURCE, pages))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> report.PrintJasperPdf(out, null, PATIENT, null, pages))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void latestRevisionUsesTheMaximumIDForTheSamePatientRegardlessOfCreationDate() {
        var manager = mock(EntityManager.class);
        TypedQuery<Integer> query = mock(TypedQuery.class);
        String jpql = "select max(r.id) from FormRourke2017 r where r.demographicNo = :patient";
        when(manager.createQuery(jpql, Integer.class)).thenReturn(query);
        when(query.setParameter("patient", PATIENT)).thenReturn(query);
        when(query.getSingleResult()).thenReturn(43, (Integer) null);
        var dao = new Rourke2017Dao() {
            { entityManager = manager; }
        };
        assertThat(dao.latestRevision(PATIENT)).isEqualTo(43);
        assertThat(dao.latestRevision(PATIENT)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"42,true,true,true", "43,true,true,false", "42,false,true,false", "42,true,false,false"})
    void synchronizationOnlyAppliesToAnEditableLatestRevision(int latest, boolean writable, boolean chartReadable,
                                                              boolean refresh) {
        var actor = mock(LoggedInInfo.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_form", "w", "7")).thenReturn(writable);
        if (writable) when(security.hasPrivilege(actor, "_demographic", "r", "7")).thenReturn(chartReadable);
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var patient = new Demographic(PATIENT, "Sam", "Example");
        patient.setYearOfBirth("2020");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("29");
        patient.setPostal("K1A 1A1");
        when(charts.getDemographic(actor, PATIENT)).thenReturn(patient);
        var dao = createAndRegisterMock(Rourke2017Dao.class);
        var form = mock(FormRourke2017.class);
        when(dao.find(SOURCE)).thenReturn(form);
        if (writable && chartReadable) when(dao.latestRevision(PATIENT)).thenReturn(latest);
        when(form.choiceOwner()).thenReturn(PATIENT);
        when(form.toProperties()).thenAnswer(_ -> {
            var fields = new Properties();
            fields.setProperty(NAME, "Historic");
            return fields;
        });
        try (var selection = mockStatic(RourkeAdapter.class)) {
            selection.when(() -> RourkeAdapter.selected(actor, PATIENT, SOURCE)).thenReturn(java.util.Optional.empty());
            var legacy = new FrmRourke2017Record();
            var edit = legacy.getEditorRecord(actor, PATIENT, SOURCE);
            assertThat(edit.getProperty("updated")).isEqualTo(Boolean.toString(refresh));
            assertThat(edit.getProperty(NAME)).isEqualTo(refresh ? "Example, Sam" : "Historic");
            assertThat(edit.getProperty(DATE)).isEqualTo(refresh ? "29/02/2020" : null);
            assertThat(edit.getProperty(FSA)).isEqualTo(refresh ? "K1A" : null);
            var history = legacy.getFormRecord(actor, PATIENT, SOURCE);
            assertThat(history).containsEntry(NAME, "Historic").containsEntry("updated", "false")
                    .doesNotContainKey(DATE);
            verify(dao, never()).saveEntity(form);
        }
    }
}
