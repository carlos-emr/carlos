/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.on;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MdsZMNDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.LabPatientPhysicianInfo;
import io.github.carlos_emr.carlos.commn.model.LabTestResults;
import io.github.carlos_emr.carlos.commn.model.MdsMSH;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.prescript.util.RenalDosingInput;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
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

    private static Object[] cmlRow(int labNo, String accession, String date, String result, String units) {
        var routing = new PatientLabRouting();
        routing.setLabNo(labNo);
        var test = new LabTestResults();
        test.setId(labNo);
        test.setMinimum("");
        test.setMaximum("");
        test.setTestName("CREATININE");
        test.setResult(result);
        test.setUnits(units);
        var info = new LabPatientPhysicianInfo();
        info.setAccessionNum(accession);
        info.setCollectionDate(date);
        return new Object[]{routing, test, info};
    }

    @ParameterizedTest
    @CsvSource({
            "05-Nov-26, 2026-11-05 00:00:00",
            "05 NOV 26, 2026-11-05 00:00:00",
            "2026-11-05, 2026-11-05 00:00:00",
            "2026-11-05 10:20:03, 2026-11-05 10:20:03",
            "29-fEb-00, 2000-02-29 00:00:00",
            "31 DEC 49, 2049-12-31 00:00:00",
            "01-Jan-50, 1950-01-01 00:00:00",
            "01 OCT 99, 1999-10-01 00:00:00"
    })
    @ResourceLock(Resources.LOCALE)
    void shouldReadEnglishCmlDates_whenServerUsesFrench(String raw, String expected) {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        when(dao.findRoutingsAndTests(17, "CML", "CREATININE"))
                .thenReturn(List.<Object[]>of(cmlRow(123, "A", raw, "80", "µmol/L")));
        Locale previous = Locale.getDefault(Locale.Category.FORMAT);
        try {
            Locale.setDefault(Locale.Category.FORMAT, Locale.FRANCE);
            var rows = CommonLabTestValues.findValuesForTest("CML", 17, "CREATININE");
            assertThat(rows).singleElement().satisfies(row -> assertThat(row)
                    .containsEntry("collDate", raw)
                    .containsEntry("collDateDate", Date.from(Timestamp.valueOf(expected).toInstant())));
            var selection = RenalDosingInput.selectCreatinine(rows, -1, null);
            assertThat(selection.blocksHighlighting()).isFalse();
            assertThat(selection.micromoles()).isEqualTo(80);
        } finally {
            Locale.setDefault(Locale.Category.FORMAT, previous);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "unknown", "31-Apr-26", "29 FEB 25", "2026-02-29", "0000-01-01",
            "05 Nov-26", "05-NOV-2", "05-Nov-26junk", "2026-11-05 24:00:00", "2026-11-05 10:20:00Z"})
    void shouldKeepMissingUnitsAndUndatedCmlResults_visibleWithoutFabricatingDates(String raw) {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        when(dao.findRoutingsAndTests(17, "CML", "CREATININE")).thenReturn(List.of(
                cmlRow(123, "A", raw, "80", null), cmlRow(123, "A", "01-Jan-26", "90", "umol/L")));
        var rows = CommonLabTestValues.findValuesForTest("CML", 17, "CREATININE");
        assertThat(rows).hasSize(2);
        assertThat(rows.getFirst()).containsEntry("collDate", raw).containsEntry("collDateDate", null)
                .containsEntry("units", null).containsEntry("result", "80");
        assertThat(rows.getLast().get("collDateDate")).isInstanceOf(java.util.Date.class);
    }

    @Test
    void shouldKeepLatestDatedCreatinineAndBlockHighlighting_whenCmlSeriesIncludesMalformedDate() {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        when(dao.findRoutingsAndTests(17, "CML", "CREATININE")).thenReturn(List.of(
                cmlRow(1, "A", "05 NOV 26", "80", "umol/L"),
                cmlRow(2, "B", "2026-11-05 10:20:00", "120", "umol/L"),
                cmlRow(3, "B", "not dated", "70", "umol/L"),
                cmlRow(4, "C", "04-Nov-26", "90", "umol/L")));
        var rows = CommonLabTestValues.findValuesForTest("CML", 17, "CREATININE");
        assertThat(rows).extracting(row -> row.get("result")).containsExactly("70", "120", "80", "90");

        var lab = RenalDosingInput.selectCreatinine(rows, 95, Timestamp.valueOf("2026-11-05 10:19:59"));
        assertThat(lab.hasUndatedLab()).isTrue();
        assertThat(lab.blocksHighlighting()).isTrue();
        assertThat(lab.micromoles()).isEqualTo(120);
        assertThat(lab.date().toInstant()).isEqualTo(Timestamp.valueOf("2026-11-05 10:20:00").toInstant());

        var newer = Timestamp.valueOf("2026-11-05 10:20:01");
        var measurement = RenalDosingInput.selectCreatinine(rows, 95, newer);
        assertThat(measurement.blocksHighlighting()).isTrue();
        assertThat(measurement.micromoles()).isEqualTo(95);
        assertThat(measurement.date()).isEqualTo(newer);
    }

    @Test
    void shouldKeepOnlyUndatedValueForDisplay_whenNoDatedSourceExists() {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        when(dao.findRoutingsAndTests(17, "CML", "CREATININE"))
                .thenReturn(List.<Object[]>of(cmlRow(1, "A", null, "100", "umol/L")));
        var rows = CommonLabTestValues.findValuesForTest("CML", 17, "CREATININE");
        var selected = RenalDosingInput.selectCreatinine(rows, -1, null);
        assertThat(selected.date()).isNull();
        assertThat(selected.micromoles()).isEqualTo(100);
        assertThat(selected.blocksHighlighting()).isTrue();
    }

    @Test
    void shouldKeepNewestLabEvenWithMissingUnits_whenMeasurementIsOlder() {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        when(dao.findRoutingsAndTests(17, "CML", "CREATININE"))
                .thenReturn(List.<Object[]>of(cmlRow(1, "A", "05 NOV 26", "80", null)));
        var rows = CommonLabTestValues.findValuesForTest("CML", 17, "CREATININE");
        var selected = RenalDosingInput.selectCreatinine(rows, 95, Timestamp.valueOf("2026-11-04 23:59:59"));
        assertThat(selected.micromoles()).isNaN();
        assertThat(selected.blocksHighlighting()).isTrue();
    }

    @Test
    void shouldNormalizeOnlyValidCmlDates_whenListingAllTests() {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        when(dao.findRoutingsAndTests(17, "CML")).thenReturn(List.of(
                cmlRow(1, "A", "05 NOV 26", "80", "umol/L"),
                cmlRow(2, "B", "31-Apr-26", "90", "umol/L")));
        assertThat(CommonLabTestValues.findValuesForDemographic("17"))
                .extracting(row -> row.get("collDate")).containsExactly("2026-11-05", "");
    }

    private static Object[] mdsRow(int segment, String controlId, String date, String result) {
        var msh = new MdsMSH();
        msh.setId(segment);
        msh.setControlId(controlId);
        msh.setDateTime(date == null ? null : Timestamp.valueOf(date + " 10:30:00"));
        return new Object[]{msh, "123^GLUCOSE", "F", result, null};
    }

    @Test
    void shouldResolveMdsNamesAndUnits_whenObxHasAnOptionalCodingSystem() {
        var routingDao = createAndRegisterMock(PatientLabRoutingDao.class);
        var zmnDao = createAndRegisterMock(MdsZMNDao.class);
        var row = mdsRow(501, "C1234-A5678", "2026-06-15", "5.4");
        row[1] = "123^GLUCOSE^LN";
        when(routingDao.findUniqueTestNames(17, "MDS")).thenReturn(List.of(
                new Object[]{"MDS", "123^GLUCOSE^LN", "F"}, new Object[]{"MDS", "456^SODIUM", "F"}));
        when(routingDao.findMdsRoutings(17, "GLUCOSE", "MDS")).thenReturn(List.<Object[]>of(row));
        when(zmnDao.findMnemonicsBySegmentId(501)).thenReturn(
                List.<Object[]>of(new Object[]{"23", "Alternate label", "mmol/L", "3.9-6.1"}));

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
        var original = mdsRow(501, "C1234-A5678-1", "2026-06-15", "5.4");
        original[1] = "123^Glucose";
        candidates.add(original);
        for (String status : List.of("I", "W", "X", "D")) {
            var row = mdsRow(501 + candidates.size(), "C1234-A5678-2", "2026-06-16", "8.9");
            row[2] = status;
            candidates.add(row);
        }
        for (String identifier : List.of("123", "123^^LN", "123^GLUCOSE FASTING", "123^GLUCOſE")) {
            var row = mdsRow(501 + candidates.size(), "C1234-A5678-3", "2026-06-17", "9.1");
            row[1] = identifier;
            candidates.add(row);
        }
        when(dao.findMdsRoutings(0, "GLUCOSE", "MDS")).thenReturn(candidates);

        var rows = CommonLabTestValues.findValuesForTest("MDS", null, "GLUCOSE");
        assertThat(rows).extracting(row -> row.get("lab_no")).containsExactly("501");
        verify(details).findMnemonicsBySegmentId(501);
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
                mdsRow(502, "C1234-A5678-10", "2024-06-16", "7.6"),
                mdsRow(503, "C1234-A5678-3", "2024-06-17", "5.5"),
                mdsRow(504, "C1234-A5678-1", "2026-06-15", "6.1"),
                mdsRow(505, "C1234-A5678-2", "2026-06-16", "6.4"),
                mdsRow(506, "C5555-A5678-1", "2026-06-17", "3.7")));

        var rows = CommonLabTestValues.findValuesForTest("MDS", 17, "GLUCOSE");
        assertThat(rows).extracting(row -> row.get("lab_no")).containsExactly("506", "505", "502", "502");
    }

    @Test
    void shouldPreserveSeparateSegments_whenMdsRevisionIsMissingOrUnusable() {
        var dao = createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(MdsZMNDao.class);
        var withdrawn = mdsRow(505, "C1234-A5678-2", "2026-06-19", "9.1");
        withdrawn[2] = "D";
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

    /** Results without a test code all share the empty code, so only their name says which history they belong to. */
    @Test
    void shouldListOnlyTheNamedTest_whenResultsHaveNoCode() {
        var message = new Hl7TextMessage();
        message.setType("HL7");
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString((
                "MSH|^~\\&|FAKE|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE8|P|2.3\r"
                + "PID|1||9999999999||FAKE^PATIENT||19800102|F\r"
                + "OBR|1||FAKE8|CHEM^Chemistry|||20261001100000\r"
                + "OBX|1|NM|^Haemoglobin||140|g/L|120-160||||F\r"
                + "OBX|2|NM|^Potassium||4.1|mmol/L|3.5-5.0||||F\r"
                + "OBX|3|NM|||77.7|U/L|0-99||||F\r"
                + "OBX|4|NM|NA^Sodium||139|mmol/L|135-145||||F\r").getBytes(StandardCharsets.UTF_8)));
        when(createAndRegisterMock(Hl7TextMessageDao.class).find(901)).thenReturn(message);
        var dao = createAndRegisterMock(MeasurementDao.class);
        when(dao.findLabNumbers(17, "")).thenReturn(List.of("901"));
        when(dao.findLabNumbers(17, "NA")).thenReturn(List.of("901"));

        assertThat(CommonLabTestValues.findValuesForTest("HL7", 17, "Potassium", ""))
                .extracting(row -> row.get("result")).containsExactly("4.1");
        assertThat(CommonLabTestValues.findValuesForTest("HL7", 17, "Unnamed test", "")).isEmpty();
        assertThat(CommonLabTestValues.findValuesForTest("HL7", 17, "", "")).isEmpty();
        // A shared code alone cannot establish a rename, even with just one candidate report.
        assertThat(CommonLabTestValues.findValuesForTest("HL7", 17, "Sodium serum", "NA")).isEmpty();
        assertThat(CommonLabTestValues.findValuesForTest("HL7", 17, "Sodium", "NA"))
                .extracting(row -> row.get("result")).containsExactly("139");
    }

    private static Hl7TextMessage pathReport(String observations) {
        var message = new Hl7TextMessage();
        message.setType("PATHL7");
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString((
                "MSH|^~\\&|PATHL7|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE8|P|2.3\r"
                + "PID|1||9999999999||FAKE^PATIENT||19800102|F\r"
                + "OBR|1||FAKE8|CHEM^Chemistry|||20261001100000\r"
                + observations).getBytes(StandardCharsets.UTF_8)));
        return message;
    }

    @Test
    void shouldKeepEachReadingWithItsOwnTimeAndFlag_whenCodesAreReusedAcrossReportsAndOrders() {
        var messages = createAndRegisterMock(Hl7TextMessageDao.class);
        when(messages.find(901)).thenReturn(pathReport(
                "OBX|1|NM|LOC01^Panel B^L||22|y|10-20|H|||F|||20261003101500\r"
                + "OBX|2|NM|LOC01^Panel A^L||11|x|1-50|N|||F\r"
                + "OBX|3|NM|LOC02^Panel B^L||99|x|1-50|H|||F\r"
                + "OBR|2||FAKE9|CHEM^Chemistry|||20261001103000\r"
                + "OBX|1|NM|LOC01^Panel B^L||17|y|10-20|N|||F|||20261001103000\r"));
        when(messages.find(902)).thenReturn(pathReport("OBX|1|NM|LOC01^Panel A^L||15|x|1-50|N|||F\r"));
        when(createAndRegisterMock(MeasurementDao.class).findLabNumbers(17, "LOC01"))
                .thenReturn(List.of("902", "901"));

        var history = CommonLabTestValues.findTestHistory("HL7", 17, "Panel B", "LOC01");
        assertThat(history.hasUnmatchedResults()).isTrue();
        assertThat(history.values()).extracting(row -> row.get("result")).containsExactly("17", "22");
        assertThat(history.values().getFirst()).containsEntry("lab_no", "901").containsEntry("abn", "N")
                .containsEntry("collDate", "2026-10-01 10:30:00");
        assertThat(history.values().getLast()).containsEntry("lab_no", "901").containsEntry("abn", "H")
                .containsEntry("collDate", "2026-10-01 10:00:00");

        var unknown = CommonLabTestValues.findTestHistory("HL7", 17, "Panel C", "LOC01");
        assertThat(unknown.hasUnmatchedResults()).isTrue();
        assertThat(unknown.values()).isEmpty();
    }

    @Test
    void shouldUseTheViewerCodeFallbackOnlyForUnnamedResults_whenOtherTestsUseThatCode() {
        var message = pathReport("OBX|1|NM|LOC01||11|x|1-50|N|||F\r"
                + "OBX|2|NM|LOC01^Panel B||22|y|10-20|H|||F\r");
        when(createAndRegisterMock(Hl7TextMessageDao.class).find(901)).thenReturn(message);
        when(createAndRegisterMock(MeasurementDao.class).findLabNumbers(17, "LOC01")).thenReturn(List.of("901"));

        when(createAndRegisterMock(PatientLabRoutingDao.class).findByDemographicAndLabType(17, "HL7"))
                .thenReturn(List.of(new PatientLabRouting(901, "HL7", 17)));
        var choices = CommonLabTestValues.findUniqueLabsForPatientHL7Text("17");
        assertThat(choices).extracting(choice -> choice.get("testName")).containsExactly("LOC01", "Panel B");
        var selected = choices.getFirst();
        var history = CommonLabTestValues.findTestHistory("HL7", 17,
                (String) selected.get("testName"), (String) selected.get("identCode"));
        assertThat(history.hasUnmatchedResults()).isTrue();
        assertThat(history.values()).extracting(row -> row.get("result")).containsExactly("11");
        assertThat(CommonLabTestValues.findValuesForTest("HL7", 17, "Panel B", "LOC01"))
                .extracting(row -> row.get("result")).containsExactly("22");
        assertThat(CommonLabTestValues.findValuesForTest("HL7", 17, "", "LOC01")).isEmpty();
    }

    @Test
    void shouldKeepSourceLabels_whenCodedNamesVaryOnlyByTheAutoSuffix() {
        var messages = createAndRegisterMock(Hl7TextMessageDao.class);
        when(messages.find(901)).thenReturn(pathReport("OBX|1|NM|NE#^NEUTROPHILS # - AUTO||3|x|1-5|N|||F\r"));
        when(messages.find(902)).thenReturn(pathReport("OBX|1|NM|NE#^NEUTROPHILS #||4|x|1-5|N|||F\r"));
        when(createAndRegisterMock(MeasurementDao.class).findLabNumbers(17, "NE#")).thenReturn(List.of("901", "902"));
        for (String name : List.of("NEUTROPHILS #", "NEUTROPHILS # - AUTO")) {
            var history = CommonLabTestValues.findTestHistory("HL7", 17, name, "NE#");
            assertThat(history.hasUnmatchedResults()).isFalse();
            assertThat(history.values()).extracting(row -> row.get("testName"))
                    .containsExactly("NEUTROPHILS # - AUTO", "NEUTROPHILS #");
        }
    }

    @Test
    void shouldDistinguishLiteralPlusAndKeepBothLinks_whenAdjacentTestsShareACode() {
        var message = pathReport("OBX|1|NM|LOC01^K||11|x|1-50|N|||F\r"
                + "OBX|2|NM|LOC01^K+||4|y|3-5|N|||F\r"
                + "OBX|3|NM|LOC01^K+||5|y|3-5|N|||F\r");
        when(createAndRegisterMock(Hl7TextMessageDao.class).find(901)).thenReturn(message);
        when(createAndRegisterMock(MeasurementDao.class).findLabNumbers(17, "LOC01")).thenReturn(List.of("901"));
        var handler = Factory.getHandler(message);
        assertThat(MessageHandler.isSameTestAsRowBefore(handler, 0, 1, "Unnamed test")).isFalse();
        assertThat(MessageHandler.isSameTestAsRowBefore(handler, 0, 2, "Unnamed test")).isTrue();
        assertThat(CommonLabTestValues.findValuesForTest("HL7", 17, "K+", "LOC01"))
                .extracting(row -> row.get("result")).containsExactly("4", "5");
    }
}
