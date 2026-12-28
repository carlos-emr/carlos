/* SPDX-License-Identifier: AGPL-3.0-or-later */
/* Copyright (c) 2026 CARLOS Contributors */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("lab")
class LabServiceDateSourceUnitTest extends io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase {
    @Test
    void shouldKeepSingleReportDatesForBothPanels_whenCacheIsUnavailableOrCold() {
        createAndRegisterMock(SecurityInfoManager.class);
        LabResultData lab = new LabResultData("HL7");
        lab.segmentID = "42";
        lab.dateTime = "2026-07-30 14:30:00";
        LabResultData other = new LabResultData("MDS");
        other.segmentID = "42";
        other.setDateObj(new Date(1000));
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.getServiceDate()).thenReturn("bad date", "bad date", "2026-08-04");
        try (var servlet = mockStatic(ServletActionContext.class);
             var factory = mockStatic(Factory.class)) {
            var first = new EctDisplayLabAction2();
            var second = new EctDisplayLabAction22Action();
            assertThat(first.getServiceDate(null, null)).isNull();
            assertThat(second.getServiceDate(null, null)).isNull();
            factory.when(Factory::readCacheableMapping).thenReturn(new byte[]{1});
            factory.when(() -> Factory.getHandler("42")).thenReturn(handler);
            assertThat(first.getServiceDate(null, lab)).isNotNull().isEqualTo(lab.getDateObj());
            assertThat(second.getServiceDate(null, lab)).isEqualTo(lab.getDateObj());
            registerMock(LabServiceDateCache.class, new LabServiceDateCache(mock(Hl7TextMessageDao.class)));
            Date expected = java.sql.Date.valueOf("2026-08-04");
            assertThat(first.getServiceDate(null, lab)).isEqualTo(expected);
            assertThat(second.getServiceDate(null, lab)).isEqualTo(expected);
            assertThat(first.getServiceDate(null, other)).isEqualTo(new Date(1000));
            assertThat(second.getServiceDate(null, other)).isEqualTo(new Date(1000));
            factory.verify(() -> Factory.getHandler("42"), times(3));
        }
    }

    @Test
    void shouldFetchOnlyMissingVisibleHl7MessagesInSmallBatches_whenRenderingLabDates() {
        Hl7TextMessageDao messages = mock(Hl7TextMessageDao.class);
        registerMock(LabServiceDateCache.class, new LabServiceDateCache(messages));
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
            factory.when(Factory::readCacheableMapping).thenReturn(new byte[]{1});
            factory.when(() -> Factory.getHandler(any(Hl7TextMessage.class))).thenAnswer(call -> {
                Hl7TextMessage message = call.getArgument(0);
                MessageHandler handler = mock(MessageHandler.class);
                String date = start.plusDays(message.getId() - 1L).toString();
                when(handler.getServiceDate()).thenReturn(date);
                return handler;
            });
            var dates = LabServiceDateCache.forDisplay(labs, lab -> { throw new AssertionError(); });
            for (int index = 0; index < 32; index++) {
                assertThat(dates.apply(labs.get(index))).isEqualTo(java.sql.Date.valueOf(start.plusDays(index)));
            }
            dates.apply(labs.getFirst()).setTime(0L);
            assertThat(dates.apply(labs.getFirst())).isEqualTo(java.sql.Date.valueOf(start));
            assertThat(dates.apply(mds)).isNull();
            assertThat(dates.apply(labs.get(32))).isNull();
            verify(messages, times(3)).findByIds(anyList());
            clearInvocations(messages);
            LabServiceDateCache.forDisplay(labs, lab -> { throw new AssertionError(); });
            verify(messages).findByIds(List.of(33));
            verifyNoMoreInteractions(messages);
            factory.verify(() -> Factory.getHandler(any(Hl7TextMessage.class)), times(32));
            factory.verify(Factory::readCacheableMapping, times(2));
            factory.verify(() -> Factory.getHandler(anyString()), never());
        }
    }

    @Test
    void shouldRetryFailedBatchAndKeepReportDate_whenOneParserFails() {
        Hl7TextMessageDao messages = mock(Hl7TextMessageDao.class);
        registerMock(LabServiceDateCache.class, new LabServiceDateCache(messages));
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
            var dates = LabServiceDateCache.forDisplay(List.of(first, second), LabResultData::getDateObj);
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
            assertThat(new EctDisplayLabAction2.ServiceDateLoader(lab).determineResultDate(null)).isNull();
            assertThat(new EctDisplayLabAction22Action.ServiceDateLoader(lab).determineResultDate(null)).isNull();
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
            assertThat(new EctDisplayLabAction2.ServiceDateLoader(lab).determineResultDate(null)).isNotNull();
            assertThat(new EctDisplayLabAction22Action.ServiceDateLoader(lab).determineResultDate(null)).isNotNull();
            factory.verify(() -> Factory.getHandler("42"), times(2));
        }
    }
}
