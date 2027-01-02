/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.sftp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.HostKeyRepository;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpATTRS;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmDigestCalculator;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmReportDigests;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpException.Category;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link HrmDigestCalculator}, {@link HrmRemoteFilenameValidator}, and
 * {@link JschHrmSftpClient} host-key pinning fail-closed invariants.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM Digest Calculator, Filename Validator, and Host-Key Pinning")
class HrmDigestAndSftpSecurityUnitTest {

    @Test
    void shouldDistinguishFullTransactionFreeAndDemographicFreeDigests_forOscar19Dedup() {
        String base = "<OmdCds><PatientRecord>"
                + "<Demographics><Name>FAKE-ONE</Name></Demographics>"
                + "<ReportsReceived><Content>FAKE-BODY</Content></ReportsReceived>"
                + "<TransactionInformation><DeliverToUserID>D11111</DeliverToUserID></TransactionInformation>"
                + "</PatientRecord></OmdCds>";
        String diffRecipient = "<OmdCds><PatientRecord>"
                + "<Demographics><Name>FAKE-ONE</Name></Demographics>"
                + "<ReportsReceived><Content>FAKE-BODY</Content></ReportsReceived>"
                + "<TransactionInformation><DeliverToUserID>D22222</DeliverToUserID></TransactionInformation>"
                + "</PatientRecord></OmdCds>";
        String diffDemographics = "<OmdCds><PatientRecord>"
                + "<Demographics><Name>FAKE-TWO</Name></Demographics>"
                + "<ReportsReceived><Content>FAKE-BODY</Content></ReportsReceived>"
                + "<TransactionInformation><DeliverToUserID>D11111</DeliverToUserID></TransactionInformation>"
                + "</PatientRecord></OmdCds>";

        HrmReportDigests d1 = HrmDigestCalculator.compute(base.getBytes(StandardCharsets.UTF_8));
        HrmReportDigests d2 = HrmDigestCalculator.compute(diffRecipient.getBytes(StandardCharsets.UTF_8));
        HrmReportDigests d3 = HrmDigestCalculator.compute(diffDemographics.getBytes(StandardCharsets.UTF_8));

        assertThat(d1.fullReportMd5()).hasSize(32).isNotEqualTo(d2.fullReportMd5());
        assertThat(d1.transactionFreeMd5()).isEqualTo(d2.transactionFreeMd5());
        assertThat(d1.demographicFreeMd5()).isNotEqualTo(d2.demographicFreeMd5());

        assertThat(d1.fullReportMd5()).isNotEqualTo(d3.fullReportMd5());
        assertThat(d1.transactionFreeMd5()).isNotEqualTo(d3.transactionFreeMd5());
        assertThat(d1.demographicFreeMd5()).isEqualTo(d3.demographicFreeMd5());
        assertThat(d1.payloadSha256()).hasSize(64);
    }

    @Test
    void shouldRecogniseReportSentAgain_withNewMessageNumberAndCorrectedName() {
        // OntarioMD gives every message its own Message Unique ID, also when the report is the same.
        String original = reportXml("FAKE-ONE", "20261201080000^FAKE-1^FAKE^MR^RPT-1^20261201", "FAKE-BODY");
        String sentAgain = reportXml("FAKE-ONE", "20261205090000^FAKE-2^FAKE^MR^RPT-1^20261201", "FAKE-BODY");
        String corrected = reportXml("FAKE-TWO", "20261205090000^FAKE-3^FAKE^MR^RPT-1^20261201", "FAKE-BODY");
        String otherContent = reportXml("FAKE-TWO", "20261205090000^FAKE-4^FAKE^MR^RPT-1^20261201", "FAKE-OTHER-BODY");

        HrmReportDigests first = HrmDigestCalculator.compute(original.getBytes(StandardCharsets.UTF_8));
        HrmReportDigests again = HrmDigestCalculator.compute(sentAgain.getBytes(StandardCharsets.UTF_8));
        HrmReportDigests fixed = HrmDigestCalculator.compute(corrected.getBytes(StandardCharsets.UTF_8));
        HrmReportDigests other = HrmDigestCalculator.compute(otherContent.getBytes(StandardCharsets.UTF_8));

        assertThat(again.fullReportMd5()).isEqualTo(first.fullReportMd5());
        assertThat(fixed.fullReportMd5()).isNotEqualTo(first.fullReportMd5());
        assertThat(fixed.demographicFreeMd5()).isEqualTo(first.demographicFreeMd5());
        assertThat(other.fullReportMd5()).isNotEqualTo(first.fullReportMd5());
        assertThat(other.demographicFreeMd5()).isNotEqualTo(first.demographicFreeMd5());
        // The audit hash still identifies the bytes that were received.
        assertThat(again.payloadSha256()).isNotEqualTo(first.payloadSha256());
    }

    private static String reportXml(String patientName, String messageUniqueId, String body) {
        return "<OmdCds><PatientRecord>\n"
                + "<Demographics><Name>" + patientName + "</Name></Demographics>\n"
                + "<ReportsReceived><Content>" + body + "</Content></ReportsReceived>\n"
                + "<TransactionInformation><MessageUniqueID>" + messageUniqueId + "</MessageUniqueID>\n"
                + "<DeliverToUserID>D11111</DeliverToUserID></TransactionInformation>\n"
                + "</PatientRecord></OmdCds>";
    }

    @Test
    @DisplayName("dots inside a name lead to no other directory, and OntarioMD asks not to judge file names")
    void shouldAcceptConsecutiveDots_insideAFilename() throws HrmSftpException {
        for (String name : new String[]{"FAKE_report..2026.xml", "..FAKE.xml", "FAKE.."}) {
            assertThat(HrmRemoteFilenameValidator.validateRemoteFilename(name)).isEqualTo(name);
            assertThat(HrmRemoteFilenameValidator.buildRemoteFilePath("Test", name)).isEqualTo("Test/" + name);
        }
    }

    @Test
    void shouldRejectTraversalPaths_forRemoteFilenamesAndDirectories() {
        for (String bad : new String[]{"", " ", ".", "..", "../evil.xml", "a/b.xml", "a\\b.xml", "bad\0name"}) {
            assertThatThrownBy(() -> HrmRemoteFilenameValidator.validateRemoteFilename(bad))
                    .isInstanceOf(HrmSftpException.class)
                    .extracting("category").isEqualTo(Category.INVALID_FILENAME);
        }

        assertThat(HrmRemoteFilenameValidator.normalizeRemoteDirectory(null)).isEqualTo("Test");
        assertThat(HrmRemoteFilenameValidator.normalizeRemoteDirectory("  ./Test/  ")).isEqualTo("Test");
        assertThat(HrmRemoteFilenameValidator.normalizeRemoteDirectory("/outbound/hrm")).isEqualTo("/outbound/hrm");
        assertThatThrownBy(() -> HrmRemoteFilenameValidator.normalizeRemoteDirectory("../escape"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldFailClosedInJschClient_whenHostKeyPinIsMissingOrMismatched() {
        try (JschHrmSftpClient client = new JschHrmSftpClient()) {
            HrmSftpConnectionSpec missingPinSpec = new HrmSftpConnectionSpec(
                    "127.0.0.1", 22, "fakeuser", null, null,
                    "FAKE-KEY".getBytes(StandardCharsets.UTF_8), null, 1000, 1000);

            assertThatThrownBy(() -> client.connect(missingPinSpec))
                    .isInstanceOf(HrmSftpException.class)
                    .extracting("category").isEqualTo(Category.HOST_KEY_MISMATCH);
        }

        byte[] fakeServerKey = "FAKE-SSH-PUBLIC-KEY-BLOB".getBytes(StandardCharsets.UTF_8);
        String validFingerprint = JschHrmSftpClient.computeSha256Fingerprint(fakeServerKey);
        var repo = new JschHrmSftpClient.PinnedFingerprintHostKeyRepository(null, validFingerprint);

        assertThat(repo.check("hrm.example.invalid", fakeServerKey)).isEqualTo(HostKeyRepository.OK);
        assertThat(repo.check("hrm.example.invalid", "DIFFERENT-KEY".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo(HostKeyRepository.CHANGED);
    }

    @Test
    @DisplayName("fingerprints stored in any accepted form match the server, others match nothing")
    void shouldMatchTheServerKey_byEveryFormOfItsFingerprint() throws Exception {
        byte[] serverKey = "FAKE-SSH-PUBLIC-KEY-BLOB".getBytes(StandardCharsets.UTF_8);
        String printed = JschHrmSftpClient.computeSha256Fingerprint(serverKey);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(serverKey);
        String hex = HexFormat.of().formatHex(digest);
        String colonHex = HexFormat.ofDelimiter(":").formatHex(digest);

        for (String stored : new String[]{printed, printed + "=", hex, colonHex, "SHA256:" + hex, "SHA256:" + colonHex}) {
            assertThat(new JschHrmSftpClient.PinnedFingerprintHostKeyRepository(null, stored)
                    .check("hrm.example.invalid", serverKey)).as(stored).isEqualTo(HostKeyRepository.OK);
        }
        String md5 = HexFormat.ofDelimiter(":").formatHex(MessageDigest.getInstance("MD5").digest(serverKey));
        for (String stored : new String[]{printed.substring(0, 13), printed + "A", md5, "SHA256:", "FAKE"}) {
            assertThat(new JschHrmSftpClient.PinnedFingerprintHostKeyRepository(null, stored)
                    .check("hrm.example.invalid", serverKey)).as(stored).isEqualTo(HostKeyRepository.CHANGED);
        }
    }

    @Test
    void shouldIsolateInvalidRemoteFilenames_whenCollectingListedSftpFiles() {
        SftpATTRS regularAttrs = mock(SftpATTRS.class);
        when(regularAttrs.isDir()).thenReturn(false);
        when(regularAttrs.isLink()).thenReturn(false);
        when(regularAttrs.getSize()).thenReturn(128L);
        when(regularAttrs.getMTime()).thenReturn(1700000000);

        SftpATTRS dirAttrs = mock(SftpATTRS.class);
        when(dirAttrs.isDir()).thenReturn(true);

        SftpATTRS linkAttrs = mock(SftpATTRS.class);
        when(linkAttrs.isLink()).thenReturn(true);

        ChannelSftp.LsEntry dot = mock(ChannelSftp.LsEntry.class);
        when(dot.getFilename()).thenReturn(".");
        ChannelSftp.LsEntry badEntry = mock(ChannelSftp.LsEntry.class);
        when(badEntry.getFilename()).thenReturn("../escape.enc");
        when(badEntry.getAttrs()).thenReturn(regularAttrs);
        ChannelSftp.LsEntry goodEntry = mock(ChannelSftp.LsEntry.class);
        when(goodEntry.getFilename()).thenReturn("valid_report.enc");
        when(goodEntry.getAttrs()).thenReturn(regularAttrs);
        ChannelSftp.LsEntry subdir = mock(ChannelSftp.LsEntry.class);
        when(subdir.getFilename()).thenReturn("subdir");
        when(subdir.getAttrs()).thenReturn(dirAttrs);
        ChannelSftp.LsEntry symlink = mock(ChannelSftp.LsEntry.class);
        when(symlink.getFilename()).thenReturn("symlink.enc");
        when(symlink.getAttrs()).thenReturn(linkAttrs);

        List<HrmRemoteFile> listed = JschHrmSftpClient.collectListedFiles(
                List.of(dot, subdir, symlink, goodEntry, badEntry), 50);

        // Both regular entries are returned without throwing so the pipeline isolates badEntry
        // as a per-file failure while still ingesting goodEntry.
        assertThat(listed)
                .extracting(HrmRemoteFile::filename)
                .containsExactly("../escape.enc", "valid_report.enc");
    }

    @Test
    void shouldDisconnectSessionAndWipeIdentities_whenSftpChannelOpenOrConnectFails() throws Exception {
        JSch mockJsch = mock(JSch.class);
        Session mockSession = mock(Session.class);
        ChannelSftp mockChannel = mock(ChannelSftp.class);
        when(mockJsch.getSession(anyString(), anyString(), anyInt())).thenReturn(mockSession);
        when(mockSession.openChannel("sftp")).thenReturn(mockChannel);
        doThrow(new JSchException("FAKE channel connect failed")).when(mockChannel).connect(anyInt());

        HrmSftpConnectionSpec spec = new HrmSftpConnectionSpec(
                // A literal avoids DNS and reaches the mocked session and channel.
                "93.184.216.34", 22, "fakeuser", null, "SHA256:FAKEPIN",
                "FAKE-PRIVATE-KEY".getBytes(StandardCharsets.UTF_8),
                "FAKE-PASS".getBytes(StandardCharsets.UTF_8), 1000, 1000);

        try (JschHrmSftpClient client = new JschHrmSftpClient() {
            @Override
            JSch createJsch() {
                return mockJsch;
            }
        }) {
            assertThatThrownBy(() -> client.connect(spec))
                    .isInstanceOf(HrmSftpException.class)
                    .extracting("category").isEqualTo(Category.CONNECTION_FAILED);
        }

        verify(mockChannel).disconnect();
        verify(mockSession).disconnect();
        verify(mockJsch).removeAllIdentity();

        // Also verify openChannel failure disconnects the live session and wipes JSch identities.
        JSch mockJsch2 = mock(JSch.class);
        Session mockSession2 = mock(Session.class);
        when(mockJsch2.getSession(anyString(), anyString(), anyInt())).thenReturn(mockSession2);
        when(mockSession2.openChannel("sftp")).thenThrow(new JSchException("FAKE openChannel failed"));

        try (JschHrmSftpClient client = new JschHrmSftpClient() {
            @Override
            JSch createJsch() {
                return mockJsch2;
            }
        }) {
            assertThatThrownBy(() -> client.connect(spec))
                    .isInstanceOf(HrmSftpException.class)
                    .extracting("category").isEqualTo(Category.CONNECTION_FAILED);
        }

        verify(mockSession2).disconnect();
        verify(mockJsch2).removeAllIdentity();
    }
}
