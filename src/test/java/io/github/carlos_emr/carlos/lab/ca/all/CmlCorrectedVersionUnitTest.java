/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.CMLHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** CML completeness and clinical dates, including metadata written before the C-status fix.
 * @since 2026-11-09
 */
@Tag("unit")
@Isolated("Restores the cached HL7 DAOs after each test")
class CmlCorrectedVersionUnitTest extends CarlosUnitTestBase {
    private final Map<Field, Object> originalDaos = new LinkedHashMap<>();

    @BeforeEach
    void prepareDaos() throws Exception {
        // Hl7TextMessageDao is looked up through SpringUtils at call time, not held in a static field.
        createAndRegisterMock(Hl7TextMessageDao.class);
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
        // Filing is LabMeasurementFilingService's (#6391), built over mocks and found through SpringUtils.
        var measurements = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class);
        var deleted = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao.class);
        var extensions = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class);
        var chainLocks = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao.class);
        var transactions = mock(org.springframework.transaction.PlatformTransactionManager.class);
        var status = mock(org.springframework.transaction.TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(status);
        var routingLocks = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class);
        var patientRoutings = (io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        var route = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        route.setDemographicNo(101);
        lenient().when(patientRoutings.findByLabNoAndLabTypeForUpdate(12, "HL7")).thenReturn(List.of(route));
        registerMock(LabMeasurementFilingService.class, new LabMeasurementFilingService(
                transactions, chainLocks, routingLocks, patientRoutings, measurements, extensions, deleted,
                mock(io.github.carlos_emr.carlos.commn.dao.LabMeasurementFilingQueueDao.class)));
        when(chainLocks.lockByLabNumber(anyInt())).thenReturn(new Hl7TextInfo());
        // The report's own row, which names the accession and filler number that lock its chain.
        when(((Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class)).findLabId(anyInt())).thenReturn(new Hl7TextInfo());
    }

    @AfterEach
    void restoreDaos() throws Exception {
        for (var entry : originalDaos.entrySet()) entry.getKey().set(null, entry.getValue());
    }

    @Test
    void shouldReturnNoNotesAndRefuseComparison_whenAnOrderIsMissing() throws Exception {
        CMLHandler handler = source("F", "20260310120000");
        assertThat(handler.getOBRCommentCount(99)).isZero();
        assertThat(handler.getOBRComment(99, 0)).isEmpty();
        assertThat(handler.canCompareOrderWithOlis(99)).isFalse();
    }

    @Test
    void shouldLeaveAgeUnavailable_whenTheDateParserCannotReadTheBirthDate() throws Exception {
        CMLHandler handler = source("F", "20260310120000");
        String birthDate = handler.getDOB();
        try (var formats = mockConstruction(SimpleDateFormat.class, (format, context) ->
                when(format.parse(birthDate)).thenThrow(new ParseException("invalid date", 0)))) {
            assertThat(handler.getAge()).isEqualTo("N/A");
        }
    }

    @ParameterizedTest
    @CsvSource({"F,1", "C,1", "c,1", "I,0", "P,0"})
    void shouldCountCorrectedObservationsAsComplete_withoutChangingTheirStatus(String status, int count) throws Exception {
        CMLHandler handler = source(status, "20260310120000");
        assertThat(handler.getOBXFinalResultCount()).isEqualTo(count);
        if ("C".equalsIgnoreCase(status)) assertThat(handler.getOBXResultStatus(0, 0)).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource({"11,false,C", "12,false,C", "13,false,C", "12,true,C", "12,true,c"})
    void shouldOrderTheCorrectionAfterOlderFinals_whenItsStoredCountPredatesTheFix(
            int selected, boolean sameTimeFinal, String correctionStatus) throws Exception {
        Hl7TextInfo original = info(11, "2026-03-10 08:00:00", 1);
        Hl7TextInfo correction = info(12, sameTimeFinal ? "2026-03-10 08:00:00" : "2026-03-10 12:00:00", 0);
        Hl7TextInfo older = info(13, sameTimeFinal ? "2026-03-10 08:00:00" : "2026-03-10 07:00:00", 1);
        Hl7TextInfo otherVendor = info(99, "2026-03-10 13:00:00", 9);
        var selectedInfo = Map.of(11, original, 12, correction, 13, older).get(selected);
        Hl7TextInfoDao infos = (Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class);
        when(infos.findByLabIdViaMagic(selected)).thenReturn(List.of(new Object[]{correction, selectedInfo},
                new Object[]{older, selectedInfo}, new Object[]{original, selectedInfo},
                new Object[]{correction, selectedInfo},
                new Object[]{otherVendor, selectedInfo}));
        Hl7TextMessageDao messages = (Hl7TextMessageDao) mockedBeans.get(Hl7TextMessageDao.class);
        try (var parsers = mockStatic(Factory.class)) {
            Hl7TextMessage foreign = new Hl7TextMessage();
            org.springframework.test.util.ReflectionTestUtils.setField(foreign, "id", 99);
            foreign.setType("PATHL7");
            when(messages.find(99)).thenReturn(foreign);
            for (int id : List.of(11, 12, 13)) {
                Hl7TextMessage message = new Hl7TextMessage();
                org.springframework.test.util.ReflectionTestUtils.setField(message, "id", id);
                message.setType("CML");
                when(messages.findVersionSourceById(id)).thenReturn(new Hl7TextMessageDao.VersionSource("CML", message));
                when(messages.find(id)).thenReturn(message);
                String observed = Map.of(11, original, 12, correction, 13, older).get(id)
                        .getObrDate().replaceAll("[- :]", "");
                CMLHandler handler = source(id == 12 ? correctionStatus : "F", observed);
                parsers.when(() -> Factory.getHandler(message)).thenReturn(handler);
            }
            assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(selected)))
                    .isEqualTo(sameTimeFinal ? "11,13,12" : "13,11,12");
            verify(messages, never()).find(selected);
            assertThat(Hl7textResultsData.getMatchingLabsForDisplay(Integer.toString(selected)))
                    .isEqualTo(new Hl7textResultsData.DisplayLabVersions(
                            sameTimeFinal ? "11,13,12" : "13,11,12", true));
            parsers.verify(() -> Factory.getHandler(foreign), never());
        }
        assertThat(correction.getFinalResultCount()).isZero(); // A read does not rewrite historical metadata.
    }

    @ParameterizedTest
    @CsvSource({"CML,false", "OLIS_HL7,false", "CML,true", "OLIS_HL7,true"})
    void shouldReuseTheSelectedMessageForReviewAndDisplay_whenTheSourceNeedsThePayload(
            String type, boolean display) throws Exception {
        var messages = (Hl7TextMessageDao) mockedBeans.get(Hl7TextMessageDao.class);
        var selected = new Hl7TextMessage();
        selected.setType(type);
        when(messages.find(12)).thenReturn(selected);
        var infos = (Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class);
        var report = info(12, "2026-03-10 12:00:00", 1);
        when(infos.findByLabIdViaMagic(12)).thenReturn(List.<Object[]>of(new Object[]{report, report}));
        try (var parsers = mockStatic(Factory.class)) {
            if ("CML".equals(type)) {
                var handler = source("F", "20260310120000");
                parsers.when(() -> Factory.getHandler(selected)).thenReturn(handler);
            }
            // A missing OLIS parse retains just the selected report.
            if (display) {
                assertThat(Hl7textResultsData.getMatchingLabsForDisplay("12"))
                        .isEqualTo(new Hl7textResultsData.DisplayLabVersions("12", true));
            } else {
                assertThat(Hl7textResultsData.getMatchingLabsForReview("12")).isEqualTo("12");
            }
            parsers.verify(() -> Factory.getHandler(selected));
        }
        verify(messages).find(12);
        verify(messages, never()).findVersionSourceById(anyInt());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepOrdinaryDisplayHistoryWithoutRetry_whenMessageOrTypeIsMissing(boolean missingMessage) {
        var messages = (Hl7TextMessageDao) mockedBeans.get(Hl7TextMessageDao.class);
        when(messages.find(12)).thenReturn(missingMessage ? null : new Hl7TextMessage());
        var infos = (Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class);
        var previous = info(11, "2026-03-10 08:00:00", 1);
        var selected = info(12, "2026-03-10 12:00:00", 1);
        when(infos.findByLabIdViaMagic(12)).thenReturn(List.of(
                new Object[]{previous, selected}, new Object[]{selected, selected}));

        assertThat(Hl7textResultsData.getMatchingLabsForDisplay("12"))
                .isEqualTo(new Hl7textResultsData.DisplayLabVersions("11,12", true));
        verify(messages).find(12);
        verifyNoMoreInteractions(messages);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldBatchChartTypesAndResolveOnlyUnseenHistories_whenListingCmlCorrections(boolean retry) throws Exception {
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.OscarLogDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        var messages = (Hl7TextMessageDao) mockedBeans.get(Hl7TextMessageDao.class);
        var infos = (Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class);
        var original = info(11, "2026-03-10 08:00:00", 1);
        var corrected = info(12, "2026-03-10 12:00:00", 0);
        when(infos.findByLabIdViaMagic(11)).thenReturn(List.of(
                new Object[]{corrected, original}, new Object[]{original, original}));
        var ids = List.of(11, 12, 13);
        if (retry) {
            when(messages.findTypesByIds(java.util.Set.copyOf(ids))).thenThrow(new IllegalStateException("batch unavailable"));
            when(messages.findVersionSourceById(11)).thenReturn(new Hl7TextMessageDao.VersionSource("CML", null));
            when(messages.findVersionSourceById(13)).thenReturn(new Hl7TextMessageDao.VersionSource("MDS", null));
        } else {
            when(messages.findTypesByIds(java.util.Set.copyOf(ids))).thenReturn(Map.of(11, "CML", 12, "CML", 13, "MDS"));
        }
        var labs = ids.stream().map(id -> {
            var lab = new LabResultData(LabResultData.HL7TEXT);
            lab.setSegmentID(id.toString());
            return lab;
        }).toList();
        try (var parsers = mockStatic(Factory.class)) {
            for (int id : List.of(11, 12)) {
                var message = new Hl7TextMessage();
                message.setType("CML");
                when(messages.find(id)).thenReturn(message);
                var handler = id == 11 ? source("F", "20260310080000") : source("C", "20260310120000");
                parsers.when(() -> Factory.getHandler(message)).thenReturn(handler);
            }
            assertThat(CommonLabResultData.latestVisibleVersions(labs)).containsExactly(labs.get(1), labs.get(2));
        }
        verify(messages).findTypesByIds(java.util.Set.copyOf(ids));
        verify(messages, times(retry ? 2 : 0)).findVersionSourceById(anyInt());
        verify(messages, never()).find(13);
        verify(infos, never()).findByLabIdViaMagic(12);
        verify(infos, times(retry ? 0 : 1)).findVersionCandidatesByLabIds(java.util.Set.of(13));
        verify(infos, times(retry ? 1 : 0)).findByLabIdViaMagic(13);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveLegacyVersionOrder_forNonCmlSources(boolean reversed) {
        var messages = (Hl7TextMessageDao) mockedBeans.get(Hl7TextMessageDao.class);
        when(messages.findVersionSourceById(12)).thenReturn(new Hl7TextMessageDao.VersionSource("GDML", null));
        Hl7TextInfo older = info(11, "2026-03-10 08:00:00", 1);
        Hl7TextInfo current = info(12, "2026-03-10 12:00:00", 1);
        var routings = (PatientLabRoutingDao) mockedBeans.get(PatientLabRoutingDao.class);
        for (var part : List.of(older, current)) {
            part.setAccessionNumber("QA-GDML-ORDER");
            part.setSendingFacility("QA-DYNACARE");
            part.setHealthNumber("9999999999");
            int id = part.getLabNumber();
            when(routings.findByLabNoAndLabType(id, PatientLabRoutingDao.HL7))
                    .thenReturn(List.of(new PatientLabRouting(id, PatientLabRoutingDao.HL7, 101)));
        }
        var infos = (Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class);
        when(infos.findByLabIdViaMagic(12)).thenReturn(reversed
                ? List.of(new Object[]{current, current}, new Object[]{older, current})
                : List.of(new Object[]{older, current}, new Object[]{current, current}));
        try (var parsers = mockStatic(Factory.class)) {
            assertThat(Hl7textResultsData.getMatchingLabs("12")).isEqualTo(reversed ? "12,11" : "11,12");
            when(routings.findByLabNoAndLabType(11, PatientLabRoutingDao.HL7))
                    .thenReturn(List.of(new PatientLabRouting(11, PatientLabRoutingDao.HL7, 102)));
            assertThat(Hl7textResultsData.getMatchingLabs("12")).isEqualTo("12");
            parsers.verifyNoInteractions();
            verify(messages, never()).find(anyInt());
        }
    }

    @Test
    void shouldRankLockedPatientRevisionsWithoutAnUndatedReportFromAnotherPatient() throws Exception {
        Hl7TextInfo newer = info(12, "2026-03-10 12:00:00", 1);
        Hl7TextInfo older = info(13, "2026-03-10 07:00:00", 1);
        Hl7TextInfo other = info(11, "2026-03-10 09:00:00", 1);
        var infos = (Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class);
        when(infos.findByLabIdViaMagic(13)).thenReturn(List.of(
                new Object[]{older, older}, new Object[]{newer, older}, new Object[]{other, older}));
        var locks = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao.class);
        when(locks.lockByAccession("SYNTHETIC-CML")).thenReturn(List.of(newer, older, other));
        var routes = (io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        var patient = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        patient.setDemographicNo(101);
        var differentPatient = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        differentPatient.setDemographicNo(102);
        when(routes.findByLabNoAndLabTypeForUpdate(13, "HL7")).thenReturn(List.of(patient));
        when(routes.findByLabNoAndLabTypeForUpdate(11, "HL7")).thenReturn(List.of(differentPatient));
        var messages = (Hl7TextMessageDao) mockedBeans.get(Hl7TextMessageDao.class);
        try (var parsers = mockStatic(Factory.class)) {
            var times = Map.of(12, "20260310120000", 13, "20260310070000", 11, "20260310090000");
            for (var version : times.entrySet()) {
                var message = new Hl7TextMessage();
                org.springframework.test.util.ReflectionTestUtils.setField(message, "id", version.getKey());
                message.setType("CML");
                when(messages.findVersionSourceById(version.getKey())).thenReturn(new Hl7TextMessageDao.VersionSource("CML", message));
                when(messages.find(version.getKey().intValue())).thenReturn(message);
                var handler = source("F", version.getValue(), version.getKey() == 11 ? "" : version.getValue());
                if (version.getKey() == 11) assertThat(handler.getRevisionTimestamp(0, 0)).isEmpty();
                parsers.when(() -> Factory.getHandler(message)).thenReturn(handler);
            }
            assertThat(Hl7textResultsData.getMatchingLabs("13")).isEqualTo("11,12,13");
            var service = (LabMeasurementFilingService) mockedBeans.get(LabMeasurementFilingService.class);
            var filing = new LabMeasurementFilingDto("13", 101, true, "SYNTHETIC-CML", null, List.of());
            assertThat(service.file(filing)).isEqualTo(LabMeasurementFilingService.Result.NOT_CURRENT);
            verifyNoInteractions(mockedBeans.get(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseUnresolvableCmlVersions_withoutUsingStaleCompleteness(boolean missing) {
        Hl7TextMessage selected = new Hl7TextMessage();
        org.springframework.test.util.ReflectionTestUtils.setField(selected, "id", 12);
        selected.setType("CML");
        Hl7TextMessage previous = new Hl7TextMessage();
        org.springframework.test.util.ReflectionTestUtils.setField(previous, "id", 11);
        previous.setType("CML");
        Hl7TextInfo selectedInfo = info(12, "2026-03-10 12:00:00", 0);
        Hl7TextInfo oldInfo = info(11, "2026-03-10 08:00:00", 1);
        var messages = (Hl7TextMessageDao) mockedBeans.get(Hl7TextMessageDao.class);
        when(messages.findVersionSourceById(12)).thenReturn(new Hl7TextMessageDao.VersionSource("CML", selected));
        when(messages.find(12)).thenReturn(selected);
        when(messages.find(11)).thenReturn(missing ? null : previous);
        var infos = (Hl7TextInfoDao) mockedBeans.get(Hl7TextInfoDao.class);
        when(infos.findByLabIdViaMagic(12)).thenReturn(List.of(new Object[]{oldInfo, selectedInfo},
                new Object[]{selectedInfo, selectedInfo}));
        var locks = (io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoChainLockDao.class);
        when(locks.lockByAccession(null)).thenReturn(List.of(oldInfo, selectedInfo));
        var routes = (io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao) mockedBeans.get(
                io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class);
        var route = new io.github.carlos_emr.carlos.commn.model.PatientLabRouting();
        route.setDemographicNo(101);
        when(routes.findByLabNoAndLabTypeForUpdate(11, "HL7")).thenReturn(List.of(route));
        try (var parsers = mockStatic(Factory.class)) {
            // The selected report is readable; only its historical peer is unavailable.
            parsers.when(() -> Factory.getHandler("12")).thenReturn(mock(CMLHandler.class));
            assertThatThrownBy(() -> Hl7textResultsData.getMatchingLabs("12"))
                    .isInstanceOf(Hl7textResultsData.IncompleteCmlVersionChainException.class)
                    .hasMessageContaining(missing ? "no stored source" : "cannot be parsed");
            assertThat(Hl7textResultsData.getMatchingLabsForDisplay("12"))
                    .isEqualTo(new Hl7textResultsData.DisplayLabVersions("12", false));
            assertThatThrownBy(() -> Hl7textResultsData.populateMeasurementsTable("12", "101"))
                    .isInstanceOf(Hl7textResultsData.IncompleteCmlVersionChainException.class);
            verifyNoInteractions(mockedBeans.get(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class),
                    mockedBeans.get(io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao.class));
            parsers.verify(() -> Factory.getHandler(previous), times(missing ? 0 : 3));
        }
    }

    private static Hl7TextInfo info(int id, String date, int count) {
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(id);
        info.setHealthNumber("9999999999");
        info.setObrDate(date);
        info.setFinalResultCount(count);
        return info;
    }

    private static CMLHandler source(String status, String time) throws Exception {
        return source(status, time, time);
    }

    private static CMLHandler source(String status, String time, String revision) throws Exception {
        String[] obr = new String[26], obx = new String[15];
        Arrays.fill(obr, ""); Arrays.fill(obx, "");
        obr[0] = "OBR"; obr[1] = "1"; obr[2] = "SYNTHETIC-CML"; obr[4] = "ML70^SYNTHETIC PANEL";
        obr[7] = time; obr[22] = revision; obr[25] = status;
        obx[0] = "OBX"; obx[1] = "1"; obx[2] = "NM"; obx[3] = "7010^SYNTHETIC RESULT";
        obx[5] = "12.7"; obx[6] = "mmol/L"; obx[8] = "H"; obx[11] = status; obx[14] = time;
        CMLHandler handler = new CMLHandler();
        handler.init("MSH|^~\\&|Reports|CML|||" + time + "||ORU^R01|SYNTHETIC|P|2.3\r"
                + "PID|1||||Synthetic^Workflow||19800102|F\rORC|RE|SYNTHETIC-CML\r"
                + String.join("|", obr) + "\r" + String.join("|", obx) + "\r");
        return handler;
    }
}
