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
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.OscarAuditLogger;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * Pins that a lab file with a duplicate message in it still files the messages after the
 * duplicate (#7002).
 *
 * <p>Each handler receives a three-message file whose second message is a final result the
 * clinic already holds. The first and third messages are other results and must both be routed;
 * the duplicate must be skipped and recorded in the audit log.</p>
 *
 * @since 2026-12-07
 */
@Tag("unit")
@Tag("lab")
class LabHandlerDuplicateSkipUnitTest extends CarlosUnitTestBase {

    private static final String FILE = "synthetic.hl7";
    private static final String SERVICE = "synthetic-service";
    private static final int FILE_ID = 7;

    /**
     * {@link MessageUploader} looks its collaborators up from Spring in static initialisers, so
     * the class cannot be mocked until each of them resolves to something.
     */
    @BeforeEach
    void registerUploaderDependencies() {
        for (var field : MessageUploader.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                    && !java.lang.reflect.Modifier.isFinal(field.getModifiers())
                    && (field.getName().endsWith("Dao") || field.getName().endsWith("Manager"))) {
                createAndRegisterMock(field.getType());
            }
        }
    }

    @Test
    void shouldFileMessagesAfterDuplicate_forBioTestUpload() {
        // BioTest compares the part of the accession after the dash with a stored accession
        // from its fifth character on.
        Hl7TextInfoDao dao = daoHolding("1002", "BIOT1002");

        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class);
             MockedStatic<MessageUploader> uploader = mockStatic(MessageUploader.class);
             MockedStatic<HL7Handler> recheck = mockStatic(HL7Handler.class);
             MockedStatic<OscarAuditLogger> audit = mockStatic(OscarAuditLogger.class)) {
            OscarAuditLogger auditLogger = auditLogger(audit);
            threeMessages(utilities);
            parsed(factory, "BIOTEST", "first", "F", "BIO-1001");
            parsed(factory, "BIOTEST", "duplicate", "F", "BIO-1002");
            parsed(factory, "BIOTEST", "third", "F", "BIO-1003");
            // The lab numbers the two stored messages are given.
            uploader.when(() -> MessageUploader.routeReport(any(), eq(SERVICE), eq("BIOTEST"), anyString(),
                    eq(FILE_ID), any(RouteReportResults.class))).thenAnswer(call -> {
                        RouteReportResults stored = call.getArgument(5);
                        stored.segmentId = "first".equals(call.getArgument(3)) ? 17 : 23;
                        return "";
                    });
            // BioTest re-reads each lab it has just stored.
            factory.when(() -> Factory.getHandler(anyString()))
                    .thenReturn(mock(io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler.class));

            String result = new BioTestHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1");

            assertThat(result).isEqualTo("success");
            uploader.verify(() -> MessageUploader.routeReport(any(), eq(SERVICE), eq("BIOTEST"), eq("first"),
                    eq(FILE_ID), any(RouteReportResults.class)));
            uploader.verify(() -> MessageUploader.routeReport(any(), eq(SERVICE), eq("BIOTEST"), eq("third"),
                    eq(FILE_ID), any(RouteReportResults.class)));
            uploader.verify(() -> MessageUploader.routeReport(any(), anyString(), anyString(), eq("duplicate"),
                    eq(FILE_ID), any(RouteReportResults.class)), never());
            verifyDuplicateAudited(auditLogger);
            // The abnormal-status recheck runs once for the file, for exactly the two labs it
            // stored. It used to read the whole lab index and recheck its first rows, which are
            // the clinic's oldest labs and never the ones just stored.
            recheck.verify(() -> HL7Handler.updateLabStatus(Set.of(17, 23)), times(1));
            verify(dao, never()).findAll();
            uploader.verify(() -> MessageUploader.clean(anyInt()), never());
        }
    }

    @Test
    void shouldRecheckNoLab_whenEveryBioTestMessageIsADuplicate() {
        Hl7TextInfoDao dao = daoHolding("1002", "BIOT1002");

        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class);
             MockedStatic<MessageUploader> uploader = mockStatic(MessageUploader.class);
             MockedStatic<OscarAuditLogger> audit = mockStatic(OscarAuditLogger.class)) {
            OscarAuditLogger auditLogger = auditLogger(audit);
            utilities.when(() -> Utilities.separateMessages(FILE)).thenReturn(new ArrayList<>(List.of("duplicate")));
            parsed(factory, "BIOTEST", "duplicate", "F", "BIO-1002");

            // The real recheck runs: with nothing stored it reads nothing at all.
            String result = new BioTestHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1");

            assertThat(result).isEqualTo("success");
            verifyDuplicateAudited(auditLogger);
            uploader.verify(() -> MessageUploader.routeReport(any(), anyString(), anyString(), anyString(),
                    anyInt(), any(RouteReportResults.class)), never());
            verify(dao, never()).findAll();
            verify(dao, never()).findByLabId(anyInt());
            uploader.verify(() -> MessageUploader.clean(anyInt()), never());
        }
    }

    @Test
    void shouldCleanTheUpload_whenAStoredBioTestLabCannotBeRechecked() {
        Hl7TextInfoDao dao = daoHolding("1002", "BIOT1002");
        // The upload stored lab 17, but the lab index holds no row for it.
        when(dao.findByLabId(17)).thenReturn(List.of());
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class);

        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class);
             MockedStatic<MessageUploader> uploader = mockStatic(MessageUploader.class);
             MockedStatic<OscarAuditLogger> audit = mockStatic(OscarAuditLogger.class)) {
            auditLogger(audit);
            utilities.when(() -> Utilities.separateMessages(FILE)).thenReturn(new ArrayList<>(List.of("first")));
            parsed(factory, "BIOTEST", "first", "F", "BIO-1001");
            uploader.when(() -> MessageUploader.routeReport(any(), eq(SERVICE), eq("BIOTEST"), eq("first"),
                    eq(FILE_ID), any(RouteReportResults.class))).thenAnswer(call -> {
                        RouteReportResults stored = call.getArgument(5);
                        stored.segmentId = 17;
                        return "";
                    });
            factory.when(() -> Factory.getHandler(anyString()))
                    .thenReturn(mock(io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler.class));

            String result = new BioTestHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1");

            // A failed recheck is a failed upload, as for the generic HL7 handler: the file's
            // labs are removed and the sender is not told it worked.
            assertThat(result).isNull();
            uploader.verify(() -> MessageUploader.clean(FILE_ID));
        }
    }

    @Test
    void shouldFileMessagesAfterDuplicate_forTrueNorthUpload() {
        daoHolding("1002", "TRUE1002");

        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class);
             MockedStatic<MessageUploader> uploader = mockStatic(MessageUploader.class);
             MockedStatic<OscarAuditLogger> audit = mockStatic(OscarAuditLogger.class)) {
            OscarAuditLogger auditLogger = auditLogger(audit);
            threeMessages(utilities);
            parsed(factory, "TRUENORTH", "first", "F", "TN-1001");
            parsed(factory, "TRUENORTH", "duplicate", "F", "TN-1002");
            parsed(factory, "TRUENORTH", "third", "F", "TN-1003");

            String result = new TRUENORTHHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1");

            assertThat(result).isEqualTo("success");
            verifyFirstAndThirdRouted(uploader, "TRUENORTH");
            verifyDuplicateAudited(auditLogger);
        }
    }

    @Test
    void shouldFileMessagesAfterDuplicate_forCdlUpload() {
        // CDL and Spire drop a three-character prefix and match the part of a stored accession
        // before its dash.
        daoHolding("2002", "2002-1");

        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class);
             MockedStatic<MessageUploader> uploader = mockStatic(MessageUploader.class);
             MockedStatic<OscarAuditLogger> audit = mockStatic(OscarAuditLogger.class)) {
            OscarAuditLogger auditLogger = auditLogger(audit);
            threeMessages(utilities);
            parsed(factory, "CDL", "first", "CM", "CDL2001");
            parsed(factory, "CDL", "duplicate", "CM", "CDL2002");
            parsed(factory, "CDL", "third", "CM", "CDL2003");

            String result = new CDLHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1");

            assertThat(result).isEqualTo("success");
            verifyFirstAndThirdRouted(uploader, "CDL");
            verifyDuplicateAudited(auditLogger);
        }
    }

    @Test
    void shouldFileMessagesAfterDuplicate_forSpireUpload() {
        daoHolding("3002", "3002-1");

        try (MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
             MockedStatic<Factory> factory = mockStatic(Factory.class);
             MockedStatic<MessageUploader> uploader = mockStatic(MessageUploader.class);
             MockedStatic<OscarAuditLogger> audit = mockStatic(OscarAuditLogger.class)) {
            OscarAuditLogger auditLogger = auditLogger(audit);
            threeMessages(utilities);
            parsed(factory, "Spire", "first", "CM", "SPI3001");
            parsed(factory, "Spire", "duplicate", "CM", "SPI3002");
            parsed(factory, "Spire", "third", "CM", "SPI3003");

            String result = new SpireHandler().parse(null, SERVICE, FILE, FILE_ID, "127.0.0.1");

            assertThat(result).isEqualTo("success");
            verifyFirstAndThirdRouted(uploader, "Spire");
            verifyDuplicateAudited(auditLogger);
        }
    }

    /**
     * Registers a lab index that already holds one result, found under the accession value the
     * handler searches by.
     */
    private Hl7TextInfoDao daoHolding(String searchedAccession, String storedAccession) {
        Hl7TextInfoDao dao = mock(Hl7TextInfoDao.class);
        Hl7TextInfo stored = new Hl7TextInfo();
        stored.setAccessionNumber(storedAccession);
        when(dao.searchByAccessionNumber(searchedAccession)).thenReturn(List.of(stored));
        registerMock(Hl7TextInfoDao.class, dao);
        return dao;
    }

    private static OscarAuditLogger auditLogger(MockedStatic<OscarAuditLogger> audit) {
        OscarAuditLogger auditLogger = mock(OscarAuditLogger.class);
        audit.when(OscarAuditLogger::getInstance).thenReturn(auditLogger);
        return auditLogger;
    }

    private static void threeMessages(MockedStatic<Utilities> utilities) {
        utilities.when(() -> Utilities.separateMessages(FILE))
                .thenReturn(new ArrayList<>(List.of("first", "duplicate", "third")));
    }

    private static void parsed(MockedStatic<Factory> factory, String type, String message, String orderStatus,
            String accession) {
        io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler parsed =
                mock(io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler.class);
        when(parsed.getOrderStatus()).thenReturn(orderStatus);
        when(parsed.getAccessionNum()).thenReturn(accession);
        factory.when(() -> Factory.getHandler(type, message)).thenReturn(parsed);
    }

    private static void verifyFirstAndThirdRouted(MockedStatic<MessageUploader> uploader, String type) {
        uploader.verify(() -> MessageUploader.routeReport(any(), eq(SERVICE), eq(type), eq("first"), eq(FILE_ID)));
        uploader.verify(() -> MessageUploader.routeReport(any(), eq(SERVICE), eq(type), eq("third"), eq(FILE_ID)));
        uploader.verify(() -> MessageUploader.routeReport(any(), anyString(), anyString(), eq("duplicate"),
                eq(FILE_ID)), never());
    }

    private static void verifyDuplicateAudited(OscarAuditLogger auditLogger) {
        verify(auditLogger, times(1)).log(any(), eq("Lab"), eq("Skip"), anyString());
    }
}
