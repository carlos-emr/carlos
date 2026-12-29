/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.utility.OscarAuditLogger;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Uploads a report again in a new message, for the four feeds that skip a repeated report. The upload
 * checksum does not stop these files, because the message time and the message number differ.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
class RepeatedLabReportUploadIntegrationTest extends LabUploadPageTestBase {
    private OscarAuditLogger auditLog;
    private MockedStatic<OscarAuditLogger> auditLogs;

    @BeforeEach
    void captureAuditLog() {
        // Loading this class asks Spring for a DAO, which works only once the context of the test is there.
        auditLog = mock(OscarAuditLogger.class);
        auditLogs = mockStatic(OscarAuditLogger.class);
        auditLogs.when(OscarAuditLogger::getInstance).thenReturn(auditLog);
    }

    @AfterEach
    void releaseAuditLog() {
        auditLogs.close();
    }

    /** A final report with the accession number, health number and dates where each of the four readers looks. */
    private String report(int delivery, String accession, String result) {
        String number = accession + fileName;
        return "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|2026031" + delivery + "080000||ORU^R01|" + delivery + number + "|P|2.3\r\n"
                + "PID|1|9999999999|" + number + "||FAKEREPEAT^UPLOAD||19800102|F" + "|".repeat(11) + "9999999999\r\n"
                + "PV1|1|O" + "|".repeat(17) + number + "\r\n"
                + "OBR|1||FAKE1|CHEM^Synthetic panel^L^CHEMISTRY||20260310080000|20260310080000\r\n"
                + "OBX|1|NM|QAGLU^Glucose||" + result + "|mmol/L|4.0-6.0|H|||F\r\n";
    }

    private List<Integer> storedReports() {
        return storedMessages().stream().map(Hl7TextMessage::getId).sorted().toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"BIOTEST", "TRUENORTH", "CDL", "Spire"})
    void shouldFileTheReportOnce_whenItIsSentAgainInANewMessage(String type) throws Exception {
        assertThat(upload(type, report(1, "A", "31.4"))).isEqualTo("COMPLETED");
        List<Integer> first = storedReports();
        assertThat(first).hasSize(1);
        verify(auditLog, never()).log(any(), anyString(), anyString(), anyString());

        assertThat(upload(type, report(2, "A", "31.4"))).isEqualTo("COMPLETED");

        assertThat(storedReports()).isEqualTo(first);
        ArgumentCaptor<String> entry = ArgumentCaptor.forClass(String.class);
        verify(auditLog).log(any(), eq("Lab"), eq("Skip"), entry.capture());
        assertThat(entry.getValue()).contains("lab " + first.get(0))
                .doesNotContain("FAKEREPEAT", "9999999999", "31.4", "OBX");
    }

    @ParameterizedTest
    @ValueSource(strings = {"BIOTEST", "TRUENORTH", "CDL", "Spire"})
    void shouldFileTheOtherReports_whenTheFileAlsoRepeatsOne(String type) throws Exception {
        assertThat(upload(type, report(1, "A", "31.4"))).isEqualTo("COMPLETED");

        // The same report twice in one file is filed once, too.
        assertThat(upload(type, report(2, "B", "30.2") + report(2, "A", "31.4") + report(3, "B", "30.2") + report(2, "C", "29.9")))
                .isEqualTo("COMPLETED");

        assertThat(storedReports()).hasSize(3);
    }

    /** Anything a clinician could act on is a new version, also when the laboratory still calls it final. */
    static Stream<Arguments> changes() {
        return Stream.of("BIOTEST", "TRUENORTH", "CDL", "Spire").flatMap(type -> Stream.of(
                Arguments.of(type, "|31.4|", "|3.14|"),
                Arguments.of(type, "|H|||F", "|H|||C"),
                Arguments.of(type, "QAGLU^Glucose", "QAK^Potassium"),
                Arguments.of(type, "FAKEREPEAT^UPLOAD", "FAKEREPEAT^OTHER"),
                Arguments.of(type, "SYNTHETIC|QALAB", "SYNTHETIC|OTHERLAB"),
                Arguments.of(type, "PV1|1|O", "PV1|1|E")));
    }

    @ParameterizedTest
    @MethodSource("changes")
    void shouldFileANewVersion_whenAnythingInTheReportChanged(String type, String was, String is) throws Exception {
        assertThat(upload(type, report(1, "A", "31.4"))).isEqualTo("COMPLETED");

        String changed = report(2, "A", "31.4").replace(was, is);
        assertThat(changed).contains(is);
        assertThat(upload(type, changed)).isEqualTo("COMPLETED");

        assertThat(storedReports()).hasSize(2);
        verify(auditLog, never()).log(any(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldFileTheReport_whenOnlyAnotherFeedDeliveredIt() throws Exception {
        assertThat(upload("CDL", report(1, "A", "31.4"))).isEqualTo("COMPLETED");
        assertThat(upload("TRUENORTH", report(2, "A", "31.4"))).isEqualTo("COMPLETED");

        assertThat(storedReports()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"BIOTEST", "TRUENORTH", "CDL"})
    void shouldFileEveryReport_whenItHasNoAccessionNumber(String type) throws Exception {
        String unnumbered = report(1, "A", "31.4").replace("|A" + fileName, "|");
        assertThat(upload(type, unnumbered)).isEqualTo("COMPLETED");
        assertThat(upload(type, unnumbered.replace("20260311080000", "20260312080000"))).isEqualTo("COMPLETED");

        assertThat(storedReports()).hasSize(2);
    }
}
