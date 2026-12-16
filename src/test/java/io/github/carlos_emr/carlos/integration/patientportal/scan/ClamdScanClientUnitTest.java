/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal.scan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnixDomainSocketAddress;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The clamd client against a fake clamd that speaks {@code INSTREAM} (issue #282). The scan must
 * fail closed: only clamd's exact "clean" answer lets a file out of quarantine.
 */
@Tag("unit")
@Tag("patient-portal")
class ClamdScanClientUnitTest {
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    @TempDir
    Path dir;

    private static byte[] fakeFile(int size, long seed) {
        byte[] bytes = new byte[size];
        new Random(seed).nextBytes(bytes);
        return bytes;
    }

    @Test
    @DisplayName("should answer clean and send the whole file in framed chunks when clamd says OK")
    void shouldAnswerCleanAndFrameTheStream_whenClamdSaysOk() throws IOException {
        byte[] file = fakeFile(200_000, 1);
        try (FakeClamd clamd = FakeClamd.onUnixSocket(dir.resolve("c.sock"))) {
            VirusScanVerdict verdict =
                    new ClamdScanClient(clamd.address(), TIMEOUT, 65_536).scan(new ByteArrayInputStream(file));

            assertThat(verdict).isEqualTo(VirusScanVerdict.clean());
            assertThat(clamd.framingBroken()).isFalse();
            assertThat(clamd.streams()).hasSize(1);
            assertThat(clamd.streams().get(0)).isEqualTo(file);
            // 200 000 bytes in 64 KiB chunks: three full ones and the rest, then the zero length.
            assertThat(clamd.chunkSizes().get(0)).containsExactly(65_536, 65_536, 65_536, 3_392);
        }
    }

    @Test
    @DisplayName("should send no chunk for an empty file and still read clamd's answer")
    void shouldSendOnlyTheEnd_forAnEmptyFile() throws IOException {
        try (FakeClamd clamd = FakeClamd.onUnixSocket(dir.resolve("c.sock"))) {
            VirusScanVerdict verdict =
                    new ClamdScanClient(clamd.address(), TIMEOUT).scan(new ByteArrayInputStream(new byte[0]));

            assertThat(verdict.isClean()).isTrue();
            assertThat(clamd.chunkSizes()).containsExactly(java.util.List.of());
        }
    }

    @Test
    @DisplayName("should report clamd's finding under its signature name")
    void shouldReportTheFinding_whenClamdFindsSomething() throws IOException {
        byte[] file = fakeFile(100_000, 2);
        System.arraycopy(FakeClamd.FAKE_MARKER, 0, file, 70_000, FakeClamd.FAKE_MARKER.length);
        try (FakeClamd clamd = FakeClamd.onUnixSocket(dir.resolve("c.sock"))) {
            VirusScanVerdict verdict = new ClamdScanClient(clamd.address(), TIMEOUT).scan(new ByteArrayInputStream(file));

            assertThat(verdict.outcome()).isEqualTo(VirusScanVerdict.Outcome.FOUND);
            assertThat(verdict.detail()).isEqualTo(FakeClamd.FAKE_SIGNATURE);
            assertThat(verdict.isClean()).isFalse();
        }
    }

    @Test
    @DisplayName("should be unavailable, not clean, when nothing listens on the socket")
    void shouldBeUnavailable_whenNothingListens() {
        ClamdScanClient client = new ClamdScanClient(UnixDomainSocketAddress.of(dir.resolve("none.sock")), TIMEOUT);

        assertThat(client.scan(new ByteArrayInputStream(fakeFile(10, 3))))
                .isEqualTo(VirusScanVerdict.unavailable(VirusScanVerdict.REASON_CONNECT_FAILED));
    }

    @Test
    @DisplayName("should be unavailable when clamd closes the connection without answering")
    void shouldBeUnavailable_whenClamdClosesWithoutAnswering() throws IOException {
        try (FakeClamd clamd = FakeClamd.onUnixSocket(dir.resolve("c.sock")).mode(FakeClamd.Mode.CLOSE_AT_ONCE)) {
            VirusScanVerdict verdict =
                    new ClamdScanClient(clamd.address(), TIMEOUT).scan(new ByteArrayInputStream(fakeFile(300_000, 4)));

            assertThat(verdict).isEqualTo(VirusScanVerdict.unavailable(VirusScanVerdict.REASON_IO_ERROR));
        }
    }

    @Test
    @DisplayName("should give up at the deadline when clamd never answers")
    void shouldTimeOut_whenClamdNeverAnswers() throws IOException {
        try (FakeClamd clamd = FakeClamd.onUnixSocket(dir.resolve("c.sock")).mode(FakeClamd.Mode.HANG)) {
            long started = System.nanoTime();
            VirusScanVerdict verdict = new ClamdScanClient(clamd.address(), Duration.ofMillis(500))
                    .scan(new ByteArrayInputStream(fakeFile(1_000, 5)));
            Duration took = Duration.ofNanos(System.nanoTime() - started);

            assertThat(verdict).isEqualTo(VirusScanVerdict.unavailable(VirusScanVerdict.REASON_TIMED_OUT));
            assertThat(took).isLessThan(Duration.ofSeconds(5));
        }
    }

    @Test
    @DisplayName("should read clamd's size-limit answer when it stops reading part way")
    void shouldReportTheSizeLimit_whenClamdStopsReadingEarly() throws IOException {
        try (FakeClamd clamd = FakeClamd.onUnixSocket(dir.resolve("c.sock")).sizeLimitBytes(100_000)) {
            VirusScanVerdict verdict = new ClamdScanClient(clamd.address(), TIMEOUT, 65_536)
                    .scan(new ByteArrayInputStream(fakeFile(8_000_000, 6)));

            assertThat(verdict).isEqualTo(VirusScanVerdict.unavailable(VirusScanVerdict.REASON_SIZE_LIMIT));
        }
    }

    @Test
    @DisplayName("should never answer clean when clamd says OK before it was sent the whole file")
    void shouldNotAnswerClean_whenClamdSaysOkPartWay() throws IOException {
        try (FakeClamd clamd = FakeClamd.onUnixSocket(dir.resolve("c.sock")).earlyReply(100_000, "stream: OK")) {
            ClamdScanClient client = new ClamdScanClient(clamd.address(), TIMEOUT, 65_536);

            VirusScanVerdict partWay = client.scan(new ByteArrayInputStream(fakeFile(8_000_000, 7)));
            assertThat(partWay).isEqualTo(VirusScanVerdict.unavailable(VirusScanVerdict.REASON_UNEXPECTED_REPLY));
            assertThat(clamd.streams()).as("no stream reached its terminator").isEmpty();

            // Control: the same clamd, sent a file under the point where it answers early, reads it whole and
            // the same "OK" after the terminator is clean.
            assertThat(client.scan(new ByteArrayInputStream(fakeFile(50_000, 8)))).isEqualTo(VirusScanVerdict.clean());
            assertThat(clamd.streams()).hasSize(1);
        }
    }

    @Test
    @DisplayName("should still reject a file clamd finds something in before it was sent the whole file")
    void shouldReject_whenClamdFindsSomethingPartWay() throws IOException {
        try (FakeClamd clamd = FakeClamd.onUnixSocket(dir.resolve("c.sock"))
                .earlyReply(100_000, "stream: " + FakeClamd.FAKE_SIGNATURE + " FOUND")) {
            VirusScanVerdict verdict = new ClamdScanClient(clamd.address(), TIMEOUT, 65_536)
                    .scan(new ByteArrayInputStream(fakeFile(8_000_000, 9)));

            assertThat(verdict).isEqualTo(VirusScanVerdict.found(FakeClamd.FAKE_SIGNATURE));
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "stream: OK|unavailable|unexpected_reply",
        "stream: OK\u0000|unavailable|unexpected_reply",
        "stream: FAKE.Test.Marker-1 FOUND|found|FAKE.Test.Marker-1",
        "INSTREAM size limit exceeded. ERROR|unavailable|size_limit",
        "stream: something else|unavailable|unexpected_reply"})
    @DisplayName("should read an answer given before the whole file was sent, never as clean")
    void shouldNeverReadAnEarlyAnswerAsClean_forEachAnswer(String reply, String outcome, String detail) {
        VirusScanVerdict verdict = ClamdScanClient.parseEarly(reply);

        assertThat(verdict.isClean()).isFalse();
        assertThat(verdict.outcome().name()).isEqualToIgnoringCase(outcome);
        assertThat(verdict.detail()).isEqualTo(detail);
    }

    @Test
    @DisplayName("should be unavailable when the file cannot be read from quarantine")
    void shouldBeUnavailable_whenTheSourceCannotBeRead() throws IOException {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("FAKE read failure");
            }
        };
        try (FakeClamd clamd = FakeClamd.onUnixSocket(dir.resolve("c.sock"))) {
            assertThat(new ClamdScanClient(clamd.address(), TIMEOUT).scan(broken))
                    .isEqualTo(VirusScanVerdict.unavailable(VirusScanVerdict.REASON_SOURCE_UNREADABLE));
        }
    }

    @Test
    @DisplayName("should work over a loopback port as over a Unix socket")
    void shouldScan_overALoopbackPort() throws IOException {
        try (FakeClamd clamd = FakeClamd.onLoopbackPort()) {
            assertThat(new ClamdScanClient(clamd.address(), TIMEOUT).scan(new ByteArrayInputStream(fakeFile(5_000, 7))))
                    .isEqualTo(VirusScanVerdict.clean());
        }
    }

    @Test
    @DisplayName("should refuse a clamd on another host: the patient's files never leave this one")
    void shouldRefuseAnotherHost_forTheClamdAddress() throws IOException {
        InetSocketAddress elsewhere = new InetSocketAddress(InetAddress.getByAddress(new byte[] {10, 0, 0, 5}), 3310);
        InetSocketAddress unresolved = InetSocketAddress.createUnresolved("clamd.example", 3310);

        assertThatThrownBy(() -> new ClamdScanClient(elsewhere, TIMEOUT)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClamdScanClient(unresolved, TIMEOUT)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should read clamd's version line, printable characters only")
    void shouldReturnTheSignatureVersion_whenClamdAnswersVersion() throws IOException {
        try (FakeClamd clamd = FakeClamd.onUnixSocket(dir.resolve("c.sock"))) {
            assertThat(new ClamdScanClient(clamd.address(), TIMEOUT).signatureVersion()).contains(FakeClamd.FAKE_VERSION);
        }
        assertThat(new ClamdScanClient(UnixDomainSocketAddress.of(dir.resolve("none.sock")), TIMEOUT).signatureVersion())
                .isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
        "'stream: OK'|CLEAN|''",
        "'stream: Win.Test.EICAR_HDB-1 FOUND'|FOUND|Win.Test.EICAR_HDB-1",
        "'stream: FOUND'|FOUND|unnamed_finding",
        "'stream:  FOUND'|FOUND|unnamed_finding",
        "'stream: <b>Bad</b> FOUND'|FOUND|bBadb",
        "'INSTREAM size limit exceeded. ERROR'|UNAVAILABLE|size_limit",
        "'Can''t allocate memory ERROR'|UNAVAILABLE|scanner_error",
        "'stream: ok'|UNAVAILABLE|unexpected_reply",
        "'stream: OK extra'|UNAVAILABLE|unexpected_reply",
        "'OK'|UNAVAILABLE|unexpected_reply",
        "'1: stream: OK'|UNAVAILABLE|unexpected_reply",
        "''|UNAVAILABLE|unexpected_reply",
    })
    @DisplayName("should read each clamd answer, clean only for exactly stream: OK")
    void shouldReadEachAnswer_failingClosed(String reply, VirusScanVerdict.Outcome outcome, String detail) {
        VirusScanVerdict verdict = ClamdScanClient.parse(reply);
        VirusScanVerdict withNul = ClamdScanClient.parse(reply + "\0");

        assertThat(verdict.outcome()).isEqualTo(outcome);
        assertThat(verdict.detail()).isEqualTo(detail);
        assertThat(withNul).isEqualTo(verdict);
    }

    @Test
    @DisplayName("should be clean for stream: OK followed by a newline rather than a NUL")
    void shouldBeClean_forStreamOkFollowedByNewline() {
        assertThat(ClamdScanClient.parse("stream: OK\n").isClean()).isTrue();
    }

    @Test
    @DisplayName("should keep a finding's name to safe characters and at most 128 of them")
    void shouldKeepTheSignatureSafe_forLogsAndAudit() {
        assertThat(VirusScanVerdict.found(null).detail()).isEqualTo(VirusScanVerdict.UNNAMED_FINDING);
        assertThat(VirusScanVerdict.found("a b/c\\d;e").detail()).isEqualTo("abcde");
        assertThat(VirusScanVerdict.found("x".repeat(300)).detail()).hasSize(128);
    }

    @Test
    @DisplayName("should hold every file when no scanner is configured, without reading it")
    void shouldHoldEveryFile_whenNoScannerIsConfigured() {
        AtomicBoolean read = new AtomicBoolean();
        InputStream watched = new InputStream() {
            @Override
            public int read() {
                read.set(true);
                return -1;
            }
        };

        VirusScanVerdict verdict = UnconfiguredVirusScanner.INSTANCE.scan(watched);

        assertThat(verdict).isEqualTo(VirusScanVerdict.unavailable(VirusScanVerdict.REASON_NOT_CONFIGURED));
        assertThat(read).isFalse();
        assertThat(UnconfiguredVirusScanner.INSTANCE.isConfigured()).isFalse();
        assertThat(UnconfiguredVirusScanner.INSTANCE.signatureVersion()).isEmpty();
    }
}
