/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload.handlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * The abnormal-status recheck after a Dynacare (GDML) upload.
 *
 * <p>The upload rechecked "the last n labs" by reading the whole lab index and walking its first
 * rows, which are the clinic's oldest labs, never the ones the file had just stored; one of those
 * old labs that no longer parsed failed the whole upload. It now rechecks exactly the labs the file
 * stored, through the routine the generic HL7 and BioTest uploads share. All messages are synthetic.
 */
@Tag("unit")
@Tag("lab")
class GDMLHandlerLabStatusUnitTest extends CarlosUnitTestBase {

    private static final String FILE = "synthetic-gdml.hl7";
    private static final String SERVICE = "synthetic-service";
    private static final int FILE_ID = 11;

    private Hl7TextInfoDao labIndex;

    /**
     * {@link MessageUploader} looks its collaborators up from Spring in static initialisers, so the
     * class cannot be mocked until each of them resolves to something.
     */
    @BeforeEach
    void registerDependencies() {
        for (var field : MessageUploader.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                    && !java.lang.reflect.Modifier.isFinal(field.getModifiers())
                    && (field.getName().endsWith("Dao") || field.getName().endsWith("Manager"))) {
                createAndRegisterMock(field.getType());
            }
        }
        labIndex = mock(Hl7TextInfoDao.class);
        registerMock(Hl7TextInfoDao.class, labIndex);
    }

    @Test
    @DisplayName("should recheck exactly the labs the Dynacare file stored")
    void shouldRecheckStoredLabsOnly_forDynacareUpload() {
        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class);
             MockedStatic<MessageUploader> uploader = mockStatic(MessageUploader.class);
             MockedStatic<HL7Handler> recheck = mockStatic(HL7Handler.class)) {
            utilities.when(() -> Utilities.separateMessages(FILE)).thenReturn(new ArrayList<>(List.of("first", "second")));
            storeAs(uploader, "first", 17);
            storeAs(uploader, "second", 23);
            io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler parsed =
                    mock(io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler.class);
            factory.when(() -> Factory.getHandler(anyString())).thenReturn(parsed);

            GDMLHandler handler = new GDMLHandler();
            String result = handler.parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1");

            assertThat(result).isEqualTo("success");
            assertThat(handler.getLastLabNo()).isEqualTo(23);
            recheck.verify(() -> HL7Handler.updateLabStatus(Set.of(17, 23), true), times(1));
            verify(labIndex, never()).findAll();
            uploader.verify(() -> MessageUploader.clean(anyInt()), never());
        }
    }

    @Test
    @DisplayName("should mark the stored lab abnormal when one of its results is abnormal")
    void shouldMarkStoredLabAbnormal_whenItHasAnAbnormalResult() {
        Hl7TextMessageDao messages = mock(Hl7TextMessageDao.class);
        registerMock(Hl7TextMessageDao.class, messages);
        Hl7TextMessage stored = new Hl7TextMessage();
        when(messages.find(17)).thenReturn(stored);
        Hl7TextInfo row = new Hl7TextInfo();
        when(labIndex.findByLabId(17)).thenReturn(List.of(row));
        // An older lab is first in the index; the recheck must not reach it.
        Hl7TextInfo oldest = new Hl7TextInfo();
        oldest.setLabNumber(1);
        when(labIndex.findAll()).thenReturn(List.of(oldest));

        io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler parsed =
                mock(io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler.class);
        when(parsed.getOBRCount()).thenReturn(1);
        when(parsed.getOBXCount(0)).thenReturn(2);
        when(parsed.isOBXAbnormal(0, 1)).thenReturn(true);

        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class);
             MockedStatic<MessageUploader> uploader = mockStatic(MessageUploader.class)) {
            utilities.when(() -> Utilities.separateMessages(FILE)).thenReturn(new ArrayList<>(List.of("first")));
            storeAs(uploader, "first", 17);
            factory.when(() -> Factory.getHandler("17")).thenReturn(parsed);
            factory.when(() -> Factory.getHandler(stored)).thenReturn(parsed);

            String result = new GDMLHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1");

            assertThat(result).isEqualTo("success");
            verify(labIndex).updateResultStatusLowPriority(17, "A");
            factory.verify(() -> Factory.getHandler("1"), never());
            uploader.verify(() -> MessageUploader.clean(anyInt()), never());
        }
    }

    @Test
    void shouldClearAnInitialAbnormalFlag_whenTheRoutedHistoryHasNoCurrentAbnormalReading() {
        var row = new Hl7TextInfo();
        row.setResultStatus("A");
        when(labIndex.findByLabId(17)).thenReturn(List.of(row));
        var messages = mock(Hl7TextMessageDao.class);
        registerMock(Hl7TextMessageDao.class, messages);
        var stored = new Hl7TextMessage();
        when(messages.find(17)).thenReturn(stored);
        try (var factory = mockStatic(Factory.class)) {
            var parsed = mock(io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler.class);
            factory.when(() -> Factory.getHandler(stored)).thenReturn(parsed);
            HL7Handler.updateLabStatus(Set.of(17), true);
            verify(labIndex).updateResultStatusLowPriority(17, null);
        }
    }

    private static void storeAs(MockedStatic<MessageUploader> uploader, String message, int labNumber) {
        uploader.when(() -> MessageUploader.routeReport(any(), eq(SERVICE), eq("GDML"), eq(message), eq(FILE_ID),
                any(RouteReportResults.class))).thenAnswer(call -> {
                    RouteReportResults routed = call.getArgument(5);
                    routed.segmentId = labNumber;
                    return "";
                });
    }
}
