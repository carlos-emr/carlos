/* SPDX-License-Identifier: AGPL-3.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.PathL7EmbeddedDocumentMessage;
import io.github.carlos_emr.carlos.test.support.ControllerFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Tag("lab")
class LabServiceDateSourceUnitTest extends io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase {
    @Test
    void shouldUseTheRowDateForInvalidIdsAndTheIndividualReaderForValidIds_whenNoCacheIsAvailable() {
        var report = new LabResultData("HL7");
        report.segmentID = "invalid";
        report.setDateObj(new Date(1000));
        Date individual = new Date(2000);
        assertThat(LabServiceDateCache.forDisplay(null, List.of(report), ignored -> individual).apply(report))
                .isEqualTo(report.getDateObj());
        report.segmentID = "42";
        assertThat(LabServiceDateCache.forDisplay(null, List.of(report), ignored -> individual).apply(report))
                .isEqualTo(individual);
    }

    @Test
    void shouldKeepSingleReportDatesAcrossPanelInstances_whenCacheIsUnavailableOrCold() {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        LabResultData lab = new LabResultData("HL7");
        lab.segmentID = "42";
        lab.dateTime = "2026-07-30 14:30:00";
        LabResultData other = new LabResultData("MDS");
        other.segmentID = "42";
        other.setDateObj(new Date(1000));
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.getServiceDate()).thenReturn("bad date", "bad date", "2026-08-04");
        try (var factory = mockStatic(Factory.class)) {
            var panel = new EctDisplayLabController(mock(OscarLogDao.class), ControllerFactory.providerOf(null),
                    security, mock(OscarAppointmentDao.class), null);
            var otherPanel = new EctDisplayLabController(mock(OscarLogDao.class), ControllerFactory.providerOf(null),
                    security, mock(OscarAppointmentDao.class), null);
            assertThat(panel.getServiceDate(null, null)).isNull();
            assertThat(otherPanel.getServiceDate(null, null)).isNull();
            var snapshot = mock(Factory.MappingSnapshot.class);
            factory.when(Factory::bundledSnapshot).thenReturn(snapshot);
            when(snapshot.getHandler("42")).thenReturn(handler);
            factory.when(() -> Factory.getHandler("42")).thenReturn(handler);
            assertThat(panel.getServiceDate(null, lab)).isNotNull().isEqualTo(lab.getDateObj());
            assertThat(otherPanel.getServiceDate(null, lab)).isNotNull().isEqualTo(lab.getDateObj());
            var cache = new LabServiceDateCache(mock(Hl7TextMessageDao.class));
            var cachedPanel = newController(EctDisplayLabController.class, cache);
            var otherCachedPanel = newController(EctDisplayLabController.class, cache);
            Date expected = java.sql.Date.valueOf("2026-08-04");
            assertThat(cachedPanel.getServiceDate(null, lab)).isEqualTo(expected);
            assertThat(otherCachedPanel.getServiceDate(null, lab)).as("the second time from the cache").isEqualTo(expected);
            assertThat(cachedPanel.getServiceDate(null, other)).isEqualTo(new Date(1000));
            assertThat(otherCachedPanel.getServiceDate(null, other)).isEqualTo(new Date(1000));
            factory.verify(() -> Factory.getHandler("42"), times(2));
            verify(snapshot).getHandler("42");
        }
    }

    @Test
    void shouldPackSmallMessagesAndIsolateAttachments_whenRenderingLargeCharts() {
        Hl7TextMessageDao messages = mock(Hl7TextMessageDao.class);
        var cache = new LabServiceDateCache(messages);
        List<LabResultData> labs = new ArrayList<>();
        var lengths = new java.util.HashMap<Integer, Integer>();
        for (int id = 1; id <= 1180; id++) {
            LabResultData lab = new LabResultData("HL7");
            lab.segmentID = Integer.toString(id);
            labs.add(lab);
            if (id <= 1000) lengths.put(id, id == 500 ? 10_000_000 : 1000);
        }
        when(messages.findEncodedLengths(anyList())).thenReturn(lengths);
        cache.forDisplay(labs, LabResultData::getDateObj);
        verify(messages).findEncodedLengths(anyList());
        org.mockito.ArgumentCaptor<List<Integer>> batches = org.mockito.ArgumentCaptor.captor();
        verify(messages, times(3)).findByIds(batches.capture());
        assertThat(batches.getAllValues()).contains(List.of(500));
        // Only the first 1,000 of the requested 1,180 messages still exist.
        assertThat(batches.getAllValues().stream().flatMap(List::stream).toList())
                .containsExactlyInAnyOrderElementsOf(lengths.keySet());
        verifyNoMoreInteractions(messages);
    }

    @Test
    void shouldSkipPayloadQueriesAndRetryNextRender_whenAllMessageLengthsAreMissing() {
        var messages = mock(Hl7TextMessageDao.class);
        var cache = new LabServiceDateCache(messages);
        cache.invalidate("17"); // A delivery may arrive before the first render initializes the cache.
        List<LabResultData> labs = new ArrayList<>();
        for (int id = 1; id <= 17; id++) {
            var lab = new LabResultData("HL7");
            lab.segmentID = Integer.toString(id);
            lab.dateTime = "2026-10-08 11:00:00";
            labs.add(lab);
        }
        var stored = mock(Hl7TextMessage.class);
        when(stored.getId()).thenReturn(17);
        when(messages.findEncodedLengths(anyList())).thenReturn(Map.of()).thenReturn(Map.of(17, 100));
        when(messages.findByIds(List.of(17))).thenReturn(List.of(stored));
        try (var factory = mockStatic(Factory.class)) {
            var snapshot = mock(Factory.MappingSnapshot.class);
            factory.when(Factory::bundledSnapshot).thenReturn(snapshot);
            when(snapshot.serviceDate(stored)).thenReturn("2026-10-01");

            var first = cache.forDisplay(labs, LabResultData::getDateObj);
            for (var lab : labs) {
                assertThat(first.apply(lab)).isNotNull().isEqualTo(lab.getDateObj());
            }
            verify(messages, never()).findByIds(anyList());

            var retry = cache.forDisplay(labs, LabResultData::getDateObj);
            assertThat(retry.apply(labs.getLast())).isEqualTo(java.sql.Date.valueOf("2026-10-01"));
            assertThat(retry.apply(labs.getFirst())).isEqualTo(labs.getFirst().getDateObj());
            verify(messages, times(2)).findEncodedLengths(argThat(ids -> ids.size() == 17 && ids.contains(17)));
            verify(messages).findByIds(List.of(17));
            verifyNoMoreInteractions(messages);
        }
    }

    @Test
    void shouldReparseLiveMessagesOnEachRender_whenIndividualRetryHasNoHandler() {
        var messages = mock(Hl7TextMessageDao.class);
        var cache = new LabServiceDateCache(messages);
        var lab = new LabResultData("HL7");
        lab.segmentID = "42";
        lab.dateTime = "2026-10-08 11:00:00";
        var stored = mock(Hl7TextMessage.class);
        when(stored.getId()).thenReturn(42);
        when(messages.findByIds(List.of(42))).thenThrow(new IllegalStateException("batch unavailable"))
                .thenReturn(List.of(stored));
        var handler = mock(MessageHandler.class);
        when(handler.getServiceDate()).thenReturn("2026-10-01", "2026-10-02");
        try (var factory = mockStatic(Factory.class)) {
            factory.when(Factory::bundledSnapshot).thenReturn(null);
            factory.when(() -> Factory.getHandler("42")).thenReturn(null);
            factory.when(() -> Factory.getHandler(stored)).thenReturn(handler);

            var first = cache.forDisplay(List.of(lab), LabResultData::getDateObj);
            assertThat(first.apply(lab)).isNotNull().isEqualTo(lab.getDateObj());
            for (String date : List.of("2026-10-01", "2026-10-02")) {
                var next = cache.forDisplay(List.of(lab), LabResultData::getDateObj);
                assertThat(next.apply(lab)).isEqualTo(java.sql.Date.valueOf(date));
            }
            verify(messages, times(3)).findByIds(List.of(42));
            factory.verify(() -> Factory.getHandler("42"));
            factory.verify(() -> Factory.getHandler(stored), times(2));
        }
    }

    @Test
    void shouldFetchOnlyMissingVisibleHl7MessagesInSmallBatches_whenRenderingLabDates() {
        Hl7TextMessageDao messages = mock(Hl7TextMessageDao.class);
        var cache = new LabServiceDateCache(messages);
        List<LabResultData> labs = new ArrayList<>();
        for (int id = 1; id <= 33; id++) {
            LabResultData lab = new LabResultData("HL7");
            lab.segmentID = Integer.toString(id);
            labs.add(lab);
        }
        LabResultData mds = new LabResultData("MDS");
        mds.segmentID = "1";
        labs.add(mds);

        LocalDate start = LocalDate.of(2026, 9, 1);
        when(messages.findEncodedLengths(anyList())).thenThrow(new IllegalStateException("size unavailable"));
        when(messages.findByIds(anyList())).thenAnswer(call -> {
            List<Integer> ids = call.getArgument(0);
            assertThat(ids).hasSizeBetween(1, 16);
            return ids.stream().filter(id -> id != 33).map(id -> {
                Hl7TextMessage message = mock(Hl7TextMessage.class);
                when(message.getId()).thenReturn(id);
                return message;
            }).toList().reversed();
        });
        try (var factory = mockStatic(Factory.class)) {
            var snapshot = mock(Factory.MappingSnapshot.class);
            factory.when(Factory::bundledSnapshot).thenReturn(snapshot);
            when(snapshot.serviceDate(any(Hl7TextMessage.class))).thenAnswer(call -> {
                Hl7TextMessage message = call.getArgument(0);
                return start.plusDays(message.getId() - 1L).toString();
            });
            var dates = cache.forDisplay(labs, lab -> { throw new AssertionError(); });
            for (int index = 0; index < 32; index++) {
                assertThat(dates.apply(labs.get(index))).isEqualTo(java.sql.Date.valueOf(start.plusDays(index)));
            }
            dates.apply(labs.getFirst()).setTime(0L);
            assertThat(dates.apply(labs.getFirst())).isEqualTo(java.sql.Date.valueOf(start));
            assertThat(dates.apply(mds)).isNull();
            assertThat(dates.apply(labs.get(32))).isNull();
            verify(messages, times(3)).findByIds(anyList());
            clearInvocations(messages);
            cache.forDisplay(labs, lab -> { throw new AssertionError(); });
            verify(messages).findByIds(List.of(33));
            verifyNoMoreInteractions(messages);
            verify(snapshot, times(32)).serviceDate(any(Hl7TextMessage.class));
            factory.verify(Factory::bundledSnapshot, times(2));
            factory.verify(() -> Factory.getHandler(any(Hl7TextMessage.class)), never());
            factory.verify(() -> Factory.getHandler(anyString()), never());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepBundledDates_whenOverrideAppearsDuringBatchOrRetry(boolean retry, @TempDir Path dir) throws Exception {
        Hl7TextMessageDao messages = createAndRegisterMock(Hl7TextMessageDao.class);
        var cache = new LabServiceDateCache(messages);
        LabResultData lab = new LabResultData("HL7");
        lab.segmentID = "42";
        Hl7TextMessage message = mock(Hl7TextMessage.class);
        when(message.getId()).thenReturn(42);
        when(message.getType()).thenReturn("PATHL7");
        when(message.getBase64EncodedeMessage()).thenReturn(Base64.getEncoder().encodeToString(
                PathL7EmbeddedDocumentMessage.message().getBytes(StandardCharsets.UTF_8)));
        Path override = Files.writeString(dir.resolve("handlers.xml"),
                "<handlers><handler name='PATHL7' className='DefaultGenericHandler'/></handlers>");
        var properties = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            when(messages.findByIds(List.of(42))).thenAnswer(call -> {
                when(properties.getProperty("LAB_TYPES")).thenReturn(override.toString());
                if (retry) throw new IllegalStateException("batch unavailable");
                return List.of(message);
            });
            if (retry) when(messages.find(42)).thenReturn(message);
            var dates = cache.forDisplay(List.of(lab), LabResultData::getDateObj);
            Date expected = java.sql.Date.valueOf("2026-09-01");
            assertThat(Factory.getHandler(message).getServiceDate()).isEmpty();
            assertThat(dates.apply(lab)).isEqualTo(expected);
            when(properties.getProperty("LAB_TYPES")).thenReturn(null);
            var next = cache.forDisplay(List.of(lab), LabResultData::getDateObj);
            assertThat(next.apply(lab)).isEqualTo(expected);
            verify(messages).findByIds(List.of(42));
            verify(messages, times(retry ? 1 : 0)).find(42);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE malformed delivery"})
    void shouldRetryTheSelectedDynacareDate_whenTheStoredMessageIsInitiallyUnreadable(String initial) {
        var messages = mock(Hl7TextMessageDao.class);
        var cache = new LabServiceDateCache(messages);
        var report = new LabResultData("HL7");
        report.segmentID = "42";
        report.dateTime = "2026-10-08 11:00:00";
        var stored = mock(Hl7TextMessage.class);
        when(stored.getId()).thenReturn(42);
        when(stored.getType()).thenReturn(" gdml ");
        String corrected = "MSH|^~\\&|GDML|FAKE|HTTPCLIENT|carlos|20261007101500||ORU^R01|42|P|2.3\r"
                + "PID||9999999999|42||FAKE^PATIENT||19800102|F\r"
                + "OBR|1|FAKE|42|CHEM^Chemistry|R|20261005100000|20261001100000\r";
        when(stored.getBase64EncodedeMessage()).thenReturn(
                Base64.getEncoder().encodeToString(initial.getBytes(StandardCharsets.UTF_8)),
                Base64.getEncoder().encodeToString(corrected.getBytes(StandardCharsets.UTF_8)));
        when(messages.findByIds(List.of(42))).thenReturn(List.of(stored));
        var properties = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var first = cache.forDisplay(List.of(report), LabResultData::getDateObj);
            assertThat(first.apply(report)).isNotNull().isEqualTo(report.getDateObj());
            for (int render = 0; render < 2; render++) {
                var retry = cache.forDisplay(List.of(report), LabResultData::getDateObj);
                assertThat(retry.apply(report)).isEqualTo(java.sql.Date.valueOf("2026-10-01"));
            }
            verify(messages, times(2)).findByIds(List.of(42));
        }
    }

    @Test
    void shouldRetryFailedBatchAndKeepReportDate_whenOneParserFails() {
        Hl7TextMessageDao messages = mock(Hl7TextMessageDao.class);
        var cache = new LabServiceDateCache(messages);
        LabResultData first = new LabResultData("HL7");
        first.segmentID = "1";
        LabResultData second = new LabResultData("HL7");
        second.segmentID = "2";
        second.dateTime = "2025-12-03 10:20:30";
        when(messages.findByIds(anyList())).thenThrow(new IllegalStateException("batch unavailable"));
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.getServiceDate()).thenReturn("2026-09-01").thenThrow(new IllegalStateException("parser unavailable"));
        try (var factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler(anyString())).thenReturn(handler);
            var dates = cache.forDisplay(List.of(first, second), LabResultData::getDateObj);
            assertThat(dates.apply(first)).isEqualTo(LabServiceDateCache.parseServiceDate("2026-09-01"));
            assertThat(dates.apply(second)).isNotNull().isEqualTo(second.getDateObj());
            factory.verify(() -> Factory.getHandler("1"));
            factory.verify(() -> Factory.getHandler("2"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"CML", "MDS", "BCP", "DOC", "HRM"})
    void shouldNeverLookUpAnotherSource_whenNumericReportIdsOverlap(String type) {
        LabResultData lab = new LabResultData(type);
        lab.labType = type;
        lab.segmentID = "42";
        try (var factory = mockStatic(Factory.class)) {
            assertThat(new LabServiceDateLoader(lab).determineResultDate(null)).isNull();
            factory.verifyNoInteractions();
        }
    }

    @Test
    void shouldStillResolveHl7ServiceDate_whenSourceIsHl7() {
        LabResultData lab = new LabResultData("HL7");
        lab.segmentID = "42";
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.getServiceDate()).thenReturn("2026-09-01");
        try (var factory = mockStatic(Factory.class)) {
            factory.when(() -> Factory.getHandler("42")).thenReturn(handler);
            assertThat(new LabServiceDateLoader(lab).determineResultDate(null)).isNotNull();
            factory.verify(() -> Factory.getHandler("42"));
        }
    }
}
