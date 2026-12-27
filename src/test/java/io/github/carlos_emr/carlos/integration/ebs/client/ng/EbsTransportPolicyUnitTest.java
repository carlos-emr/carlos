/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import ca.ontario.health.hcv.HCValidation;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.handler.MessageContext;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;

@Tag("unit")
@Tag("mcedt")
class EbsTransportPolicyUnitTest {
    @TempDir Path directory;

    @Test
    void shouldKeepServiceIdentity_whenUsingBeanConfiguration() {
        var config = new EdtClientBuilderConfig();
        config.setServiceId("TEST0001");
        var builder = new EdtClientBuilder();
        builder.setConfig(config);
        assertThat(EdtClientBuilder.createIdpHeader(builder.getConfig().getServiceId()).getServiceUserMUID())
                .isEqualTo("TEST0001");
    }

    @Test
    void shouldRejectUnknownContract_beforeOpeningTheTransport() {
        var builder = new EdtClientBuilder();
        assertThatThrownBy(() -> builder.build(Runnable.class)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldReportMissingWsdl_whenTheInstallationIsIncomplete() throws Exception {
        // Hide just the packaged HCV contract without modifying the shared test classpath.
        var classes = EdtClientBuilder.class.getProtectionDomain().getCodeSource().getLocation();
        var builderName = EdtClientBuilder.class.getName();
        try (var loader = new URLClassLoader(new URL[]{classes}, EdtClientBuilder.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.equals(builderName) && findLoadedClass(name) == null) return findClass(name);
                return super.loadClass(name, resolve);
            }
            @Override public URL getResource(String name) {
                return name.startsWith("META-INF/ontario/hcv/") ? null : super.getResource(name);
            }
        }) {
            var type = loader.loadClass(builderName);
            var builder = type.getConstructor().newInstance();
            var build = type.getMethod("build", Class.class);
            assertThatThrownBy(() -> build.invoke(builder, HCValidation.class))
                    .cause().isInstanceOf(WebServiceException.class).hasMessageContaining("Missing packaged Ontario WSDL: hcv/");
        }
    }

    @Test
    void shouldPreserveTlsFailure_whenTheProviderIsUnavailable() {
        var missing = new NoSuchAlgorithmException("synthetic provider failure");
        try (var tls = mockStatic(SSLContext.class)) {
            tls.when(() -> SSLContext.getInstance("TLS")).thenThrow(missing);
            assertThatThrownBy(() -> new EdtClientBuilder().build(HCValidation.class))
                    .isInstanceOf(WebServiceException.class).hasCause(missing);
        }
    }

    @Test
    void shouldLoadClasspathProperties_andReportMissingFileOnFirstUse() throws Exception {
        var builder = new EdtClientBuilder();
        builder.setClientKeystoreFilename("ebs/synthetic-crypto.properties");
        var fromClasspath = builder.crypto();
        builder.setClientKeystoreFilename(directory.resolve("missing.properties").toString());
        var fromFile = builder.crypto();
        assertThat(fromClasspath.get().getDefaultX509Identifier()).isEqualTo("synthetic-classpath");
        assertThatThrownBy(fromFile::get).isInstanceOf(WebServiceException.class).hasCauseInstanceOf(IOException.class);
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
