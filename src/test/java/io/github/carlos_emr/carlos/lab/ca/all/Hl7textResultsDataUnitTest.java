/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TimeZone;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.ChartVersion;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.VersionCandidate;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.PATHL7Handler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

@Tag("unit")
@Tag("lab")
@DisplayName("HL7 lab results filed as measurements")
@Isolated("Temporarily replaces cached HL7 measurement DAOs")
class Hl7textResultsDataUnitTest extends CarlosUnitTestBase {
    private final Map<Field, Object> originalDaos = new LinkedHashMap<>();
    private MeasurementDao measurementDao;
    private final java.util.concurrent.atomic.AtomicInteger storedIds = new java.util.concurrent.atomic.AtomicInteger();
    /** Whether the one result {@code fileResult} reads is a blocked test result. */
    private boolean blockedResult;
    /** What the report {@code fileResult} reads gives as its own date, and as the time of its one order. */
    private String reportDate;
    private String orderTime;

    @ParameterizedTest
    @CsvSource({"CML,100", "MDS,101"})
    void shouldDetermineCurrentVersionFromTheStoredType_whenHistoryCannotBeParsed(String type, String expected) {
        var messages = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        var first = new io.github.carlos_emr.carlos.commn.model.Hl7TextMessage();
        first.setType(type);
        when(messages.find(101)).thenReturn(first);

        assertThat(Hl7textResultsData.currentMeasurementVersion(new String[]{"101", "100"})).isEqualTo(expected);
    }

    @BeforeEach
    void setUpDaos() throws Exception {
        // Measurement mapping and stored HL7 messages are looked up through SpringUtils at call time.
        createAndRegisterMock(MeasurementMapDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        // Register all beans before the class initializes, then replace any cached by earlier tests.
        for (Field field : Hl7textResultsData.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getName().endsWith("Dao")) {
                createAndRegisterMock(field.getType());
            }
        }
        for (Field field : Hl7textResultsData.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getName().endsWith("Dao")) {
                field.setAccessible(true);
                originalDaos.put(field, field.get(null));
                field.set(null, mockedBeans.get(field.getType()));
            }
        }

        // Filing is LabMeasurementFilingService's (#6391): built over these mocks, with a transaction
        // manager that does nothing, and found by Hl7textResultsData through SpringUtils as in production.
        measurementDao = createAndRegisterMock(MeasurementDao.class);
        var chainLocks = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao.class);
        var extensions = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class);
        var deleted = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao.class);
        var transactions = mock(org.springframework.transaction.PlatformTransactionManager.class);
        var status = mock(org.springframework.transaction.TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(status);
        var routingLocks = createAndRegisterMock(ProviderLabRoutingDao.class);
        var patientRoutings = (PatientLabRoutingDao) mockedBeans.get(PatientLabRoutingDao.class);
        var route = new PatientLabRouting();
        route.setDemographicNo(42);
        lenient().when(patientRoutings.findByLabNoAndLabTypeForUpdate(anyInt(), eq("HL7"))).thenReturn(List.of(route));
        registerMock(LabMeasurementFilingService.class, new LabMeasurementFilingService(
                transactions, chainLocks, routingLocks, patientRoutings, measurementDao, extensions, deleted,
                mock(io.github.carlos_emr.carlos.commn.dao.LabMeasurementFilingQueueDao.class),
                (lab, include) -> Hl7textResultsData.filterMatchingLabs(Hl7textResultsData.getMatchingLabs(lab), include)));
        when(chainLocks.lockByLabNumber(anyInt())).thenReturn(new io.github.carlos_emr.carlos.commn.model.Hl7TextInfo());
        // The report's own row, which names the accession and filler number that lock its chain.
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        var report = new io.github.carlos_emr.carlos.commn.model.Hl7TextInfo();
        report.setAccessionNumber("SYNTHETIC-CHAIN");
        when(infos.findLabId(anyInt())).thenReturn(report);
        when(chainLocks.lockByAccession(report.getAccessionNumber())).thenReturn(
                java.util.stream.IntStream.of(1111, 2222, 4616, 9999).mapToObj(id -> {
                    var version = new io.github.carlos_emr.carlos.commn.model.Hl7TextInfo();
                    version.setLabNumber(id);
                    return version;
                }).toList());
        doAnswer(invocation -> {
            Measurement measurement = invocation.getArgument(0);
            // A different id for each stored measurement: an extension attached to the wrong one is noticed.
            ReflectionTestUtils.setField(measurement, "id", storedIds.incrementAndGet());
            return null;
        }).when(measurementDao).persist(any(Measurement.class));

        MeasurementMap mapping = new MeasurementMap();
        mapping.setIdentCode("A1C");
        MeasurementType type = new MeasurementType();
        type.setMeasuringInstruction("Lab");
        MeasurementMapDao mappingDao = (MeasurementMapDao) mockedBeans.get(MeasurementMapDao.class);
        when(mappingDao.findMeasurements("FLOWSHEET", "3767", "%"))
                .thenReturn(Collections.singletonList(new Object[]{null, mapping, type}));
    }

    @AfterEach
    void restoreDaos() throws Exception {
        for (Map.Entry<Field, Object> entry : originalDaos.entrySet()) {
            entry.getKey().set(null, entry.getValue());
        }
    }

    @ParameterizedTest
    @CsvSource({"F,true", "C,true", "complete,true", "Completed,true", "corrected,true", "Corrected,true",
            "Completed/Corrected,true", "Pending/Corrected,false", "Preliminary/Corrected,false",
            "Partial/Corrected,false", "pending,false", "Preliminary,false", "partial results,false",
            "deleted,false", "Cancelled,false", "X,false", "I,false", "P,false", "A,false", "R,false", "unknown,false"})
    void shouldClassifyStoredReportStatus_whenListingHl7Results(String status, boolean expectedFinal) {
        var infos = (Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class);
        var info = new Hl7TextInfo();
        info.setLabNumber(501);
        info.setReportStatus(status);
        when(infos.findByLabId(501)).thenReturn(List.of(info));
        Object[] row = {"CBC", 501, "", "", "", "2026-12-01 10:00:00", "R", "", "", "", "", status, "ACC", 1, "N"};
        when(infos.findLabAndDocsViaMagic("123", null, "", "", "", "", true, 0, 20, true, null,
                true, false, null, null, null)).thenReturn(Collections.singletonList(row));

        // The unacknowledged listing initializes CommonLabResultData for its patient lookup.
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        var unacknowledged = Hl7textResultsData.getNotAckLabResultDataFromLabNo("501");
        var chart = Hl7textResultsData.populateHl7ResultsData(null, "42", "", "", "", "", 501).getFirst();
        var page = Hl7textResultsData.populateHl7ResultsData("123", null, "", "", "", "",
                true, 0, 20, true, null).getFirst();

        for (var result : List.of(unacknowledged, chart, page)) {
            assertThat(result.reportStatus).isEqualTo(status);
            assertThat(result.isFinal()).isEqualTo(expectedFinal);
        }
        assertThat(page.isReportCancelled()).isEqualTo("X".equals(status));
    }

    @ParameterizedTest
    @CsvSource({"123,N", "0,U"})
    void shouldKeepAcknowledgementSeparateFromAbnormality_whenListingProviderLabs(String provider, String expected) {
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        var infos = (Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class);
        var info = new Hl7TextInfo();
        info.setLabNumber(501);
        info.setResultStatus("A");
        var route = new ProviderLabRoutingModel();
        route.setLabNo(501);
        route.setStatus("N");
        when(infos.findLabsViaMagic("N", provider, "", "", null))
                .thenReturn(Collections.singletonList(new Object[]{info, route}));

        var hl7 = Hl7textResultsData.populateHl7ResultsData(provider, null, "", "", "", "N", null);
        var spire = SpireResultsData.populateSpireResultsData(provider, null, "", "", "", "N");
        for (var result : List.of(hl7.getFirst(), spire.getFirst())) {
            assertThat(result.segmentID).isEqualTo("501");
            assertThat(result.acknowledgedStatus).isEqualTo(expected);
            assertThat(result.abn).isTrue();
        }
    }

    @Test
    void shouldKeepAcknowledgementUnknown_whenListingPatientLabsWithoutAProviderRoute() {
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(SecurityInfoManager.class);
        var infos = (Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class);
        var info = new Hl7TextInfo();
        info.setLabNumber(502);
        info.setResultStatus("A");
        var patient = new PatientLabRouting();
        patient.setLabNo(502);
        patient.setDemographicNo(42);
        when(infos.findByDemographicId(42)).thenReturn(Collections.singletonList(new Object[]{info, patient}));
        when(infos.findByLabId(502)).thenReturn(List.of(info));

        var chart = Hl7textResultsData.populateHl7ResultsData("123", "42", "", "", "", "", null);
        var spire = SpireResultsData.populateSpireResultsData("123", "42", "", "", "", "");
        var single = Hl7textResultsData.populateHl7ResultsData("123", "42", "", "", "", "", 502);
        for (var result : List.of(chart.getFirst(), spire.getFirst(), single.getFirst())) {
            assertThat(result.segmentID).isEqualTo("502");
            assertThat(result.acknowledgedStatus).isEqualTo("U");
            assertThat(result.abn).isTrue();
        }
    }

    @Test
    void shouldKeepConfiguredFilterSelection_whenPreservingLiteralCase() {
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T10:05:19");
        assertThat(fileResult("Negative", "^NEGATIVE$", "2026-10-09 11:20:29", entered)).isNull();
        assertThat(fileResult("Negative", "^[^A-Z]+$", "2026-10-09 11:20:29", entered).getDataField())
                .isEqualTo("Negative");
    }

    @Test
    void shouldPreserveUnicodeLiteralBoundaries_whenLowercaseMappingExpands() {
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T10:05:19");
        assertThat(fileResult("İNegative", "negative", "2026-10-09 11:20:29", entered).getDataField())
                .isEqualTo("Negative");
    }

    @ParameterizedTest(name = "dateObserved preserves {0}")
    @MethodSource("timesOfDay")
    void shouldPreserveObservationTime(String time) {
        LocalDateTime observed = LocalDateTime.parse("2026-10-09T" + time);
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T10:05:19");

        Measurement measurement = populateMeasurement("2026-10-09 " + time, entered);

        assertThat(measurement.getDateObserved()).isEqualTo(inDefaultTimeZone(observed));
        assertThat(measurement.getCreateDate()).isEqualTo(inDefaultTimeZone(entered));
    }

    @ParameterizedTest(name = "dateEntered preserves {0}")
    @MethodSource("timesOfDay")
    void shouldPreserveEntryTime(String time) {
        LocalDateTime observed = LocalDateTime.parse("2026-10-09T11:20:29");
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T" + time);

        Measurement measurement = populateMeasurement("2026-10-09 11:20:29", entered);

        assertThat(measurement.getCreateDate()).isEqualTo(inDefaultTimeZone(entered));
        assertThat(measurement.getDateObserved()).isEqualTo(inDefaultTimeZone(observed));
    }

    @ParameterizedTest(name = "dateObserved of {0} is filed as {1}")
    @MethodSource("observationTimesWithoutSeconds")
    void shouldFileObservationTime_whenSecondsOrTimeOmitted(String timestamp, String expected) {
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T10:05:19");

        Measurement measurement = populateMeasurement(timestamp, entered);

        assertThat(measurement.getDateObserved()).isEqualTo(inDefaultTimeZone(LocalDateTime.parse(expected)));
    }

    @ParameterizedTest(name = "a result timed {0} is filed under the report date")
    @NullAndEmptySource
    @ValueSource(strings = {"not-a-date", "2026"})
    void shouldFileUnderTheReportDate_whenTheResultHasNoReadableTime(String timestamp) {
        reportDate = "2026-10-08 07:45:00";

        Measurement measurement = populateMeasurement(timestamp, LocalDateTime.parse("2026-10-13T10:05:19"));

        assertThat(measurement.getDateObserved())
                .isEqualTo(inDefaultTimeZone(LocalDateTime.parse("2026-10-08T07:45:00")));
    }

    @Test
    void shouldNotFileTheResult_whenNoTimeCanBeRead() {
        // Filed under the moment of the upload, an old value would look new on flowsheets and graphs.
        reportDate = "not-a-date";

        try (LogCapture log = LogCapture.forLogger(Hl7textResultsData.class)) {
            assertThat(fileResult("6.1", ".*", "", LocalDateTime.parse("2026-10-13T10:05:19"))).isNull();

            assertThat(log.messages()).anySatisfy(message -> assertThat(message)
                    .contains("lab 4616", "OBX 0-0").doesNotContain("6.1", "not-a-date"));
        }
        verify(measurementDao, never()).persist(any(Measurement.class));
    }

    @ParameterizedTest(name = "OBR-7 {0} and OBX-14 {1} are filed as {2}")
    @CsvSource({"2026-10-06 08:00:00, 2026-10-09 11:20:29, 2026-10-06T08:00:00",
            "'',                       2026-10-09 11:20:29, 2026-10-09T11:20:29",
            "2026,                     2026-10-09 11:20:29, 2026-10-09T11:20:29"})
    void shouldPreferTheCollectionTimeOfTheOrder_forExcellerisReports(String ordered, String own, String expected) {
        for (Class<? extends MessageHandler> feed : List.of(PATHL7Handler.class, ExcellerisOntarioHandler.class)) {
            org.mockito.Mockito.clearInvocations(measurementDao);
            orderTime = ordered;
            assertThat(fileResult(feed, "6.1", ".*", own, LocalDateTime.parse("2026-10-13T10:05:19")).getDateObserved())
                    .as(feed.getSimpleName()).isEqualTo(inDefaultTimeZone(LocalDateTime.parse(expected)));
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ALPHA", "BIOTEST", "CDL", "CLS", "CML", "EPSILON", "ExcellerisON", "HHSEMR",
            "HL7", "IHAPOI", "MDS", "MEDITECH", "PATHL7", "Spire", "TRUENORTH"})
    void shouldFileUnderTheTimeThatWasSent_whenItHasAnOffsetOrAFraction(String feed) throws Exception {
        LocalDateTime collected = LocalDateTime.parse("2026-03-10T08:00:00");
        String here = ZoneId.systemDefault().getRules().getOffset(collected).getId().replace("Z", "+0000").replace(":", "");
        for (String sent : List.of("20260310080000" + here, "20260310080000.123" + here, "20260310080000.1", "202603100800" + here)) {
            // The envelope has another day: the date of the transmission must not stand in for the time of the result.
            MessageHandler report = Factory.getHandler(feed, String.join("\r",
                    "MSH|^~\\&|SYNTHETIC|QALAB^QAFACILITY^ISO|CARLOS|TEST|20260401120000||ORU^R01|TIMES-1-1|P|"
                            + ("ExcellerisON".equals(feed) ? "2.3.1" : "2.3") + "|||ER|AL",
                    "PID|1|9999999999|9999999999||FAKE^RESULT||19800102|F",
                    "ORC|RE||TEST1||||||||||||" + sent,
                    "OBR|1|TEST1|TEST1|CHEM^Synthetic panel||" + sent + "|" + sent + "|||||||" + sent
                            + "||99999^FAKE-DOCTOR||||||" + sent + "||LAB|F",
                    "OBX|1|NM|K^Potassium||6.9|mmol/L|3.5-5.0|HH|||F|||" + sent) + "\r");

            assertThat(Hl7textResultsData.buildFiledMeasurements(report, "4616", "42")).as(sent).singleElement()
                    .satisfies(filed -> assertThat(filed.measurement().getDateObserved())
                            .isEqualTo(inDefaultTimeZone(collected)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALPHA", "CDL"})
    void shouldFileDistinctInstants_whenTheCollectionTimesShareTheRepeatedHour(String feed) {
        TimeZone previous = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
            MessageHandler report = Factory.getHandler(feed, String.join("\r",
                    "MSH|^~\\&|SYNTHETIC|LAB|CARLOS|TEST|20261101120000||ORU^R01|TIMES-2|P|2.3",
                    "PID|1|9999999999|9999999999||FAKE^RESULT||19800102|F",
                    "OBR|1|TEST1|TEST1|CHEM^Synthetic panel|||20261101053000+0000",
                    "OBX|1|NM|K^Potassium||4.2|mmol/L|3.5-5.0|N|||F",
                    "OBR|2|TEST2|TEST2|CHEM^Synthetic panel|||20261101063000+0000",
                    "OBX|1|NM|K^Potassium||4.4|mmol/L|3.5-5.0|N|||F",
                    // Without its own collection time, the third order falls back to the first one.
                    "OBR|3|TEST3|TEST3|CHEM^Synthetic panel",
                    "OBX|1|NM|K^Potassium||4.5|mmol/L|3.5-5.0|N|||F") + "\r");

            assertThat(report.getTimeStamp(0, 0)).isEqualTo("2026-11-01 01:30:00");
            assertThat(report.getTimeStamp(1, 0)).isEqualTo("2026-11-01 01:30:00");
            assertThat(Hl7textResultsData.buildFiledMeasurements(report, "4616", "42"))
                    .extracting(filed -> filed.measurement().getDateObserved().toInstant())
                    .containsExactly(Instant.parse("2026-11-01T05:30:00Z"), Instant.parse("2026-11-01T06:30:00Z"),
                            Instant.parse("2026-11-01T05:30:00Z"));
        } finally {
            TimeZone.setDefault(previous);
        }
    }

    @Test
    void shouldKeepNumbersSeparate_whenFilingACmlNoteWithACustomBreakEscape() {
        MessageHandler report = Factory.getHandler("CML", String.join("\r",
                "MSH|^~!&|SYNTHETIC|LAB|CARLOS|TEST|20260401120000||ORU^R01|NOTE-1|P|2.3",
                "PID|1|9999999999|9999999999||FAKE^RESULT||19800102|F",
                "OBR|1|TEST1|TEST1|CHEM^Synthetic panel|||20260310080000",
                "OBX|1|NM|K^Potassium||4.2|mmol/L|3.5-5.0|N|||F|||20260310080000",
                "NTE|1|L|Prior value 5!.br!10 days earlier") + "\r");

        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo("Prior value 5<br />10 days earlier");
        assertThat(Hl7textResultsData.buildFiledMeasurements(report, "4616", "42")).singleElement()
                .satisfies(filed -> assertThat(filed.measurement().getComments())
                        .isEqualTo("Prior value 5\n10 days earlier"));
    }

    private static Stream<Arguments> notesNearColumnLimit() {
        return Stream.of(
                Arguments.of("A".repeat(243) + ".", "\nPrior: 120"),
                Arguments.of("A".repeat(244) + ".", "\nPrior: \u2026"),
                Arguments.of("\uD835\uDFCF".repeat(244) + ".", "\nPrior: \u2026"),
                Arguments.of("A".repeat(253) + ".", "\u2026"));
    }

    @ParameterizedTest
    @MethodSource("notesNearColumnLimit")
    void shouldAvoidClippingANumber_whenPreservingTheBreakNearTheLimit(String firstLine, String suffix) {
        MessageHandler report = Factory.getHandler("CML", String.join("\r",
                "MSH|^~\\&|SYNTHETIC|LAB|CARLOS|TEST|20260401120000||ORU^R01|NOTE-2|P|2.3",
                "PID|1|9999999999|9999999999||FAKE^RESULT||19800102|F",
                "OBR|1|TEST1|TEST1|CHEM^Synthetic panel|||20260310080000",
                "OBX|1|NM|K^Potassium||4.2|mmol/L|3.5-5.0|N|||F|||20260310080000",
                "NTE|1|L|" + firstLine + "\\.br\\Prior: 120") + "\r");

        assertThat(report.getOBXComment(0, 0, 0)).isEqualTo(firstLine + "<br />Prior: 120");
        assertThat(Hl7textResultsData.buildFiledMeasurements(report, "4616", "42")).singleElement()
                .satisfies(filed -> assertThat(filed.measurement().getComments())
                        .isEqualTo(firstLine + suffix));
    }

    @Test
    void shouldFileWholeValue_whenFilteredValueFillsDataField() {
        String longest = "1".repeat(Measurement.DATA_FIELD_MAX_LENGTH);

        Measurement measurement = fileResult(longest, ".*", "2026-10-09 11:20:29", LocalDateTime.parse("2026-10-13T10:05:19"));

        assertThat(measurement).isNotNull();
        assertThat(measurement.getDataField()).isEqualTo(longest);
    }

    @Test
    void shouldFileWholeValue_whenSupplementaryCharactersFitDataField() {
        // 255 characters outside the Basic Multilingual Plane are 510 UTF-16 units; the column counts characters.
        String longest = "\uD835\uDFCF".repeat(Measurement.DATA_FIELD_MAX_LENGTH);

        Measurement measurement = fileResult(longest, ".*", "2026-10-09 11:20:29", LocalDateTime.parse("2026-10-13T10:05:19"));

        assertThat(measurement).isNotNull();
        assertThat(measurement.getDataField()).isEqualTo(longest);
    }

    @Test
    void shouldSkipMeasurement_whenFilteredValueIsLongerThanDataField() {
        // A packaged install (MariaDB sql_mode="", jdbcCompliantTruncation=false in the JDBC URL) would cut a longer
        // value to the column silently; a strict server would roll back the whole lab instead (#4613).
        String tooLong = "1".repeat(Measurement.DATA_FIELD_MAX_LENGTH + 1);

        try (LogCapture log = LogCapture.forLogger(Hl7textResultsData.class)) {
            assertThat(fileResult(tooLong, ".*", "2026-10-09 11:20:29", LocalDateTime.parse("2026-10-13T10:05:19")))
                    .isNull();

            // The warning says why and where, and never carries the result itself.
            assertThat(log.messages()).anySatisfy(message -> assertThat(message)
                    .contains((Measurement.DATA_FIELD_MAX_LENGTH + 1) + " characters", "lab 4616", "OBX 0-0")
                    .doesNotContain("1111111111"));
        }
        verify(measurementDao, never()).persist(any(Measurement.class));
    }

    @ParameterizedTest(name = "unparseable observation time {0} is not parsed")
    @ValueSource(strings = {"2026-08-20 09:45:00 UTC", "2026-02-30 09:45", "2026-08-20 25:00", "garbage", ""})
    void shouldRejectObservationTime_whenMalformedOrTrailingText(String timestamp) {
        assertThat(Hl7textResultsData.parseObservationDate(timestamp)).isNull();
    }

    private static Stream<Arguments> observationTimesWithoutSeconds() {
        return Stream.of(
                Arguments.of("2026-08-20 09:45:00", "2026-08-20T09:45:00"),
                Arguments.of("2026-08-20 09:45", "2026-08-20T09:45:00"),
                Arguments.of("2026-08-20 12:15", "2026-08-20T12:15:00"),
                Arguments.of("2026-08-20 15:30", "2026-08-20T15:30:00"),
                Arguments.of("2026-08-20 09", "2026-08-20T09:00:00"),
                Arguments.of("2026-08-20", "2026-08-20T00:00:00"));
    }

    private static Stream<String> timesOfDay() {
        return Stream.of("00:30", "11:59", "12:00", "12:15", "12:59", "13:00", "15:45", "23:59")
                .flatMap(time -> Stream.of(time + ":00", time + ":37"));
    }

    @Test
    @DisplayName("should refuse before any measurement changes when the report cannot be read")
    void shouldRefuseBeforeChangingMeasurements_whenTheReportCannotBeRead() {
        try (MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("4616")).thenReturn(null);

            assertThatThrownBy(() -> Hl7textResultsData.populateMeasurementsTable("4616", "42"))
                    .isInstanceOf(IllegalStateException.class);
        }
        verifyNoInteractions(measurementDao, mockedBeans.get(MeasurementsDeletedDao.class));
    }

    @Test
    @DisplayName("should refuse a report that is not stored, before anything is filed")
    void shouldRefuse_whenTheReportIsNotStored() {
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        when(infos.findLabId(4616)).thenReturn(null);
        MessageHandler handler = mock(MessageHandler.class);
        try (MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("4616")).thenReturn(handler);

            assertThatThrownBy(() -> Hl7textResultsData.populateMeasurementsTable("4616", "42"))
                    .isInstanceOf(IllegalStateException.class);
        }
        verifyNoInteractions(measurementDao);
    }

    @Test
    @DisplayName("should ask the current context's DAO for the report's row, not one cached when the class loaded")
    void shouldAskTheCurrentContextsDao_whenAStaleOneIsCachedInTheStaticField() throws Exception {
        // What another test class leaves behind when it loaded Hl7textResultsData first (a mocked or
        // another context's DAO): it knows no report. The report's row is read from the registered bean.
        Field cached = Hl7textResultsData.class.getDeclaredField("hl7TxtInfoDao");
        cached.setAccessible(true);
        var stale = mock(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        cached.set(null, stale);
        MessageHandler handler = mock(MessageHandler.class);
        try (MockedStatic<Factory> factory = mockStatic(Factory.class);
             var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            factory.when(() -> Factory.getHandler("4616")).thenReturn(handler);
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("4616");

            Hl7textResultsData.populateMeasurementsTable(" 4616 ", "42");
        }
        // The stale DAO was never asked, and the report was filed (restoreDaos puts the original field back).
        verifyNoInteractions(stale);
        verify(measurementDao).findByValue("lab_no", "4616");
    }

    private static io.github.carlos_emr.carlos.commn.model.Hl7TextInfo infoOf(int labNumber, String fillerOrderNumber) {
        var info = new io.github.carlos_emr.carlos.commn.model.Hl7TextInfo();
        info.setLabNumber(labNumber);
        info.setHealthNumber("9999999999");
        info.setFillerOrderNum(fillerOrderNumber);
        return info;
    }

    @Test
    void shouldPreserveSingleReportOrdering_whenSourceSpellingVariesInLegacyRows() {
        var messages = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        var infos = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        var types = Map.of(51, "olis_hl7", 52, "Gdml ", 53, "EXCELLERISON");
        when(messages.findTypesByIds(types.keySet())).thenReturn(types);
        var first = new io.github.carlos_emr.carlos.commn.model.Hl7TextInfo();
        first.setLabNumber(51);
        first.setHealthNumber("9999999999");
        first.setObrDate("2026-12-01 09:00:00");
        var second = new io.github.carlos_emr.carlos.commn.model.Hl7TextInfo();
        second.setLabNumber(54);
        second.setHealthNumber("9999999999");
        second.setObrDate(first.getObrDate());
        when(infos.findByLabIdViaMagic(51)).thenReturn(List.of(new Object[]{first, first}, new Object[]{second, first}));

        var listing = Hl7textResultsData.preloadListingVersions(types.keySet());
        assertThat(listing.specializedTypes()).containsExactlyInAnyOrderEntriesOf(types);
        assertThat(listing.history("51")).isEqualTo("51,54");
        verify(infos, never()).findVersionCandidatesByLabIds(any());
        verify(messages, never()).findVersionSourceById(any());
    }

    @Test
    void shouldPreserveSpecializedTypesAndSkipMissingSources_whenPreloadingInboxVersions() {
        var messages = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        var infos = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        var ids = Set.of(10, 11, 12, 13, 14, 15, 16, 17);
        when(messages.findTypesByIds(ids)).thenReturn(Map.of(
                10, "CML", 11, "CLS", 12, "GDML", 13, "ExcellerisON", 14, "OLIS_HL7", 15, " ", 16, "MDS"));
        when(infos.findLabIdsWithRelatedRows(any())).thenReturn(List.of(12, 13));

        var versions = Hl7textResultsData.preloadInboxVersions(ids);
        assertThat(versions.ordinary()).containsOnlyKeys(16);
        assertThat(versions.ordinaryIds(16)).containsExactly(16);
        assertThat(versions.specializedTypes()).containsExactlyInAnyOrderEntriesOf(Map.of(
                10, "CML", 11, "CLS", 12, "GDML", 13, "ExcellerisON", 14, "OLIS_HL7"));
        verify(infos).findVersionCandidatesByLabIds(Set.of(16));
        verify(messages, never()).find(anyInt());
        verify(messages, never()).findVersionSourceById(anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GDML", "ExcellerisON"})
    void shouldRequireOneCommonChartAndRecentDelivery_whenReportsLackHealthNumbers(String type) {
        var infos = createAndRegisterMock(Hl7TextInfoDao.class);
        var routes = createAndRegisterMock(PatientLabRoutingDao.class);
        var ids = Set.of(20, 21, 22, 23, 24, 25, 26, 27);
        var rows = ids.stream().sorted().map(id -> {
            var info = infoOf(id, "");
            // A case-insensitive database can group different spellings together.
            info.setSendingFacility(id == 26 ? "site" : "SITE");
            info.setAccessionNumber(id == 27 ? "accession" : "ACCESSION");
            info.setHealthNumber("UNKNOWN");
            info.setObrDate(id == 25 ? "2025-10-01 09:00:00" : "2026-12-01 09:00:00");
            return new ChartVersion(info, 1L, 8L, 1L);
        }).toList();
        when(infos.findChartVersions(ids)).thenReturn(rows);
        when(routes.findDemographicNosByLabTypeAndLabNos("HL7", ids)).thenReturn(Map.of(
                20, Set.of(42), 21, Set.of(42), 22, Set.of(43), 23, Set.of(0),
                25, Set.of(42), 26, Set.of(42), 27, Set.of(42)));
        var types = ids.stream().collect(java.util.stream.Collectors.toMap(id -> id, id -> type));
        var chart = new Hl7textResultsData.ListingVersions(Map.of(), types).forChart(ids);

        // Only GDML also requires the exact accession spelling after the SQL comparison.
        assertThat(chart.apply("20")).isEqualTo("GDML".equals(type) ? "20,21" : "20,21,27");
        for (String id : List.of("22", "23", "24", "25", "26")) {
            assertThat(chart.apply(id)).isEqualTo(id);
        }
        verify(routes).findDemographicNosByLabTypeAndLabNos("HL7", ids);
        verify(infos, never()).findByLabIdViaMagic(any());

        var page = Set.of(20);
        var messages = createAndRegisterMock(Hl7TextMessageDao.class);
        when(messages.findTypesByIds(page)).thenReturn(Map.of(20, type));
        when(infos.findByLabIdViaMagic(20)).thenReturn(rows.stream()
                .map(row -> new Object[]{row.info(), rows.getFirst().info()}).toList());
        var eligible = "GDML".equals(type) ? Set.of(20, 21, 22, 23, 24) : Set.of(20, 21, 22, 23, 24, 27);
        when(routes.findDemographicNosByLabTypeAndLabNos("HL7", eligible)).thenReturn(Map.of(
                20, Set.of(42), 21, Set.of(42), 22, Set.of(43), 23, Set.of(0), 27, Set.of(42)));
        assertThat(Hl7textResultsData.preloadInboxVersions(page).history("20")).isEqualTo(chart.apply("20"));
        verify(routes).findDemographicNosByLabTypeAndLabNos("HL7", eligible);
        verify(routes, never()).findByLabNoAndLabType(anyInt(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GDML", "ExcellerisON"})
    void shouldMatchTheIndividualReader_whenHealthNumbersOrChartLinksAreMissing(String type) {
        var infos = createAndRegisterMock(Hl7TextInfoDao.class);
        var routes = createAndRegisterMock(PatientLabRoutingDao.class);
        var health = Map.of(20, "9999999999AB", 21, "9999999999CD", 22, "9999999998",
                23, "", 24, "9999999999", 25, "");
        var rows = health.keySet().stream().sorted().map(id -> {
            var report = infoOf(id, "");
            report.setHealthNumber(health.get(id));
            report.setSendingFacility("FAKE");
            report.setAccessionNumber("FAKE-ORDER");
            report.setObrDate("2026-12-01 09:00:00");
            return new ChartVersion(report, 1L, 6L, 1L);
        }).toList();
        when(infos.findChartVersions(health.keySet())).thenReturn(rows);
        // Reports 24 and 25 have no patient routing. Only ExcellerisON can use two
        // matching, nonblank health numbers as sufficient evidence in that case.
        var owners = Map.of(20, Set.of(42), 21, Set.of(42), 22, Set.of(42), 23, Set.of(42));
        when(routes.findDemographicNosByLabTypeAndLabNos("HL7", health.keySet())).thenReturn(owners);
        owners.keySet().forEach(id -> when(routes.findByLabNoAndLabType(id, "HL7"))
                .thenReturn(List.of(new PatientLabRouting(id, "HL7", 42))));
        var types = health.keySet().stream().collect(java.util.stream.Collectors.toMap(id -> id, id -> type));
        var listing = new Hl7textResultsData.ListingVersions(Map.of(), types);
        var chart = listing.forChart(health.keySet());

        boolean gdml = "GDML".equals(type);
        var expected = Map.of(20, gdml ? "20,21,23" : "20,21,23,24", 21, gdml ? "20,21,23" : "20,21,23,24",
                22, "22,23", 23, "20,21,22,23", 24, gdml ? "24" : "20,21,24", 25, "25");
        for (var selected : rows) {
            int id = selected.info().getLabNumber();
            when(infos.findByLabIdViaMagic(id)).thenReturn(rows.stream()
                    .map(row -> new Object[]{row.info(), selected.info()}).toList());
            assertThat(chart.apply(Integer.toString(id))).as("chart %s", id).isEqualTo(expected.get(id));
            assertThat(listing.history(Integer.toString(id))).as("single %s", id).isEqualTo(expected.get(id));
        }

        var messages = createAndRegisterMock(Hl7TextMessageDao.class);
        when(messages.findTypesByIds(types.keySet())).thenReturn(types);
        when(infos.findLabIdsWithRelatedRows(any())).thenReturn(List.copyOf(types.keySet()));
        var inbox = Hl7textResultsData.preloadInboxVersions(types.keySet());
        expected.forEach((id, chain) -> assertThat(inbox.history(id.toString())).as("inbox %s", id).isEqualTo(chain));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GDML", "ExcellerisON"})
    void shouldKeepTheSelectedReport_whenItsObservationTimestampCannotFormAWindow(String type) {
        var infos = createAndRegisterMock(Hl7TextInfoDao.class);
        var routes = createAndRegisterMock(PatientLabRoutingDao.class);
        var ids = Set.of(20, 21, 22, 23);
        var rows = ids.stream().sorted().map(id -> {
            var report = infoOf(id, "");
            report.setSendingFacility("FAKE");
            report.setAccessionNumber("FAKE-ORDER");
            report.setHealthNumber(id == 23 ? "9999999999" : "UNKNOWN");
            // Hibernate can hydrate a blank stored value directly, bypassing the trimming setter.
            String date = switch (id) {
                case 20 -> null;
                case 21 -> " ";
                case 22 -> "2026-12-01";
                default -> "2026-12-01 09:00:00";
            };
            ReflectionTestUtils.setField(report, "obrDate", date);
            return new ChartVersion(report, 1L, 4L, 1L);
        }).toList();
        when(infos.findChartVersions(ids)).thenReturn(rows);
        when(routes.findDemographicNosByLabTypeAndLabNos("HL7", ids)).thenReturn(Map.of(
                20, Set.of(42), 21, Set.of(42), 22, Set.of(42), 23, Set.of(42)));
        var types = ids.stream().collect(java.util.stream.Collectors.toMap(id -> id, id -> type));
        var chart = new Hl7textResultsData.ListingVersions(Map.of(), types).forChart(ids);

        for (String id : List.of("20", "21", "22", "23")) {
            assertThat(chart.apply(id)).isEqualTo(id);
        }
        verify(infos, never()).findByLabIdViaMagic(any());
    }

    @Test
    void shouldReuseOrdinaryHistoryAndSkipIndividualQueries_whenTheOnlySpecializedReportIsUnique() {
        var infos = createAndRegisterMock(Hl7TextInfoDao.class);
        var messages = createAndRegisterMock(Hl7TextMessageDao.class);
        var ids = Set.of(20, 21, 22);
        String date = "2026-12-01 09:00:00";
        when(messages.findTypesByIds(ids)).thenReturn(Map.of(20, "PATHL7", 21, "PATHL7", 22, "CLS"));
        when(infos.findVersionCandidatesByLabIds(Set.of(20, 21))).thenReturn(List.of(
                new VersionCandidate(20, date, 1L, "9999999999", null),
                new VersionCandidate(21, date, 1L, "9999999999", null)));
        when(infos.findChartVersions(ids)).thenReturn(List.of(
                new ChartVersion(infoOf(20, ""), 1L, 2L, 1L),
                new ChartVersion(infoOf(21, ""), 1L, 2L, 1L),
                new ChartVersion(infoOf(22, ""), 2L, 1L, 1L)));

        var chart = Hl7textResultsData.preloadListingVersions(ids).forChart(ids);
        assertThat(chart.apply("20")).isEqualTo("20,21");
        assertThat(chart.apply("22")).isEqualTo("22");
        verify(infos).findChartVersions(ids);
        verify(infos, never()).findByLabIdViaMagic(any());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 30_001})
    void shouldUseTheOriginalResolver_whenChartSizeIsOutsideTheBatchRange(int count) {
        var infos = createAndRegisterMock(Hl7TextInfoDao.class);
        var ids = java.util.stream.IntStream.rangeClosed(1, count).boxed().collect(java.util.stream.Collectors.toSet());
        var listing = new Hl7textResultsData.ListingVersions(Map.of(), Map.of(1, "CLS"));
        assertThat(listing.forChart(ids).apply("1")).isEqualTo("1");
        verify(infos, never()).findChartVersions(any());
        verify(infos).findByLabIdViaMagic(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"shared filler", "duplicate rows", "missing row", "query failure"})
    void shouldKeepClsFillerSiblings_whenChartCannotProveAReportIsUnique(String scenario) {
        var infos = createAndRegisterMock(Hl7TextInfoDao.class);
        var ids = Set.of(20, 21);
        var first = infoOf(20, "GTT-1");
        var second = infoOf(21, "GTT-1");
        when(infos.findByLabIdViaMagic(20)).thenReturn(Collections.singletonList(new Object[]{first, first}));
        when(infos.findByFillerOrderNumber("GTT-1")).thenReturn(List.of(first, second));
        var lookup = when(infos.findChartVersions(ids));
        switch (scenario) {
            case "shared filler" -> lookup.thenReturn(List.of(
                    new ChartVersion(first, 1L, 1L, 2L), new ChartVersion(second, 2L, 1L, 2L)));
            case "duplicate rows" -> lookup.thenReturn(List.of(
                    new ChartVersion(first, 1L, 1L, 1L), new ChartVersion(first, 2L, 1L, 1L)));
            case "missing row" -> lookup.thenReturn(List.of());
            case "query failure" -> lookup.thenThrow(new IllegalStateException("Chart lookup unavailable"));
            default -> throw new AssertionError(scenario);
        }
        var listing = new Hl7textResultsData.ListingVersions(Map.of(), Map.of(20, "CLS", 21, "CLS"));
        assertThat(listing.forChart(ids).apply("20").split(",")).containsOnly("20", "21");
        verify(infos).findByFillerOrderNumber("GTT-1");
    }

    @Test
    @DisplayName("should list every version of a CLS report found by accession, in order, without the filler lookup")
    void shouldListEveryVersionInOrder_whenAClsReportHasSeveralVersions() {
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        when(infos.findByLabIdViaMagic(any())).thenReturn(java.util.List.of(
                new Object[]{infoOf(30, "F1"), infoOf(30, "F1")}, new Object[]{infoOf(20, "F1"), infoOf(20, "F1")}));

        assertThat(Hl7textResultsData.getMatchingLabs_CLS("20")).isEqualTo("20,30");
        verify(infos, never()).findByFillerOrderNumber(any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("should keep the accession match when the CLS report has no filler order number")
    void shouldKeepTheAccessionMatch_whenTheClsFillerIsBlank(String fillerOrderNumber) {
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        var report = infoOf(20, fillerOrderNumber);
        report.setAccessionNumber("ACC-20");
        when(infos.findByLabIdViaMagic(20)).thenReturn(Collections.singletonList(new Object[]{report, report}));

        assertThat(Hl7textResultsData.getMatchingLabs_CLS("20")).isEqualTo("20");
        verify(infos, never()).findByFillerOrderNumber(any());
    }

    @Test
    @DisplayName("should add the reports sharing the filler order number, when only the CLS report itself is found")
    void shouldAddTheFillerOrderSiblings_whenOnlyTheClsReportItselfIsFound() {
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        // singletonList: List.of(oneArray) would spread the array into the list's elements.
        when(infos.findByLabIdViaMagic(any())).thenReturn(java.util.Collections.singletonList(
                new Object[]{infoOf(20, "GTT-1"), infoOf(20, "GTT-1")}));
        // The real query returns every row with that filler number, the report itself included.
        when(infos.findByFillerOrderNumber("GTT-1")).thenReturn(
                java.util.List.of(infoOf(20, "GTT-1"), infoOf(22, "GTT-1"), infoOf(21, "GTT-1")));

        String chain = Hl7textResultsData.getMatchingLabs_CLS("20");
        // What this test is about: the chain is exactly the reports 20, 21 and 22, whatever the repeats.
        assertThat(new java.util.TreeSet<>(java.util.Arrays.asList(chain.split(",")))).containsExactly("20", "21", "22");
        // KNOWN ISSUE (existing behaviour, not fixed here): the report is already in the list from the
        // accession pass and the filler-order query returns it again, so it shows twice. #6391 does not
        // change that; when it is de-duplicated, only this labelled line changes.
        assertThat(chain).isEqualTo("20,20,21,22");
    }

    @Test
    void shouldMatchOnlyTheSamePatientsClsGlucoseReports_whenFillerOrdersAreReused() {
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        var messages = (io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        when(messages.findVersionSourceById(20)).thenReturn(new Hl7TextMessageDao.VersionSource("CLS", null));
        var selected = infoOf(20, "GTT-1");
        selected.setHealthNumber("9123456781AB");
        var sibling = infoOf(21, "GTT-1");
        sibling.setHealthNumber("9123456781CD");
        var other = infoOf(22, "GTT-1");
        other.setHealthNumber("9123456782AB");
        var unidentified = infoOf(23, "GTT-1");
        unidentified.setHealthNumber("UNKNOWN");
        when(infos.findByLabIdViaMagic(20)).thenReturn(List.of(
                new Object[]{selected, selected}, new Object[]{other, selected}));
        when(infos.findByFillerOrderNumber("GTT-1")).thenReturn(List.of(selected, sibling, other, unidentified));

        assertThat(Hl7textResultsData.getMatchingLabsForPatientMatch("20").split(",")).containsOnly("20", "21");
    }

    @Test
    @DisplayName("should read the CLS chain from the current context's DAO, not one cached when the class loaded")
    void shouldReadTheClsChainFromTheCurrentContext_whenAStaleDaoIsCached() throws Exception {
        Field cached = Hl7textResultsData.class.getDeclaredField("hl7TxtInfoDao");
        cached.setAccessible(true);
        var stale = mock(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        cached.set(null, stale);
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        when(infos.findByLabIdViaMagic(any())).thenReturn(java.util.List.of(
                new Object[]{infoOf(30, "F1"), infoOf(30, "F1")}, new Object[]{infoOf(20, "F1"), infoOf(20, "F1")}));

        assertThat(Hl7textResultsData.getMatchingLabs_CLS("20")).isEqualTo("20,30");
        verifyNoInteractions(stale);
    }

    @Test
    @DisplayName("should read the chain's stored message and rows from the current context, not a cached DAO")
    void shouldReadTheChainFromTheCurrentContext_whenStaleDaosAreCached() throws Exception {
        Field infoField = Hl7textResultsData.class.getDeclaredField("hl7TxtInfoDao");
        infoField.setAccessible(true);
        var staleInfo = mock(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        infoField.set(null, staleInfo);
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        var messages = (io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        when(messages.findVersionSourceById(20)).thenReturn(new Hl7TextMessageDao.VersionSource("CLS", null));
        when(infos.findByLabIdViaMagic(any())).thenReturn(java.util.Collections.singletonList(
                new Object[]{infoOf(20, "F1"), infoOf(20, "F1")}));
        when(infos.findByFillerOrderNumber("F1")).thenReturn(java.util.List.of(infoOf(20, "F1")));

        // A CLS report is routed to the CLS reader after the stored message type is read from SpringUtils.
        String chain = Hl7textResultsData.getMatchingLabs("20");
        // What this test is about: the chain is exactly the report 20, read from the registered DAOs.
        assertThat(new java.util.TreeSet<>(java.util.Arrays.asList(chain.split(",")))).containsExactly("20");
        // KNOWN ISSUE (existing behaviour, not fixed here): the same repeat as in the CLS case above.
        assertThat(chain).isEqualTo("20,20");
        verifyNoInteractions(staleInfo);
        verify(messages).findVersionSourceById(20);
        verify(messages, never()).find(anyInt());
    }

    @Test
    @DisplayName("should return the CLS report itself, when nothing else is found for it")
    void shouldReturnTheReportItself_whenNothingIsFoundForAClsReport() {
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        when(infos.findByLabIdViaMagic(any())).thenReturn(java.util.List.<Object[]>of());

        assertThat(Hl7textResultsData.getMatchingLabs_CLS("20")).isEqualTo("20");
        var messages = (io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        when(messages.findVersionSourceById(20)).thenReturn(new Hl7TextMessageDao.VersionSource("CLS", null));
        assertThat(Hl7textResultsData.getMatchingLabs("20", version -> false)).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"abc", "0", "-3", " "})
    @DisplayName("should replace only the report's own values, when the patient number is not usable")
    void shouldReplaceOnlyTheReportsOwnValues_whenThePatientNumberIsNotUsable(String patient) {
        MessageHandler handler = mock(MessageHandler.class);
        var patientRoutings = (PatientLabRoutingDao) mockedBeans.get(PatientLabRoutingDao.class);
        when(patientRoutings.findByLabNoAndLabTypeForUpdate(4616, "HL7")).thenReturn(List.of());
        try (MockedStatic<Factory> factory = mockStatic(Factory.class);
             var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            factory.when(() -> Factory.getHandler("4616")).thenReturn(handler);
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("4616");

            Hl7textResultsData.populateMeasurementsTable("4616", patient);
        }
        verify(measurementDao).findByValue("lab_no", "4616");
    }

    @Test
    @DisplayName("should file the blocked marker with the result's other values")
    void shouldFileTheBlockedMarker_whenTheResultIsBlocked() {
        blockedResult = true;
        assertThat(fileResult("6.1", ".*", "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00")))
                .isNotNull();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.List<io.github.carlos_emr.carlos.commn.model.MeasurementsExt>> filed =
                ArgumentCaptor.forClass(java.util.List.class);
        verify((io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class))
                .batchPersistAtomically(filed.capture(), org.mockito.ArgumentMatchers.anyInt());
        assertThat(filed.getValue()).extracting(io.github.carlos_emr.carlos.commn.model.MeasurementsExt::getKeyVal)
                .contains("blocked");
    }

    /** A result that the report shows under its code belongs in the chart; one without a code names no test. */
    @ParameterizedTest
    @ValueSource(strings = {"CDL", "GDML", "PATHL7", "ExcellerisON", "MEDITECH"})
    void shouldFileTheResult_whenItHasACodeWithoutAName(String type) {
        MessageHandler handler = Factory.getHandler(type, LabReportPages.unnamedResults(type));

        assertThat(Hl7textResultsData.buildFiledMeasurements(handler, "4616", "42"))
                .extracting(filed -> filed.extensions().get("identifier"), filed -> filed.extensions().get("name"),
                        filed -> filed.measurement().getDataField())
                .containsExactly(tuple("K", "Potassium", "4.1"), tuple("ZQ7", "", "88.8"));
    }

    @Test
    void shouldNotFileTheComment_whenGdmlSendsItAsAnUnnamedRow() {
        MessageHandler handler = Factory.getHandler("GDML", LabReportPages.hiddenRows("GDML"));

        assertThat(Hl7textResultsData.buildFiledMeasurements(handler, "4616", "42"))
                .extracting(filed -> filed.extensions().get("identifier")).containsExactly("K");
    }

    private static Date inDefaultTimeZone(LocalDateTime timestamp) {
        return Date.from(timestamp.atZone(ZoneId.systemDefault()).toInstant());
    }

    @Test
    void shouldSeparateTheLinesOfAResult_whenTheFilterTakesAllOfIt() {
        Measurement measurement = fileResult("Low sodium<br />repeat within 24 h.<br /><br />FAKE call", ".*",
                "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00"));

        assertThat(measurement.getDataField().split("\\s+"))
                .containsExactly("Low", "sodium", "repeat", "within", "24", "h.", "FAKE", "call");
    }

    private Measurement populateMeasurement(String observationTimestamp, LocalDateTime entryTimestamp) {
        Measurement measurement = fileResult("6.1", ".*", observationTimestamp, entryTimestamp);
        assertThat(measurement).isNotNull();
        return measurement;
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @ValueSource(strings = {"DNR"})
    void shouldLeaveMeasurementsAbsent_whenTheSourceHasNoReportableValue(String result) {
        assertThat(fileResult(result, ".*", "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00"))).isNull();
        verify(measurementDao, never()).persist(any(Measurement.class));
    }

    @Test
    void shouldSupersedeEveryOtherVersion_forANonCmlSource() {
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("1111,2222,4616");
            assertThat(fileResult("6.1", ".*", "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00")))
                    .isNotNull();
        }
        // Not only the neighbour in the display order: whichever version held the chart's values is
        // archived, so two versions' values are never left together.
        verify(measurementDao).findByValue("lab_no", "2222");
        verify(measurementDao).findByValue("lab_no", "1111");
    }

    @Test
    @DisplayName("should leave another patient's measurements alone when two reports share an accession number")
    void shouldLeaveAnotherPatientsMeasurements_whenAnAccessionIsShared() {
        // The version chain is resolved by accession number alone. A recycled or colliding accession
        // puts another patient's report in it, and that patient's values are not this report's to archive.
        Measurement otherPatients = new Measurement();
        otherPatients.setDataField("7.7");
        otherPatients.setDemographicId(4711);
        Measurement samePatients = new Measurement();
        samePatients.setDataField("5.1");
        samePatients.setDemographicId(42);
        when(measurementDao.findByValue("lab_no", "1111")).thenReturn(java.util.List.of(otherPatients));
        when(measurementDao.findByValue("lab_no", "2222")).thenReturn(java.util.List.of(samePatients));
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("1111,2222,4616");
            assertThat(fileResult("6.1", ".*", "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00")))
                    .isNotNull();
        }

        verify(measurementDao).batchRemoveAtomically(
                org.mockito.ArgumentMatchers.argThat(removed -> removed.size() == 1 && removed.get(0) == samePatients));
    }

    @ParameterizedTest
    @ValueSource(strings = {"4616,2222", "1111,4616,2222", "4616,1111,2222"})
    @DisplayName("should file a correction that sorts before the report it corrects, and archive the original")
    void shouldFileACorrection_whenFewerFinalResultsSortItBeforeTheOriginal(String chain) {
        // A generic HL7 correction (4 F + 1 C) counts fewer final results than its original (5 F), so the
        // display order puts it first. It is still the newest delivery: the highest lab number.
        Measurement original = new Measurement();
        original.setDataField("5.1");
        original.setDemographicId(42);
        when(measurementDao.findByValue("lab_no", "2222")).thenReturn(java.util.List.of(original));
        Measurement filed;
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn(chain);
            filed = fileResult("12.7", ".*", "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00"));
        }

        assertThat(filed).isNotNull();
        assertThat(filed.getDataField()).isEqualTo("12.7");
        // The original's value leaves the chart, so the uncorrected and corrected values never coexist.
        verify(measurementDao).batchRemoveAtomically(java.util.List.of(original));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.List<io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted>> archived =
                ArgumentCaptor.forClass(java.util.List.class);
        verify((MeasurementsDeletedDao) mockedBeans.get(MeasurementsDeletedDao.class)).batchPersistAtomically(archived.capture());
        assertThat(archived.getValue()).hasSize(1);
        // Every version's values are looked up, the report's own included (#6391: a repeat must not double them).
        for (String other : chain.split(",")) {
            verify(measurementDao).findByValue("lab_no", other);
        }
    }

    @Test
    @DisplayName("should replace a partial report with the final that follows it, as before")
    void shouldReplaceThePartial_whenTheFinalFollowsIt() {
        Measurement partial = new Measurement();
        partial.setDataField("5.1");
        // This patient's value: a value with no patient is never replaced (#6391).
        partial.setDemographicId(42);
        when(measurementDao.findByValue("lab_no", "1111")).thenReturn(java.util.List.of(partial));
        Measurement filed;
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            // The normal progression: more final results, a later report, a higher lab number.
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("1111,4616");
            filed = fileResult("5.2", ".*", "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00"));
        }

        assertThat(filed).isNotNull();
        verify(measurementDao).batchRemoveAtomically(java.util.List.of(partial));
    }

    @Test
    @DisplayName("should not archive anything for the only version of a report")
    void shouldFileWithoutArchiving_whenTheReportHasOneVersion() {
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("4616");
            assertThat(fileResult("6.1", ".*", "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00")))
                    .isNotNull();
        }
        // Only the report's own values are looked up (a repeat must not double them), and none is archived.
        verify(measurementDao).findByValue("lab_no", "4616");
        verify(measurementDao, never()).findByValue("lab_no", "1111");
        verify(measurementDao).batchRemoveAtomically(java.util.List.of());
        verify((MeasurementsDeletedDao) mockedBeans.get(MeasurementsDeletedDao.class))
                .batchPersistAtomically(java.util.List.of());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t "})
    void shouldFileAMatchedClsMeasurementWithoutAnAccessionExtension(String accession) throws Exception {
        var report = org.mockito.Mockito.spy(new io.github.carlos_emr.carlos.lab.ca.all.parsers.CLSHandler());
        report.init("MSH|^~\\&|Reports|CLS|||20260310120000||ORU^R01|SYNTHETIC|P|2.3\r"
                + "PID|1||||Synthetic^Workflow||19800102|F\r"
                + "OBR|1|SYNTHETIC||A1C^Synthetic result|||20260310120000\r"
                + "OBX|1|NM|3767^Glucose||4.3|mmol/L|||||F\r");
        if (accession != null) org.mockito.Mockito.doReturn(accession).when(report).getAccessionNum();
        assertThat(report.getAccessionNum()).isEqualTo(accession);
        assertThat(report.getOBXName(0, 0)).isEqualTo("Glucose");
        var mappings = (MeasurementMapDao) mockedBeans.get(MeasurementMapDao.class);
        var mapping = new MeasurementMap();
        mapping.setIdentCode("GLU");
        var type = new MeasurementType();
        type.setMeasuringInstruction("Lab");
        when(mappings.findMeasurements("FLOWSHEET", report.getOBXIdentifier(0, 0), "%"))
                .thenReturn(Collections.singletonList(new Object[]{null, mapping, type}));
        var properties = mock(CarlosProperties.class);
        when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", ".*")).thenReturn(".*");
        try (var factory = mockStatic(Factory.class); var configuration = mockStatic(CarlosProperties.class)) {
            factory.when(() -> Factory.getHandler("4616")).thenReturn(report);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            Hl7textResultsData.populateMeasurementsTable("4616", "42");
        }

        ArgumentCaptor<Measurement> measurement = ArgumentCaptor.forClass(Measurement.class);
        verify(measurementDao).persist(measurement.capture());
        assertThat(measurement.getValue().getDataField()).isEqualTo("4.3");
        assertThat(measurement.getValue().getType()).isEqualTo("GLU");
        assertThat(measurement.getValue().getDemographicId()).isEqualTo(42);
        ArgumentCaptor<List<io.github.carlos_emr.carlos.commn.model.MeasurementsExt>> extensions =
                ArgumentCaptor.captor();
        verify((io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class))
                .batchPersistAtomically(extensions.capture(), anyInt());
        assertThat(extensions.getValue()).extracting(io.github.carlos_emr.carlos.commn.model.MeasurementsExt::getKeyVal)
                .contains("lab_no").doesNotContain("accession");
    }

    @Test
    @DisplayName("should keep protecting a CML chain by its revision order, not by arrival")
    void shouldLeaveCmlMeasurementsUntouched_whenALateHistoricalVersionHasTheHighestLabNumber() {
        // The same chain a generic source would file ("4616,2222": the incoming report first, with the
        // highest lab number). For CML the order is the lab's revision evidence: 2222 is current, and the
        // late delivery of an older version must not replace its measurements (#5820).
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("4616,2222");
            assertThat(fileResult(io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler.class, "4.3", ".*",
                    "2026-03-10 07:00:00", LocalDateTime.parse("2026-03-10T14:00:00"))).isNull();
        }
        verifyNoInteractions(measurementDao, mockedBeans.get(MeasurementsDeletedDao.class),
                mockedBeans.get(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class));
    }

    @Test
    @DisplayName("should file the newest CML revision and archive every earlier version")
    void shouldFileTheCurrentCmlVersion_andArchiveEveryEarlierVersion() {
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("9999,1111,4616");
            assertThat(fileResult(io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler.class, "12.7", ".*",
                    "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00"))).isNotNull();
        }
        verify(measurementDao).findByValue("lab_no", "9999");
        verify(measurementDao).findByValue("lab_no", "1111");
    }

    @Test
    @DisplayName("should choose the current version by revision order for CML and by arrival for other sources")
    void shouldChooseCurrentVersion_byRevisionOrderOrArrival() {
        String[] correctionFirst = {"4616", "2222"};
        assertThat(Hl7textResultsData.currentVersion(correctionFirst, false)).isEqualTo("4616");
        assertThat(Hl7textResultsData.currentVersion(correctionFirst, true)).isEqualTo("2222");
        assertThat(Hl7textResultsData.currentVersion(new String[]{"1111", "2222", "4616"}, false)).isEqualTo("4616");
        assertThat(Hl7textResultsData.currentVersion(new String[]{"900", "1000", "99"}, false)).isEqualTo("1000");
        assertThat(Hl7textResultsData.currentVersion(new String[]{"4616"}, false)).isEqualTo("4616");
        assertThat(Hl7textResultsData.currentVersion(new String[]{"4616"}, true)).isEqualTo("4616");
    }

    @Test
    @DisplayName("should treat an Ontario resend as the same report when only its transmission fields differ")
    void shouldIdentifyTheSameOntarioReport_whenOnlyTheTransmissionFieldsDiffer() {
        String sent = "MSH|^~\\&|LAB|FAC^1^ISO|EMR||20260312130000||ORU^R01|CTRL-1|P|2.3.1\r"
                + "PID|1||9999999998^^^^JHN||FAKE^Patient||19800102|F\r"
                + "OBR|1||ACC|P1^Panel|||20260312120000||||||||||||||||||F\r"
                + "OBX|1|NM|4548-4^Hemoglobin A1c||5.7|%|||||F\r";
        String resent = sent.replace("20260312130000", "20260313090000").replace("CTRL-1", "CTRL-2").replace('\r', '\n');
        assertThat(ontarioIdentity(resent)).isEqualTo(ontarioIdentity(sent));
        // Anything else is a different report: a corrected value, a status, the event or a PID field.
        for (String changed : List.of(sent.replace("|5.7|", "|5.9|"), sent.replace("|F\rOBX", "|C\rOBX"),
                sent.replace("ORU^R01", "ORU^R03"), sent.replace("19800102", "19800103"))) {
            assertThat(ontarioIdentity(changed)).isNotEqualTo(ontarioIdentity(sent));
        }
        assertThatThrownBy(() -> Hl7textResultsData.storedReportIdentity("A"))
                .isInstanceOf(IllegalStateException.class);
    }

    private static String ontarioIdentity(String message) {
        return Hl7textResultsData.storedReportIdentity(
                java.util.Base64.getEncoder().encodeToString(message.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("should file the newest delivery when a patient match names the last version of the display order")
    void shouldFileTheNewestDelivery_whenAPatientMatchNamesAnotherVersion() {
        // The display order ends with the original (2222: five final results); the correction (4616) is current.
        Measurement filed;
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("2222")).thenReturn("4616,2222");
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("4616,2222");
            filed = fileResult(MessageHandler.class, "12.7", ".*", "2026-03-10 12:00:00",
                    LocalDateTime.parse("2026-03-10T14:00:00"),
                    () -> Hl7textResultsData.populateCurrentVersionMeasurements("2222", "42"));
        }

        // The correction's value is filed (the handler of 4616 supplied it), the original's is not read.
        assertThat(filed).isNotNull();
        assertThat(filed.getDataField()).isEqualTo("12.7");
        verify(measurementDao).findByValue("lab_no", "2222");
        // The report's own values are looked up too, so that a repeat does not double them (#6391).
        verify(measurementDao).findByValue("lab_no", "4616");
    }

    @Test
    @DisplayName("should refuse a patient match for a report that cannot be read, before any measurement changes")
    void shouldRefuseCurrentVersionFiling_whenTheNamedReportCannotBeRead() {
        try (MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("2222")).thenReturn(null);
            assertThatThrownBy(() -> Hl7textResultsData.populateCurrentVersionMeasurements("2222", "42"))
                    .isInstanceOf(IllegalStateException.class);
        }
        verifyNoInteractions(measurementDao, mockedBeans.get(MeasurementsDeletedDao.class));
    }

    @Test
    void shouldPreserveTheOriginalTail_whenSeveralCharactersFollowACaseExpansion() {
        assertThat(fileResult("İAB", "b$", "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00")))
                .extracting(Measurement::getDataField).isEqualTo("B");
    }

    @Test
    void shouldRefuseUnmappableFilterBoundaries_withoutLoggingWhenNoContextWasProvided() throws Exception {
        var value = Hl7textResultsData.class.getDeclaredMethod("projectableValue", String.class, String.class);
        value.setAccessible(true);
        CarlosProperties properties = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class); var logs = LogCapture.forLogger(Hl7textResultsData.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", ".*")).thenReturn("i");
            assertThat(value.invoke(null, "İ", null)).isNull();
            when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", ".*")).thenReturn(".*");
            for (String missing : new String[]{null, "", "DNR"}) assertThat(value.invoke(null, missing, null)).isNull();
            assertThat(value.invoke(null, "1".repeat(Measurement.DATA_FIELD_MAX_LENGTH + 1), null)).isNull();
            assertThat(logs.messages()).isEmpty();
        }
        var boundary = Hl7textResultsData.class.getDeclaredMethod("originalBoundary", String.class, String.class, int.class, java.util.Locale.class);
        boundary.setAccessible(true);
        assertThat(boundary.invoke(null, "İ", "inconsistent-shadow", 10, java.util.Locale.ROOT)).isEqualTo(-1);
    }

    @Test
    void shouldPreserveTheOriginalUnicodeLiteral_whenItsWholeCaseMappingMatches() {
        Measurement value = fileResult("\u0130", "i\u0307", "2026-03-10 12:00:00",
                LocalDateTime.parse("2026-03-10T14:00:00"));
        assertThat(value.getDataField()).isEqualTo("\u0130");
    }

    @Test
    void shouldNotInventPartOfAUnicodeCharacter_whenTheFilterSplitsItsCaseMapping() {
        try (LogCapture log = LogCapture.forLogger(Hl7textResultsData.class)) {
            assertThat(fileResult("\u0130", "i", "2026-03-10 12:00:00",
                    LocalDateTime.parse("2026-03-10T14:00:00"))).isNull();
            assertThat(log.messages()).anySatisfy(message -> assertThat(message)
                    .contains("split a Unicode case mapping", "lab 4616", "OBX 0-0")
                    .doesNotContain("\u0130"));
        }
    }

    @ParameterizedTest
    @MethodSource("unicodeMatchBoundaries")
    void shouldRetainOnlyWholeSourceCharacters_whenTheFilterStartsAfterACaseExpansion(
            String filter, String expected) {
        Measurement stored = fileResult("\u0130X", filter, "2026-03-10 12:00:00",
                LocalDateTime.parse("2026-03-10T14:00:00"));
        if (expected == null) assertThat(stored).isNull();
        else assertThat(stored.getDataField()).isEqualTo(expected);
    }

    private static Stream<Arguments> unicodeMatchBoundaries() {
        return Stream.of(Arguments.of("i", null), Arguments.of("\u0307x", null), Arguments.of("x", "X"));
    }

    @Test
    void shouldPreserveEnglishClinicalLiterals_whenTheServerLocaleIsTurkish() throws IOException {
        java.util.Locale original = java.util.Locale.getDefault();
        java.util.Locale display = java.util.Locale.getDefault(java.util.Locale.Category.DISPLAY);
        java.util.Locale format = java.util.Locale.getDefault(java.util.Locale.Category.FORMAT);
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr-TR"));
            assertThat(fileResult("NEGATIVE", shippedFilter(), "2026-03-10 12:00:00",
                    LocalDateTime.parse("2026-03-10T14:00:00")).getDataField()).isEqualTo("NEGATIVE");
        } finally {
            java.util.Locale.setDefault(original);
            java.util.Locale.setDefault(java.util.Locale.Category.DISPLAY, display);
            java.util.Locale.setDefault(java.util.Locale.Category.FORMAT, format);
        }
    }

    @Test
    void shouldRefuseAnUnresolvedIncomingVersion_beforeChangingClinicalMeasurements() {
        LocalDateTime received = LocalDateTime.parse("2026-03-10T14:00:00");
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("1111,9999");
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> fileResult("4.3", ".*",
                    "2026-03-10 07:00:00", received))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("absent");
        }
        org.mockito.Mockito.verifyNoInteractions(measurementDao,
                mockedBeans.get(io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao.class),
                mockedBeans.get(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"4616,9999", "1111,4616,9999"})
    void shouldLeaveActiveMeasurementsUntouched_whenAnOlderVersionArrivesLast(String chain) {
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn(chain);
            assertThat(fileResult("4.3", ".*", "2026-03-10 07:00:00",
                    LocalDateTime.parse("2026-03-10T14:00:00"))).isNull();
        }
        // The rows are built before the chain is read under the lock, so the measurement map is read; nothing is
        // archived or filed.
        verify((MeasurementMapDao) mockedBeans.get(MeasurementMapDao.class), org.mockito.Mockito.atLeastOnce())
                .findMeasurements(any(), any(), any());
        org.mockito.Mockito.verifyNoInteractions(measurementDao,
                mockedBeans.get(io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao.class),
                mockedBeans.get(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class));
    }

    /**
     * Files one A1C result through {@link Hl7textResultsData#populateMeasurementsTable} with the given
     * {@code HL7_LAB_MEASUREMENT_FILTER}, and returns the measurement it persisted, or {@code null} when it
     * persisted none.
     */
    private Measurement fileResult(String result, String filter, String observationTimestamp,
            LocalDateTime entryTimestamp) {
        return fileResult(MessageHandler.class, result, filter, observationTimestamp, entryTimestamp);
    }

    /** As above, for a report read by the given handler type, which decides how its version chain is judged. */
    private Measurement fileResult(Class<? extends MessageHandler> source, String result, String filter,
            String observationTimestamp, LocalDateTime entryTimestamp) {
        return fileResult(source, result, filter, observationTimestamp, entryTimestamp,
                () -> Hl7textResultsData.populateMeasurementsTable("4616", "42"));
    }

    /**
     * As above, through the given entry point. Report 4616 carries the result; report 2222 is another
     * readable version of the same source with no result of its own.
     */
    private Measurement fileResult(Class<? extends MessageHandler> source, String result, String filter,
            String observationTimestamp, LocalDateTime entryTimestamp, Runnable filing) {
        MessageHandler handler = mock(source);
        when(handler.getOBRCount()).thenReturn(1);
        when(handler.getOBXCount(0)).thenReturn(1);
        when(handler.getOBXResult(0, 0)).thenReturn(result);
        when(handler.getOBXName(0, 0)).thenReturn("Hemoglobin A1C");
        when(handler.getOBXIdentifier(0, 0)).thenReturn("3767");
        when(handler.getOBXReferenceRange(0, 0)).thenReturn("");
        when(handler.isTestResultBlocked(0, 0)).thenReturn(blockedResult);
        when(handler.getTimeStamp(0, 0)).thenReturn(observationTimestamp);
        when(handler.getServiceDate()).thenReturn(reportDate);
        if (handler instanceof PATHL7Handler excelleris) {
            when(excelleris.getObservationDate(0)).thenReturn(orderTime);
        } else if (handler instanceof ExcellerisOntarioHandler ontario) {
            when(ontario.getObservationDate(0)).thenReturn(orderTime);
        }

        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", ".*")).thenReturn(filter);
        when(properties.getProperty("MAP_BY_IDENTIFIER_AND_NAME", "false")).thenReturn("false");
        Calendar entryCalendar = GregorianCalendar.from(entryTimestamp.atZone(ZoneId.systemDefault()));

        try (MockedStatic<Factory> factory = mockStatic(Factory.class);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<Calendar> clock = mockStatic(Calendar.class, CALLS_REAL_METHODS)) {
            factory.when(() -> Factory.getHandler("4616")).thenReturn(handler);
            factory.when(() -> Factory.getHandler("2222")).thenReturn(mock(source));
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            clock.when(Calendar::getInstance).thenReturn(entryCalendar);

            filing.run();
        }

        ArgumentCaptor<Measurement> measurement = ArgumentCaptor.forClass(Measurement.class);
        verify(measurementDao, atMost(1)).persist(measurement.capture());
        if (measurement.getAllValues().isEmpty()) {
            return null;
        }
        assertThat(measurement.getValue().getType()).isEqualTo("A1C");
        return measurement.getValue();
    }

    /**
     * The {@code HL7_LAB_MEASUREMENT_FILTER} the package ships (issue #4613). Its value is both the filter and the
     * extractor: {@code populateMeasurementsTable} stores {@code matcher.group()}, so whatever the shipped
     * expression matches IS the measurement value the flowsheets, the Measurements module and the Health Tracker
     * show. The expression is read from the {@code carlos.properties} on the classpath, the file the WAR and the
     * Debian skeleton carry, through {@link Properties} so its backslash escapes are unfolded exactly as at runtime.
     */
    @Nested
    @DisplayName("with the shipped HL7_LAB_MEASUREMENT_FILTER")
    class ShippedFilter {

        private static final LocalDateTime ENTERED = LocalDateTime.parse("2026-10-13T10:05:19");
        private static final String OBSERVED = "2026-10-09 11:20:29";

        @ParameterizedTest(name = "[{0}] is filed as [{1}]")
        @CsvSource(delimiter = '|', value = {
                // The values the issue lists: every one of them was cut to its first four characters.
                "0.095        | 0.095",
                "10.55        | 10.55",
                "112.5        | 112.5",
                "12345        | 12345",
                "<0.05        | <0.05",
                ">100.5       | >100.5",
                "1,250        | 1,250",
                "0.078        | 0.078",
                "123.4 mmol   | 123.4",
                // Ranges, titres and dates of five characters or more were cut the same way.
                "10-20        | 10-20",
                "1:160        | 1:160",
                "-12.5        | -12.5",
                "12/05/2026   | 12/05/2026",
                // A comparator the lab separates from its number with a space kept only the comparator.
                "< 5          | < 5",
                "- 3          | - 3",
                // Values that were already filed whole stay exactly as they were.
                "100 mmol     | 100",
                "1250         | 1250",
                "139          | 139",
                "4.15         | 4.15",
                "-2.5         | -2.5",
                "0-2          | 0-2",
                "5-10         | 5-10",
                "1:40         | 1:40",
                ">=60         | >=60",
                "2+           | 2+",
                "+            | +",
                "+++          | +++",
                "-            | -",
                "?            | ?",
                "++ (moderate)| ++",
                "2026-10-09   | 2026-10-09",
                "negative     | negative",
                "Negative     | Negative",
                "NEGATIVE     | NEGATIVE",
                "NeGaTiVe     | NeGaTiVe",
                "112.5<br />  | 112.5",
                // A leading break marker is stripped before the filter runs, and so is the space it leaves.
                "<br /> -5.2  | -5.2",
                "<br />112.5  | 112.5",
                "<br />negative | negative",
                // A further line of the result starts a new word: it neither lengthens the number nor hides the finding.
                "Negative<br />repeat in 2 weeks | Negative",
                "5.5<br />6.1  | 5.5",
                "2+<br />confirmed | 2+",
                "1+<br />-    | 1+",
                "5.<br />-6   | 5.",
                "Screen<br />negative | Screen negative",
                "+<br />3 specimens received | +",
                "-<br />2 weeks until the repeat | -",
                "2026-03-11<br />collected 2026-03-10 | 2026-03-11",
                "Last dose 2026-03-11<br />as reported by the patient | 2026-03-11",
                // A signed qualitative result keeps its sign, as it did before (#4613 review).
                "+ve          | +",
                "-ve          | -"})
        void shouldFileValueTheLabSent_whenShippedFilterMatchesResult(String result, String expected) throws IOException {
            Measurement measurement = fileResult(result, shippedFilter(), OBSERVED, ENTERED);

            assertThat(measurement).as("a measurement is filed for %s", result).isNotNull();
            assertThat(measurement.getDataField()).isEqualTo(expected);
        }

        @ParameterizedTest(name = "[{0}] is not filed")
        @CsvSource(delimiter = '|', value = {"see report", "Comment to follow", "(see below)", "Pending",
                // A date in a remark on a later line is not the result.
                "See comment<br />Recollected 2026-03-11",
                "Specimen haemolysed<br />new sample 2026-03-11 requested",
                "Specimen haemolysed<br /><br />2026-03-11",
                // Half a finding is no value either.
                "Screen<br />negative<br />see note",
                "Not<br />reported<br />see note",
                "Sent to<br />BCCDC<br />see note"})
        void shouldNotFileMeasurement_whenShippedFilterRejectsResult(String result) throws IOException {
            assertThat(fileResult(result, shippedFilter(), OBSERVED, ENTERED)).isNull();
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @Test
        void shouldSkipMeasurement_whenShippedFilterMatchesRunLongerThanDataField() throws IOException {
            // Five lines of 80 dashes with their <br /> markers removed: no longer cut to "----", and too long to file.
            String separator = "-".repeat(80) + "<br />";

            assertThat(fileResult(separator.repeat(5), shippedFilter(), OBSERVED, ENTERED)).isNull();
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

    }

    private static String shippedFilter() throws IOException {
        Properties properties = new Properties();
        try (InputStream in = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("carlos.properties")) {
            assertThat(in).as("carlos.properties on the classpath").isNotNull();
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                properties.load(reader);
            }
        }
        String filter = properties.getProperty("HL7_LAB_MEASUREMENT_FILTER");
        assertThat(filter).as("the shipped HL7_LAB_MEASUREMENT_FILTER").isNotBlank();
        return filter;
    }

    @ParameterizedTest
    @ValueSource(strings = {"CDL", "TRUENORTH", "BioTest", "MEDITECH", "Alpha", "CLS"})
    void shouldIsolateOtherChartsAndConflictingHins_whenAnAccessionIsReused(String type) {
        var messages = createAndRegisterMock(Hl7TextMessageDao.class);
        var infos = createAndRegisterMock(Hl7TextInfoDao.class);
        var routes = createAndRegisterMock(PatientLabRoutingDao.class);
        var selected = infoOf(20, "");
        var correction = infoOf(21, "");
        correction.setHealthNumber("9999999999AB");
        var conflict = infoOf(22, "");
        conflict.setHealthNumber("9999999998");
        var rows = List.of(selected, correction, conflict, infoOf(23, ""), infoOf(24, ""));
        rows.forEach(row -> row.setObrDate("2026-12-01 09:00:00"));
        when(infos.findByLabIdViaMagic(20)).thenReturn(rows.stream().map(row -> new Object[]{row, selected}).toList());
        when(routes.findDemographicNosByLabTypeAndLabNos("HL7", Set.of(20, 21, 22, 23, 24))).thenReturn(Map.of(
                20, Set.of(42), 21, Set.of(0), 22, Set.of(42), 23, Set.of(43), 24, Set.of(42, 43)));
        var message = new io.github.carlos_emr.carlos.commn.model.Hl7TextMessage();
        message.setType(type);
        when(messages.find(20)).thenReturn(message);
        when(messages.findVersionSourceById(20)).thenReturn(new Hl7TextMessageDao.VersionSource(type, null));
        when(messages.findTypesByIds(Set.of(20))).thenReturn(Map.of(20, type));
        if (!"CLS".equals(type)) {
            when(infos.findVersionCandidatesByLabIds(Set.of(20))).thenReturn(rows.stream()
                    .map(row -> new VersionCandidate(row.getLabNumber(), row.getObrDate(), 1L, row.getHealthNumber(), null))
                    .toList());
        }

        assertThat(Hl7textResultsData.getMatchingLabsForDisplay("20").labIds()).isEqualTo("20,21");
        assertThat(Hl7textResultsData.getMatchingLabs("20")).isEqualTo("20,21");
        assertThat(Hl7textResultsData.getMatchingLabs("20", ignored -> true)).isEqualTo("20,21");
        assertThat(Hl7textResultsData.preloadInboxVersions(Set.of(20)).history("20")).isEqualTo("20,21");
        assertThat(Hl7textResultsData.getMatchingLabsForPatientMatch("20")).isEqualTo("20,21");
    }

    @Test
    void shouldNotBridgeTwoChartsThroughAnUnmatchedReport_whenTheyShareAHealthNumber() {
        var date = "2026-12-01 09:00:00";
        var rows = List.of(new VersionCandidate(20, date, 1L, "9999999999", null),
                new VersionCandidate(21, date, 1L, "9999999999", null),
                new VersionCandidate(22, date, 1L, "9999999999", null));
        var history = new Hl7textResultsData.OrdinaryHistory(rows.getFirst(), rows,
                Map.of(20, Set.of(0), 21, Set.of(42), 22, Set.of(43)));
        assertThat(history.ids(20)).containsExactly(20);
    }

    @Test
    void shouldKeepOnlyTheSelectedReport_whenItsMissingHinWouldBridgeConflictingHealthNumbers() {
        var date = "2026-12-01 09:00:00";
        var rows = List.of(new VersionCandidate(20, date, 1L, null, "FAKE"),
                new VersionCandidate(21, date, 1L, "9999999999", "FAKE"),
                new VersionCandidate(22, date, 1L, "9999999998", "FAKE"));
        var history = new Hl7textResultsData.OrdinaryHistory(rows.getFirst(), rows,
                Map.of(20, Set.of(42), 21, Set.of(42), 22, Set.of(42)));

        assertThat(history.ids(20)).containsExactly(20);
        assertThat(history.toString()).doesNotContain("9999999999", "9999999998", "42", "FAKE");
    }
}
