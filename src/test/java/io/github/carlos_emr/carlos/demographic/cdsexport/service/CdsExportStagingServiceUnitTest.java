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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportStagedFileDto;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
@Tag("cds-export")
class CdsExportStagingServiceUnitTest {
    @TempDir Path root;
    private CdsExportStagingService store;
    private static final String RUN = "22222222-2222-4222-8222-222222222222";
    private final byte[] key = new byte[32];

    @BeforeEach
    void prepare() throws Exception {
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwx------"));
        Arrays.fill(key, (byte) 37);
        store =
                new CdsExportStagingService(
                        root, RUN, 1, new SecretKeySpec(key, "AES"), 0, () -> {});
    }

    @Test
    void shouldAuthenticateLargeFiles_inBoundedIndependentChunks() throws Exception {
        byte[] bytes =
                ("CONFIDENTIAL synthetic café 😀\r\n")
                        .repeat(100000)
                        .getBytes(StandardCharsets.UTF_8);
        var file = store.stage("PATIENT_XML", output -> output.write(bytes));
        assertThat(file.plaintextBytes()).isEqualTo(bytes.length);
        assertThat(file.plaintextSha256())
                .isEqualTo(
                        HexFormat.of()
                                .formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        try (var input = store.open(file)) {
            assertThat(input.readAllBytes()).isEqualTo(bytes);
        }
        byte[] encrypted = Files.readAllBytes(path(file));
        assertThat(new String(encrypted, StandardCharsets.ISO_8859_1))
                .doesNotContain("CONFIDENTIAL");
        assertThat(Files.getPosixFilePermissions(path(file)))
                .isEqualTo(PosixFilePermissions.fromString("rw-------"));
    }

    @Test
    void shouldAuthenticateEmptyFiles_withATerminatorAndIdentity() throws Exception {
        var file = store.stage("EMPTY", output -> {});
        try (var input = store.open(file)) {
            assertThat(input.read()).isEqualTo(-1);
        }
        assertThat(file.plaintextBytes()).isZero();
    }

    @Test
    void shouldRejectTamperedChunks_beforeReleasingTheirPlaintext() throws Exception {
        var file =
                store.stage(
                        "PATIENT_XML",
                        output -> output.write("private".getBytes(StandardCharsets.UTF_8)));
        byte[] bytes = Files.readAllBytes(path(file));
        bytes[85] ^= 1;
        Files.write(path(file), bytes);
        try (var input = store.open(file)) {
            assertThatThrownBy(input::read).hasMessage("CDS_EXPORT_STAGED_AUTHENTICATION_FAILED");
        }
    }

    @Test
    void shouldRejectWrongDigestOrLength_evenWhenChunksAuthenticate() throws Exception {
        var file = store.stage("PATIENT_XML", output -> output.write(new byte[200000]));
        for (var wrong :
                new CdsExportStagedFileDto[] {
                    new CdsExportStagedFileDto(
                            file.memberId(), file.purpose(), "a".repeat(64), file.plaintextBytes()),
                    new CdsExportStagedFileDto(
                            file.memberId(), file.purpose(), file.plaintextSha256(), 1)
                }) {
            try (var input = store.open(wrong)) {
                assertThatThrownBy(input::readAllBytes)
                        .hasMessage("CDS_EXPORT_STAGED_IDENTITY_MISMATCH");
            }
        }
    }

    @Test
    void shouldRejectTruncationOrAppend_withoutAcceptingAnAuthenticatedPrefix() throws Exception {
        var file = store.stage("PATIENT_XML", output -> output.write(new byte[100000]));
        byte[] bytes = Files.readAllBytes(path(file));
        Files.write(path(file), Arrays.copyOf(bytes, bytes.length - 1));
        try (var input = store.open(file)) {
            assertThatThrownBy(input::readAllBytes).hasMessage("CDS_EXPORT_STAGED_TRUNCATED");
        }
        Files.write(path(file), Arrays.copyOf(bytes, bytes.length + 1));
        try (var input = store.open(file)) {
            assertThatThrownBy(input::readAllBytes)
                    .hasMessage("CDS_EXPORT_STAGED_IDENTITY_MISMATCH");
        }
    }

    @Test
    void shouldBindEncryptedFiles_toJobEpochMemberAndPurpose() throws Exception {
        var file = store.stage("PATIENT_XML", output -> output.write(1));
        var wrongEpoch =
                new CdsExportStagingService(
                        root, RUN, 2, new SecretKeySpec(key, "AES"), 0, () -> {});
        assertThatThrownBy(() -> wrongEpoch.open(file))
                .hasMessage("CDS_EXPORT_STAGED_SCOPE_MISMATCH");
        var wrongPurpose =
                new CdsExportStagedFileDto(
                        file.memberId(), "REPORT", file.plaintextSha256(), file.plaintextBytes());
        assertThatThrownBy(() -> store.open(wrongPurpose))
                .hasMessage("CDS_EXPORT_STAGED_SCOPE_MISMATCH");
        String another = "b".repeat(64);
        Files.copy(path(file), root.resolve(another + ".stage"));
        var wrongMember =
                new CdsExportStagedFileDto(
                        another, file.purpose(), file.plaintextSha256(), file.plaintextBytes());
        assertThatThrownBy(() -> store.open(wrongMember))
                .hasMessage("CDS_EXPORT_STAGED_SCOPE_MISMATCH");
    }

    @Test
    void shouldEraseFailedWrites_withoutReturningAnArtifactHandle() throws Exception {
        assertThatThrownBy(
                        () ->
                                store.stage(
                                        "PATIENT_XML",
                                        output -> {
                                            output.write(new byte[100000]);
                                            throw new IOException("COPY_FAILED");
                                        }))
                .hasMessage("COPY_FAILED");
        try (var files = Files.list(root)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void shouldLeaveNoTruncatedFile_whenTheProducerFailsPartWay() throws Exception {
        // A member has no size bound; a write that fails part way still leaves nothing behind.
        assertThatThrownBy(
                        () ->
                                store.stage(
                                        "PATIENT_XML",
                                        output -> {
                                            output.write(new byte[100_000]);
                                            throw new IOException("PRODUCER_FAILED");
                                        }))
                .hasMessage("PRODUCER_FAILED");
        try (var files = Files.list(root)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void shouldPropagateCheckpointFailure_beforeReturningStoredBytes() throws Exception {
        var file = store.stage("PATIENT_XML", output -> output.write(1));
        var cancelled =
                new CdsExportStagingService(
                        root,
                        RUN,
                        1,
                        new SecretKeySpec(key, "AES"),
                        0,
                        () -> {
                            throw new IllegalStateException("FENCED");
                        });
        assertThatThrownBy(() -> cancelled.open(file)).hasMessage("FENCED");
    }

    @Test
    void shouldEraseOnlyAnAuthenticatedOwnedUnpublishedMember_andAllowIdempotentCleanup()
            throws Exception {
        var file =
                store.stage(
                        "PATIENT_XML",
                        output -> output.write("private".getBytes(StandardCharsets.UTF_8)));
        var wrong =
                new CdsExportStagingService(
                        root, RUN, 2, new SecretKeySpec(key, "AES"), 0, () -> {});
        assertThatThrownBy(() -> wrong.discardUnpublished(file))
                .hasMessage("CDS_EXPORT_STAGED_SCOPE_MISMATCH");
        assertThat(Files.exists(path(file))).isTrue();
        store.discardUnpublished(file);
        store.discardUnpublished(file);
        assertThat(Files.exists(path(file))).isFalse();
    }

    @Test
    void shouldRetainAnUnverifiableMember_forOwnedReconciliation() throws Exception {
        var file = store.stage("PATIENT_XML", output -> output.write(new byte[100000]));
        byte[] bytes = Files.readAllBytes(path(file));
        bytes[85] ^= 1;
        Files.write(path(file), bytes);
        assertThatThrownBy(() -> store.discardUnpublished(file))
                .hasMessage("CDS_EXPORT_STAGED_AUTHENTICATION_FAILED");
        assertThat(Files.exists(path(file))).isTrue();
    }

    @Test
    void shouldCleanUpOwnedUnpublishedBytes_afterCancellation() throws Exception {
        var file = store.stage("PATIENT_XML", output -> output.write(1));
        var cancelled =
                new CdsExportStagingService(
                        root,
                        RUN,
                        1,
                        new SecretKeySpec(key, "AES"),
                        0,
                        () -> {
                            throw new IllegalStateException("CDS_EXPORT_CANCELLED");
                        });
        cancelled.discardUnpublished(file);
        assertThat(Files.exists(path(file))).isFalse();
    }

    @Test
    void shouldNeverAttestAWrite_whenTheProducerSwallowsItsFailure() throws Exception {
        // The first chunk's write is fenced (its checkpoint fails); the producer carries on.
        var checks = new java.util.concurrent.atomic.AtomicInteger();
        var fenced =
                new CdsExportStagingService(
                        root,
                        RUN,
                        1,
                        new SecretKeySpec(key, "AES"),
                        0,
                        () -> {
                            if (checks.incrementAndGet() > 1)
                                throw new IllegalStateException("FENCED");
                        });
        assertThatThrownBy(
                        () ->
                                fenced.stage(
                                        "PATIENT_XML",
                                        output -> {
                                            output.write(1);
                                            try {
                                                output.write(new byte[70_000]);
                                            } catch (IllegalStateException swallowed) {
                                                /* deliberately broken producer */
                                            }
                                        }))
                .hasMessage("CDS_EXPORT_STAGED_WRITE_FAILED");
        assertThatThrownBy(
                        () ->
                                store.stage(
                                        "PATIENT_XML",
                                        output -> {
                                            output.write(1);
                                            output.close();
                                            try {
                                                output.write(2);
                                            } catch (IOException swallowed) {
                                                /* deliberately broken producer */
                                            }
                                        }))
                .hasMessage("CDS_EXPORT_STAGED_WRITE_FAILED");
        try (var files = Files.list(root)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void shouldNeverReturnEof_afterAnAuthenticationOrIdentityFailure() throws Exception {
        var file = store.stage("PATIENT_XML", output -> output.write(1));
        var wrong = new CdsExportStagedFileDto(file.memberId(), file.purpose(), "a".repeat(64), 1);
        try (var input = store.open(wrong)) {
            assertThat(input.read()).isEqualTo(1);
            assertThatThrownBy(input::read).hasMessage("CDS_EXPORT_STAGED_IDENTITY_MISMATCH");
            assertThatThrownBy(input::read).hasMessage("CDS_EXPORT_STAGED_READ_FAILED");
        }
        byte[] bytes = Files.readAllBytes(path(file));
        bytes[85] ^= 1;
        Files.write(path(file), bytes);
        try (var input = store.open(file)) {
            assertThatThrownBy(input::read).hasMessage("CDS_EXPORT_STAGED_AUTHENTICATION_FAILED");
            assertThatThrownBy(input::read).hasMessage("CDS_EXPORT_STAGED_READ_FAILED");
        }
    }

    @Test
    void shouldKeepEveryExistingChunkNonce_andRepeatNoneBeyondTheFormer32BitIndex() {
        byte[] header = new byte[80];
        new java.util.Random(5).nextBytes(header);
        // Below 2^32 chunks the nonce is exactly the member's prefix and the 32-bit index, as
        // every member written before has it: such a member still reads byte for byte.
        for (long index : new long[] {0, 1, 65_535, 0x7fff_ffffL, 0xffff_fffeL, 0xffff_ffffL})
            assertThat(CdsExportStagingService.nonce(header, index))
                    .isEqualTo(
                            java.nio.ByteBuffer.allocate(12)
                                    .put(header, 72, 8)
                                    .putInt((int) index)
                                    .array());
        // Past it (a member larger than 256 TiB, once refused) no nonce repeats: indices that
        // share their low 32 bits, and neighbours, all differ.
        var seen = new java.util.HashSet<String>();
        long[] highs = {0, 1, 2, 0x7fff_ffffL, 0xffff_ffffL, 0x1234_5678L};
        long[] lows = {0, 1, 2, 0x8000_0000L, 0xffff_ffffL};
        for (long high : highs)
            for (long low : lows) {
                long index = high << 32 | low;
                if (index < 0) continue;
                assertThat(
                                seen.add(
                                        java.util.HexFormat.of()
                                                .formatHex(
                                                        CdsExportStagingService.nonce(
                                                                header, index))))
                        .isTrue();
            }
        // Only the four bytes before the low index change, never the first four of the prefix.
        assertThat(java.util.Arrays.copyOf(CdsExportStagingService.nonce(header, 1L << 40), 4))
                .isEqualTo(java.util.Arrays.copyOfRange(header, 72, 76));
    }

    @Test
    void shouldStageAMemberOfAnySize_whenBuiltAsAnExportAttemptBuildsItsStore() throws Exception {
        // The store of an export attempt has no size bound: a member far larger than the
        // bound of this test's own store is written and read back whole.
        var unbounded =
                new CdsExportStagingService(
                        root,
                        java.util.UUID.randomUUID().toString(),
                        1,
                        new javax.crypto.spec.SecretKeySpec(new byte[32], "AES"),
                        0,
                        () -> {});
        byte[] content = new byte[200_000];
        new java.util.Random(9).nextBytes(content);
        var file = unbounded.stage("LARGE_MEMBER", output -> output.write(content));
        assertThat(file.plaintextBytes()).isEqualTo(content.length);
        try (var input = unbounded.open(file)) {
            assertThat(input.readAllBytes()).isEqualTo(content);
        }
    }

    private Path path(CdsExportStagedFileDto file) {
        return root.resolve(file.memberId() + ".stage");
    }
}
