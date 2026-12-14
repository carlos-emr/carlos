/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.on;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MdsZMNDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.MdsMSH;
import io.github.carlos_emr.carlos.commn.model.MdsOBX;
import io.github.carlos_emr.carlos.commn.model.MdsZMN;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.sql.Timestamp;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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

    private static Object[] mdsRow(int segment, String controlId, String date, String result) {
        var obx = new MdsOBX();
        obx.setId(segment);
        obx.setObservationIdentifier("123^GLUCOSE");
        obx.setObservationValue(result);
        obx.setObservationResultStatus("F");
        var msh = new MdsMSH();
        msh.setId(segment);
        msh.setControlId(controlId);
        msh.setDateTime(date == null ? null : Timestamp.valueOf(date + " 10:30:00"));
        return new Object[]{obx, msh, new PatientLabRouting(segment, "MDS", 17)};
    }

    @Test
    void shouldResolveMdsNamesAndUnits_whenObxHasAnOptionalCodingSystem() {
        var routingDao = createAndRegisterMock(PatientLabRoutingDao.class);
        var zmnDao = createAndRegisterMock(MdsZMNDao.class);
        var zmn = new MdsZMN();
        zmn.setReferenceRange("3.9-6.1");
        zmn.setUnits("mmol/L");
        var row = mdsRow(501, "C1234-A5678", "2026-06-15", "5.4");
        ((MdsOBX) row[0]).setObservationIdentifier("123^GLUCOSE^LN");
        when(routingDao.findUniqueTestNames(17, "MDS")).thenReturn(List.of(
                new Object[]{"MDS", "123^GLUCOSE^LN", "F"}, new Object[]{"MDS", "456^SODIUM", "F"}));
        when(routingDao.findMdsRoutings(17, "GLUCOSE", "MDS")).thenReturn(List.<Object[]>of(row));
        when(zmnDao.findBySegmentIdAndReportName(501, "GLUCOSE")).thenReturn(zmn);

        assertThat(CommonLabTestValues.findUniqueLabsForPatientMDS("17"))
                .extracting(test -> test.get("testName")).containsExactly("GLUCOSE", "SODIUM");
        var rows = CommonLabTestValues.findValuesForTest("MDS", 17, "GLUCOSE");
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst())
                .containsEntry("testName", "GLUCOSE")
                .containsEntry("result", "5.4")
                .containsEntry("abn", "")
                .containsEntry("range", "3.9-6.1")
                .containsEntry("units", "mmol/L")
                .containsEntry("lab_no", "501");
        assertThat(rows.getFirst().get("collDateDate")).isInstanceOf(java.util.Date.class);
    }

    @Test
    void shouldIgnoreNonDisplayableResultsAndMismatchedTestNames_beforeSelectingARevision() {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        var details = createAndRegisterMock(MdsZMNDao.class);
        var candidates = new java.util.ArrayList<Object[]>();
        candidates.add(mdsRow(501, "C1234-A5678-1", "2026-06-15", "5.4"));
        for (String status : List.of("I", "W", "X", "D")) {
            var row = mdsRow(501 + candidates.size(), "C1234-A5678-2", "2026-06-16", "8.9");
            ((MdsOBX) row[0]).setObservationResultStatus(status);
            candidates.add(row);
        }
        for (String identifier : List.of("123", "123^^LN", "123^GLUCOSE FASTING")) {
            var row = mdsRow(501 + candidates.size(), "C1234-A5678-3", "2026-06-17", "9.1");
            ((MdsOBX) row[0]).setObservationIdentifier(identifier);
            candidates.add(row);
        }
        when(dao.findMdsRoutings(0, "GLUCOSE", "MDS")).thenReturn(candidates);

        var rows = CommonLabTestValues.findValuesForTest("MDS", null, "GLUCOSE");
        assertThat(rows).extracting(row -> row.get("lab_no")).containsExactly("501");
        verify(details).findBySegmentIdAndReportName(501, "GLUCOSE");
        verifyNoMoreInteractions(details);
    }

    @Test
    void shouldKeepEveryAccession_whenOneClientHasNumericAndAlphanumericMdsIds() {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(MdsZMNDao.class);
        when(dao.findMdsRoutings(17, "GLUCOSE", "MDS")).thenReturn(List.of(
                mdsRow(501, "C1234-A5678", "2026-06-15", "5.4"),
                mdsRow(502, "C1234-A5679", "2026-06-16", "8.9"),
                mdsRow(503, "C1234-5678", "2026-06-17", "6.1"),
                mdsRow(504, "C1234-5679", "2026-06-18", "3.7")));

        var rows = CommonLabTestValues.findValuesForTest("MDS", 17, "GLUCOSE");
        assertThat(rows).extracting(row -> row.get("result")).containsExactly("3.7", "6.1", "8.9", "5.4");
        assertThat(rows).extracting(row -> row.get("lab_no")).containsExactly("504", "503", "502", "501");
    }

    @Test
    void shouldKeepLatestExplicitRevisionPerSeries_whenMdsAccessionIsReused() {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(MdsZMNDao.class);
        when(dao.findMdsRoutings(17, "GLUCOSE", "MDS")).thenReturn(List.of(
                mdsRow(501, "C1234-A5678-2", "2024-06-15", "5.4"),
                mdsRow(502, "C1234-A5678-10", "2024-06-16", "8.9"),
                mdsRow(503, "C1234-A5678-3", "2024-06-17", "5.5"),
                mdsRow(504, "C1234-A5678-1", "2026-06-15", "6.1"),
                mdsRow(505, "C1234-A5678-2", "2026-06-16", "6.4"),
                mdsRow(506, "C5555-A5678-1", "2026-06-17", "3.7")));

        var rows = CommonLabTestValues.findValuesForTest("MDS", 17, "GLUCOSE");
        assertThat(rows).extracting(row -> row.get("lab_no")).containsExactly("506", "505", "502");
    }

    @Test
    void shouldPreserveSeparateSegments_whenMdsRevisionIsMissingOrUnusable() {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(MdsZMNDao.class);
        var withdrawn = mdsRow(505, "C1234-A5678-2", "2026-06-19", "9.1");
        ((MdsOBX) withdrawn[0]).setObservationResultStatus("D");
        when(dao.findMdsRoutings(17, "GLUCOSE", "MDS")).thenReturn(List.of(
                mdsRow(501, null, null, "5.4"),
                mdsRow(502, "A5678", "2026-06-16", "8.9"),
                mdsRow(503, "C1234-A5678-X", "2026-06-17", "6.1"),
                mdsRow(504, "C1234-A5678-1", "2026-06-18", "3.7"),
                withdrawn));
        var rows = CommonLabTestValues.findValuesForTest("MDS", 17, "GLUCOSE");
        assertThat(rows).extracting(row -> row.get("lab_no")).containsExactly("504", "503", "502", "501");
        assertThat(rows.getLast().get("collDateDate")).isNull();
    }
}
