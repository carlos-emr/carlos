/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2020Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Date;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Calendar;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Verifies Rourke 2017 and 2020 growth chart date resolution, including MariaDB
 * {@code zeroDateTimeBehavior=round} Year-1 birth and visit date sentinels ({@code 0000-00-00}
 * rounded to {@code 0001-01-01} / {@code 01/01/0001}).
 */
@Tag("unit")
@Tag("form")
class RourkeGrowthHistoryUnitTest extends CarlosUnitTestBase {
    private DemographicManager demographics;
    private MeasurementDao measurements;
    private Rourke2017Dao dao2017;
    private Rourke2020Dao dao2020;

    @BeforeEach
    void setUp() {
        demographics = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        measurements = createAndRegisterMock(MeasurementDao.class);
        dao2017 = createAndRegisterMock(Rourke2017Dao.class);
        dao2020 = createAndRegisterMock(Rourke2020Dao.class);
        createAndRegisterMock(NativeFormLedger.class);

        var chart = new Demographic();
        chart.setDemographicNo(7);
        chart.setYearOfBirth("2020");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("15");
        when(demographics.getDemographic(null, 7)).thenReturn(chart);
    }

    /** Produces the exact java.sql.Date that MariaDbCompatibilityDriver builds for 0000-00-00 under round. */
    private static Date roundedZeroDate() {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(1, Calendar.JANUARY, 1, 0, 0, 0);
        return new Date(calendar.getTimeInMillis());
    }

    private static Measurement measurement(String date, String value) {
        var row = new Measurement();
        row.setDateObserved(Date.valueOf(date));
        row.setDataField(value);
        return row;
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0000-00-00", "00/00/0000", "0000/00/00", "0001-01-01", "01/01/0001", "0001/01/01", "03/01/0001"})
    void shouldTreatZeroAndYearOneSentinelsAsMissing_forPlotDates(String sentinel) {
        assertThat(RourkeGrowthHistory.missingPlotDate(sentinel)).isTrue();
    }

    @Test
    void shouldFallBackToChartBirthDateAcrossHeaderAxesAndPages_whenRourke2017HasRoundedZeroDate() {
        var row = new FormRourke2017();
        row.setDemographicNo(7);
        row.setC_pName("FAKE, Infant");
        row.setC_birthDate(roundedZeroDate());
        row.setP1Date1w(roundedZeroDate());
        row.setP2Date6m(Date.valueOf("2020-07-15"));
        row.setP2Wt6m("7.8");
        when(dao2017.find(42)).thenReturn(row);
        when(measurements.findByType(7, "Ht")).thenReturn(List.of(
                measurement("2022-01-15", "88"),
                measurement("2022-01-16", "89")));
        when(measurements.findByType(7, "Wt")).thenReturn(List.of(
                measurement("2022-01-15", "11.5")));

        var record = new FrmRourke2017Record();
        record.setGraphType("LENGTH");
        Properties graph;
        try (var ectForms = mockStatic(EctFormData.class)) {
            ectForms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", EctFormData.GROWTH_FORM_TABLE))
                    .thenReturn(new EctFormData.PatientForm[0]);
            graph = record.getGraph(null, 7, 42);
        }

        assertThat(graph.getProperty("c_birthDate")).isEqualTo("15/01/2020");
        assertThat(graph.getProperty("__startDate")).isEqualTo("15/01/2022");
        assertThat(graph.getProperty("p1_date1w")).isNull();
        assertThat(graph.getProperty("p2_date6m")).isEqualTo("15/07/2020");
        assertThat(graph.getProperty("xVal_0_1_0")).isEqualTo("15/01/2022");
        assertThat(graph.getProperty("yVal_0_1_0")).isEqualTo("88");
        assertThat(graph.getProperty("xVal_1_1_1")).isEqualTo("16/01/2022");
        assertThat(graph.getProperty("yVal_1_1_1")).isEqualTo("89");
        assertThat(graph.getProperty("xVal_2_0_0")).isEqualTo("15/01/2022");
        assertThat(graph.getProperty("yVal_2_0_0")).isEqualTo("11.5");
        // Stored source entity remains untouched.
        assertThat(row.getC_birthDate()).isEqualTo(roundedZeroDate());
    }

    @Test
    void shouldFallBackToChartBirthDateAcrossHeaderAxesAndPages_whenRourke2020HasRoundedZeroDate() {
        var row = new FormRourke2020();
        row.setDemographicNo(7);
        row.setC_pName("FAKE, Toddler");
        row.setC_birthDate(roundedZeroDate());
        row.setP1Date1w(roundedZeroDate());
        row.setP4Date48m(Date.valueOf("2024-01-15"));
        row.setP4Wt48m("16.2");
        row.setP5_3InjeRota("FAKE-ROTA-3");
        when(dao2020.find(99)).thenReturn(row);
        when(measurements.findByType(7, "Ht")).thenReturn(List.of(measurement("2021-07-15", "82")));
        when(measurements.findByType(7, "Wt")).thenReturn(List.of(measurement("2021-07-15", "10.4")));

        assertThat(row.toProperties().getProperty("p5_3InjeRota")).isEqualTo("FAKE-ROTA-3");

        var record = new FrmRourke2020Record();
        record.setGraphType("HEAD_CIRC");
        Properties graph;
        try (var ectForms = mockStatic(EctFormData.class)) {
            ectForms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", EctFormData.GROWTH_FORM_TABLE))
                    .thenReturn(new EctFormData.PatientForm[0]);
            graph = record.getGraph(null, 7, 99);
        }

        assertThat(graph.getProperty("c_birthDate")).isEqualTo("15/01/2020");
        assertThat(graph.getProperty("__startDate")).isEqualTo("15/01/2022");
        assertThat(graph.getProperty("p1_date1w")).isNull();
        assertThat(graph.getProperty("p4_date48m")).isEqualTo("15/01/2024");
        assertThat(graph.getProperty("xVal_0_1_0")).isEqualTo("82");
        assertThat(graph.getProperty("yVal_0_1_0")).isEqualTo("10.4");
        assertThat(row.getC_birthDate()).isEqualTo(roundedZeroDate());
    }

    @Test
    void shouldFailVisibly_whenRoundedZeroDateHasNoValidChartBirthDate() {
        var missingDobChart = new Demographic();
        missingDobChart.setDemographicNo(7);
        missingDobChart.setYearOfBirth("0001");
        missingDobChart.setMonthOfBirth("01");
        missingDobChart.setDateOfBirth("01");
        when(demographics.getDemographic(null, 7)).thenReturn(missingDobChart);

        var row = new FormRourke2020();
        row.setDemographicNo(7);
        row.setC_birthDate(roundedZeroDate());
        when(dao2020.find(99)).thenReturn(row);

        var record = new FrmRourke2020Record();
        record.setGraphType("LENGTH");
        assertThatThrownBy(() -> record.getGraph(null, 7, 99))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("valid birth date");
    }

    @Test
    void shouldRefuseGrowthGraph_whenFormBelongsToDifferentPatientOrGraphTypeIsUnknown() {
        var otherPatient = new FormRourke2017();
        otherPatient.setDemographicNo(999);
        when(dao2017.find(42)).thenReturn(otherPatient);

        var record2017 = new FrmRourke2017Record();
        record2017.setGraphType("UNKNOWN");
        assertThatThrownBy(() -> record2017.getGraph(null, 7, 42))
                .isInstanceOf(IllegalArgumentException.class);

        record2017.setGraphType("LENGTH");
        assertThatThrownBy(() -> record2017.getGraph(null, 7, 42))
                .isInstanceOf(SecurityException.class);

        var record2020 = new FrmRourke2020Record();
        record2020.setGraphType("LENGTH");
        when(dao2020.find(99)).thenReturn(null);
        assertThatThrownBy(() -> record2020.getGraph(null, 7, 99))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldMergePriorGrowth0To36HistoryAndFailClosedOnReadError() throws Exception {
        var priorProps = new Properties();
        priorProps.setProperty("date_1", "2020/04/15");
        priorProps.setProperty("date_2", "0001/01/01");
        priorProps.setProperty("weight_1", "6.1");
        priorProps.setProperty("length_1", "62.5");
        priorProps.setProperty("headCirc_1", "41.0");
        var growthRecord = mock(FrmRecord.class);
        when(growthRecord.getFormRecord(null, 7, 12)).thenReturn(priorProps);

        var listing = new EctFormData.PatientForm(EctFormData.GROWTH_FORM_TABLE, "Growth 0-36m", 12, 7);
        var graph = new Properties();
        try (var ectForms = mockStatic(EctFormData.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("Growth0_36")).thenReturn(growthRecord))) {
            ectForms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", EctFormData.GROWTH_FORM_TABLE))
                    .thenReturn(new EctFormData.PatientForm[] {listing});
            RourkeGrowthHistory.addLatest(graph, null, 7);
            assertThat(factory.constructed()).hasSize(1);
        }
        assertThat(graph).containsEntry("date_1", "15/04/2020")
                .containsEntry("weight_1", "6.1")
                .containsEntry("length_1", "62.5")
                .containsEntry("headCirc_1", "41.0")
                .doesNotContainKey("date_2");

        when(growthRecord.getFormRecord(null, 7, 12)).thenThrow(new SQLException("Simulated read error"));
        try (var ectForms = mockStatic(EctFormData.class);
             var factory = mockConstruction(FrmRecordFactory.class,
                     (created, context) -> when(created.factory("Growth0_36")).thenReturn(growthRecord))) {
            ectForms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", EctFormData.GROWTH_FORM_TABLE))
                    .thenReturn(new EctFormData.PatientForm[] {listing});
            assertThatThrownBy(() -> RourkeGrowthHistory.addLatest(new Properties(), null, 7))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("prior growth history");
            assertThat(factory.constructed()).hasSize(1);
        }
    }

    @Test
    void shouldUseSavedValidBirthDateWithoutConsultingChart() {
        var saved = new Properties();
        saved.setProperty("c_birthDate", "10/06/2021");
        var graph = new Properties();
        LocalDate resolved = RourkeGrowthHistory.addSnapshot(graph, saved, () -> {
            throw new AssertionError("Chart should not be queried when saved birth date is valid");
        }, 7);
        assertThat(resolved).isEqualTo(LocalDate.of(2021, 6, 10));
        assertThat(graph.getProperty("c_birthDate")).isEqualTo("10/06/2021");
        assertThat(graph.getProperty("__startDate")).isEqualTo("10/06/2023");
    }

    @Test
    void shouldCoverAllGraphModesAndMeasurementDateFallbacks_forRourke2017And2020() {
        var record2017 = new FrmRourke2017Record();
        assertThat(record2017.getGraph(null, 7, 0)).isEmpty();
        var record2020 = new FrmRourke2020Record();
        assertThat(record2020.getGraph(null, 7, 0)).isEmpty();
        record2020.setGraphType("UNKNOWN");
        assertThatThrownBy(() -> record2020.getGraph(null, 7, 99))
                .isInstanceOf(IllegalArgumentException.class);
        when(dao2017.find(404)).thenReturn(null);
        record2017.setGraphType("HEAD_CIRC");
        assertThatThrownBy(() -> record2017.getGraph(null, 7, 404))
                .isInstanceOf(SecurityException.class);
        var other2020 = new FormRourke2020();
        other2020.setDemographicNo(999);
        when(dao2020.find(404)).thenReturn(other2020);
        record2020.setGraphType("LENGTH");
        assertThatThrownBy(() -> record2020.getGraph(null, 7, 404))
                .isInstanceOf(SecurityException.class);

        var row2017 = new FormRourke2017();
        row2017.setDemographicNo(7);
        row2017.setC_birthDate(Date.valueOf("2020-01-15"));
        row2017.setStartOfGestation(Date.valueOf("2019-04-15"));
        when(dao2017.find(42)).thenReturn(row2017);

        var row2020 = new FormRourke2020();
        row2020.setDemographicNo(7);
        row2020.setC_birthDate(Date.valueOf("2020-01-15"));
        when(dao2020.find(99)).thenReturn(row2020);

        var htCreateOnly = new Measurement();
        htCreateOnly.setCreateDate(Date.valueOf("2021-01-15"));
        htCreateOnly.setDataField("75");
        var htUnmatched = measurement("2021-03-15", "77");
        var htOutOfRange = measurement("2019-01-01", "50");
        var wtDifferentDate = measurement("2021-02-15", "9.5");
        var wtCreateOnly = new Measurement();
        wtCreateOnly.setCreateDate(Date.valueOf("2021-01-15"));
        wtCreateOnly.setDataField("9.0");
        var wtOutOfRange = measurement("2045-01-01", "70");

        when(measurements.findByType(7, "Ht")).thenReturn(List.of(htOutOfRange, htCreateOnly, htUnmatched));
        when(measurements.findByType(7, "Wt")).thenReturn(List.of(wtOutOfRange, wtDifferentDate, wtCreateOnly));

        Properties headCirc2017;
        Properties length2017;
        Properties length2020;
        Properties headCirc2020;
        try (var ectForms = mockStatic(EctFormData.class)) {
            ectForms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", EctFormData.GROWTH_FORM_TABLE))
                    .thenReturn(new EctFormData.PatientForm[0]);
            headCirc2017 = record2017.getGraph(null, 7, 42);
            record2017.setGraphType("LENGTH");
            length2017 = record2017.getGraph(null, 7, 42);
            length2020 = record2020.getGraph(null, 7, 99);
            record2020.setGraphType("HEAD_CIRC");
            headCirc2020 = record2020.getGraph(null, 7, 99);
        }

        Properties formRecord2017 = record2017.getFormRecord(null, 7, 42);
        assertThat(formRecord2017.getProperty("c_gestationalAge")).isEqualTo("39 weeks");
        assertThat(headCirc2017.getProperty("xVal_0_1_0")).isEqualTo("75");
        assertThat(headCirc2017.getProperty("yVal_0_1_0")).isEqualTo("9.0");
        assertThat(headCirc2017).doesNotContainKey("xVal_1_1_0");
        assertThat(length2017.getProperty("xVal_0_1_0")).isEqualTo("15/01/2021");
        assertThat(length2017.getProperty("xVal_1_1_0")).isEqualTo("15/03/2021");
        assertThat(length2017.getProperty("xVal_2_0_0")).isEqualTo("15/02/2021");
        assertThat(length2017.getProperty("xVal_3_0_0")).isEqualTo("15/01/2021");
        assertThat(headCirc2020.getProperty("xVal_0_1_0")).isEqualTo("75");
        assertThat(headCirc2020.getProperty("yVal_0_1_0")).isEqualTo("9.0");
        assertThat(headCirc2020).doesNotContainKey("xVal_1_1_0");
        assertThat(length2020.getProperty("xVal_0_1_0")).isEqualTo("15/01/2021");
        assertThat(length2020.getProperty("yVal_0_1_0")).isEqualTo("75");
        assertThat(length2020.getProperty("xVal_1_1_0")).isEqualTo("15/03/2021");
        assertThat(length2020.getProperty("xVal_2_0_0")).isEqualTo("15/02/2021");
        assertThat(length2020.getProperty("yVal_2_0_0")).isEqualTo("9.5");
        assertThat(length2020.getProperty("xVal_3_0_0")).isEqualTo("15/01/2021");
        assertThat(length2020.getProperty("yVal_3_0_0")).isEqualTo("9.0");
    }

    @Test
    void shouldFailClosed_onDemographicOwnershipMismatchAndMalformedGrowthHistory() throws Exception {
        assertThatThrownBy(() -> RourkeGrowthHistory.plotBirthDate("0001-01-01", () -> null, 7))
                .isInstanceOf(SecurityException.class);
        var wrongPatient = new Demographic(99, "FAKE", "Other");
        assertThatThrownBy(() -> RourkeGrowthHistory.plotBirthDate("0001-01-01", () -> wrongPatient, 7))
                .isInstanceOf(SecurityException.class);
        var nullDob = new Demographic(7, "FAKE", "Patient");
        assertThatThrownBy(() -> RourkeGrowthHistory.plotBirthDate("0001-01-01", () -> nullDob, 7))
                .isInstanceOf(IllegalStateException.class);
        var impossibleDob = new Demographic(7, "FAKE", "Patient");
        impossibleDob.setYearOfBirth("2020");
        impossibleDob.setMonthOfBirth("02");
        impossibleDob.setDateOfBirth("30");
        assertThatThrownBy(() -> RourkeGrowthHistory.plotBirthDate("0001-01-01", () -> impossibleDob, 7))
                .isInstanceOf(IllegalStateException.class);

        var wrongTable = new EctFormData.PatientForm("other_table", "Other", 1, 7);
        var wrongOwner = new EctFormData.PatientForm(EctFormData.GROWTH_FORM_TABLE, "Growth 0-36m", 1, 99);
        var validVersion = new EctFormData.PatientForm(EctFormData.GROWTH_FORM_TABLE, "Growth 0-36m", 5, 7);

        try (var ectForms = mockStatic(EctFormData.class)) {
            ectForms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", EctFormData.GROWTH_FORM_TABLE))
                    .thenReturn(new EctFormData.PatientForm[]{wrongTable});
            assertThatThrownBy(() -> RourkeGrowthHistory.addLatest(new Properties(), null, 7))
                    .isInstanceOf(IllegalStateException.class);

            ectForms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", EctFormData.GROWTH_FORM_TABLE))
                    .thenReturn(new EctFormData.PatientForm[]{wrongOwner});
            assertThatThrownBy(() -> RourkeGrowthHistory.addLatest(new Properties(), null, 7))
                    .isInstanceOf(SecurityException.class);

            ectForms.when(() -> EctFormData.getPatientFormsFromLocalAndRemote(null, "7", EctFormData.GROWTH_FORM_TABLE))
                    .thenReturn(new EctFormData.PatientForm[]{validVersion});
            try (var factory = mockConstruction(FrmRecordFactory.class,
                    (created, ctx) -> when(created.factory("Growth0_36")).thenReturn(null))) {
                assertThatThrownBy(() -> RourkeGrowthHistory.addLatest(new Properties(), null, 7))
                        .isInstanceOf(IllegalStateException.class);
                assertThat(factory.constructed()).hasSize(1);
            }

            var badPrior = new Properties();
            badPrior.setProperty("date_1", "2020/99/99");
            var reader = mock(FrmRecord.class);
            when(reader.getFormRecord(null, 7, 5)).thenReturn(null, badPrior);
            try (var factory = mockConstruction(FrmRecordFactory.class,
                    (created, ctx) -> when(created.factory("Growth0_36")).thenReturn(reader))) {
                assertThatThrownBy(() -> RourkeGrowthHistory.addLatest(new Properties(), null, 7))
                        .isInstanceOf(IllegalStateException.class);
                assertThatThrownBy(() -> RourkeGrowthHistory.addLatest(new Properties(), null, 7))
                        .isInstanceOf(IllegalStateException.class);
                assertThat(factory.constructed()).hasSize(2);
            }
        }
    }
}
