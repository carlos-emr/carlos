/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.hcv.HCValidation;
import io.github.carlos_emr.carlos.integration.SoapHttpsTransport;
import io.github.carlos_emr.carlos.integration.SoapHttpsTransport.ResponseCache;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.handler.MessageContext;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
        assertThatThrownBy(() -> builder.build(Runnable.class))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Unknown Ontario service");
    }

    @ParameterizedTest
    @ValueSource(classes = {HCValidation.class, EDTDelegate.class})
    void shouldBuildBothClientsWithoutPackagedContracts(Class<?> contract) throws Exception {
        var config = new EdtClientBuilderConfig();
        config.setServiceUrl("https://localhost/ebs");
        try (var port = (java.io.Closeable) new EdtClientBuilder(config).build(contract)) {
            assertThat(port).isInstanceOf(contract);
        }
    }

    @Test
    void shouldFailOnIncompleteOrChangedReferenceFiles() throws Exception {
        assertThatThrownBy(() -> OntarioTestContracts.load("  "))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Empty");
        assertThatThrownBy(() -> OntarioTestContracts.load(directory.toString()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Missing Ontario contract");
        var pins = new java.util.Properties();
        try (var stream = getClass().getResourceAsStream("/wsdl/models.properties")) {
            pins.load(stream);
        }
        for (String key : pins.stringPropertyNames()) {
            if (!key.startsWith(OntarioTestContracts.PREFIX)) continue;
            var path = directory.resolve(key.substring(OntarioTestContracts.PREFIX.length()));
            Files.createDirectories(path.getParent());
            Files.writeString(path, "synthetic replacement");
        }
        assertThatThrownBy(() -> OntarioTestContracts.load(directory.toString()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("SHA-256 mismatch");
    }

    @Test
    void shouldOfferBothOntarioProtocols_fromTheProductionSocketFactory() throws Exception {
        var config = new EdtClientBuilderConfig();
        config.setServiceUrl("https://localhost/ebs");
        var port = new EdtClientBuilder(config).build(HCValidation.class);
        try (var client = (java.io.Closeable) port) {
            var settings = ((EbsSoapClient<?>) port).getRequestContext();
            var factory = (javax.net.ssl.SSLSocketFactory) settings.get(EbsSoapClient.SSL_SOCKET_FACTORY);
            try (var socket = (javax.net.ssl.SSLSocket) factory.createSocket()) {
                assertThat(socket.getEnabledProtocols()).containsExactlyInAnyOrder("TLSv1.2", "TLSv1.3");
            }
        }
    }

    @Test
    void shouldPreserveTlsFailure_whenTheProviderIsUnavailable() {
        var missing = new NoSuchAlgorithmException("synthetic provider failure");
        try (var tls = mockStatic(SSLContext.class)) {
            tls.when(() -> SSLContext.getInstance("TLSv1.3")).thenThrow(missing);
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
    void shouldLoadClasspathProvider_andReportMissingFileUri() {
        var builder = new EdtClientBuilder();
        assertThatThrownBy(() -> builder.crypto().get()).isInstanceOf(WebServiceException.class)
                .hasMessageContaining("not configured");
        builder.setClientKeystoreFilename("   ");
        assertThatThrownBy(() -> builder.crypto().get()).isInstanceOf(WebServiceException.class)
                .hasMessageContaining("not configured");
        builder.setClientKeystoreFilename("ebs/fixture-client.properties");
        assertThat(builder.crypto().get()).isInstanceOf(org.apache.wss4j.common.crypto.Merlin.class);
        builder.setClientKeystoreFilename(directory.resolve("missing.properties").toUri().toString());
        assertThatThrownBy(() -> builder.crypto().get()).isInstanceOf(WebServiceException.class)
                .hasMessageContaining("Failed to load EBS keystore properties");
    }

    @Test
    void shouldKeepVerifiedContentBinary_untilTheGeneratedPortReadsIt() throws Exception {
        byte[] bytes = new byte[1024 * 1024];
        var attachments = new EbsSoapClient.VerifiedAttachments(Map.of("cid:fixture", bytes));
        assertThat(attachments.isXOPPackage()).isTrue();
        assertThat(attachments.getAttachmentAsByteArray("cid:fixture")).isSameAs(bytes);
        try (var data = attachments.getAttachmentAsDataHandler("cid:fixture").getInputStream()) {
            assertThat(data.readAllBytes()).containsExactly(bytes);
        }
        assertThatThrownBy(() -> attachments.getAttachmentAsByteArray("cid:missing"))
                .isInstanceOf(WebServiceException.class);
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
    void shouldReplayAndCloseLargeReplies_withoutAnAttachmentDirectory() throws Exception {
        var cache = EbsSoapClient.responseCache(Map.of("attachment-memory-threshold", 1));
        byte[] bytes = "synthetic".getBytes(StandardCharsets.UTF_8);
        var replay = cache.read(new ByteArrayInputStream(bytes), -1);
        try (replay) {
            assertThat(replay.readAllBytes()).containsExactly(bytes);
        }
        assertThatThrownBy(replay::read).isInstanceOf(IOException.class);
    }

    @Test
    void shouldCloseSpilledReplay_andLeaveConcurrentFilesUntouched() throws Exception {
        var cache = EbsSoapClient.responseCache(Map.of("attachment-directory", directory.toFile(),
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

    private static SoapHttpsTransport.Request request() {
        return new SoapHttpsTransport.Request(HttpsURLConnection.getDefaultSSLSocketFactory(), 1000, 1000,
                "text/xml", "", output -> output.write(1));
    }

    @Test
    void shouldRequireHttpsAndPositiveResponseLimit_beforeCreatingTheService() {
        assertThatThrownBy(() -> new SoapHttpsTransport(URI.create("http://example.invalid/ebs"), new ResponseCache(1024, 1024, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SoapHttpsTransport(URI.create("https://example.invalid/ebs"), new ResponseCache(0, 0, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldKeepConnectionFailure_whenNoResponseResourcesWereOpened() throws Exception {
        var endpoint = URI.create("https://example.invalid/ebs");
        var failure = new IOException("synthetic connection failure");
        var transport = new SoapHttpsTransport(endpoint, new ResponseCache(1024, 1024, null)) {
            @Override protected HttpsURLConnection openHttpsConnection(URL url) throws IOException { throw failure; }
        };
        assertThatThrownBy(() -> transport.post(request())).isInstanceOf(WebServiceException.class).hasRootCause(failure);
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 500})
    void shouldDisconnectBeforeDecoding_andReleaseSpilledReplay(int status) throws Exception {
        var endpoint = URI.create("https://example.invalid/ebs");
        byte[] page = "<html>Gateway error</html>".getBytes(StandardCharsets.UTF_8);
        var body = new ByteArrayInputStream(page);
        var connection = mock(HttpsURLConnection.class);
        when(connection.getOutputStream()).thenReturn(OutputStream.nullOutputStream());
        when(connection.getResponseCode()).thenReturn(status);
        when(connection.getContentType()).thenReturn("text/html; charset=UTF-8");
        when(connection.getContentLengthLong()).thenReturn((long) page.length);
        when(connection.getInputStream()).thenReturn(body);
        when(connection.getErrorStream()).thenReturn(body);

        var cache = new ResponseCache(1024, 1, directory);
        var transport = new SoapHttpsTransport(endpoint, cache) {
            @Override protected HttpsURLConnection openHttpsConnection(URL url) { return connection; }
        };
        var replay = transport.post(request());
        verify(connection).setRequestMethod("POST");
        verify(connection).setInstanceFollowRedirects(false);
        verify(connection).setChunkedStreamingMode(8192);
        verify(connection).disconnect();
        assertThat(transport.status()).isEqualTo(status);
        try (replay) {
            assertThat(transport.contentType()).startsWith("text/html");
            assertThat(replay.readAllBytes()).containsExactly(page);
        }
        assertThatThrownBy(replay::read).isInstanceOf(IOException.class);
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    void shouldDiscardPartialReplay_onOversizeTruncationAndFailedReads() throws Exception {
        var cache = EbsSoapClient.responseCache(Map.of("attachment-directory", directory.toString(),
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
        assertThatThrownBy(() -> EbsSoapClient.responseCache(Map.of(EbsEnvelope.RESPONSE_MAX_SIZE, value)))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldRejectUnusableSpillConfiguration() throws IOException {
        for (Object path : java.util.List.of("relative/path", directory.resolve("absent"),
                Files.createFile(directory.resolve("file")))) {
            assertThatThrownBy(() -> EbsSoapClient.responseCache(Map.of("attachment-directory", path)))
                    .isInstanceOf(IOException.class);
        }
        assertThatThrownBy(() -> EbsSoapClient.responseCache(Map.of("attachment-memory-threshold", "bad")))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldDefaultOnlyMissingSoap11XopStartInfo() throws Exception {
        String xop = "multipart/related; boundary=fixture; type=\"application/xop+xml\"";
        var inferred = new jakarta.activation.MimeType(EbsSoapClient.multipartContentType(xop));
        assertThat(inferred.getParameter("start-info")).isEqualTo("text/xml");
        assertThat(inferred.getParameter("boundary")).isEqualTo("fixture");

        String explicit = xop + "; start-info=\"application/soap+xml\"";
        assertThat(new jakarta.activation.MimeType(EbsSoapClient.multipartContentType(explicit))
                .getParameter("start-info")).isEqualTo("application/soap+xml");
        for (String other : List.of("multipart/related; boundary=fixture; type=\"text/xml\"",
                "multipart/mixed; boundary=fixture; type=\"application/xop+xml\"")) {
            assertThat(new jakarta.activation.MimeType(EbsSoapClient.multipartContentType(other))
                    .getParameter("start-info")).isNull();
        }
    }

    @Test
    void shouldNormalizeGatewayContentIds_beforeMatchingSignedAttachments() {
        assertThat(EbsSoapClient.contentId("urn%3Aexample%40fixture")).isEqualTo("urn:example@fixture");
        assertThatThrownBy(() -> EbsSoapClient.contentId("urn%XX")).isInstanceOf(IllegalArgumentException.class);
    }
}
