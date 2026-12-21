/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2020Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.model.FormBooleanValue;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.form.model.FormValuePK;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Date;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class FrmRourke2020RecordUnitTest extends CarlosUnitTestBase {
    private static final int PATIENT = 7;
    private static final int SOURCE = 42;
    private static final String NAME = "c_pName";
    private static final String BIRTH = "c_birthDate";
    private static final String FSA = "c_fsa";
    private static final String GESTATION = "c_gestationalAge";
    private static final String START = "__startDate";
    private static final String UPDATED = "updated";

    @ParameterizedTest
    @CsvSource({"-1,0", "0,0", "6,0", "7,1", "279,39", "280,40", "283,40", "287,41"})
    void shouldCountCompletedWeeks_atCalendarBoundaries(int days, int weeks) {
        LocalDate start = LocalDate.of(2024, Month.FEBRUARY, 1);
        assertThat(FrmRourke2020Record.calculateGestationalAgeInWeeks(Date.valueOf(start),
                Date.valueOf(start.plusDays(days)))).isEqualTo(weeks);
    }

    @ParameterizedTest
    @CsvSource({"true,true,true", "true,false,false", "false,true,false"})
    void shouldOnlyRefreshAnEditableLatestRevision(boolean writable, boolean latestActive, boolean refresh) {
        try (var selection = mockStatic(RourkeAdapter.class)) {
            var example = new Legacy(selection);
            example.editorAccess(writable, latestActive);
            var edit = example.editor();
            if (refresh) {
                assertThat(edit).containsEntry(UPDATED, "true").containsEntry(NAME, "Example, Sam")
                        .containsEntry(BIRTH, "08/01/2020").containsEntry(FSA, "K1A")
                        .containsEntry(GESTATION, "41 weeks").containsEntry(START, "08/01/2022");
            } else {
                assertRecorded(edit);
            }
            assertRecorded(example.history());
            verify(example.dao, never()).saveEntity(example.row);
        }
    }

    @Test
    void shouldShowOnlyRecordedIdentityWhenAnUnsupportedChoiceMakesTheEditorReadOnly() {
        try (var selection = mockStatic(RourkeAdapter.class)) {
            var example = new Legacy(selection);
            example.editorAccess(true, true);
            assertThat(example.editor()).containsEntry(UPDATED, "true");
            var key = new FormValuePK(FormRourke2020.FORM_TABLE, SOURCE, "p1_breastFeeding1wNo");
            example.row.getBooleanValueMap().put(key.getFieldName(), FormBooleanValue.recorded(key, 7));
            var readOnly = example.editor();
            assertRecorded(readOnly);
            assertThat(readOnly).containsEntry("__unavailableChoices", "true")
                    .containsEntry("__unavailableFields", key.getFieldName())
                    .containsEntry(key.getFieldName(), "").isEqualTo(example.history());
            verify(example.dao, never()).saveEntity(example.row);
        }
    }

    @Test
    void shouldKeepInstalledRevisionsOnTheSelectedReportPath() {
        var actor = mock(LoggedInInfo.class);
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var definition = mock(NativeFormRegistry.Definition.class);
        var expected = new Properties();
        expected.setProperty(NAME, "Installed");
        try (var selection = mockStatic(RourkeAdapter.class)) {
            selection.when(() -> RourkeAdapter.selected2020(actor, PATIENT, SOURCE))
                    .thenReturn(Optional.of(definition));
            selection.when(() -> RourkeAdapter.report(actor, definition, PATIENT, SOURCE)).thenReturn(expected);
            assertThat(new FrmRourke2020Record().getFormRecord(actor, PATIENT, SOURCE)).isSameAs(expected);
            verify(charts, never()).getDemographic(actor, PATIENT);
        }
    }

    @Test
    void shouldLeaveUnchangedChartDetailsAlone() {
        try (var selection = mockStatic(RourkeAdapter.class)) {
            var example = new Legacy(selection);
            example.editorAccess(true, true);
            example.row.setC_pName(example.chart.getFormattedName());
            example.row.setC_birthDate(Date.valueOf("2020-01-08"));
            example.row.setcFsa("K1A");
            assertThat(example.editor()).isEqualTo(example.history()).containsEntry(UPDATED, "false");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0})
    void shouldUseChartDefaultsOnlyForANewRecordPrint(int newRecord) throws IOException {
        var actor = mock(LoggedInInfo.class);
        registerChart(actor);
        var output = new ByteArrayOutputStream();
        new FrmRourke2020Record().PrintJasperPdf(output, actor, PATIENT, newRecord, List.of(1));
        try (var pdf = Loader.loadPDF(output.toByteArray())) {
            assertThat(new PDFTextStripper().getText(pdf)).contains("Example, Sam", "08/01/2020");
        }
    }

    @ParameterizedTest
    @CsvSource({",42", "7,"})
    void shouldNeverPrintAnUnidentifiedRequest(Integer patient, Integer revision) {
        var actor = mock(LoggedInInfo.class);
        createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var formRecord = new FrmRourke2020Record();
        var output = new ByteArrayOutputStream();
        var pages = List.of(1);
        assertThatThrownBy(() -> formRecord.PrintJasperPdf(output, actor, patient, revision, pages))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(output.size()).isZero();
    }

    @Test
    void shouldPrintRecordedIdentityAndGestationEvenAfterAnEditorRefresh() throws IOException {
        try (var selection = mockStatic(RourkeAdapter.class)) {
            var example = new Legacy(selection);
            example.editorAccess(true, true);
            assertThat(example.editor()).containsEntry(UPDATED, "true");
            var output = new ByteArrayOutputStream();
            example.formRecord.PrintJasperPdf(output, example.actor, PATIENT, SOURCE, List.of(1));
            try (var pdf = Loader.loadPDF(output.toByteArray())) {
                assertThat(new PDFTextStripper().getText(pdf))
                        .contains("Recorded", "01/01/2020", "40 weeks")
                        .doesNotContain("Example, Sam", "08/01/2020", "41 weeks");
            }
        }
    }

    @Test
    void shouldKeepAnUnknownBirthDateAndDeriveNoGestationOrGraphDateInHistory() {
        try (var selection = mockStatic(RourkeAdapter.class)) {
            var example = new Legacy(selection);
            example.row.setC_birthDate(null);
            assertThat(example.history()).doesNotContainKeys(BIRTH, START)
                    .containsEntry(GESTATION, "").containsEntry(UPDATED, "false");
            example.editorAccess(true, true);
            assertThat(example.editor()).containsEntry(BIRTH, "08/01/2020").containsEntry(GESTATION, "41 weeks");
            example.row.setStartOfGestation(null);
            assertThat(example.editor()).containsEntry(GESTATION, "");
        }
    }

    @Test
    void shouldKeepRecordedDatesWhenTheChartBirthDateIsInvalid() {
        try (var selection = mockStatic(RourkeAdapter.class)) {
            var example = new Legacy(selection);
            example.editorAccess(true, true);
            example.chart.setDateOfBirth("32");
            assertThat(example.editor()).containsEntry(BIRTH, "01/01/2020")
                    .containsEntry(GESTATION, "40 weeks").containsEntry(START, "01/01/2022");
        }
    }

    @Test
    void shouldRejectMissingOrUnrelatedRevisions() {
        try (var selection = mockStatic(RourkeAdapter.class)) {
            var example = new Legacy(selection);
            example.row.setDemographicNo(8);
            assertThatThrownBy(example::history).isInstanceOf(SecurityException.class);
            when(example.dao.find(SOURCE)).thenReturn(null);
            assertThatThrownBy(example::history).isInstanceOf(SecurityException.class);
            example.chart.setDemographicNo(8);
            assertThatThrownBy(example::history).isInstanceOf(SecurityException.class)
                    .hasMessage("Selected chart unavailable");
        }
    }

    @Test
    void shouldNeverReturnAnEmptySavedFormForAMissingChart() {
        var actor = mock(LoggedInInfo.class);
        createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var formRecord = new FrmRourke2020Record();
        try (var selection = mockStatic(RourkeAdapter.class)) {
            selection.when(() -> RourkeAdapter.selected2020(actor, PATIENT, SOURCE)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> formRecord.getFormRecord(actor, PATIENT, SOURCE))
                    .isInstanceOf(SecurityException.class).hasMessage("Selected chart unavailable");
            assertThat(formRecord.getFormRecord(actor, PATIENT, 0)).doesNotContainKeys(NAME, BIRTH, START);
        }
    }

    @Test
    void shouldInitializeAFirstRecordFromTheChart() {
        var actor = mock(LoggedInInfo.class);
        var chart = registerChart(actor);
        var formRecord = new FrmRourke2020Record();
        assertThat(formRecord.getGraph(actor, PATIENT, 0)).isEmpty();
        assertThat(formRecord.getEditorRecord(actor, PATIENT, 0)).containsEntry(NAME, "Example, Sam")
                .containsEntry(BIRTH, "08/01/2020").containsEntry(FSA, "K1A")
                .containsEntry(START, "08/01/2022").containsEntry(UPDATED, "false")
                .containsEntry("demographic_no", "7").containsKey("formCreated");
        chart.setPostal("  K 1  ");
        assertThat(formRecord.getEditorRecord(actor, PATIENT, 0)).containsEntry(FSA, "");
        chart.setPostal(null);
        assertThat(formRecord.getEditorRecord(actor, PATIENT, 0)).containsEntry(FSA, "");
    }

    private static void assertRecorded(Properties props) {
        assertThat(props).containsEntry(NAME, "Recorded").containsEntry(BIRTH, "01/01/2020")
                .containsEntry(FSA, "X9X").containsEntry(UPDATED, "false")
                .containsEntry(GESTATION, "40 weeks").containsEntry(START, "01/01/2022");
    }

    private Demographic registerChart(LoggedInInfo actor) {
        var charts = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        var chart = new Demographic(PATIENT, "Sam", "Example");
        chart.setYearOfBirth("2020");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("08");
        chart.setPostal("K1A 1A1");
        when(charts.getDemographic(actor, PATIENT)).thenReturn(chart);
        return chart;
    }

    private final class Legacy {
        private final LoggedInInfo actor = mock(LoggedInInfo.class);
        private final Demographic chart = registerChart(actor);
        private final Rourke2020Dao dao = createAndRegisterMock(Rourke2020Dao.class);
        private final FormRourke2020 row = new FormRourke2020();
        private final FrmRourke2020Record formRecord = new FrmRourke2020Record();

        Legacy(MockedStatic<RourkeAdapter> selection) {
            selection.when(() -> RourkeAdapter.selected2020(actor, PATIENT, SOURCE)).thenReturn(Optional.empty());
            row.setDemographicNo(PATIENT);
            row.setC_pName("Recorded");
            row.setcFsa("X9X");
            row.setC_birthDate(Date.valueOf("2020-01-01"));
            row.setStartOfGestation(Date.valueOf("2019-03-27"));
            when(dao.find(SOURCE)).thenReturn(row);
        }

        void editorAccess(boolean writable, boolean latestActive) {
            var security = createAndRegisterMock(SecurityInfoManager.class);
            when(security.hasPrivilege(actor, "_form", "w", "7")).thenReturn(writable);
            if (writable) {
                when(security.hasPrivilege(actor, "_demographic", "r", "7")).thenReturn(true);
                when(dao.isLatestActiveRevision(PATIENT, SOURCE)).thenReturn(latestActive);
            }
        }

        Properties editor() {
            return formRecord.getEditorRecord(actor, PATIENT, SOURCE);
        }

        Properties history() {
            return formRecord.getFormRecord(actor, PATIENT, SOURCE);
        }
    }
}
