/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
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
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * Pins that a lab file with a duplicate message in it still files the messages after the
 * duplicate (#7002).
 *
 * <p>Each handler receives a three-message file whose second message is a report the clinic
 * already holds. The first and third messages are other reports and must both be routed; the
 * duplicate must be skipped. {@code RepeatedLabReportUploadIntegrationTest} covers with a real
 * database which reports count as duplicates, and the audit log entry.</p>
 *
 * @since 2026-12-07
 */
@Tag("unit")
@Tag("lab")
class LabHandlerDuplicateSkipUnitTest extends CarlosUnitTestBase {

    private static final String FILE = "synthetic.hl7";
    private static final String SERVICE = "synthetic-service";
    private static final int FILE_ID = 7;


    @Test
    void shouldFileMessagesAfterDuplicate_forBioTestUpload() throws Exception {
        Hl7TextInfoDao dao = labIndex();
        MessageUploader uploader = mock(MessageUploader.class);
        RepeatedLabReport repeats = mock(RepeatedLabReport.class);

        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class);
             MockedStatic<HL7Handler> recheck = mockStatic(HL7Handler.class)) {
            threeMessages(utilities);
            duplicateIsStored(repeats, "BIOTEST");
            // The lab numbers the two stored messages are given.
            when(uploader.routeReport(any(), eq(SERVICE), eq("BIOTEST"), anyString(),
                    eq(FILE_ID), any(RouteReportResults.class))).thenAnswer(call -> {
                        RouteReportResults stored = call.getArgument(5);
                        stored.segmentId = "first".equals(call.getArgument(3)) ? 17 : 23;
                        return "";
                    });
            // BioTest re-reads each lab it has just stored.
            factory.when(() -> Factory.getHandler(anyString()))
                    .thenReturn(mock(io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler.class));

            String result = new BioTestHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1", uploader, repeats, null);

            assertThat(result).isEqualTo("success");
            verify(uploader).routeReport(any(), eq(SERVICE), eq("BIOTEST"), eq("first"),
                    eq(FILE_ID), any(RouteReportResults.class));
            verify(uploader).routeReport(any(), eq(SERVICE), eq("BIOTEST"), eq("third"),
                    eq(FILE_ID), any(RouteReportResults.class));
            verify(uploader, never()).routeReport(any(), anyString(), anyString(), eq("duplicate"),
                    eq(FILE_ID), any(RouteReportResults.class));
            // The abnormal-status recheck runs once for the file, for exactly the two labs it
            // stored. It used to read the whole lab index and recheck its first rows, which are
            // the clinic's oldest labs and never the ones just stored.
            recheck.verify(() -> HL7Handler.updateLabStatus(Set.of(17, 23)), times(1));
            verify(dao, never()).findAll();
            verify(uploader, never()).clean(anyInt());
        }
    }

    @Test
    void shouldRecheckNoLab_whenEveryBioTestMessageIsADuplicate() throws Exception {
        Hl7TextInfoDao dao = labIndex();
        MessageUploader uploader = mock(MessageUploader.class);
        RepeatedLabReport repeats = mock(RepeatedLabReport.class);

        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            utilities.when(() -> Utilities.separateMessages(FILE)).thenReturn(new ArrayList<>(List.of("duplicate")));
            duplicateIsStored(repeats, "BIOTEST");

            // The real recheck runs: with nothing stored it reads nothing at all.
            String result = new BioTestHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1", uploader, repeats, null);

            assertThat(result).isEqualTo("success");
            verify(uploader, never()).routeReport(any(), anyString(), anyString(), anyString(),
                    anyInt(), any(RouteReportResults.class));
            verify(dao, never()).findAll();
            verify(dao, never()).findByLabId(anyInt());
            verify(uploader, never()).clean(anyInt());
        }
    }

    @Test
    void shouldCleanTheUpload_whenAStoredBioTestLabCannotBeRechecked() throws Exception {
        Hl7TextInfoDao dao = labIndex();
        // The upload stored lab 17, but the lab index holds no row for it.
        when(dao.findByLabId(17)).thenReturn(List.of());
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);
        MessageUploader uploader = mock(MessageUploader.class);
        RepeatedLabReport repeats = mock(RepeatedLabReport.class);

        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            utilities.when(() -> Utilities.separateMessages(FILE)).thenReturn(new ArrayList<>(List.of("first")));
            when(uploader.routeReport(any(), eq(SERVICE), eq("BIOTEST"), eq("first"),
                    eq(FILE_ID), any(RouteReportResults.class))).thenAnswer(call -> {
                        RouteReportResults stored = call.getArgument(5);
                        stored.segmentId = 17;
                        return "";
                    });
            factory.when(() -> Factory.getHandler(anyString()))
                    .thenReturn(mock(io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler.class));

            String result = new BioTestHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1", uploader, repeats, null);

            // A failed recheck is a failed upload, as for the generic HL7 handler: the file's
            // labs are removed and the sender is not told it worked.
            assertThat(result).isNull();
            verify(uploader).clean(FILE_ID);
        }
    }

    @Test
    void shouldFileMessagesAfterDuplicate_forTrueNorthUpload() throws Exception {
        MessageUploader uploader = mock(MessageUploader.class);
        RepeatedLabReport repeats = mock(RepeatedLabReport.class);
        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            threeMessages(utilities);
            duplicateIsStored(repeats, "TRUENORTH");

            String result = new TRUENORTHHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1", uploader, repeats, null);

            assertThat(result).isEqualTo("success");
            verifyFirstAndThirdRouted(uploader, "TRUENORTH");
        }
    }

    @Test
    void shouldFileMessagesAfterDuplicate_forCdlUpload() throws Exception {
        MessageUploader uploader = mock(MessageUploader.class);
        RepeatedLabReport repeats = mock(RepeatedLabReport.class);
        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            threeMessages(utilities);
            duplicateIsStored(repeats, "CDL");

            String result = new CDLHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1", uploader, repeats, null);

            assertThat(result).isEqualTo("success");
            verifyFirstAndThirdRouted(uploader, "CDL");
        }
    }

    @Test
    void shouldFileMessagesAfterDuplicate_forSpireUpload() throws Exception {
        MessageUploader uploader = mock(MessageUploader.class);
        RepeatedLabReport repeats = mock(RepeatedLabReport.class);
        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class)) {
            threeMessages(utilities);
            duplicateIsStored(repeats, "Spire");

            String result = new SpireHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1", uploader, repeats, null);

            assertThat(result).isEqualTo("success");
            verifyFirstAndThirdRouted(uploader, "Spire");
        }
    }

    private Hl7TextInfoDao labIndex() {
        Hl7TextInfoDao dao = mock(Hl7TextInfoDao.class);
        registerMock(Hl7TextInfoDao.class, dao);
        return dao;
    }

    private static void duplicateIsStored(RepeatedLabReport repeats, String type) throws Exception {
        when(repeats.isStored(any(), eq(type), eq("duplicate"))).thenReturn(true);
    }

    private static void threeMessages(MockedStatic<Utilities> utilities) {
        utilities.when(() -> Utilities.separateMessages(FILE))
                .thenReturn(new ArrayList<>(List.of("first", "duplicate", "third")));
    }

    private static void verifyFirstAndThirdRouted(MessageUploader uploader, String type) throws Exception {
        verify(uploader).routeReport(any(), eq(SERVICE), eq(type), eq("first"), eq(FILE_ID));
        verify(uploader).routeReport(any(), eq(SERVICE), eq(type), eq("third"), eq(FILE_ID));
        verify(uploader, never()).routeReport(any(), anyString(), anyString(), eq("duplicate"), eq(FILE_ID));
    }
}
