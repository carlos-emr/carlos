/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.OscarAuditLogger;

/**
 * Unit tests for {@link RepeatedLabReport#isStored(LoggedInInfo, String, String)} handling
 * null, blank, and malformed Base64 stored payloads safely.
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("lab")
@DisplayName("RepeatedLabReport unit tests")
class RepeatedLabReportUnitTest extends CarlosUnitTestBase {

    private static final String ACCESSION = "FAKE-ACC-BASE64";
    private static final String REPORT_V1 = String.join("\r",
            "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260311080000||ORU^R01|MSG-1|P|2.3",
            "PID|1|9999999999|" + ACCESSION + "||FAKEREPEAT^PATIENT||19800102|F",
            "PV1|1|O" + "|".repeat(17) + ACCESSION,
            "OBR|1||" + ACCESSION + "|CHEM^Synthetic panel||20260310080000|20260310080000",
            "OBX|1|NM|QAGLU^Glucose||5.2|mmol/L|4.0-6.0|N|||F") + "\r";
    private static final String REPORT_V2 = REPORT_V1
            .replace("20260311080000", "20260312080000")
            .replace("MSG-1", "MSG-2");

    private Hl7TextInfoDao infoDao;
    private Hl7TextMessageDao messageDao;

    @BeforeEach
    void setUp() {
        infoDao = createAndRegisterMock(Hl7TextInfoDao.class);
        messageDao = createAndRegisterMock(Hl7TextMessageDao.class);
    }

    private static Hl7TextInfo candidate(int labNo) {
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(labNo);
        return info;
    }

    private static Hl7TextMessage storedMessage(int id, String type, String base64Payload) {
        Hl7TextMessage msg = new Hl7TextMessage();
        ReflectionTestUtils.setField(msg, "id", id);
        msg.setType(type);
        msg.setBase64EncodedeMessage(base64Payload);
        return msg;
    }

    @Test
    void shouldDetectSubsequentDuplicate_whenEarlierStoredPayloadsAreBlankOrCorrupt() throws Exception {
        String validEncoded = Base64.getEncoder().encodeToString(REPORT_V1.getBytes(StandardCharsets.UTF_8));
        when(infoDao.searchByAccessionNumber(ACCESSION))
                .thenReturn(List.of(candidate(101), candidate(102), candidate(103), candidate(104)));
        when(messageDao.find(101)).thenReturn(storedMessage(101, "CDL", null));
        when(messageDao.find(102)).thenReturn(storedMessage(102, "CDL", "   "));
        when(messageDao.find(103)).thenReturn(storedMessage(103, "CDL", "===corrupt"));
        when(messageDao.find(104)).thenReturn(storedMessage(104, "CDL", validEncoded));

        OscarAuditLogger audit = mock(OscarAuditLogger.class);
        try (MockedStatic<OscarAuditLogger> audits = mockStatic(OscarAuditLogger.class)) {
            audits.when(OscarAuditLogger::getInstance).thenReturn(audit);

            boolean duplicate = RepeatedLabReport.isStored(new LoggedInInfo(), "CDL", REPORT_V2);

            assertThat(duplicate).isTrue();
            verify(audit).log(any(), eq("Lab"), eq("Skip"), eq("Duplicate lab skipped - already stored as lab 104"));
        }
    }

    @Test
    void shouldReturnFalseWithoutThrowing_whenOnlyStoredCandidateHasCorruptBase64() throws Exception {
        when(infoDao.searchByAccessionNumber(ACCESSION)).thenReturn(List.of(candidate(201)));
        when(messageDao.find(201)).thenReturn(storedMessage(201, "CDL", "A"));

        OscarAuditLogger audit = mock(OscarAuditLogger.class);
        try (MockedStatic<OscarAuditLogger> audits = mockStatic(OscarAuditLogger.class)) {
            audits.when(OscarAuditLogger::getInstance).thenReturn(audit);

            boolean duplicate = RepeatedLabReport.isStored(new LoggedInInfo(), "CDL", REPORT_V2);

            assertThat(duplicate).isFalse();
            verify(audit, never()).log(any(), anyString(), anyString(), anyString());
        }
    }
}
