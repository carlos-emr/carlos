/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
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
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.IntPredicate;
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
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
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

    @ParameterizedTest
    @CsvSource({"CML,100", "MDS,101"})
    void shouldDetermineCurrentVersionFromTheStoredType_whenHistoryCannotBeParsed(String type, String expected) {
        var messages = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        var first = new io.github.carlos_emr.carlos.commn.model.Hl7TextMessage();
        first.setType(type);
        when(messages.find(101)).thenReturn(first);

        assertThat(Hl7textResultsData.currentMeasurementVersion(new String[]{"101", "100"})).isEqualTo(expected);
    }

    @Test
    void shouldRetainTheOnlyReport_withoutReadingTheMessageType() {
        assertThat(Hl7textResultsData.currentMeasurementVersion(new String[]{"101"})).isEqualTo("101");
        var messages = (io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        verify(messages, never()).find(101);
    }

    @Test
    void shouldUseTheLatestNumber_whenTheFirstMessageIsUnavailable() {
        assertThat(Hl7textResultsData.currentMeasurementVersion(new String[]{"9", "10"})).isEqualTo("10");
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

    @Test
    void shouldKeepConfiguredFilterSelection_whenPreservingLiteralCase() {
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T10:05:19");
        assertThat(fileResult("Negative", "^NEGATIVE$", "2026-10-09 11:20:29", entered)).isNull();
        assertThat(fileResult("Negative", "^[^A-Z]+$", "2026-10-09 11:20:29", entered).getDataField())
                .isEqualTo("Negative");
    }

    @ParameterizedTest(name = "filter [{0}]")
    @ValueSource(strings = {"", " ", "\t"})
    @DisplayName("should file the whole result when the filter setting is blank, as when it is unset (#6121)")
    void shouldFileTheWholeResult_whenTheFilterIsBlank(String filter) {
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T10:05:19");
        assertThat(fileResult("5.7 mmol/L", filter, "2026-10-09 11:20:29", entered).getDataField())
                .isEqualTo("5.7 mmol/L");
    }

    @ParameterizedTest(name = "result [{0}]")
    @ValueSource(strings = {"Positive\nSee comment", "Positive\r\nSee comment", "Positive\rSee comment"})
    @DisplayName("should file a multi-line result whole when the filter setting is blank, not just its first line (#6121)")
    void shouldFileTheWholeResult_whenABlankFilterMeetsALineBreak(String result) {
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T10:05:19");
        assertThat(fileResult(result, "", "2026-10-09 11:20:29", entered).getDataField())
                .isEqualTo(result);
    }

    @ParameterizedTest(name = "result [{0}]")
    @ValueSource(strings = {"Positive\nSee comment", "Positive\r\nSee comment", "Positive\rSee comment"})
    @DisplayName("should file a multi-line result whole when the filter setting is absent, as when it is blank (#6171)")
    void shouldFileTheWholeResult_whenAnAbsentFilterMeetsALineBreak(String result) {
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T10:05:19");
        Measurement absent = fileResult(result, null, "2026-10-09 11:20:29", entered);
        // fileResult checks that one filing persisted at most one measurement: start the count again for the second.
        clearInvocations(measurementDao);
        Measurement blank = fileResult(result, "", "2026-10-09 11:20:29", entered);
        assertThat(absent.getDataField()).isEqualTo(result);
        assertThat(absent.getDataField()).isEqualTo(blank.getDataField());
    }

    @Test
    void shouldFileTheWholeResult_whenTheFilterIsAbsentAndTheResultIsOneLine() {
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T10:05:19");
        assertThat(fileResult("5.7 mmol/L", null, "2026-10-09 11:20:29", entered).getDataField())
                .isEqualTo("5.7 mmol/L");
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

    @Test
    void shouldFileAsObservedNow_whenObservationTimeUnparseable() {
        LocalDateTime entered = LocalDateTime.parse("2026-10-13T10:05:19");
        Date before = new Date();

        Measurement measurement = populateMeasurement("not-a-date", entered);

        assertThat(measurement.getDateObserved()).isBetween(before, new Date(System.currentTimeMillis() + 1000));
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
        info.setFillerOrderNum(fillerOrderNumber);
        return info;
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
        var message = new io.github.carlos_emr.carlos.commn.model.Hl7TextMessage();
        message.setType("CLS");
        when(messages.find(20)).thenReturn(message);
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

        // A missing health number cannot establish that two reports belong to the same chart.
        selected.setHealthNumber("");
        assertThat(Hl7textResultsData.getMatchingLabsForPatientMatch("20").split(",")).containsOnly("20");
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
        var clsMessage = new io.github.carlos_emr.carlos.commn.model.Hl7TextMessage();
        clsMessage.setType("CLS");
        when(messages.find(20)).thenReturn(clsMessage);
        when(infos.findByLabIdViaMagic(any())).thenReturn(java.util.Collections.singletonList(
                new Object[]{infoOf(20, "F1"), infoOf(20, "F1")}));
        when(infos.findByFillerOrderNumber("F1")).thenReturn(java.util.List.of(infoOf(20, "F1")));

        // A CLS report is routed to the CLS reader after the stored message is read from SpringUtils.
        String chain = Hl7textResultsData.getMatchingLabs("20");
        // What this test is about: the chain is exactly the report 20, read from the registered DAOs.
        assertThat(new java.util.TreeSet<>(java.util.Arrays.asList(chain.split(",")))).containsExactly("20");
        // KNOWN ISSUE (existing behaviour, not fixed here): the same repeat as in the CLS case above.
        assertThat(chain).isEqualTo("20,20");
        verifyNoInteractions(staleInfo);
        verify(messages).find(20);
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
        var message = new io.github.carlos_emr.carlos.commn.model.Hl7TextMessage();
        message.setType("CLS");
        when(messages.find(20)).thenReturn(message);
        assertThat(Hl7textResultsData.getMatchingLabs("20", version -> false)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "0", "-3", " ", "2147483648"})
    @DisplayName("should file nothing, when the patient matched later is not a usable number")
    void shouldFileNothing_whenThePatientMatchedLaterIsNotUsable(String patient) {
        // A report with a result, so that an attempt to file it would reach the measurement's patient.
        Measurement filed = fileResult(MessageHandler.class, "6.1", ".*", "2026-03-10 12:00:00",
                LocalDateTime.parse("2026-03-10T14:00:00"),
                () -> Hl7textResultsData.populateCurrentVersionMeasurements("4616", patient));

        assertThat(filed).isNull();
        verify(measurementDao, never()).persist(any(Measurement.class));
        verifyNoInteractions(measurementDao, mockedBeans.get(MeasurementsDeletedDao.class),
                mockedBeans.get(MeasurementsExtDao.class));
    }

    @Test
    @DisplayName("should file for the trimmed patient number, when the patient matched later has spaces around it")
    void shouldFileForTheTrimmedPatient_whenThePatientMatchedLaterHasSurroundingSpaces() {
        Measurement filed;
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            // The re-match chooses among this patient's versions; the filing then resolves the chain again.
            versions.when(() -> Hl7textResultsData.getMatchingLabs(eq("4616"), any(IntPredicate.class))).thenReturn("4616");
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("4616");
            filed = fileResult(MessageHandler.class, "6.1", ".*", "2026-03-10 12:00:00",
                    LocalDateTime.parse("2026-03-10T14:00:00"),
                    () -> Hl7textResultsData.populateCurrentVersionMeasurements("4616", " 42 "));
        }

        assertThat(filed).isNotNull();
        assertThat(filed.getDemographicId()).isEqualTo(42);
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

    private static Date inDefaultTimeZone(LocalDateTime timestamp) {
        return Date.from(timestamp.atZone(ZoneId.systemDefault()).toInstant());
    }

    private Measurement populateMeasurement(String observationTimestamp, LocalDateTime entryTimestamp) {
        Measurement measurement = fileResult("6.1", ".*", observationTimestamp, entryTimestamp);
        assertThat(measurement).isNotNull();
        return measurement;
    }

    @ParameterizedTest
    @NullAndEmptySource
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
        Measurement unknownPatient = new Measurement();
        unknownPatient.setDataField("8.9");
        when(measurementDao.findByValue("lab_no", "1111")).thenReturn(List.of(otherPatients, unknownPatient));
        when(measurementDao.findByValue("lab_no", "2222")).thenReturn(java.util.List.of(samePatients));
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("1111,2222,4616");
            Measurement filed = fileResult("6.1", ".*", "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00"));
            assertThat(filed).isNotNull();
            assertThat(filed.getDemographicId()).isEqualTo(42);
        }

        verify(measurementDao).batchRemoveAtomically(
                org.mockito.ArgumentMatchers.argThat(removed -> removed.size() == 1 && removed.get(0) == samePatients));
    }

    @Test
    @DisplayName("should file this patient's final result when another patient's later report shares the accession")
    void shouldFileThisPatientsResult_whenAnotherPatientsLaterReportSharesTheAccession() {
        // #6142 review: the chain is resolved by accession alone. Another patient's report (5000, routed to
        // patient 4711) arrived later, so it would be chosen as the current version and this patient's
        // incoming report (4616, patient 42) would be skipped before anything was filed.
        accessionShared(5000);
        routedTo(5000, 4711);

        Measurement filed = fileResult("6.1", ".*", "2026-03-10 12:00:00", LocalDateTime.parse("2026-03-10T14:00:00"));

        assertThat(filed).isNotNull();
        assertThat(filed.getDemographicId()).isEqualTo(42);
        // The other patient's report is neither archived nor looked at.
        verify(measurementDao, org.mockito.Mockito.never()).findByValue("lab_no", "5000");
        // Only the chain a report is filed by leaves it out; the display chain still shows every version.
        assertThat(Hl7textResultsData.getMatchingLabs("4616")).isEqualTo("4616,5000");
    }

    @Test
    @DisplayName("should leave another patient's version out of the CLS chain a report is filed by, but not out of the display chain")
    void shouldLeaveAnotherPatientsVersionOut_whenResolvingAClsChainForFiling() {
        Hl7TextMessage cls = new Hl7TextMessage();
        cls.setType("CLS");
        when(((Hl7TextMessageDao) mockedBeans.get(Hl7TextMessageDao.class)).find(4616)).thenReturn(cls);
        accessionShared(5000, 1111);

        // The filing service's filter keeps this patient's reports (LabMeasurementFilingService.belongsToPatientChart);
        // here one that refuses 5000, another patient's report.
        assertThat(Hl7textResultsData.getMatchingLabs("4616", version -> version != 5000)).isEqualTo("1111,4616");
        assertThat(Hl7textResultsData.getMatchingLabs("4616")).isEqualTo("1111,4616,5000");
    }

    @Test
    @DisplayName("should keep a later version with no patient routing yet in the chain a patient match chooses from")
    void shouldKeepAnUnroutedLaterVersionInTheChain_whenChoosingTheCurrentVersion() {
        // Deliberate (#6142 review): only a version routed to a DIFFERENT patient is left out. A later version with
        // no routing yet stays, because it may be this patient's own newer delivery waiting for its match; filing
        // the older one now would put superseded values on the chart.
        routedTo(5001, 4711);

        IntPredicate chain = patientMatchChainFilter("4616", "42");

        assertThat(chain.test(4616)).as("the named report").isTrue();
        assertThat(chain.test(5000)).as("a version not matched to anyone yet").isTrue();
        assertThat(chain.test(5001)).as("another patient's version").isFalse();
    }

    @Test
    @DisplayName("should keep a version whose routing names no patient yet in the chain a patient match chooses from")
    void shouldKeepVersionsWithNoUsableOwner_inTheChain() {
        PatientLabRouting unassigned = new PatientLabRouting();
        unassigned.setDemographicNo(0);
        PatientLabRouting noPatient = new PatientLabRouting();
        noPatient.setDemographicNo(null);
        var routing = (PatientLabRoutingDao) mockedBeans.get(PatientLabRoutingDao.class);
        when(routing.findByLabNoAndLabType(5001, "HL7")).thenReturn(List.of(unassigned));
        when(routing.findByLabNoAndLabType(5002, "HL7")).thenReturn(List.of(noPatient));
        routedTo(5003, 42);

        IntPredicate chain = patientMatchChainFilter("4616", "42");

        assertThat(chain.test(5001)).as("routed to patient 0").isTrue();
        assertThat(chain.test(5002)).as("routed to no patient").isTrue();
        assertThat(chain.test(5003)).as("this patient's own version").isTrue();
    }

    /**
     * The filter a patient match ({@link Hl7textResultsData#populateCurrentVersionMeasurements}) resolves the chain with,
     * captured as it is passed; nothing is filed.
     */
    private static IntPredicate patientMatchChainFilter(String labNo, String patient) {
        var filter = new java.util.concurrent.atomic.AtomicReference<IntPredicate>();
        try (MockedStatic<Factory> factory = mockStatic(Factory.class);
                var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            factory.when(() -> Factory.getHandler(labNo)).thenReturn(mock(MessageHandler.class));
            versions.when(() -> Hl7textResultsData.getMatchingLabs(eq(labNo), any(IntPredicate.class))).thenAnswer(call -> {
                filter.set(call.getArgument(1));
                return labNo;
            });
            versions.when(() -> Hl7textResultsData.populateMeasurementsTable(
                    org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString())).thenAnswer(call -> null);

            Hl7textResultsData.populateCurrentVersionMeasurements(labNo, patient);

            versions.verify(() -> Hl7textResultsData.populateMeasurementsTable(labNo, patient));
        }
        assertThat(filter.get()).as("the chain filter a patient match uses").isNotNull();
        return filter.get();
    }

    /** Report 4616 and these other reports share one accession, dated within the window that joins versions. */
    private void accessionShared(int... others) {
        Hl7TextInfo incoming = reportInfo(4616);
        List<Object[]> pairs = new ArrayList<>();
        pairs.add(new Object[] {incoming, incoming});
        for (int other : others) {
            pairs.add(new Object[] {reportInfo(other), incoming});
        }
        when(((Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class)).findByLabIdViaMagic(4616)).thenReturn(pairs);
        // Reports that share the accession are locked with it, as the real chain lock does; the filing refuses a
        // resolved chain that reaches past the locked reports.
        var lockedIds = java.util.stream.IntStream.concat(java.util.stream.IntStream.of(1111, 2222, 4616, 9999),
                java.util.Arrays.stream(others)).toArray();
        when(((io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao.class)).lockByAccession("SYNTHETIC-CHAIN"))
                .thenReturn(java.util.Arrays.stream(lockedIds).mapToObj(Hl7textResultsDataUnitTest::reportInfo).toList());
    }

    private static Hl7TextInfo reportInfo(int labNo) {
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(labNo);
        info.setObrDate("2026-03-10 12:00:00");
        return info;
    }

    /**
     * Routes a report to a patient, as a match does: for the re-match's choice of version (the plain read) and
     * for the filing's own check under its locks (the locking read).
     */
    private void routedTo(int labNo, int patient) {
        var routings = (PatientLabRoutingDao) mockedBeans.get(PatientLabRoutingDao.class);
        when(routings.findByLabNoAndLabType(labNo, "HL7")).thenReturn(List.of(new PatientLabRouting(labNo, "HL7", patient)));
        when(routings.findByLabNoAndLabTypeForUpdate(labNo, "HL7"))
                .thenReturn(List.of(new PatientLabRouting(labNo, "HL7", patient)));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-7", "-42", "invalid", "abc", " ", "2147483648"})
    @DisplayName("should file nothing and archive nothing, when the patient number is not usable")
    void shouldFileNothing_whenThePatientNumberIsNotUsable(String demographicNo) {
        // The report has a result and another version is on file, so filing that went on would reach the
        // measurement's patient and archive values. A measurement needs a real patient: never 0, never a guess.
        accessionShared(2222);
        Measurement own = new Measurement();
        when(measurementDao.findByValue("lab_no", "4616")).thenReturn(List.of(own));

        Measurement filed = fileResult(MessageHandler.class, "6.1", ".*", "2026-03-10 12:00:00",
                LocalDateTime.parse("2026-03-10T14:00:00"),
                () -> Hl7textResultsData.populateMeasurementsTable("4616", demographicNo));

        assertThat(filed).isNull();
        verifyNoInteractions(measurementDao, mockedBeans.get(MeasurementsDeletedDao.class),
                mockedBeans.get(MeasurementsExtDao.class));
    }

    @Test
    @DisplayName("should file for the trimmed patient number, when it has spaces around it")
    void shouldFileForTheTrimmedPatient_whenTheNumberHasSurroundingSpaces() {
        Measurement filed = fileResult(MessageHandler.class, "6.1", ".*", "2026-03-10 12:00:00",
                LocalDateTime.parse("2026-03-10T14:00:00"),
                () -> Hl7textResultsData.populateMeasurementsTable("4616", " 42 "));

        assertThat(filed).isNotNull();
        assertThat(filed.getDemographicId()).isEqualTo(42);
    }

    @Test
    @DisplayName("should leave another version's measurement that names no patient alone when the matched patient is known")
    void shouldLeaveAnotherVersionsUnownedMeasurement_whenThePatientIsKnown() {
        // When another version has a value that names no patient, the filing
        // service (#6391) replaces an unowned value only when it is the report's own.
        Measurement unattributed = new Measurement();
        unattributed.setDataField("7.7");
        Measurement otherPatients = new Measurement();
        otherPatients.setDataField("5.1");
        otherPatients.setDemographicId(4711);
        when(measurementDao.findByValue("lab_no", "1111")).thenReturn(java.util.List.of(unattributed, otherPatients));
        // The report's own earlier row, which names no patient either, is the one that is replaced:
        // exactly it goes, so "nothing else removed" cannot pass by the archive doing nothing.
        Measurement ownEarlierRow = new Measurement();
        ownEarlierRow.setDataField("6.0");
        when(measurementDao.findByValue("lab_no", "4616")).thenReturn(java.util.List.of(ownEarlierRow));
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("4616")).thenReturn("1111,2222,4616");
            assertThat(fileResult(MessageHandler.class, "6.1", ".*", "2026-03-10 12:00:00",
                    LocalDateTime.parse("2026-03-10T14:00:00"),
                    () -> Hl7textResultsData.populateMeasurementsTable("4616", "42"))).isNotNull();
        }

        verify(measurementDao).batchRemoveAtomically(org.mockito.ArgumentMatchers.argThat(
                removed -> removed.size() == 1 && removed.get(0) == ownEarlierRow));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"", "   ", "abc", "0", "-7", "4.2"})
    void shouldHaveNoPatientNumberToCompare_whenTheMatchedPatientIsNotAPositiveWholeNumber(String patientNumber) {
        assertThat((Integer) ReflectionTestUtils.invokeMethod(Hl7textResultsData.class, "patientNumber", patientNumber))
                .isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"42", " 42 "})
    void shouldReadThePatientNumber_withoutSurroundingSpaces(String patientNumber) {
        assertThat((Integer) ReflectionTestUtils.invokeMethod(Hl7textResultsData.class, "patientNumber", patientNumber))
                .isEqualTo(42);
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
        when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", Hl7textResultsData.NO_FILTER)).thenReturn(".*");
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
        assertThatThrownBy(() -> Hl7textResultsData.ontarioReportIdentity("A"))
                .isInstanceOf(IllegalStateException.class);
    }

    private static String ontarioIdentity(String message) {
        return Hl7textResultsData.ontarioReportIdentity(
                java.util.Base64.getEncoder().encodeToString(message.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("should file the newest delivery when a patient match names the last version of the display order")
    void shouldFileTheNewestDelivery_whenAPatientMatchNamesAnotherVersion() {
        // The display order ends with the original (2222: five final results); the correction (4616) is current.
        Measurement filed;
        try (var versions = mockStatic(Hl7textResultsData.class, CALLS_REAL_METHODS)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs(eq("2222"), any(IntPredicate.class))).thenReturn("4616,2222");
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

    @ParameterizedTest
    @ValueSource(strings = {"0", "-7", "invalid"})
    void shouldKeepAnotherPatientsLaterLabUntouched_whenTheLateMatchHasNoUsablePatient(String patient) {
        accessionShared(5000);
        routedTo(5000, 4711);

        Measurement filed = fileResult(MessageHandler.class, "6.1", ".*", "2026-03-10 12:00:00",
                LocalDateTime.parse("2026-03-10T14:00:00"),
                () -> Hl7textResultsData.populateCurrentVersionMeasurements("4616", patient));

        // With a result to file, an unusable patient still changes nothing: neither lab's measurements are
        // archived or replaced, and nothing is filed under patient 0.
        assertThat(filed).isNull();
        verifyNoInteractions(measurementDao, mockedBeans.get(MeasurementsDeletedDao.class),
                mockedBeans.get(MeasurementsExtDao.class));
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
            when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", Hl7textResultsData.NO_FILTER)).thenReturn("i");
            assertThat(value.invoke(null, "İ", null)).isNull();
            when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", Hl7textResultsData.NO_FILTER)).thenReturn(".*");
            for (String missing : new String[]{null, "", "DNR", "<br />"}) assertThat(value.invoke(null, missing, null)).isNull();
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

    /** The HL7_LAB_FILE_TEXT_RESULTS value a test sets before filing; {@code null} leaves the property unset. */
    private String textResultsSwitch;

    /**
     * Files one A1C result through {@link Hl7textResultsData#populateMeasurementsTable} with the given
     * {@code HL7_LAB_MEASUREMENT_FILTER}, and returns the measurement it persisted, or {@code null} when it
     * persisted none.
     */
    private Measurement fileResult(String result, String filter, String observationTimestamp,
            LocalDateTime entryTimestamp) {
        return fileResult(MessageHandler.class, result, filter, observationTimestamp, entryTimestamp);
    }

    private Measurement fileResult(String result, String filter, String observationTimestamp,
            LocalDateTime entryTimestamp, String status) {
        return fileResult(MessageHandler.class, result, filter, observationTimestamp, entryTimestamp, status,
                () -> Hl7textResultsData.populateMeasurementsTable("4616", "42"));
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
        return fileResult(source, result, filter, observationTimestamp, entryTimestamp, null, filing);
    }

    private Measurement fileResult(Class<? extends MessageHandler> source, String result, String filter,
            String observationTimestamp, LocalDateTime entryTimestamp, String status, Runnable filing) {
        MessageHandler handler = mock(source);
        when(handler.getOBXResultStatus(0, 0)).thenReturn(status);
        when(handler.getOBRCount()).thenReturn(1);
        when(handler.getOBXCount(0)).thenReturn(1);
        when(handler.getOBXResult(0, 0)).thenReturn(result);
        when(handler.getOBXName(0, 0)).thenReturn("Hemoglobin A1C");
        when(handler.getOBXIdentifier(0, 0)).thenReturn("3767");
        when(handler.getOBXReferenceRange(0, 0)).thenReturn("");
        when(handler.isTestResultBlocked(0, 0)).thenReturn(blockedResult);
        when(handler.getTimeStamp(0, 0)).thenReturn(observationTimestamp);

        CarlosProperties properties = mock(CarlosProperties.class);
        if (filter == null) {
            // The setting is absent: the property store answers with the default it was given.
            when(properties.getProperty(eq("HL7_LAB_MEASUREMENT_FILTER"), anyString()))
                    .thenAnswer(invocation -> invocation.getArgument(1));
        } else {
            when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", Hl7textResultsData.NO_FILTER)).thenReturn(filter);
        }
        when(properties.getProperty("MAP_BY_IDENTIFIER_AND_NAME", "false")).thenReturn("false");
        if (textResultsSwitch != null) {
            when(properties.getProperty("HL7_LAB_FILE_TEXT_RESULTS", "")).thenReturn(textResultsSwitch);
        }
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
                // A signed qualitative result keeps its sign, as it did before (#4613 review).
                "+ve          | +",
                "-ve          | -",
                // A listed word is filed when it is the whole result (#6121).
                "No           | No",
                "N            | N",
                "A            | A",
                "AB           | AB",
                "Yes          | Yes",
                "No growth    | No growth",
                "Non-reactive | Non-reactive",
                "Test not performed | Test not performed",
                "lrg++        | lrg++",
                // A date that is the whole result is still filed (#6121); "2026 10 09" only through a date
                // alternative, which the number alternative cannot file whole.
                "2026/11/01   | 2026/11/01",
                "2026 10 09   | 2026 10 09",
                "2026.10.09   | 2026.10.09",
                "12.05.2026   | 12.05.2026",
                "2026-1-9     | 2026-1-9",
                // The skip looks at the shape, not the calendar: a bare date-shaped run that is not a real date is
                // filed whole, like any run of digits and separators (with text after it, see below, it is skipped).
                "2026-13-40   | 2026-13-40",
                "2026-02-30   | 2026-02-30",
                // Ordinary numbers keep the leading-number rule (#6121 skips only a leading date), also when a
                // date or another number follows: a date form uses the same separator twice.
                "6.5 2026-10-09 | 6.5",
                "5.2 2026/10/09 repeat | 5.2",
                "2.5 1500 mL  | 2.5",
                "1.1 1000 IU  | 1.1",
                "4.5 2026 ref | 4.5",
                "10/10 1000 x | 10/10",
                "1000 1.5 x   | 1000",
                "5.6 mmol/L   | 5.6",
                "120/80 mmHg  | 120/80",
                "1.5-2.0      | 1.5-2.0",
                "100,000      | 100,000",
                "3.14159      | 3.14159",
                "1:1280       | 1:1280"})
        void shouldFileValueTheLabSent_whenShippedFilterMatchesResult(String result, String expected) throws IOException {
            Measurement measurement = fileResult(result, shippedFilter(), OBSERVED, ENTERED);

            assertThat(measurement).as("a measurement is filed for %s", result).isNotNull();
            assertThat(measurement.getDataField()).isEqualTo(expected);
        }

        @ParameterizedTest(name = "[{0}] is not filed")
        @CsvSource(delimiter = '|', value = {"see report", "Comment to follow", "(see below)", "Pending"})
        void shouldNotFileMeasurement_whenShippedFilterRejectsResult(String result) throws IOException {
            assertThat(fileResult(result, shippedFilter(), OBSERVED, ENTERED)).isNull();
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        /**
         * A listed word or a date counts only as the whole result (#6121). Matched at the start of a longer result, a
         * word filed an answer the lab did not give: "No organisms seen" as "No", "N/A" as "N", blood group
         * "A positive" as "A". Matched anywhere, a date filed the date instead of the lab's answer:
         * "Negative 2026-10-09" as "2026-10-09". A result that starts with a date and goes on ("2026-10-09 repeat") is
         * not a date either.
         */
        @ParameterizedTest(name = "[{0}] is not filed")
        @CsvSource(delimiter = '|', value = {"No organisms seen", "N/A", "A positive", "Negative for malignancy",
                "Positive for E. coli", "Normal flora", "Moderate growth", "No growth after 48 hours", "Yes - see report",
                "Negative 2026-10-09", "Collected 2026-10-09", "Positive (2026-10-09)", "Positive, repeat 2026/11/01",
                // A result that starts with a date and goes on is not a date (#6121).
                "2026-10-09 repeat", "12/05/2026 see note", "2026 10 09 repeat", "2026-10-09T10:30", "01/02/2026 (approx)",
                "2026/10/09 x", "9.5.2026 x", "12.05.2026 x", "9 5 2026 x",
                // The shape decides, not the calendar: an out-of-range date with more text after it is skipped too.
                "2026-13-40 repeat", "2026-02-30 repeat",
                // Nor is a date with spaces or a month name filed as its first part when no date alternative takes it.
                "10 12 2026", "9 5 2026", "2026 10 9", "09-Oct-2026", "09-Oct-2026 x", "9 October 2026"})
        void shouldNotFilePartOfTheResult_whenAWordOrDateIsNotTheWholeResult(String result) throws IOException {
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

    /** The extension rows the last filing wrote. */
    @SuppressWarnings("unchecked")
    private List<MeasurementsExt> filedExtensions() {
        ArgumentCaptor<List<MeasurementsExt>> rows = ArgumentCaptor.forClass(List.class);
        verify((MeasurementsExtDao) mockedBeans.get(MeasurementsExtDao.class)).batchPersistAtomically(rows.capture(), anyInt());
        return rows.getValue();
    }

    private static boolean isTextMarker(MeasurementsExt row) {
        return MeasurementsExt.VALUE_TYPE_KEY.equals(row.getKeyVal()) && MeasurementsExt.TEXT_VALUE_TYPE.equals(row.getVal());
    }

    /**
     * #6122: a final or corrected result the filter does not match ({@code Not detected}, {@code Resistant}) was not
     * filed, so the cumulative grid and the value history showed nothing for it. It is now filed whole, marked as text.
     */
    @Nested
    @DisplayName("a final result the shipped filter does not match")
    class FinalTextResults {

        private static final LocalDateTime ENTERED = LocalDateTime.parse("2026-10-13T10:05:19");
        private static final String OBSERVED = "2026-10-09 11:20:29";

        @ParameterizedTest(name = "[{0}] with status {1} is filed as text [{2}]")
        @CsvSource(delimiter = '|', value = {
                "Culture pending           | F | Culture pending",
                "Not detected              | C | Not detected",
                "Resistant                 | F | Resistant",
                "No organisms seen         | F | No organisms seen",
                "Negative for influenza    | C | Negative for influenza",
                "A positive                | F | A positive",
                "N/A                       | F | N/A",
                "Collected 2026-10-09      | C | Collected 2026-10-09",
                // Labs send the code in lower case, and many handlers report a word (#6122 review).
                "Culture pending           | f | Culture pending",
                "Not detected              | c | Not detected",
                "Culture pending           | Final | Culture pending",
                "Not detected              | Corrected | Not detected",
                "Not detected              | Edited | Not detected",
                "' Detected '              | F | Detected",
                "Detected<br />see comment | F | Detected see comment",
                "Detected <BR> see comment | F | Detected see comment"})
        void shouldFileWholeTextAndMarkIt_whenAFinalResultIsNotMatched(String result, String status, String expected)
                throws IOException {
            Measurement measurement = fileResult(result, shippedFilter(), OBSERVED, ENTERED, status);

            assertThat(measurement).isNotNull();
            assertThat(measurement.getDataField()).isEqualTo(expected);
            assertThat(filedExtensions()).filteredOn(Hl7textResultsDataUnitTest::isTextMarker).hasSize(1);
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {"Pending | F", "PENDING | C", "' Pending ' | Final", "Pending<br /> | Corrected"})
        void shouldKeepFinalPendingOnlyInTheReport_evenWithACustomMatchingFilter(String value, String status) {
            assertThat(fileResult(value, ".*", OBSERVED, ENTERED, status)).isNull();
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @Test
        void shouldKeepTheExistingMatchedPreliminaryFilingRule() {
            assertThat(fileResult("Pending", "pending", OBSERVED, ENTERED, "P").getDataField()).isEqualTo("Pending");
        }

        // A status padded with spaces is not final: only the exact token counts, as in CML's handler
        // and the CDS import (ObxResultStatusUnitTest), so its result stays unfiled as before #6122.
        @ParameterizedTest(name = "status [{0}] leaves the unmatched word unfiled")
        @ValueSource(strings = {"P", "I", "X", "D", "U", "Preliminary", "Pending", "Partial", "Changed to Final", "",
                " F ", "F ", " c", "Final "})
        void shouldLeaveTheResultUnfiled_whenItIsNotFinal(String status) throws IOException {
            assertThat(fileResult("Culture pending", shippedFilter(), OBSERVED, ENTERED, status)).isNull();
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {"FAKE-ZERO-WIDTH | ^", "FAKE-ZERO-WIDTH | [0-9]*", "<br /> | ''"})
        void shouldWarnWithoutFilingAnEmptyMeasurement_whenAFilterMatchesNoCharacters(String result, String filter) {
            textResultsSwitch = "true";
            try (var logs = LogCapture.forLogger(Hl7textResultsData.class)) {
                assertThat(fileResult(result, filter, OBSERVED, ENTERED, "F")).isNull();
                assertThat(logs.messages()).anyMatch(message -> message.contains("Empty lab result filter match"));
                assertThat(logs.messages()).noneMatch(message -> message.contains("FAKE-ZERO-WIDTH"));
            }
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @ParameterizedTest
        @org.junit.jupiter.params.provider.NullSource
        @ValueSource(strings = {"", " ", "unexpected", "ye\u017F", "false", "off", "NO"})
        void shouldRespectClinicExclusions_whenTextFilingIsNotExplicitlyEnabled(String setting) {
            textResultsSwitch = setting;
            assertThat(fileResult("No organisms seen", "^[0-9.]+$", OBSERVED, ENTERED, "F")).isNull();
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @ParameterizedTest
        @ValueSource(strings = {"true", " YES ", "On"})
        void shouldFileUnmatchedTextWithCustomFilter_whenClinicEnablesIt(String setting) {
            textResultsSwitch = setting;
            Measurement result = fileResult("No organisms seen", "^[0-9.]+$", OBSERVED, ENTERED, "C");
            assertThat(result.getDataField()).isEqualTo("No organisms seen");
            assertThat(filedExtensions()).filteredOn(Hl7textResultsDataUnitTest::isTextMarker).hasSize(1);
        }

        @ParameterizedTest(name = "switch [{0}] still files a final word the filter does not match")
        @ValueSource(strings = {"true", "TRUE", "yes", "on", "", "  ", "banana", "fal\u017Fe"})
        void shouldFileTheWordAsText_whenTheSwitchIsOnOrNotUnderstood(String value) throws IOException {
            textResultsSwitch = value;

            Measurement measurement = fileResult("Culture pending", shippedFilter(), OBSERVED, ENTERED, "F");

            assertThat(measurement).isNotNull();
            assertThat(measurement.getDataField()).isEqualTo("Culture pending");
            assertThat(filedExtensions()).filteredOn(Hl7textResultsDataUnitTest::isTextMarker).hasSize(1);
        }

        @ParameterizedTest(name = "switch [{0}] files no word result")
        @ValueSource(strings = {"false", "FALSE", "no", "off", " false "})
        void shouldFileNoWordResult_whenTheSwitchIsOff(String value) throws IOException {
            textResultsSwitch = value;

            try (LogCapture log = LogCapture.forLogger(Hl7textResultsData.class)) {
                assertThat(fileResult("FAKE-WORD-RESULT", shippedFilter(), OBSERVED, ENTERED, "F")).isNull();
                // Nothing is logged about a result at all, let alone its text.
                assertThat(log.messages()).noneSatisfy(message -> assertThat(message).contains("FAKE-WORD-RESULT"));
            }
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @Test
        void shouldFileTheMatchedValue_whenTheFilterMatchesAndTheSwitchIsOff() throws IOException {
            textResultsSwitch = "false";

            Measurement measurement = fileResult("Negative", ".*", OBSERVED, ENTERED, "F");

            assertThat(measurement.getDataField()).isEqualTo("Negative");
            assertThat(filedExtensions()).noneMatch(Hl7textResultsDataUnitTest::isTextMarker);
        }

        @ParameterizedTest(name = "switch [{0}] still files a word the filter matches")
        @ValueSource(strings = {"true", "false"})
        void shouldFileAWordTheFilterMatches_whateverTheSwitchSays(String value) throws IOException {
            textResultsSwitch = value;

            Measurement measurement = fileResult("Culture pending", "culture pending", OBSERVED, ENTERED, "F");

            assertThat(measurement).isNotNull();
            assertThat(measurement.getDataField()).isEqualTo("Culture pending");
            assertThat(filedExtensions()).noneMatch(Hl7textResultsDataUnitTest::isTextMarker);
        }

        @Test
        void shouldFileTheMatchedValueWithoutTheMarker_whenTheFilterMatches() throws IOException {
            Measurement measurement = fileResult("Negative", shippedFilter(), OBSERVED, ENTERED, "F");

            assertThat(measurement.getDataField()).isEqualTo("Negative");
            assertThat(filedExtensions()).noneMatch(Hl7textResultsDataUnitTest::isTextMarker)
                    .anyMatch(row -> "olis_status".equals(row.getKeyVal()) && "F".equals(row.getVal()));
        }

        @Test
        void shouldFileWholeText_whenItFillsTheDataField() throws IOException {
            // 255 characters, 247 of them outside the Basic Multilingual Plane: the column counts characters.
            String longest = "Pending " + "\uD835\uDC00".repeat(Measurement.DATA_FIELD_MAX_LENGTH - 8);

            Measurement measurement = fileResult(longest, shippedFilter(), OBSERVED, ENTERED, "F");

            assertThat(measurement.getDataField()).isEqualTo(longest);
        }

        @Test
        void shouldLeaveTextUnfiled_whenOneCharacterLongerThanTheDataField() throws IOException {
            // 256 characters, 248 of them outside the Basic Multilingual Plane: one more than the column holds.
            String tooLong = "Pending " + "\uD835\uDC00".repeat(Measurement.DATA_FIELD_MAX_LENGTH - 7);

            assertThat(tooLong.codePointCount(0, tooLong.length())).isEqualTo(Measurement.DATA_FIELD_MAX_LENGTH + 1);
            assertThat(fileResult(tooLong, shippedFilter(), OBSERVED, ENTERED, "F")).isNull();
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @Test
        void shouldLeaveAFilterMatchUnfiled_whenItIsTooLongEvenThoughItsTextWouldFit() {
            // #6142 review: the filter matches the whole 317-character result, too long for a measurement. The text
            // form ("Pending see report") would fit, but only a result the filter does not match is filed as text.
            String padded = "Pending" + " ".repeat(300) + "<br />see report";

            assertThat(fileResult(padded, ".*", OBSERVED, ENTERED, "F")).isNull();
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @Test
        void shouldLeaveAFilterMatchUnfiled_whenItWouldSplitAUnicodeCaseMapping() {
            // The filter "i" matches half of the lowercase form of U+0130; the match is refused, and the result is
            // not filed as text instead.
            assertThat(fileResult("İ", "i", OBSERVED, ENTERED, "F")).isNull();
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @Test
        void shouldLeaveTextUnfiledWithoutLoggingIt_whenLongerThanTheDataField() throws IOException {
            String tooLong = "FAKE-TEXT-" + "x".repeat(Measurement.DATA_FIELD_MAX_LENGTH);

            try (LogCapture log = LogCapture.forLogger(Hl7textResultsData.class)) {
                assertThat(fileResult(tooLong, shippedFilter(), OBSERVED, ENTERED, "F")).isNull();
                // The warning says why and where, and never carries the result itself.
                assertThat(log.messages()).anySatisfy(message -> assertThat(message)
                        .contains("longer than a measurement holds", "lab 4616", "OBX 0-0")
                        .doesNotContain("FAKE-TEXT"));
            }
            verify(measurementDao, never()).persist(any(Measurement.class));
        }

        @Test
        void shouldLeaveTooLongTextUnfiledWithoutLogging_whenNoPlaceIsGiven() {
            String tooLong = "FAKE-TEXT-" + "x".repeat(Measurement.DATA_FIELD_MAX_LENGTH);

            try (LogCapture log = LogCapture.forLogger(Hl7textResultsData.class)) {
                assertThat(Hl7textResultsData.textResultValue(tooLong, "F", null)).isNull();
                assertThat(log.messages()).isEmpty();
            }
        }

        @Test
        void shouldNormalizeOnlyBreakMarkers_withTheirSurroundingWhitespace() {
            for (var example : Map.of(
                    "  Pending \t<br /> \n see report  ", "Pending see report",
                    "Pending<br><BR/>see report", "Pending  see report",
                    "Pending\u00a0<br>\u00a0see report", "Pending\u00a0 \u00a0see report",
                    "Pending<br  />see report", "Pending<br  />see report",
                    "Pending\u0007<br>see report", "Pending\u0007 see report",
                    "Pending \t see report", "Pending \t see report").entrySet()) {
                assertThat(Hl7textResultsData.textResultValue(example.getKey(), "F", null))
                        .isEqualTo(example.getValue());
            }
        }

        @Test
        void shouldBoundNormalizationTime_whenAnOversizedResultHasLongWhitespaceRuns() {
            String whitespace = " ".repeat(100_000);
            org.junit.jupiter.api.Assertions.assertTimeout(Duration.ofSeconds(5), () -> {
                assertThat(Hl7textResultsData.textResultValue("Pending" + whitespace + "see report", "F", null))
                        .isNull();
                assertThat(Hl7textResultsData.textResultValue("Pending" + whitespace + "<br not-a-tag>", "F", null))
                        .isNull();
                assertThat(Hl7textResultsData.textResultValue("Pending" + whitespace + "<BR/>" + whitespace + "see report", "F", null))
                        .isEqualTo("Pending see report");
            });
        }

        @Test
        void shouldReadTheStatusAndText_whenCalledDirectly() {
            assertThat(Hl7textResultsData.textResultValue("Pending", "F", null)).isNull();
            assertThat(Hl7textResultsData.textResultValue("Pending", "C", null)).isNull();
            assertThat(Hl7textResultsData.textResultValue("Pending", "Final", null)).isNull();
            assertThat(Hl7textResultsData.textResultValue("Pending", "P", null)).isNull();
            assertThat(Hl7textResultsData.textResultValue("Pending", null, null)).isNull();
            for (String empty : new String[]{null, "", "   ", "<br />", "DNR"}) {
                assertThat(Hl7textResultsData.textResultValue(empty, "F", null)).isNull();
            }
        }
    }

    /**
     * #6122 review: the unit tests above give the filing the status a mock returns. These run real messages
     * through the real handlers, which report the status in their own words: CML and CLS say {@code Final},
     * CLS says {@code Corrected} and MDS says {@code Edited} for a correction. The CML message comes from the
     * Create Lab form's generator, the issue's own repro.
     */
    @Nested
    @DisplayName("a final word result, through the real lab handlers")
    class ThroughTheLabHandlers {

        private static final String TIME = "20261009112029";

        @ParameterizedTest(name = "Create Lab (CML) status [{0}] is reported as [{1}]; word filed: {2}")
        @CsvSource({"F,Final,true", "f,Final,true", "C,C,true", "c,c,true", "'',Final,true",
                "I,Pending,false", "P,P,false", "X,X,false"})
        void shouldFileTheWordResult_whenTheCreateLabReportIsFinal(String stat, String reported, boolean filed)
                throws Exception {
            io.github.carlos_emr.carlos.commn.model.LabTest test = new io.github.carlos_emr.carlos.commn.model.LabTest();
            test.setDate(inDefaultTimeZone(LocalDateTime.parse("2026-10-09T11:20:29")));
            test.setCodeType("ST");
            test.setCode("3767");
            test.setName("Hemoglobin A1C");
            test.setDescription("FAKE A1C");
            test.setCodeValue("Culture pending");
            test.setStat(stat);
            io.github.carlos_emr.carlos.commn.model.Lab lab = new io.github.carlos_emr.carlos.commn.model.Lab();
            lab.setLastName("FAKE-Workflow");
            lab.setFirstName("Synthetic");
            lab.setAccession("FAKE-CML-1");
            lab.setLabReqDate(test.getDate());
            lab.setTests(List.of(test));
            io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler handler =
                    new io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler();
            handler.init(io.github.carlos_emr.carlos.lab.ca.all.util.CMLLabHL7Generator.generate(lab));

            assertThat(handler.getOBXResultStatus(0, 0)).isEqualTo(reported);
            // The report's own final count and the filing use one rule.
            assertThat(handler.getOBXFinalResultCount()).isEqualTo(filed ? 1 : 0);
            expectFiled(fileThrough(handler), filed);
        }

        @ParameterizedTest(name = "CLS status [{0}] is reported as [{1}]; word filed: {2}")
        @CsvSource({"F,Final,true", "C,Corrected,true", "c,Corrected,true", "P,Preliminary,false", "I,I,false"})
        void shouldFileTheWordResult_whenTheClsHandlerSaysFinalOrCorrected(String status, String reported,
                boolean filed) throws Exception {
            io.github.carlos_emr.carlos.lab.ca.all.parsers.CLSHandler handler =
                    new io.github.carlos_emr.carlos.lab.ca.all.parsers.CLSHandler();
            handler.init(message("CLS", status));

            assertThat(handler.getOBXResultStatus(0, 0)).isEqualTo(reported);
            expectFiled(fileThrough(handler), filed);
        }

        @ParameterizedTest(name = "MDS status [{0}] is reported as [{1}]; word filed: {2}")
        @CsvSource({"F,Final,true", "f,Final,true", "C,Edited,true", "U,Changed to Final,false",
                "P,Preliminary,false", "I,Pending,false"})
        void shouldFileTheWordResult_whenTheMdsHandlerSaysFinalOrEdited(String status, String reported,
                boolean filed) throws Exception {
            io.github.carlos_emr.carlos.lab.ca.all.parsers.MDSHandler handler =
                    new io.github.carlos_emr.carlos.lab.ca.all.parsers.MDSHandler();
            handler.init(message("MDS", status));

            assertThat(handler.getOBXResultStatus(0, 0)).isEqualTo(reported);
            expectFiled(fileThrough(handler), filed);
        }

        /** A one-result FAKE report: A1C code 3767, result {@code Culture pending}, the given OBX-11 status. */
        private String message(String sender, String status) {
            String[] obr = new String[26], obx = new String[15];
            java.util.Arrays.fill(obr, "");
            java.util.Arrays.fill(obx, "");
            obr[0] = "OBR"; obr[1] = "1"; obr[2] = "FAKE-" + sender; obr[4] = "A1C^FAKE PANEL";
            obr[7] = TIME; obr[14] = TIME; obr[20] = "FAKE-ACC"; obr[25] = "F";
            obx[0] = "OBX"; obx[1] = "1"; obx[2] = "ST"; obx[3] = "3767^Hemoglobin A1C^FAKE A1C";
            obx[5] = "Culture pending"; obx[11] = status; obx[14] = TIME;
            String end = "\r";
            return "MSH|^~\\&|" + sender + "|FAKE-LAB|CARLOS|CLINIC|" + TIME + "||ORU^R01|FAKE-1-2-3|P|2.3" + end
                    + "PID|1||FAKE-HIN||FAKE-Workflow^Synthetic||19800102|F" + end
                    + "ORC|RE|FAKE-" + sender + end
                    + String.join("|", obr) + end + String.join("|", obx) + end;
        }

        private void expectFiled(Measurement measurement, boolean filed) {
            if (!filed) {
                assertThat(measurement).isNull();
                verify(measurementDao, never()).persist(any(Measurement.class));
                return;
            }
            assertThat(measurement).isNotNull();
            assertThat(measurement.getDataField()).isEqualTo("Culture pending");
            assertThat(filedExtensions()).filteredOn(Hl7textResultsDataUnitTest::isTextMarker).hasSize(1);
        }

        private Measurement fileThrough(MessageHandler handler) throws IOException {
            CarlosProperties properties = mock(CarlosProperties.class);
            when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", Hl7textResultsData.NO_FILTER)).thenReturn(shippedFilter());
            when(properties.getProperty("MAP_BY_IDENTIFIER_AND_NAME", "false")).thenReturn("false");
            try (MockedStatic<Factory> factory = mockStatic(Factory.class);
                 MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
                factory.when(() -> Factory.getHandler("4616")).thenReturn(handler);
                configuration.when(CarlosProperties::getInstance).thenReturn(properties);
                Hl7textResultsData.populateMeasurementsTable("4616", "42");
            }
            ArgumentCaptor<Measurement> measurement = ArgumentCaptor.forClass(Measurement.class);
            verify(measurementDao, atMost(1)).persist(measurement.capture());
            return measurement.getAllValues().isEmpty() ? null : measurement.getValue();
        }
    }

    private List<FiledMeasurementDto> filedWithMappingByName(String type, String identifier, String name) {
        return filedWithMappingByName(mock(MessageHandler.class), type, identifier, name);
    }

    private List<FiledMeasurementDto> filedWithMappingByName(MessageHandler report, String type,
            String identifier, String name) {
        when(report.getMsgType()).thenReturn(type);
        when(report.getOBRCount()).thenReturn(1);
        when(report.getOBXCount(0)).thenReturn(1);
        when(report.getOBXResult(0, 0)).thenReturn("4.3");
        when(report.getOBXIdentifier(0, 0)).thenReturn(identifier);
        when(report.getOBXName(0, 0)).thenReturn(name);
        when(report.getOBXResultStatus(0, 0)).thenReturn("F");
        when(report.getOBXReferenceRange(0, 0)).thenReturn("");
        when(report.getTimeStamp(0, 0)).thenReturn("2026-03-10 07:00:00");
        var properties = mock(CarlosProperties.class);
        // On this branch filing also reads the measurement filter: answer with its default, file everything.
        when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", Hl7textResultsData.NO_FILTER)).thenReturn(".*");
        when(properties.getProperty("MAP_BY_IDENTIFIER_AND_NAME", "false")).thenReturn("true");
        try (var configuration = mockStatic(CarlosProperties.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            return Hl7textResultsData.buildFiledMeasurements(report, "4616", 42);
        }
    }

    @Test
    void shouldLookUpTheOntarioFlowsheetByCodeAndName_whenMappingByIdentifierAndName() {
        var mappings = (MeasurementMapDao) mockedBeans.get(MeasurementMapDao.class);

        assertThat(filedWithMappingByName("ExcellerisON", "GLU", "Glucose")).hasSize(1);
        verify(mappings).findOntarioFlowsheet("GLU", "Glucose", false);
        verify(mappings, never()).findMeasurements(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldFileTheOntarioFlowsheetMapping_usingTheReportsSharedLoincPermission(boolean allowShared) {
        var report = mock(ExcellerisOntarioHandler.class);
        when(report.permitsSharedLoinc(0, 0)).thenReturn(allowShared);
        var mappings = (MeasurementMapDao) mockedBeans.get(MeasurementMapDao.class);
        String type = allowShared ? "QSH" : "QON";
        String instruction = allowShared ? "FAKE shared instruction" : "FAKE Ontario instruction";
        when(mappings.findOntarioFlowsheet("2345-7", "Glucose", allowShared))
                .thenReturn(Collections.singletonList(new Object[]{type, instruction}));

        assertThat(filedWithMappingByName(report, "ExcellerisON", "2345-7", "Glucose"))
                .singleElement().satisfies(filed -> {
                    assertThat(filed.measurement().getType()).isEqualTo(type);
                    assertThat(filed.measurement().getMeasuringInstruction()).isEqualTo(instruction);
                    assertThat(filed.measurement().getDataField()).isEqualTo("4.3");
                });
        verify(mappings).findOntarioFlowsheet("2345-7", "Glucose", allowShared);
        verify(mappings, never()).findMeasurements(any(), any(), any());
    }

    @Test
    void shouldLookUpTheFlowsheetMappingByCodeAndName_whenMappingByIdentifierAndName() {
        var mappings = (MeasurementMapDao) mockedBeans.get(MeasurementMapDao.class);

        assertThat(filedWithMappingByName("CML", "GLU", "Glucose")).hasSize(1);
        verify(mappings).findMeasurements("FLOWSHEET", "GLU", "Glucose");
        verify(mappings, never()).findOntarioFlowsheet(any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ExcellerisON", "CML"})
    void shouldFileANamedResultWithoutAMappingLookup_whenItHasNoCode(String type) {
        // A result with a name but no observation code has nothing to map by: it is filed untyped, unlooked-up.
        var mappings = (MeasurementMapDao) mockedBeans.get(MeasurementMapDao.class);

        assertThat(filedWithMappingByName(type, "  ", "Glucose")).hasSize(1);
        verifyNoInteractions(mappings);
    }

    @Test
    @DisplayName("should not look up filler order siblings when the one CLS match is not the selected report's own row")
    void shouldSkipTheFillerLookup_whenTheOneClsMatchIsAnotherReport() {
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        // singletonList: List.of(oneArray) would spread the array into the list's elements.
        when(infos.findByLabIdViaMagic(20)).thenReturn(Collections.singletonList(
                new Object[]{infoOf(30, "GTT-1"), infoOf(20, "GTT-1")}));

        assertThat(Hl7textResultsData.getMatchingLabs_CLS("20")).isEqualTo("30");
        verify(infos, never()).findByFillerOrderNumber(any());
    }

    private static io.github.carlos_emr.carlos.commn.model.Hl7TextInfo ontarioReport(int labNumber, String facility,
            String healthNumber, String obrDate) {
        var info = infoOf(labNumber, null);
        info.setSendingFacility(facility);
        info.setHealthNumber(healthNumber);
        info.setObrDate(obrDate);
        return info;
    }

    private void routeOntarioReport(int labNumber, Integer... patients) {
        var routings = (PatientLabRoutingDao) mockedBeans.get(PatientLabRoutingDao.class);
        when(routings.findByLabNoAndLabType(labNumber, PatientLabRoutingDao.HL7)).thenReturn(
                java.util.Arrays.stream(patients).map(patient -> new PatientLabRouting(labNumber, "HL7", patient)).toList());
    }

    private String ontarioChainOf(int selectedLab, java.util.function.IntPredicate includeReport,
            io.github.carlos_emr.carlos.commn.model.Hl7TextInfo selected,
            io.github.carlos_emr.carlos.commn.model.Hl7TextInfo... candidates) {
        var messages = (io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        var message = new io.github.carlos_emr.carlos.commn.model.Hl7TextMessage();
        message.setType("ExcellerisON");
        when(messages.find(selectedLab)).thenReturn(message);
        var infos = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class);
        when(infos.findByLabIdViaMagic(selectedLab)).thenReturn(java.util.Arrays.stream(candidates)
                .map(candidate -> new Object[]{candidate, selected}).toList());
        return Hl7textResultsData.getMatchingLabs(String.valueOf(selectedLab), includeReport);
    }

    @Test
    @DisplayName("should chain an Ontario report only with the same lab's reports for the same patient")
    void shouldChainOnlyTheSameLabsReportsForThePatient_whenTheSelectedReportHasAHealthNumber() {
        String date = "2026-03-10 07:00:00";
        var selected = ontarioReport(20, "LAB-A", "9123456781", date);
        routeOntarioReport(20, 42);
        // 24 and 25 reach the chart by routing only; 26 has no route, 27 a route without a patient, 28 patient 0,
        // 29 two patients: none of those four is "the same chart".
        routeOntarioReport(24, 42);
        routeOntarioReport(25, 43);
        routeOntarioReport(27, (Integer) null);
        routeOntarioReport(28, 0);
        routeOntarioReport(29, 42, 43);

        String chain = ontarioChainOf(20, version -> version != 30, selected,
                selected,
                ontarioReport(21, "LAB-B", "9123456781", date),   // another lab
                ontarioReport(22, "LAB-A", "9123456781AB", date), // the same health number, with a version code
                ontarioReport(23, "LAB-A", "9123456782", date),   // another patient's health number
                ontarioReport(24, "LAB-A", null, date),
                ontarioReport(25, "LAB-A", "UNKNOWN", date),
                ontarioReport(26, "LAB-A", "", date),
                ontarioReport(27, "LAB-A", "", date),
                ontarioReport(28, "LAB-A", "", date),
                ontarioReport(29, "LAB-A", "", date),
                ontarioReport(30, "LAB-A", "9123456781", date),   // excluded by the caller
                ontarioReport(31, "LAB-A", "9123456781", "2025-09-01 07:00:00")); // a recycled accession, months older

        assertThat(chain).isEqualTo("20,22,24");
    }

    @Test
    @DisplayName("should keep an Ontario report without a health number or chart out of every other chain")
    void shouldChainNoOtherReport_whenTheSelectedReportHasNeitherHealthNumberNorChart() {
        String date = "2026-03-10 07:00:00";
        var selected = ontarioReport(40, "LAB-A", " ", date);
        routeOntarioReport(41, 42);

        assertThat(ontarioChainOf(40, version -> true, selected,
                selected, ontarioReport(41, "LAB-A", "9123456781", date), ontarioReport(42, "LAB-A", null, date)))
                .isEqualTo("40");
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
}
