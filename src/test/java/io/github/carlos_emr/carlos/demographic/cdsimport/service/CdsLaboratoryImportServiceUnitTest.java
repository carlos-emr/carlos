/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.commn.dao.CdsLaboratoryResultDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.CdsLaboratoryResult;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsTemporal;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsLaboratoryNativeDto;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.CdsLaboratoryMessageParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;

@Tag("unit")
@org.junit.jupiter.api.parallel.Isolated(
        "CDS laboratory adapter verifies independence from the default timezone")
class CdsLaboratoryImportServiceUnitTest {
    @TempDir Path directory;

    @Test
    void shouldReadActualFlagChoice_whenSourceUsesCriticalCode() throws Exception {
        var fields = new CdsFieldParser();
        var service =
                new CdsLaboratoryImportService(
                        fields,
                        new CdsClinicalNormalizationService(fields),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);
        var source =
                CdsClinicalFixture.record(
                        directory,
                        "LaboratoryResults",
                        Map.of(
                                "LaboratoryName",
                                "Synthetic lab",
                                "ResultNormalAbnormalFlag/resultNormalAbnormalFlagAsEnum",
                                "HH",
                                "CollectionDateTime/YearOnly",
                                "2024"));
        assertThatCode(() -> service.validate(source, null, null, null)).doesNotThrowAnyException();
    }

    @Test
    void shouldRoundTripLiteralHl7Delimiters_whenResultContainsSpecialCharacters()
            throws Exception {
        var result = result();
        result.setResultValue("5|6^7&8~9\\10");
        result.setUnitOfMeasure("mmol/L");
        result.setAbnormalFlag("LL");
        result.setResultStatus("P");
        result.setPhysiciansNotes("PRIVATE PHYSICIAN NOTE");
        var date = CdsTemporal.parse(null, "2024-03", null, null, "CollectionDateTime");
        String message = CdsLaboratoryImportService.message(result, patient(), date);
        var parser = new CdsLaboratoryMessageParser();
        parser.init(message);
        assertThat(parser.getOBRCount()).isEqualTo(1);
        assertThat(parser.getOBXCount(0)).isEqualTo(1);
        assertThat(parser.getOBXResult(0, 0)).isEqualTo("5|6^7&8~9\\10");
        assertThat(parser.getOBXUnits(0, 0)).isEqualTo("mmol/L");
        assertThat(parser.isOBXAbnormal(0, 0)).isTrue();
        assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2024-03");
        assertThat(parser.getOBXResultStatus(0, 0)).isNotEqualTo("Final");
        assertThat(message).doesNotContain("PRIVATE PHYSICIAN NOTE");
    }

    @Test
    void shouldPreserveOffsetAndYearPrecision_whenGeneratingCompatibilityMessage()
            throws Exception {
        var result = result();
        var year = CdsTemporal.parse("2023", null, null, null, "CollectionDateTime");
        var parser = new CdsLaboratoryMessageParser();
        parser.init(CdsLaboratoryImportService.message(result, patient(), year));
        assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2023");
        var offset =
                CdsTemporal.parse(
                        null, null, null, "2023-10-29T01:30:00-04:00", "CollectionDateTime");
        parser.init(CdsLaboratoryImportService.message(result, patient(), offset));
        assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2023-10-29 01:30:00-04:00");
    }

    @Test
    void shouldKeepTheLaboratorysExactTimeText_whenACarlosExportStatedItWithTheLabInformation()
            throws Exception {
        // A CARLOS export writes a collection time whose offset no xs:dateTime holds as its wall
        // clock and states the laboratory's text in TestResultsInformationReportedByTheLab; a
        // report naming no laboratory has an empty LaboratoryName. The receiving CARLOS keeps the
        // exact text in the result's laboratory information and an empty laboratory name.
        var result = result();
        result.setLaboratoryName("");
        String information =
                "Ordered test: Metabolic panel\n"
                        + "Requisition time sent by the laboratory: 20261308100000\n"
                        + "Collection time sent by the laboratory: 20260709143500+2500";
        result.setInformationFromLab(information);
        var wall = CdsTemporal.parse(null, null, null, "2026-07-09T14:35:00", "CollectionDateTime");
        var parser = new CdsLaboratoryMessageParser();
        parser.init(CdsLaboratoryImportService.message(result, patient(), wall));
        assertThat(parser.getOBXComment(0, 0, 0)).isEqualTo(information);
        assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2026-07-09 14:35:00");
        assertThat(parser.getPatientLocation()).isEmpty();
    }

    @Test
    void shouldEscapeNewSegments_whenSourceContainsLineBreaks() {
        assertThat(CdsLaboratoryImportService.escape("value\rOBX|fake\nNTE|fake"))
                .isEqualTo("value\\X0D\\OBX\\F\\fake\\X0A\\NTE\\F\\fake");
    }

    @Test
    void shouldKeepNativeAndInboxMeaningsAligned_whenStatusIsFreeTextFinalAndFlagIsPlainTextH()
            throws Exception {
        var stored =
                write(
                        java.util.Map.of(
                                "LaboratoryName",
                                "Synthetic lab",
                                "TestName",
                                "test",
                                "TestResultStatus",
                                "Final",
                                "ResultNormalAbnormalFlag/resultNormalAbnormalFlagAsPlainText",
                                "H"),
                        CdsTemporal.parse(null, null, "2024-03-01", null, "CollectionDateTime"),
                        CdsTemporal.parse(null, null, null, null, "LabRequisitionDateTime"));
        var info =
                (io.github.carlos_emr.carlos.commn.model.Hl7TextInfo)
                        stored.stream()
                                .filter(
                                        io.github.carlos_emr.carlos.commn.model.Hl7TextInfo.class
                                                ::isInstance)
                                .findFirst()
                                .orElseThrow();
        assertThat(info.getFinalResultCount()).isEqualTo(1);
        assertThat(info.getResultStatus()).isEqualTo("A");
        assertThat(info.getReportStatus()).isEqualTo("Final");
        var typed =
                (CdsLaboratoryResult)
                        stored.stream()
                                .filter(CdsLaboratoryResult.class::isInstance)
                                .findFirst()
                                .orElseThrow();
        assertThat(typed.getResultStatus()).isEqualTo("Final");
        assertThat(typed.getAbnormalFlag()).isEqualTo("H");
        var parser = new CdsLaboratoryMessageParser();
        parser.init(
                CdsLaboratoryImportService.message(
                        typed,
                        patient(),
                        CdsTemporal.parse(null, null, "2024-03-01", null, "CollectionDateTime")));
        assertThat(parser.getOBXFinalResultCount()).isEqualTo(info.getFinalResultCount());
        assertThat(parser.isOBXAbnormal(0, 0)).isTrue();
    }

    @Test
    void shouldPreserveUnclassifiedStatusAndFlag_withoutAssertingFinalOrNormal() throws Exception {
        var stored =
                write(
                        java.util.Map.of(
                                "LaboratoryName",
                                "Synthetic lab",
                                "TestResultStatus",
                                " unknown ",
                                "ResultNormalAbnormalFlag/resultNormalAbnormalFlagAsPlainText",
                                "not classified"),
                        CdsTemporal.parse(null, null, "2024-03-01", null, "CollectionDateTime"),
                        CdsTemporal.parse(null, null, null, null, "LabRequisitionDateTime"));
        var info =
                (io.github.carlos_emr.carlos.commn.model.Hl7TextInfo)
                        stored.stream()
                                .filter(
                                        io.github.carlos_emr.carlos.commn.model.Hl7TextInfo.class
                                                ::isInstance)
                                .findFirst()
                                .orElseThrow();
        assertThat(info.getFinalResultCount()).isZero();
        assertThat(info.getResultStatus()).isNull();
        assertThat(info.getReportStatus()).isEqualTo(" unknown ");
        var typed =
                (CdsLaboratoryResult)
                        stored.stream()
                                .filter(CdsLaboratoryResult.class::isInstance)
                                .findFirst()
                                .orElseThrow();
        var parser = new CdsLaboratoryMessageParser();
        parser.init(
                CdsLaboratoryImportService.message(
                        typed,
                        patient(),
                        CdsTemporal.parse(null, null, "2024-03-01", null, "CollectionDateTime")));
        assertThat(parser.getOBXResultStatus(0, 0)).isEqualTo(" unknown ");
        assertThat(parser.getOBXAbnormalFlag(0, 0)).isEqualTo("not classified");
        assertThat(parser.isOBXAbnormal(0, 0)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Fınal", "Fİnal", "ı", "İ", "unknown", "Final ", " f "})
    void shouldPreserveUnclassifiedStatusAcrossSourceNativeAndInbox_withoutUnicodeCasePromotion(
            String status) throws Exception {
        var fields = new CdsFieldParser();
        var source =
                CdsClinicalFixture.record(
                        directory,
                        "LaboratoryResults",
                        Map.of(
                                "LaboratoryName",
                                "Synthetic lab",
                                "TestResultStatus",
                                status,
                                "ResultNormalAbnormalFlag/resultNormalAbnormalFlagAsPlainText",
                                "N"));
        byte[] originalFields = java.nio.file.Files.readAllBytes(source.fieldsFile());
        byte[] originalValues = java.nio.file.Files.readAllBytes(source.valuesFile());
        var prepared = prepare(source);
        assertThat(prepared.values()).containsEntry("TestResultStatus", status);
        var stored = write(prepared.values(), prepared.collection(), prepared.requisition());
        var typed =
                (CdsLaboratoryResult)
                        stored.stream()
                                .filter(CdsLaboratoryResult.class::isInstance)
                                .findFirst()
                                .orElseThrow();
        var info =
                (io.github.carlos_emr.carlos.commn.model.Hl7TextInfo)
                        stored.stream()
                                .filter(
                                        io.github.carlos_emr.carlos.commn.model.Hl7TextInfo.class
                                                ::isInstance)
                                .findFirst()
                                .orElseThrow();
        assertThat(typed.getResultStatus()).isEqualTo(status);
        assertThat(info.getReportStatus()).isEqualTo(status);
        assertThat(info.getFinalResultCount()).isZero();
        var parser = new CdsLaboratoryMessageParser();
        parser.init(CdsLaboratoryImportService.message(typed, patient(), prepared.collection()));
        assertThat(parser.getOBXResultStatus(0, 0)).isEqualTo(status);
        assertThat(parser.getOBXFinalResultCount()).isZero();
        assertThat(fields.firstText(source, "TestResultStatus", 20)).isEqualTo(status);
        assertThat(java.nio.file.Files.readAllBytes(source.fieldsFile())).isEqualTo(originalFields);
        assertThat(java.nio.file.Files.readAllBytes(source.valuesFile())).isEqualTo(originalValues);
    }

    @ParameterizedTest
    @ValueSource(strings = {"F", "f", "Final", "final", "fInAl"})
    void shouldRecognizeAsciiFinalStatuses_withoutChangingTheStoredSourceStatus(String status)
            throws Exception {
        var stored =
                write(
                        Map.of("LaboratoryName", "Synthetic lab", "TestResultStatus", status),
                        CdsTemporal.parse(null, null, null, null, "CollectionDateTime"),
                        CdsTemporal.parse(null, null, null, null, "LabRequisitionDateTime"));
        var typed =
                (CdsLaboratoryResult)
                        stored.stream()
                                .filter(CdsLaboratoryResult.class::isInstance)
                                .findFirst()
                                .orElseThrow();
        var info =
                (io.github.carlos_emr.carlos.commn.model.Hl7TextInfo)
                        stored.stream()
                                .filter(
                                        io.github.carlos_emr.carlos.commn.model.Hl7TextInfo.class
                                                ::isInstance)
                                .findFirst()
                                .orElseThrow();
        assertThat(typed.getResultStatus()).isEqualTo(status);
        assertThat(info.getReportStatus()).isEqualTo(status);
        assertThat(info.getFinalResultCount()).isEqualTo(1);
        var parser = new CdsLaboratoryMessageParser();
        parser.init(
                CdsLaboratoryImportService.message(
                        typed,
                        patient(),
                        CdsTemporal.parse(null, null, null, null, "CollectionDateTime")));
        assertThat(parser.getOBXResultStatus(0, 0)).isEqualTo("Final");
        assertThat(parser.getOBXFinalResultCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"I", "i"})
    void shouldRecognizeAsciiPendingStatuses_withoutDeclaringThemFinal(String status)
            throws Exception {
        var result = result();
        result.setResultStatus(status);
        var parser = new CdsLaboratoryMessageParser();
        parser.init(
                CdsLaboratoryImportService.message(
                        result,
                        patient(),
                        CdsTemporal.parse(null, null, null, null, "CollectionDateTime")));
        assertThat(parser.getOBXResultStatus(0, 0)).isEqualTo("Pending");
        assertThat(parser.getOBXFinalResultCount()).isZero();
    }

    @Test
    void shouldPreserveTextWhitespaceAndFractionalClockValues_whenNativeMessageIsRead()
            throws Exception {
        var result = result();
        result.setResultValue("\u2003  <= 5 \t");
        result.setUnitOfMeasure("  unit \t");
        result.setReferenceRange("  1 - 9 \t");
        result.setInformationFromLab("  information \n");
        result.setTestName("  literal test ");
        var date =
                CdsTemporal.parse(
                        null, null, null, "2024-01-01T12:13:14.125000Z", "CollectionDateTime");
        var parser = new CdsLaboratoryMessageParser();
        parser.init(CdsLaboratoryImportService.message(result, patient(), date));
        assertThat(parser.getOBXResult(0, 0)).isEqualTo(result.getResultValue());
        assertThat(parser.getOBXUnits(0, 0)).isEqualTo(result.getUnitOfMeasure());
        assertThat(parser.getOBXReferenceRange(0, 0)).isEqualTo(result.getReferenceRange());
        assertThat(parser.getOBXName(0, 0)).isEqualTo(result.getTestName());
        assertThat(parser.getOBRName(0)).isEqualTo(result.getTestName());
        assertThat(parser.getOBXComment(0, 0, 0)).isEqualTo(result.getInformationFromLab());
        assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2024-01-01 12:13:14.125000+00:00");
    }

    @Test
    void shouldKeepClockAndOffsetIndependentOfServerTimezone_whenSourceTimeFallsInADstGap()
            throws Exception {
        var result = result();
        var previous = java.util.TimeZone.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Toronto"));
            var parser = new CdsLaboratoryMessageParser();
            parser.init(
                    CdsLaboratoryImportService.message(
                            result,
                            patient(),
                            CdsTemporal.parse(
                                    null,
                                    null,
                                    null,
                                    "2024-03-10T02:30:00",
                                    "CollectionDateTime")));
            assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2024-03-10 02:30:00");
            parser.init(
                    CdsLaboratoryImportService.message(
                            result,
                            patient(),
                            CdsTemporal.parse(
                                    null,
                                    null,
                                    null,
                                    "2024-03-10T02:30:00-05:00",
                                    "CollectionDateTime")));
            assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2024-03-10 02:30:00-05:00");
        } finally {
            java.util.TimeZone.setDefault(previous);
        }
    }

    @Test
    void shouldKeepCalendarPrecisionAndTimezone_whenSourceHasNoDayOrClock() throws Exception {
        var result = result();
        var parser = new CdsLaboratoryMessageParser();
        parser.init(
                CdsLaboratoryImportService.message(
                        result,
                        patient(),
                        CdsTemporal.parse("2024Z", null, null, null, "CollectionDateTime")));
        assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2024+00:00");
        parser.init(
                CdsLaboratoryImportService.message(
                        result,
                        patient(),
                        CdsTemporal.parse(
                                null, "2024-03-05:00", null, null, "CollectionDateTime")));
        assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2024-03-05:00");
    }

    @Test
    void shouldKeepTypedAndCompatibilityDatesShiftedTogether_whileSourceEvidenceRemainsOriginal()
            throws Exception {
        var original =
                CdsTemporal.parse(
                        null, null, null, "2024-01-30T12:13:14.125000-05:00", "CollectionDateTime");
        var shifted = CdsTemporal.shift(original, 3, "CollectionDateTime");
        var requisition =
                CdsTemporal.shift(
                        CdsTemporal.parse(null, null, "2024-01-29", null, "LabRequisitionDateTime"),
                        3,
                        "LabRequisitionDateTime");
        var stored =
                write(
                        java.util.Map.of(
                                "LaboratoryName",
                                "Synthetic lab",
                                "ResultNormalAbnormalFlag/resultNormalAbnormalFlagAsEnum",
                                "N"),
                        shifted,
                        requisition);
        var typed =
                (CdsLaboratoryResult)
                        stored.stream()
                                .filter(CdsLaboratoryResult.class::isInstance)
                                .findFirst()
                                .orElseThrow();
        assertThat(typed.getCollectionDate()).isEqualTo("2024-02-02T12:13:14.125000-05:00");
        assertThat(typed.getRequisitionDate()).isEqualTo("2024-02-01");
        assertThat(shifted.original()).isEqualTo(original.original());
        var parser = new CdsLaboratoryMessageParser();
        parser.init(CdsLaboratoryImportService.message(typed, patient(), shifted));
        assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2024-02-02 12:13:14.125000-05:00");
    }

    @Test
    void shouldLabelASingleReferenceLimit_withoutInventingANegativeRange() throws Exception {
        var result = result();
        result.setHighLimit("5");
        var parser = new CdsLaboratoryMessageParser();
        parser.init(
                CdsLaboratoryImportService.message(
                        result,
                        patient(),
                        CdsTemporal.parse(null, null, "2024-01-01", null, "CollectionDateTime")));
        assertThat(parser.getOBXReferenceRange(0, 0)).isEqualTo("High: 5");
    }

    @ParameterizedTest
    @ValueSource(strings = {"N", "Y"})
    void shouldRetainBothDateChoices_andMirrorOnlyAnUnrestrictedCollection(String blocked)
            throws Exception {
        String collected = "2025-11-02T01:30:00.125000-05:00";
        var record =
                CdsClinicalFixture.record(
                        directory,
                        "LaboratoryResults",
                        Map.of(
                                "LaboratoryName", "Synthetic lab",
                                "LabTestCode", "1234",
                                "CollectionDateTime/FullDateTime", collected,
                                "LabRequisitionDateTime/YearMonth", "2025-10",
                                "BlockedTestResult", blocked));
        var prepared = prepare(record);
        var stored = write(prepared.values(), prepared.collection(), prepared.requisition());
        var result = stored.stream().filter(CdsLaboratoryResult.class::isInstance)
                .map(CdsLaboratoryResult.class::cast).findFirst().orElseThrow();
        assertThat(result.getCollectionDate()).isEqualTo(collected);
        assertThat(result.getCollectionPrecision()).isEqualTo("OFFSET_DATE_TIME");
        assertThat(result.getRequisitionDate()).isEqualTo("2025-10");
        assertThat(result.getRequisitionPrecision()).isEqualTo("MONTH");
        assertThat(result.getDemographicNo()).isEqualTo(999999);
        assertThat(result.getSourceBlocked()).isEqualTo(blocked);
        if (blocked.equals("Y")) {
            assertThat(stored).containsExactly(result);
            assertThat(result.getNativeLabNo()).isNull();
            return;
        }

        assertThat(stored).hasSize(4);
        var message = stored.stream().filter(Hl7TextMessage.class::isInstance)
                .map(Hl7TextMessage.class::cast).findFirst().orElseThrow();
        var info = stored.stream().filter(Hl7TextInfo.class::isInstance)
                .map(Hl7TextInfo.class::cast).findFirst().orElseThrow();
        var route = stored.stream().filter(PatientLabRouting.class::isInstance)
                .map(PatientLabRouting.class::cast).findFirst().orElseThrow();
        assertThat(message.getType()).isEqualTo("CARLOS-CDS");
        assertThat(result.getNativeLabNo()).isEqualTo(message.getId());
        assertThat(info.getLabNumber()).isEqualTo(message.getId());
        assertThat(info.getObrDate()).isEqualTo("2025-11-02");
        assertThat(route.getLabNo()).isEqualTo(message.getId());
        assertThat(route.getLabType()).isEqualTo("HL7");
        assertThat(route.getDemographicNo()).isEqualTo(result.getDemographicNo());

        // Read the bytes handed to the DAO. Rebuilding from the original DTO would hide a swap.
        String body = new String(Base64.getDecoder().decode(message.getBase64EncodedeMessage()),
                StandardCharsets.UTF_8);
        var parser = new CdsLaboratoryMessageParser();
        parser.init(body);
        assertThat(parser.getTimeStamp(0, 0)).isEqualTo("2025-11-02 01:30:00.125000-05:00");
        assertThat(body.split("\r")[3].split("[|]", -1)[14]).isEqualTo("20251102013000.125000-0500");
    }

    @Test
    void shouldKeepRestrictedResultsOutOfLegacyMirrors_whenSourceIsBlocked() throws Exception {
        var stored =
                write(
                        java.util.Map.of(
                                "LaboratoryName",
                                "Synthetic lab",
                                "BlockedTestResult",
                                "Y",
                                "ResultNormalAbnormalFlag/resultNormalAbnormalFlagAsEnum",
                                "N"),
                        CdsTemporal.parse(null, null, "2024-01-01", null, "CollectionDateTime"),
                        CdsTemporal.parse(null, null, null, null, "LabRequisitionDateTime"));
        assertThat(stored).hasSize(1);
        assertThat(stored.getFirst()).isInstanceOf(CdsLaboratoryResult.class);
        assertThat(((CdsLaboratoryResult) stored.getFirst()).getNativeLabNo()).isNull();
    }

    private static CdsLaboratoryNativeDto prepare(CdsRecordDto source) throws Exception {
        var fields = new CdsFieldParser();
        var preparation = org.mockito.Mockito.mock(CdsNativePreparationService.class);
        var service =
                new CdsLaboratoryImportService(
                        fields,
                        new CdsClinicalNormalizationService(fields),
                        preparation,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);
        service.prepare("run", 1L, "unit", source, null, null, null);
        var capture = org.mockito.ArgumentCaptor.forClass(Object.class);
        org.mockito.Mockito.verify(preparation)
                .store(
                        org.mockito.ArgumentMatchers.eq("run"),
                        org.mockito.ArgumentMatchers.eq(1L),
                        org.mockito.ArgumentMatchers.eq("unit"),
                        org.mockito.ArgumentMatchers.eq(source.effectiveSha256()),
                        org.mockito.ArgumentMatchers.isNull(),
                        capture.capture());
        return (CdsLaboratoryNativeDto) capture.getValue();
    }

    private java.util.List<Object> write(
            Map<String, String> values,
            io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsTemporalDto collection,
            io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsTemporalDto requisition)
            throws Exception {
        var preparation = org.mockito.Mockito.mock(CdsNativePreparationService.class);
        var ledger = org.mockito.Mockito.mock(CdsImportLedgerService.class);
        var demographics = org.mockito.Mockito.mock(DemographicDao.class);
        var messages = org.mockito.Mockito.mock(Hl7TextMessageDao.class);
        var information = org.mockito.Mockito.mock(Hl7TextInfoDao.class);
        var routing = org.mockito.Mockito.mock(PatientLabRoutingDao.class);
        var results = org.mockito.Mockito.mock(CdsLaboratoryResultDao.class);
        var command =
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportCommand
                                .class);
        var record =
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto.class);
        org.mockito.Mockito.when(command.providerNo()).thenReturn("999999");
        org.mockito.Mockito.when(record.effectiveSha256()).thenReturn("source");
        org.mockito.Mockito.when(record.sourceXPath()).thenReturn("/LaboratoryResults[1]");
        org.mockito.Mockito.when(
                        preparation.load(
                                "run",
                                1L,
                                "unit",
                                "source",
                                command,
                                io.github.carlos_emr.carlos.demographic.cdsimport.dto
                                        .CdsLaboratoryNativeDto.class))
                .thenReturn(
                        new io.github.carlos_emr.carlos.demographic.cdsimport.dto
                                .CdsLaboratoryNativeDto(values, collection, requisition));
        var unit =
                org.mockito.Mockito.mock(
                        io.github.carlos_emr.carlos.commn.model.CdsImportUnit.class);
        org.mockito.Mockito.when(unit.getPatientKey()).thenReturn("patient");
        org.mockito.Mockito.when(ledger.unit("run", "unit")).thenReturn(unit);
        org.mockito.Mockito.when(demographics.getDemographicById(999999)).thenReturn(patient());
        var stored = new java.util.ArrayList<Object>();
        org.mockito.stubbing.Answer<Void> capture =
                call -> {
                    Object row = call.getArgument(0);
                    stored.add(row);
                    if (!(row instanceof CdsLaboratoryResult))
                        org.springframework.test.util.ReflectionTestUtils.setField(
                                row, "id", stored.size());
                    return null;
                };
        org.mockito.Mockito.doAnswer(capture)
                .when(messages)
                .persist(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.doAnswer(capture)
                .when(information)
                .persist(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.doAnswer(capture)
                .when(routing)
                .persist(org.mockito.ArgumentMatchers.any());
        org.mockito.Mockito.doAnswer(capture)
                .when(results)
                .persist(org.mockito.ArgumentMatchers.any());
        var fields = new CdsFieldParser();
        var service =
                new CdsLaboratoryImportService(
                        fields,
                        new CdsClinicalNormalizationService(fields),
                        preparation,
                        ledger,
                        demographics,
                        messages,
                        information,
                        routing,
                        results);
        try (var active = org.mockito.Mockito.mockStatic(CdsImportUnitService.class)) {
            service.write("run", 1L, "unit", 999999, record, command);
        }
        return stored;
    }

    private static CdsLaboratoryResult result() {
        var result = new CdsLaboratoryResult();
        result.setId("a".repeat(64));
        result.setLaboratoryName("Synthetic lab");
        result.setTestName("Synthetic result");
        result.setTestCode("1234");
        result.setAccessionNumber("a|b");
        result.setAbnormalFlag("N");
        return result;
    }

    private static Demographic patient() {
        var patient = new Demographic();
        patient.setDemographicNo(999999);
        patient.setFirstName("Synthetic");
        patient.setLastName("Fixture");
        return patient;
    }
}
