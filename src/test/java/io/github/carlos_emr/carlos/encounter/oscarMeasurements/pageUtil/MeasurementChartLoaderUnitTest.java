/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.io.Serializable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * What the charts show of a patient's stored values, and what they say about a value that cannot be drawn.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("measurement")
@DisplayName("MeasurementChartLoader")
class MeasurementChartLoaderUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 101;
    private static final Date OBSERVED = new Date(1_705_276_800_000L);

    private final MeasurementChartLoader charts = new MeasurementChartLoader();
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private MockedStatic<DemographicNameAgeString> names;
    private MockedStatic<CommonLabTestValues> labs;

    @BeforeEach
    void setUp() {
        DemographicNameAgeString name = mock(DemographicNameAgeString.class);
        when(name.getNameAgeString(user, PATIENT)).thenReturn("FAKE patient");
        names = mockStatic(DemographicNameAgeString.class);
        names.when(DemographicNameAgeString::getInstance).thenReturn(name);
        labs = mockStatic(CommonLabTestValues.class);
    }

    @AfterEach
    void tearDown() {
        labs.close();
        names.close();
    }

    @Test
    void shouldDrawTheReadingsOfOneType_withItsUnitAndThePatientsName() {
        MeasurementChart chart = measurements("WT", null, reading("WT", "Weight", "kg", "63", OBSERVED));

        assertThat(chart.toConfig()).containsEntry("title", "Data Graph for FAKE patient")
                .containsEntry("yLabel", "kg").doesNotContainKeys("secondAxis", "medicationPanel");
        assertThat(datasets(chart)).extracting(line -> line.get("label"), MeasurementChartLoaderUnitTest::values)
                .containsExactly(tuple("Weight", List.of(63.0)));
    }

    @Test
    void shouldPutTheSecondType_onAnAxisOfItsOwn() {
        MeasurementChart chart = measurements("WT", "HT",
                reading("WT", "Weight", "kg", "63", OBSERVED), reading("HT", "Height", "cm", "170", OBSERVED));

        assertThat(chart.toConfig()).containsEntry("yLabel", "kg").containsEntry("secondAxis", "cm");
        assertThat(datasets(chart)).extracting(line -> line.get("label"), line -> line.get("yAxisID"))
                .containsExactly(tuple("Weight", "y"), tuple("Height", "y2"));
    }

    @Test
    void shouldDrawAnEmptyChart_withoutReadings() {
        assertThat(datasets(measurements("WT", null))).isEmpty();
    }

    @Test
    void shouldShowAnA1cFraction_asPercent() {
        MeasurementChart chart = measurements("A1C", null, reading("A1C", "A1C", "%", "0.095", OBSERVED));

        assertThat(values(datasets(chart).getFirst())).containsExactly(9.5);
    }

    @Test
    void shouldKeepOneReadingADay_theLastOne() {
        MeasurementChart chart = measurements("A1C", null, reading("A1C", "A1C", "%", "7.1", OBSERVED),
                reading("A1C", "A1C", "%", "0.095", OBSERVED));

        assertThat(datasets(chart)).singleElement().satisfies(line -> assertThat(values(line)).containsExactly(9.5));
    }

    @Test
    void shouldDrawTwoLines_forBloodPressure() {
        MeasurementChart chart = measurements("BP", null, reading("BP", "Blood pressure", "mmHg", "120/80", OBSERVED),
                reading("BP", "Blood pressure", "mmHg", "", OBSERVED));

        assertThat(datasets(chart)).extracting(line -> line.get("label"), MeasurementChartLoaderUnitTest::values)
                .containsExactly(tuple("Diastolic", List.of(80.0)), tuple("Systolic", List.of(120.0)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"120", "120/high"})
    void shouldNameTheType_whenABloodPressureIsNotTwoNumbers(String stored) {
        assertProblem(GraphDataException.Problem.BLOOD_PRESSURE_FORMAT, "Blood pressure",
                () -> measurements("BP", null, reading("BP", "Blood pressure", "mmHg", stored, OBSERVED)));
    }

    @ParameterizedTest
    @CsvSource({"Weight, Weight", "' ', WT"})
    void shouldNameTheType_whenAReadingHasNoDate(String typeName, String named) {
        assertProblem(GraphDataException.Problem.NO_DATE, named,
                () -> measurements("WT", null, reading("WT", typeName, "kg", "63", null)));
    }

    @ParameterizedTest
    @CsvSource({"3.5 - 5.0, 3.5, 5.0", "-2 - 2, -2.0, 2.0", "-2--1, -2.0, -1.0",
            "1e-2 - 2e-1, 0.01, 0.2", "3.5% - 5.0%, 3.5, 5.0", "-2 \t - \t -1, -2.0, -1.0",
            "0x1p-2 - 0x1p-1, 0.25, 0.5"})
    void shouldDrawALabResult_withItsReferenceRange(String range, double low, double high) {
        MeasurementChart chart = labResults(result(range));

        assertThat(chart.toConfig()).containsEntry("yLabel", "mmol/L").doesNotContainKey("medicationPanel");
        assertThat(datasets(chart)).extracting(data -> data.get("kind")).containsExactly("line", "range");
        assertThat(values(datasets(chart).getFirst())).containsExactly(4.2);
        assertThat(points(datasets(chart).getLast())).singleElement()
                .satisfies(bounds -> assertThat(bounds).containsEntry("low", low).containsEntry("high", high));
    }

    @ParameterizedTest
    @ValueSource(strings = {"<2", "<-2", "  >= -2.5", "≤-2", "≥-2"})
    void shouldDrawNoRange_forASingleThreshold(String threshold) {
        assertThat(datasets(labResults(result(threshold)))).singleElement()
                .satisfies(line -> assertThat(values(line)).containsExactly(4.2));
    }

    @Test
    void shouldLeaveOutResults_withoutADateOrANumber() {
        Map<String, Serializable> withoutDate = new HashMap<>(result("3.5 - 5.0"));
        withoutDate.remove("collDateDate");
        Map<String, Serializable> withoutNumber = new HashMap<>(result("<5"));
        withoutNumber.put("result", "Unavailable");

        assertThat(datasets(labResults(result("<5"), withoutDate, withoutNumber))).singleElement()
                .satisfies(line -> assertThat(values(line)).containsExactly(4.2));
    }

    @Test
    void shouldDrawResultsOfTheSameTime_withoutAReferenceRange() {
        Map<String, Serializable> withoutRange = new HashMap<>(result("3.5 - 5.0"));
        withoutRange.remove("range");
        Map<String, Serializable> withText = new HashMap<>(result("Unavailable"));
        withText.put("result", "5.1");

        assertThat(datasets(labResults(withoutRange, withText))).singleElement()
                .satisfies(line -> assertThat(values(line)).containsExactly(4.2, 5.1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"3.5-5.0-7.0", "low-5.0"})
    void shouldNameTheTest_whenAReferenceRangeCannotBeRead(String range) {
        assertProblem(GraphDataException.Problem.REFERENCE_RANGE, "FAKE potassium", () -> labResults(result(range)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"15-Jan-24", "2024-02-30 02:30:00-05:00", "2024-03-10 02:30:00+25:00",
            "2024-03-10 02:30:00-05:00 extra"})
    void shouldNameTheTest_whenADateCannotBeRead(String stored) {
        assertProblem(GraphDataException.Problem.UNREADABLE_DATE, "FAKE potassium", () -> labResults(
                Map.of("result", "4.2", "units", "mmol/L", "testName", "FAKE potassium", "collDate", stored)));
    }

    @ParameterizedTest
    @CsvSource({
            "2024-03-10 02:30:00-05:00, 2024-03-10T07:30:00Z",
            "2024-03-10 23:30:00-05:00, 2024-03-11T04:30:00Z",
            "2024-03-10 00:30:00+05:30, 2024-03-09T19:00:00Z",
            "2024-03-10 02:30-05:00, 2024-03-10T07:30:00Z",
            "2024-03-10 02:30:00.123456789-05:00, 2024-03-10T07:30:00.123456789Z"})
    void shouldPlaceAResult_atItsInstant(String stored, Instant instant) {
        assertThat(MeasurementChartLoader.collectionTime(Map.of("collDate", stored), "FAKE")).isEqualTo(instant);
    }

    @ParameterizedTest
    @CsvSource({
            "2024-05-10 14:30:00.1234, 2024-05-10T18:30:00.1234Z",
            "2024-05-10 14:30:00.123456789, 2024-05-10T18:30:00.123456789Z",
            "2024-03-10 02:30:00, 2024-03-10T07:30:00Z",
            "2024-05-10, 2024-05-10T04:00:00Z",
            "2024-05-10 14, 2024-05-10T18:00:00Z",
            "2024-05-10 14:30, 2024-05-10T18:30:00Z"})
    @ResourceLock(Resources.TIME_ZONE)
    void shouldPlaceAResultWithoutOffset_atItsLocalTime(String stored, Instant instant) {
        TimeZone previous = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
            assertThat(MeasurementChartLoader.collectionTime(Map.of("collDate", stored), "FAKE")).isEqualTo(instant);
        } finally {
            TimeZone.setDefault(previous);
        }
    }

    @Test
    void shouldKeepEachCollectionAndRange_whenTheLatestTwoLabsShareADay() {
        // The lab history hands the chart its newest result first.
        var latest = java.sql.Timestamp.valueOf("2026-09-30 16:30:00");
        var morning = java.sql.Timestamp.valueOf("2026-09-30 09:10:00");
        var earlier = java.sql.Timestamp.valueOf("2026-09-03 09:00:00");
        MeasurementChart chart = labResults(
                Map.of("collDateDate", latest, "collDate", "30-Sep-26", "result", "0.52", "range", "0.36 - 0.46"),
                Map.of("collDate", morning.toString(), "result", "0.39", "range", "0.35 - 0.45"),
                Map.of("collDateDate", earlier.toString(), "result", "0.42", "range", "0.34 - 0.44"));

        List<Map<String, Object>> results = points(datasets(chart).getFirst());
        assertThat(results).extracting(point -> point.get("x"), point -> point.get("y")).containsExactly(
                tuple(earlier.getTime(), 0.42), tuple(morning.getTime(), 0.39), tuple(latest.getTime(), 0.52));
        assertThat((String) results.get(1).get("labelDate")).endsWith(" 09:10");
        assertThat((String) results.get(2).get("labelDate")).endsWith(" 16:30");
        assertThat(points(datasets(chart).getLast())).containsExactly(
                Map.of("x", earlier.getTime(), "low", 0.34, "high", 0.44),
                Map.of("x", morning.getTime(), "low", 0.35, "high", 0.45),
                Map.of("x", latest.getTime(), "low", 0.36, "high", 0.46));
    }

    @Test
    void shouldKeepTwoResults_whenOnlyTheSameCollectionDateIsAvailable() {
        List<Map<String, Object>> results = points(datasets(labResults(
                Map.of("collDate", "2026-09-30", "result", "0.52"),
                Map.of("collDate", "2026-09-30", "result", "see note"),
                Map.of("collDate", "2026-09-30", "result", "0.39"))).getFirst());

        assertThat(results).extracting(point -> point.get("y")).containsExactly(0.52, 0.39);
        assertThat(results.getFirst().get("x")).isEqualTo(results.getLast().get("x"));
        assertThat((String) results.getFirst().get("labelDate")).doesNotContain(":");
    }

    @Test
    void shouldDrawTheMedicationsBelowTheResults_whenDrugsAreChosen() {
        labs.when(() -> CommonLabTestValues.findValuesForTest("CML", PATIENT, "FAKE potassium", "code")).thenReturn(
                new ArrayList<>(List.of(Map.of("result", "4.2", "units", "mmol/L", "collDateDate", OBSERVED))));
        var prescription = prescription("FAKE brand", OBSERVED, null, OBSERVED);

        try (var ignored = prescriptions(Map.of("DIN1", List.of(prescription)))) {
            MeasurementChart chart = charts.labResultsWithMedications(user, PATIENT, "CML", "code", "FAKE potassium",
                    new String[]{"DIN1"});

            assertThat(datasets(chart)).singleElement().satisfies(line -> {
                assertThat(line).containsEntry("label", "FAKE potassium");
                assertThat(values(line)).containsExactly(4.2);
            });
            assertThat(medications(chart)).extracting(row -> row.get("name")).containsExactly("FAKE brand");
        }
    }

    @Test
    void shouldReadLoincResults_byTheirCode() {
        labs.when(() -> CommonLabTestValues.findValuesByLoinc2("101", "code")).thenReturn(
                List.of(Map.of("result", "4.2", "units", "mmol/L", "collDateDate", "2024-01-15 12:00:00"),
                        Map.of("result", "4.4", "units", "mmol/L", "collDateDate", "null")));

        assertThat(datasets(loincResults())).singleElement()
                .satisfies(line -> assertThat(values(line)).containsExactly(4.2));
    }

    @Test
    void shouldStillDrawTheMedications_whenLoincResultsCannotBeRead() {
        labs.when(() -> CommonLabTestValues.findValuesByLoinc2("101", "code")).thenThrow(new IllegalStateException());

        MeasurementChart chart = loincResults();

        assertThat(chart.toConfig()).containsEntry("medicationPanel", true);
        assertThat(datasets(chart)).singleElement().satisfies(line -> assertThat(points(line)).isEmpty());
    }

    private MeasurementChart loincResults() {
        try (var ignored = prescriptions(Map.of())) {
            return charts.labResultsWithMedications(user, PATIENT, "loinc", "code", "FAKE potassium",
                    new String[]{"DIN1"});
        }
    }

    @Test
    void shouldKeepOneRowForEachDin_namedByItsFirstPrescription() {
        Date written = new Date(OBSERVED.getTime() + 1000);
        try (var ignored = prescriptions(Map.of(
                "DIN1", List.of(prescription("FAKE brand", OBSERVED, null, OBSERVED),
                        prescription("FAKE new name", null, written, written)),
                "DIN3", List.of(prescription("FAKE brand", OBSERVED, null, OBSERVED))))) {
            MeasurementChart chart = charts.medications(user, PATIENT, new String[]{"DIN1", "DIN2", "DIN3"}, null);

            assertThat(medications(chart))
                    .extracting(row -> row.get("row"), row -> row.get("name"), row -> row.get("start"))
                    .containsExactly(tuple("0", "FAKE brand", OBSERVED.getTime()),
                            tuple("0", "FAKE brand", written.getTime()), tuple("2", "FAKE brand", OBSERVED.getTime()));
        }
    }

    @Test
    void shouldEndAPrescriptionToday_whenItHasNoEnd() {
        long before = System.currentTimeMillis();
        try (var ignored = prescriptions(Map.of("DIN1", List.of(prescription(null, OBSERVED, null, null))))) {
            MeasurementChart chart = charts.medications(user, PATIENT, new String[]{"DIN1"}, null);

            assertThat(medications(chart)).singleElement().satisfies(row -> {
                assertThat(row).containsEntry("name", "Medication");
                assertThat((Long) row.get("end")).isBetween(before, System.currentTimeMillis());
            });
        }
    }

    @Test
    void shouldSayThatAPrescriptionHasNoStart_whenItHasNoDate() {
        try (var ignored = prescriptions(Map.of("DIN1", List.of(prescription("FAKE brand", null, null, null))))) {
            assertProblem(GraphDataException.Problem.PRESCRIPTION_START, null,
                    () -> charts.medications(user, PATIENT, new String[]{"DIN1"}, null));
        }
    }

    @Test
    void shouldRefuseADrugProfile_thatChangedSinceTheDrugsWereChosen() {
        when(createAndRegisterMock(DemographicMergeResolver.class).findHead(PATIENT)).thenReturn(PATIENT);
        createAndRegisterMock(PartialDateDao.class);
        allowRecord(PATIENT);
        Drug drug = drug(12, PATIENT);
        drug.setEndDate(null);
        when(createAndRegisterMock(DrugDao.class).findByDemographicId(PATIENT)).thenReturn(List.of(drug));
        String chosenIn = MedicationTimeline.load(user, PATIENT, null).version();

        assertThat(medications(charts.medications(user, PATIENT, new String[]{"#12"}, chosenIn))).singleElement()
                .satisfies(row -> {
                    assertThat(row).containsEntry("name", "FAKE compound 12").containsEntry("point", true);
                    assertThat(row.get("start")).isEqualTo(row.get("end"));
                });

        drug.setEndDate(java.sql.Date.valueOf("2026-04-10"));
        assertThatThrownBy(() -> charts.medications(user, PATIENT, new String[]{"#12"}, chosenIn))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {PATIENT, 103})
    void shouldShowTheSameCourses_fromEitherEndOfAMergeChain(int primary) {
        // Record 102 links the open record and record 103. The first reading never reaches 103.
        var merges = createAndRegisterMock(DemographicMergeResolver.class);
        when(merges.getTail(primary)).thenReturn(new ArrayList<>(List.of("102", primary == PATIENT ? "103" : "101")));
        for (int record : List.of(PATIENT, 102, 103)) {
            when(merges.findHead(record)).thenReturn(primary);
        }
        allowRecord(PATIENT, 102, 103);
        var drugs = createAndRegisterMock(DrugDao.class);
        Drug local = drug(12, PATIENT);
        Drug middle = drug(13, 102);
        Drug remote = drug(14, 103);
        when(drugs.findByDemographicId(PATIENT))
                .thenReturn(primary == PATIENT ? List.of(local, middle) : List.of(local));
        if (primary != PATIENT) when(drugs.findByDemographicId(102)).thenReturn(List.of(middle, local));
        when(drugs.findByDemographicId(103)).thenReturn(primary == PATIENT ? List.of(remote) : List.of(remote, middle));
        when(createAndRegisterMock(PartialDateDao.class).findMedicationDates(Set.of(PATIENT, 102, 103))).thenReturn(
                List.of(new PartialDate(PartialDate.DRUGS, 14, PartialDate.DRUGS_STARTDATE, PartialDate.YEARONLY)));
        MedicationTimeline timeline = MedicationTimeline.load(user, PATIENT, null);

        MeasurementChart chart = charts.medications(user, PATIENT, timeline.selected().toArray(String[]::new),
                timeline.version());

        assertThat(medications(chart)).extracting(row -> row.get("name"), row -> row.get("point"))
                .containsExactly(tuple("FAKE compound 14", true), tuple("FAKE compound 13", false),
                        tuple("FAKE compound 12", false));
    }

    @Test
    void shouldRefuseTheDrugProfile_whenALinkedRecordIsLocked() {
        var merges = createAndRegisterMock(DemographicMergeResolver.class);
        when(merges.findHead(PATIENT)).thenReturn(PATIENT);
        when(merges.findHead(102)).thenReturn(PATIENT);
        when(merges.getTail(PATIENT)).thenReturn(new ArrayList<>(List.of("102")));
        allowRecord(PATIENT);
        when(createAndRegisterMock(DrugDao.class).findByDemographicId(PATIENT))
                .thenReturn(List.of(drug(12, PATIENT), drug(13, 102)));

        assertThatThrownBy(() -> charts.medications(user, PATIENT, new String[]{"#12"}, "any"))
                .isInstanceOf(SecurityException.class);
    }

    private void allowRecord(int... records) {
        SecurityInfoManager rights = createAndRegisterMock(SecurityInfoManager.class);
        for (int record : records) {
            when(rights.hasPrivilege(user, "_rx", "r", record)).thenReturn(true);
            when(rights.isAllowedAccessToPatientRecord(user, record)).thenReturn(true);
        }
    }

    private static void assertProblem(GraphDataException.Problem problem, String subject, Runnable drawing) {
        GraphDataException failure = catchThrowableOfType(GraphDataException.class, drawing::run);

        assertThat(failure.problem()).isEqualTo(problem);
        assertThat(failure.subject()).isEqualTo(subject);
    }

    private MeasurementChart measurements(String type, String secondType, EctMeasurementsDataBean... stored) {
        try (var ignored = mockConstruction(EctMeasurementsDataBeanHandler.class, (handler, context) ->
                when(handler.getMeasurementsDataVector()).thenReturn(Stream.of(stored)
                        .filter(reading -> List.of(PATIENT, reading.getType()).equals(context.arguments()))
                        .toList()))) {
            return charts.measurements(user, PATIENT, type, secondType);
        }
    }

    private static EctMeasurementsDataBean reading(String type, String name, String unit, String value,
                                                   Date observed) {
        return new EctMeasurementsDataBean(42, type, name, unit, "101", "", "", value, "", "", "", "", "1",
                observed, observed);
    }

    @SafeVarargs
    private MeasurementChart labResults(Map<String, Serializable>... stored) {
        labs.when(() -> CommonLabTestValues.findValuesForTest("CML", PATIENT, "FAKE potassium", "code"))
                .thenReturn(new ArrayList<>(List.of(stored)));
        return charts.labResults(user, PATIENT, "CML", "code", "FAKE potassium");
    }

    private static Map<String, Serializable> result(String range) {
        return Map.of("result", "4.2", "units", "mmol/L", "testName", "FAKE potassium", "range", range,
                "collDateDate", OBSERVED);
    }

    private static MockedConstruction<RxPrescriptionData> prescriptions(
            Map<String, List<RxPrescriptionData.Prescription>> byDin) {
        return mockConstruction(RxPrescriptionData.class, (data, context) -> byDin.forEach((din, prescriptions) ->
                when(data.getPrescriptionScriptsByPatientRegionalIdentifier(PATIENT, din))
                        .thenReturn(prescriptions.toArray(RxPrescriptionData.Prescription[]::new))));
    }

    private static RxPrescriptionData.Prescription prescription(String brand, Date started, Date written, Date ended) {
        var prescription = new RxPrescriptionData.Prescription(1, "999998", PATIENT);
        prescription.setBrandName(brand);
        prescription.setRxDate(started);
        prescription.setWrittenDate(written);
        prescription.setEndDate(ended);
        return prescription;
    }

    private static Drug drug(int id, int patient) {
        Drug drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(patient);
        drug.setCustomName("FAKE compound " + id);
        drug.setRxDate(java.sql.Date.valueOf("2026-03-01"));
        drug.setEndDate(java.sql.Date.valueOf("2026-03-15"));
        return drug;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> datasets(MeasurementChart chart) {
        return (List<Map<String, Object>>) chart.toConfig().get("datasets");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> medications(MeasurementChart chart) {
        return (List<Map<String, Object>>) chart.toConfig().get("medications");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> points(Map<String, Object> dataset) {
        return (List<Map<String, Object>>) dataset.get("data");
    }

    private static List<Object> values(Map<String, Object> dataset) {
        return points(dataset).stream().map(point -> point.get("y")).toList();
    }
}
