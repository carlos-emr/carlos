/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import jakarta.xml.ws.handler.MessageContext;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("unit")
@Tag("mcedt")
class EbsTransportPolicyUnitTest {
    @TempDir Path directory;

    @Test
    void shouldKeepVerifiedContentBinary_untilTheGeneratedPortReadsIt() throws Exception {
        var doc = javax.xml.parsers.DocumentBuilderFactory.newDefaultNSInstance().newDocumentBuilder().newDocument();
        var payload = doc.createElementNS(null, "content");
        var include = doc.createElementNS("http://www.w3.org/2004/08/xop/include", "xop:Include");
        payload.appendChild(include);
        byte[] bytes = new byte[1024 * 1024];
        var data = new org.jvnet.staxex.Base64Data();
        data.set(bytes, bytes.length, "application/octet-stream", true);
        var buffer = MetroEbsClientBuilder.binaryPayload(payload, Map.of(include, data));
        var reader = buffer.readAsXMLStreamReader();
        reader.nextTag();
        reader.next();
        assertThat(reader.getPCDATA()).isInstanceOf(org.jvnet.staxex.Base64Data.class);
        assertThat(((org.jvnet.staxex.Base64Data) reader.getPCDATA()).getExact()).isSameAs(bytes);
        reader.close();
    }

    @Test
    void shouldExposeOnlyFixedEventsAndNumericStatus_whenDiagnosticsAreEnabled() {
        assertThat(new EdtClientBuilderConfig().isLoggingRequired()).isFalse();
        var body = mock(InputStream.class);
        var attachments = mock(java.util.Collection.class);
        try (var logs = LogCapture.forLogger(EbsDiagnostics.class)) {
            var message = Map.of(MessageContext.HTTP_RESPONSE_CODE, 200,
                    MessageContext.INBOUND_MESSAGE_ATTACHMENTS, attachments, "body", body,
                    "Authorization", "FAKE_EBS_CREDENTIAL");
            EbsDiagnostics.record(true, message);
            EbsDiagnostics.record(false, message);
            for (Object status : java.util.List.of("FAKE_EBS_SECRET", 99, 600)) {
                EbsDiagnostics.record(false, Map.of(MessageContext.HTTP_RESPONSE_CODE, status));
            }
            assertThat(logs.messages()).containsExactly("EBS request prepared", "EBS response processed: httpStatus=200",
                    "EBS response processed: httpStatus=-1", "EBS response processed: httpStatus=-1",
                    "EBS response processed: httpStatus=-1");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
            verifyNoInteractions(body, attachments);
        }
    }

    @Test
    void shouldCloseSpilledReplay_andLeaveConcurrentFilesUntouched() throws Exception {
        var cache = MetroEbsClientBuilder.responseCache(Map.of("attachment-directory", directory.toFile(),
                "attachment-memory-threshold", "128", EbsEnvelope.RESPONSE_MAX_SIZE, 1024));
        var bytes = new byte[1024];
        new java.util.Random(3868).nextBytes(bytes);
        var unrelated = Files.writeString(directory.resolve("unrelated"), "fixture");
        var replay = cache.read(new ByteArrayInputStream(bytes), bytes.length);
        try (replay) {
            assertThat(replay.readAllBytes()).containsExactly(bytes);
        }
        assertThatThrownBy(replay::read).isInstanceOf(IOException.class);
        try (var files = Files.list(directory)) {
            assertThat(files).containsExactly(unrelated);
        }
    }

    @Test
    void shouldDiscardPartialReplay_onOversizeTruncationAndFailedReads() throws Exception {
        var cache = MetroEbsClientBuilder.responseCache(Map.of("attachment-directory", directory.toString(),
                "attachment-memory-threshold", 1, EbsEnvelope.RESPONSE_MAX_SIZE, "128"));
        assertThatThrownBy(() -> cache.read(new ByteArrayInputStream(new byte[129]), -1))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> cache.read(new ByteArrayInputStream(new byte[127]), 128))
                .isInstanceOf(IOException.class);
        var failed = new InputStream() {
            int reads;
            @Override public int read() throws IOException {
                if (reads++ > 10) throw new IOException("synthetic read error");
                return 1;
            }
        };
        assertThatThrownBy(() -> cache.read(failed, -1)).isInstanceOf(IOException.class);
        assertThat(directory).isEmptyDirectory();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "invalid"})
    void shouldRejectInvalidResponseLimits(String value) {
        assertThatThrownBy(() -> MetroEbsClientBuilder.responseCache(Map.of(EbsEnvelope.RESPONSE_MAX_SIZE, value)))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldRejectUnusableSpillConfiguration() throws IOException {
        for (Object path : java.util.List.of("relative/path", directory.resolve("absent"),
                Files.createFile(directory.resolve("file")))) {
            assertThatThrownBy(() -> MetroEbsClientBuilder.responseCache(Map.of("attachment-directory", path)))
                    .isInstanceOf(IOException.class);
        }
        assertThatThrownBy(() -> MetroEbsClientBuilder.responseCache(Map.of("attachment-memory-threshold", "bad")))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldNormalizeGatewayContentIds_beforeMatchingSignedAttachments() {
        assertThat(MetroEbsClientBuilder.contentId("urn%3Aexample%40fixture")).isEqualTo("urn:example@fixture");
        assertThatThrownBy(() -> MetroEbsClientBuilder.contentId("urn%XX")).isInstanceOf(IllegalArgumentException.class);
    }
}
