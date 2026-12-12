/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.on;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.GDMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("lab")
class CommonLabTestValuesUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldPreserveSourceIdentityOrderAndUnits_whenMeasurementsHaveRepeatedValues() {
        var dao = createAndRegisterMock(MeasurementDao.class);
        when(dao.findMeasurementsWithIdentifiersByDemographicIdAndLocationCode(17, "FAKE-code"))
                .thenReturn(List.of(new Object[]{"1.2 café", "2026-01-02", 100, "N", "mmol/L"},
                                   new Object[]{"1.2 café", "2026-01-02", 200, "N", "mmol/L"}));
        var rows = CommonLabTestValues.findValuesByLoinc2("17", "FAKE-code");
        assertThat(rows).hasSize(2);
        assertThat(rows.getFirst()).containsEntry("lab_no", "100").containsEntry("result", "1.2 café")
                .containsEntry("units", "mmol/L").containsEntry("date", "2026-01-02");
        assertThat(rows.getLast()).containsEntry("lab_no", "200");
        verify(dao, times(1)).findMeasurementsWithIdentifiersByDemographicIdAndLocationCode(17, "FAKE-code");
    }

    @Test
    void shouldReturnNoInventedResult_whenNoMeasurementMatches() {
        var dao = createAndRegisterMock(MeasurementDao.class);
        when(dao.findMeasurementsWithIdentifiersByDemographicIdAndLocationCode(17, "FAKE-missing")).thenReturn(List.of());
        assertThat(CommonLabTestValues.findValuesByLoinc2("17", "FAKE-missing")).isEmpty();
    }
    @Test
    void shouldKeepMissingUnitsAndUndatedCmlResults_visibleWithoutFabricatingDates() {
        var dao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        var routing = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(); routing.setLabNo(123);
        var test = new io.github.carlos_emr.carlos.commn.model.LabTestResults();
        test.setTestName("CREATININE"); test.setResult("80"); test.setUnits(null);
        var dated = new io.github.carlos_emr.carlos.commn.model.LabPatientPhysicianInfo();
        dated.setAccessionNum("same-accession"); dated.setCollectionDate("01-Jan-26");
        var undated = new io.github.carlos_emr.carlos.commn.model.LabPatientPhysicianInfo();
        undated.setAccessionNum("same-accession"); undated.setCollectionDate(null);
        when(dao.findRoutingsAndTests(17, "CML", "CREATININE")).thenReturn(List.of(
                new Object[]{routing, test, undated}, new Object[]{routing, test, dated}));
        var rows = CommonLabTestValues.findValuesForTest("CML", 17, "CREATININE");
        assertThat(rows).hasSize(2);
        assertThat(rows.getFirst().get("collDateDate")).isNull();
        assertThat(rows.getFirst().get("units")).isNull();
        assertThat(rows.getFirst().get("result")).isEqualTo("80");
        assertThat(rows.getLast().get("collDateDate")).isInstanceOf(java.util.Date.class);
    }

    /**
     * One CML accession seen several times: a later collection date replaces the earlier row, an older one
     * is skipped, and an undated row after a dated one stays visible on its own, ahead of the dated row.
     */
    @Test
    void shouldKeepTheLatestDatedRowAndTheUndatedOne_whenAnAccessionHasSeveralCollectionDates() {
        var dao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        var routing = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(); routing.setLabNo(321);
        when(dao.findRoutingsAndTests(17, "CML", "CREATININE")).thenReturn(List.of(
                cmlRow(routing, "70", "01-Jan-26"),
                cmlRow(routing, "75", "15-Jan-26"),
                cmlRow(routing, "90", "01-Dec-25"),
                cmlRow(routing, "60", null)));

        var rows = CommonLabTestValues.findValuesForTest("CML", 17, "CREATININE");

        assertThat(rows).hasSize(2);
        assertThat(rows.getFirst()).containsEntry("result", "60");
        assertThat(rows.getFirst().get("collDateDate")).isNull();
        assertThat(rows.getLast()).containsEntry("result", "75").containsEntry("collDate", "15-Jan-26");
    }

    /** A value history asked for without a patient reads patient 0's records for both lookups. */
    @Test
    void shouldLookUpPatientZero_whenTheHl7HistoryIsAskedForWithoutAPatient() {
        var dao = createAndRegisterMock(MeasurementDao.class);

        assertThat(CommonLabTestValues.findValuesForTest("HL7", null, "FAKE GLUCOSE", "FAKE-3007")).isEmpty();

        verify(dao).findTextResultPositions(0, "FAKE-3007");
        verify(dao).findLabNumbers(0, "FAKE-3007");
    }

    @Test
    void shouldKeepHistoricalPendingWithoutANote_whenItsPositionWasFiledOrIsAmbiguous() {
        var dao = createAndRegisterMock(MeasurementDao.class);
        var routes = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        when(routes.findByDemographicAndLabType(17, "HL7")).thenReturn(List.of(
                new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(100, "HL7", 17),
                new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(200, "HL7", 17)));
        when(dao.findLabNumbers(17, "FAKE-3007")).thenReturn(List.of("100", "200"));
        when(dao.findFiledLabPositions(17, "100")).thenReturn(List.<Object[]>of(new Object[]{"0-0", "FAKE-3007", "Pending"}));
        when(dao.findFiledLabPositions(17, "200")).thenReturn(List.<Object[]>of(new Object[]{null, "FAKE-3007", "Pending"}));
        MessageHandler exact = handler("2026-01-01 10:00", "Pending", "Pending");
        MessageHandler legacy = handler("2026-01-02 10:00", "Pending", "7.1");
        when(legacy.getOBXIdentifier(0, 1)).thenReturn("FAKE-OTHER");
        when(legacy.getOBXName(0, 1)).thenReturn("FAKE OTHER");
        when(legacy.getOBXResultStatus(0, 1)).thenReturn("Final");
        for (var report : List.of(exact, legacy)) {
            when(report.getOBXResultStatus(0, 0)).thenReturn("Final");
            when(report.getOBXName(0, 0)).thenReturn("FAKE GLUCOSE");
        }
        when(exact.getOBXResultStatus(0, 1)).thenReturn("Corrected");
        when(exact.getOBXName(0, 1)).thenReturn("FAKE GLUCOSE");

        try (MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("100")).thenReturn(exact);
            factory.when(() -> Factory.getHandler("200")).thenReturn(legacy);
            var notes = new java.util.HashMap<CommonLabTestValues.LabTestKey, List<CommonLabTestValues.PendingObservation>>();
            CommonLabTestValues.findUniqueLabsForPatientHL7Text("17", notes, ignored -> true);
            assertThat(notes.values()).singleElement().satisfies(group -> assertThat(group).containsExactly(
                    new CommonLabTestValues.PendingObservation("100", "0-1", "2026-01-01 10:00")));
            var history = CommonLabTestValues.findValuesForTest("HL7", 17, "FAKE GLUCOSE", "FAKE-3007");
            assertThat(history).extracting(row -> row.get("lab_no")).containsExactlyInAnyOrder("100", "200");
        }
    }

    @Test
    void shouldKeepBlockedAndAmbiguousObservationsOutOfHistoryAndDeduplicateSourceNotices() {
        var routes = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        var dao = createAndRegisterMock(MeasurementDao.class);
        var first = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(100, "HL7", 17);
        var second = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting(200, "HL7", 17);
        when(routes.findByDemographicAndLabType(17, "HL7")).thenReturn(List.of(first, first, second));
        when(routes.findByDemographicAndLabType(0, "HL7")).thenReturn(List.of(first));
        when(dao.findLabNumbers(17, "FAKE-3007")).thenReturn(List.of("invalid", "100", "200"));
        when(dao.findFiledLabPositions(17, "200")).thenReturn(List.of(
                new Object[]{" ", null, "5.7"}, new Object[]{"0-2", "FAKE-OTHER", null}));

        MessageHandler visible = handler("2026-01-01 10:00", "Pending", "Pending");
        MessageHandler ambiguous = handler("2026-01-02 10:00", "Pending");
        for (var report : List.of(visible, ambiguous)) {
            when(report.getOBXResultStatus(0, 0)).thenReturn("Final");
            when(report.getOBXName(0, 0)).thenReturn("FAKE GLUCOSE");
        }
        when(visible.isTestResultBlocked(0, 0)).thenReturn(true);
        when(visible.getOBXResultStatus(0, 1)).thenReturn("Final");
        when(visible.getOBXName(0, 1)).thenReturn("FAKE GLUCOSE");
        when(visible.getTimeStamp(0, 1)).thenReturn(" ");
        try (var factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("100")).thenReturn(visible);
            factory.when(() -> Factory.getHandler("200")).thenReturn(ambiguous);
            var notes = new java.util.HashMap<CommonLabTestValues.LabTestKey, List<CommonLabTestValues.PendingObservation>>();
            var key = new CommonLabTestValues.LabTestKey("FAKE GLUCOSE", "FAKE-3007");
            CommonLabTestValues.findUniqueLabsForPatientHL7Text("17", notes, ignored -> true);
            assertThat(notes).containsOnlyKeys(key);
            assertThat(notes.get(key)).containsExactly(new CommonLabTestValues.PendingObservation("100", "0-1", "2026-01-01 10:00"));
            assertThat(CommonLabTestValues.findValuesForTest("HL7", 17, key.name(), key.code(), ignored -> true)).isEmpty();
            factory.verify(() -> Factory.getHandler("invalid"), never());
            assertThat(CommonLabTestValues.findUniqueLabsForPatientHL7Text("17")).hasSize(1);
            notes.clear();
            CommonLabTestValues.findUniqueLabsForPatientHL7Text("0", notes, ignored -> true);
            assertThat(notes).isEmpty();
        }
    }

    @Test
    void shouldNotProjectLegacyMeasurementsOntoRepeatedPending_whenThePositionIsUnknown() {
        var dao = createAndRegisterMock(MeasurementDao.class);
        when(dao.findLabNumbers(17, "FAKE-3007")).thenReturn(List.of("100", "200"));
        when(dao.findFiledLabPositions(17, "100")).thenReturn(List.<Object[]>of(new Object[]{null, "FAKE-3007", "5.7"}));
        when(dao.findFiledLabPositions(17, "200")).thenReturn(List.<Object[]>of(new Object[]{null, "FAKE-3007", "Pending"}));
        MessageHandler mixed = handler("2026-01-01 10:00", "5.7", "Pending");
        MessageHandler repeated = handler("2026-01-02 10:00", "Pending", "Pending");
        when(mixed.getOBXResultStatus(0, 1)).thenReturn("Final");
        when(repeated.getOBXResultStatus(0, 0)).thenReturn("Final");
        when(repeated.getOBXResultStatus(0, 1)).thenReturn("Final");
        try (MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("100")).thenReturn(mixed);
            factory.when(() -> Factory.getHandler("200")).thenReturn(repeated);
            var rows = CommonLabTestValues.findValuesForTest("HL7", 17, "FAKE GLUCOSE", "FAKE-3007");
            assertThat(rows).singleElement().satisfies(row ->
                    assertThat(row).containsEntry("lab_no", "100").containsEntry("result", "5.7"));
        }
    }

    private static Object[] cmlRow(io.github.carlos_emr.carlos.commn.model.PatientLabRouting routing,
                                   String result, String collected) {
        var test = new io.github.carlos_emr.carlos.commn.model.LabTestResults();
        test.setTestName("CREATININE"); test.setResult(result);
        var info = new io.github.carlos_emr.carlos.commn.model.LabPatientPhysicianInfo();
        info.setAccessionNum("FAKE-accession"); info.setCollectionDate(collected);
        return new Object[]{routing, test, info};
    }


    /** #6122: a final word result is filed as text, and the grid, value history and Row Display label it. */
    @Test
    void shouldCarryTheTextMarker_fromBothLoincLookups() {
        var dao = createAndRegisterMock(MeasurementDao.class);
        when(dao.findMeasurementsByDemographicIdAndLocationCode(17, "FAKE-code")).thenReturn(List.of(
                new Object[]{"Pending", "2026-01-02", 100, "N", "text"},
                new Object[]{"5.7", "2026-01-01", 200, "N", null}));
        when(dao.findMeasurementsWithIdentifiersByDemographicIdAndLocationCode(17, "FAKE-code")).thenReturn(List.of(
                new Object[]{"Pending", "2026-01-02", 100, "N", "FAKE-3007", "text"},
                new Object[]{"5.7", "2026-01-01", 200, "N", "FAKE-3007", null}));

        var grid = CommonLabTestValues.findValuesByLoinc("17", "FAKE-code");
        var graph = CommonLabTestValues.findValuesByLoinc2("17", "FAKE-code");

        for (var rows : List.of(grid, graph)) {
            assertThat(rows.get(0)).containsEntry(CommonLabTestValues.VALUE_TYPE, "text");
            assertThat(CommonLabTestValues.isTextResult(rows.get(0))).isTrue();
            assertThat(rows.get(1)).doesNotContainKey(CommonLabTestValues.VALUE_TYPE);
            assertThat(CommonLabTestValues.isTextResult(rows.get(1))).isFalse();
        }
        assertThat(CommonLabTestValues.isTextResult(null)).isFalse();
    }

    @Test
    void shouldLabelOnlyTheReportFiledAsText_inTheHl7ValueHistory() {
        var dao = createAndRegisterMock(MeasurementDao.class);
        when(dao.findLabNumbers(17, "FAKE-3007")).thenReturn(List.of("100", "200"));
        when(dao.findTextResultPositions(17, "FAKE-3007")).thenReturn(List.<Object[]>of(new Object[]{"100", "0-0"}));
        MessageHandler text = handler("2026-01-02 10:00", "Pending");
        MessageHandler number = handler("2026-01-01 10:00", "5.7");

        try (MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("100")).thenReturn(text);
            factory.when(() -> Factory.getHandler("200")).thenReturn(number);

            var rows = CommonLabTestValues.findValuesForTest("HL7", 17, "FAKE GLUCOSE", "FAKE-3007");

            assertThat(rows).hasSize(2);
            assertThat(rows.get(0)).containsEntry("result", "Pending").containsEntry("lab_no", "100");
            assertThat(CommonLabTestValues.isTextResult(rows.get(0))).isTrue();
            assertThat(rows.get(1)).containsEntry("result", "5.7");
            assertThat(CommonLabTestValues.isTextResult(rows.get(1))).isFalse();
        }
    }

    /**
     * The history has a row for each result of the code in a report, each labelled by its own position: a
     * report holding 5.7 and then a filed Not detected shows both, and only the second is text (#6122, #6142
     * review: the history used to stop at the report's first nonempty result).
     */
    @Test
    void shouldGiveEachResultOfTheCodeItsOwnRow_andLabelOnlyTheOneFiledAsText() {
        var dao = createAndRegisterMock(MeasurementDao.class);
        when(dao.findLabNumbers(17, "FAKE-3007")).thenReturn(List.of("100", "200"));
        // Report 100: a number first, then the text result. Report 200: the text result first, then a number.
        when(dao.findTextResultPositions(17, "FAKE-3007")).thenReturn(List.<Object[]>of(
                new Object[]{"100", "0-1"}, new Object[]{"200", "0-0"}));
        MessageHandler numberFirst = handler("2026-01-01 10:00", "5.7", "Not detected");
        MessageHandler textFirst = handler("2026-01-02 10:00", "Not detected", "5.9");

        try (MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("100")).thenReturn(numberFirst);
            factory.when(() -> Factory.getHandler("200")).thenReturn(textFirst);

            var rows = CommonLabTestValues.findValuesForTest("HL7", 17, "FAKE GLUCOSE", "FAKE-3007");

            assertThat(rows).extracting(row -> row.get("lab_no") + "/" + row.get("result") + "/"
                            + CommonLabTestValues.isTextResult(row))
                    .containsExactlyInAnyOrder("100/5.7/false", "100/Not detected/true",
                            "200/Not detected/true", "200/5.9/false");
        }
    }

    /**
     * Observations of other codes and empty results are not rows, and a report with no service date takes
     * each observation's own time (#6142 review: the loop now walks every observation).
     */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    void shouldSkipOtherCodesAndEmptyResults_andTakeTheObservationTimeWithoutAServiceDate(String serviceDate) {
        var dao = createAndRegisterMock(MeasurementDao.class);
        when(dao.findLabNumbers(17, "FAKE-3007")).thenReturn(List.of("300"));
        when(dao.findTextResultPositions(17, "FAKE-3007")).thenReturn(List.<Object[]>of());
        MessageHandler report = mock(MessageHandler.class);
        when(report.getOBRCount()).thenReturn(1);
        when(report.getOBXCount(0)).thenReturn(3);
        when(report.getOBXIdentifier(0, 0)).thenReturn("OTHER-CODE");
        when(report.getOBXIdentifier(0, 1)).thenReturn("FAKE-3007");
        when(report.getOBXResult(0, 1)).thenReturn("");
        when(report.getOBXIdentifier(0, 2)).thenReturn("FAKE-3007");
        when(report.getOBXResult(0, 2)).thenReturn("6.2");
        when(report.getServiceDate()).thenReturn(serviceDate);
        when(report.getTimeStamp(0, 2)).thenReturn("2026-02-03 09:00");

        try (MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("300")).thenReturn(report);

            var rows = CommonLabTestValues.findValuesForTest("HL7", 17, "FAKE GLUCOSE", "FAKE-3007");

            assertThat(rows).hasSize(1);
            assertThat(rows.get(0)).containsEntry("result", "6.2").containsEntry("collDate", "2026-02-03 09:00");
        }
    }

    @Test
    void shouldKeepCurrentFlagsTimesAndTextLabels_whenDynacareReplacesPartOfAReport() {
        var dao = createAndRegisterMock(MeasurementDao.class);
        when(dao.findLabNumbers(17, "FAKE-3007")).thenReturn(List.of("300"));
        when(dao.findTextResultPositions(17, "FAKE-3007")).thenReturn(List.<Object[]>of(
                new Object[]{"300", "0-0"}, new Object[]{"300", "0-2"}));
        var report = mock(GDMLHandler.class);
        when(report.getOBRCount()).thenReturn(1);
        when(report.getOBXCount(0)).thenReturn(4);
        for (int j = 0; j < 4; j++) {
            when(report.getOBXIdentifier(0, j)).thenReturn("FAKE-3007");
            when(report.isCurrentMeasurement(0, j)).thenReturn(j != 0);
        }
        when(report.getServiceDate()).thenReturn("2026-02-02 08:00");
        when(report.getOBXResult(0, 1)).thenReturn(null);
        when(report.getOBXResult(0, 2)).thenReturn("Not detected");
        when(report.getTimeStamp(0, 2)).thenReturn("2026-02-03 09:00");
        when(report.getOBXAbnormalFlag(0, 2)).thenReturn("N~L");
        when(report.getOBXResult(0, 3)).thenReturn("6.2");
        when(report.getTimeStamp(0, 3)).thenReturn("");
        when(report.getOBXAbnormalFlag(0, 3)).thenReturn("N~H");

        try (MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("300")).thenReturn(report);
            var rows = CommonLabTestValues.findValuesForTest("HL7", 17, "FAKE GLUCOSE", "FAKE-3007");
            assertThat(rows).hasSize(2);
            assertThat(rows.getFirst()).containsEntry("result", "Not detected").containsEntry("abn", "N~L")
                    .containsEntry("measurementFlag", "L").containsEntry("collDate", "2026-02-03 09:00");
            assertThat(CommonLabTestValues.isTextResult(rows.getFirst())).isTrue();
            assertThat(rows.getLast()).containsEntry("result", "6.2").containsEntry("measurementFlag", "A")
                    .containsEntry("collDate", "2026-02-02 08:00");
            assertThat(CommonLabTestValues.isTextResult(rows.getLast())).isFalse();
            verify(report, never()).getOBXResult(0, 0);
        }
    }

    private static MessageHandler handler(String collected, String... results) {
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.getOBRCount()).thenReturn(1);
        when(handler.getOBXCount(0)).thenReturn(results.length);
        for (int j = 0; j < results.length; j++) {
            when(handler.getOBXIdentifier(0, j)).thenReturn("FAKE-3007");
            when(handler.getOBXResult(0, j)).thenReturn(results[j]);
        }
        when(handler.getServiceDate()).thenReturn(collected);
        return handler;
    }

}
