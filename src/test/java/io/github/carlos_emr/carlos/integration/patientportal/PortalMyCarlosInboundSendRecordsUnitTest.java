/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.Send;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.SendFile;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The claimed-message records hold byte arrays (the acknowledgement, its digest, a file's digest): they compare
 * and hash those by content, keep their own copies, and print no bytes (Sonar S6218, issue #282).
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosInboundSendRecordsUnitTest {
    private static byte[] digest(int seed) {
        byte[] digest = new byte[32];
        digest[0] = (byte) seed;
        return digest;
    }

    private static Send send(byte[] ackSha256, byte[] signedAck) {
        return new Send(7L, "FAKE-clinic", "FAKE-key", "FAKE-message", "FAKE-chain", null, 42, 3L, "FILED", null,
                1, 100L, null, null, 1L, 2L, 3L, 4L, ackSha256, signedAck, 1L);
    }

    private static SendFile file(byte[] plainSha256) {
        return new SendFile(9L, 7L, 0, "FAKE-attachment", "application/pdf", "FAKE letter", 100L, plainSha256,
                "CLEAN", "FAKE-scanner", 5L, "FAKE-token", null);
    }

    @Test
    @DisplayName("should compare and hash a claimed message and its file by their bytes")
    void shouldCompareAndHashByTheirBytes_forEqualArraysInOtherInstances() {
        byte[] ack = "FAKE signed acknowledgement".getBytes(StandardCharsets.US_ASCII);

        assertThat(send(digest(1), ack)).isEqualTo(send(digest(1), ack.clone()))
                .hasSameHashCodeAs(send(digest(1), ack.clone()));
        assertThat(send(digest(1), ack)).isNotEqualTo(send(digest(2), ack));
        assertThat(send(digest(1), ack))
                .isNotEqualTo(send(digest(1), "FAKE other acknowledgement".getBytes(StandardCharsets.US_ASCII)));
        assertThat(file(digest(1))).isEqualTo(file(digest(1))).hasSameHashCodeAs(file(digest(1)));
        assertThat(file(digest(1))).isNotEqualTo(file(digest(2)));
    }

    @Test
    @DisplayName("should keep its own copies of its arrays and print no bytes")
    void shouldKeepItsOwnCopyAndPrintNoBytes_whenTheCallersArrayChanges() {
        byte[] given = digest(1);
        SendFile kept = file(given);
        byte[] ackDigest = digest(3);
        byte[] ack = "FAKE signed acknowledgement".getBytes(StandardCharsets.US_ASCII);
        Send sent = send(ackDigest, ack);

        given[0] = 9;
        kept.plainSha256()[1] = 9;
        ackDigest[0] = 9;
        ack[0] = 'X';
        sent.ackSha256()[1] = 9;
        sent.signedAck()[1] = 'X';

        assertThat(kept.plainSha256()).isEqualTo(digest(1));
        assertThat(sent.ackSha256()).isEqualTo(digest(3));
        assertThat(sent.signedAck()).isEqualTo("FAKE signed acknowledgement".getBytes(StandardCharsets.US_ASCII));
        assertThat(kept).hasToString("InboundSendFile[REDACTED]");
        assertThat(send(digest(1), null)).hasToString("InboundSend[REDACTED]");
    }
}
