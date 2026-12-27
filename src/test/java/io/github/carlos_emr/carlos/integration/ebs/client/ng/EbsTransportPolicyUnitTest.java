/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.hcv.HCValidation;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.client.ClientTransportException;
import io.github.carlos_emr.carlos.integration.MetroHttpsTransport;
import io.github.carlos_emr.carlos.integration.MetroHttpsTransport.ResponseCache;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.Dispatch;
import jakarta.xml.ws.Service;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.soap.SOAPBinding;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.xml.namespace.QName;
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
    void shouldReportMissingWsdl_whenTheInstallationIsIncomplete(Class<?> contract) throws Exception {
        // Hide just the selected contract without modifying the shared test classpath.
        var resource = contract == HCValidation.class ? "hcv/" : "edt/";
        var classes = EdtClientBuilder.class.getProtectionDomain().getCodeSource().getLocation();
        try (var loader = new URLClassLoader(new URL[]{classes}, EdtClientBuilder.class.getClassLoader()) {
            Class<?> loadBuilder() throws ClassNotFoundException {
                return findClass(EdtClientBuilder.class.getName());
            }
            @Override public URL getResource(String name) {
                return name.startsWith("META-INF/ontario/" + resource) ? null : super.getResource(name);
            }
        }) {
            var type = loader.loadBuilder();
            var builder = type.getConstructor().newInstance();
            var build = type.getMethod("build", Class.class);
            assertThatThrownBy(() -> build.invoke(builder, contract))
                    .cause().isInstanceOf(WebServiceException.class).hasMessageContaining("Missing packaged Ontario WSDL: " + resource);
        }
    }

    @Test
    void shouldOfferBothOntarioProtocols_fromTheProductionSocketFactory() throws Exception {
        var config = new EdtClientBuilderConfig();
        config.setServiceUrl("https://localhost/ebs");
        var port = new EdtClientBuilder(config).build(HCValidation.class);
        try (var client = (java.io.Closeable) port) {
            var settings = ((jakarta.xml.ws.BindingProvider) port).getRequestContext();
            var factory = (javax.net.ssl.SSLSocketFactory) settings.get(com.sun.xml.ws.developer.JAXWSProperties.SSL_SOCKET_FACTORY);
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
    void shouldReplayAndCloseLargeReplies_withoutAnAttachmentDirectory() throws Exception {
        var cache = MetroEbsClientBuilder.responseCache(Map.of("attachment-memory-threshold", 1));
        byte[] bytes = "synthetic".getBytes(StandardCharsets.UTF_8);
        var replay = cache.read(new ByteArrayInputStream(bytes), -1);
        try (replay) {
            assertThat(replay.readAllBytes()).containsExactly(bytes);
        }
        assertThatThrownBy(replay::read).isInstanceOf(IOException.class);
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

    private static Dispatch<SOAPMessage> dispatch(MetroHttpsTransport transport, URI endpoint) {
        var service = transport.create(null, new QName("urn:fixture", "Service"));
        var port = new QName("urn:fixture", "Port");
        service.addPort(port, SOAPBinding.SOAP11HTTP_BINDING, endpoint.toString());
        return service.createDispatch(port, SOAPMessage.class, Service.Mode.MESSAGE);
    }

    @Test
    void shouldRequireHttpsAndPositiveResponseLimit_beforeCreatingTheService() {
        assertThatThrownBy(() -> new MetroHttpsTransport(URI.create("http://example.invalid/ebs"), 1024))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MetroHttpsTransport(URI.create("https://example.invalid/ebs"), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldKeepConnectionFailure_whenNoResponseResourcesWereOpened() throws Exception {
        var endpoint = URI.create("https://example.invalid/ebs");
        var failure = new IOException("synthetic connection failure");
        var transport = new MetroHttpsTransport(endpoint, 1024) {
            @Override protected HttpsURLConnection openHttpsConnection(URL url) throws IOException { throw failure; }
        };
        var client = dispatch(transport, endpoint);
        try (var ignored = (java.io.Closeable) client) {
            var request = MessageFactory.newInstance().createMessage();
            assertThatThrownBy(() -> client.invoke(request)).isInstanceOf(WebServiceException.class).hasRootCause(failure);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 500})
    void shouldCloseSpilledReplay_whenMetroRejectsHtmlBeforeDecoding(int status) throws Exception {
        var endpoint = URI.create("https://example.invalid/ebs");
        byte[] page = "<html>Gateway error</html>".getBytes(StandardCharsets.UTF_8);
        var body = new ByteArrayInputStream(page);
        var connection = mock(HttpsURLConnection.class);
        when(connection.getRequestMethod()).thenReturn("POST");
        when(connection.getOutputStream()).thenReturn(OutputStream.nullOutputStream());
        when(connection.getResponseCode()).thenReturn(status);
        when(connection.getContentType()).thenReturn("text/html; charset=UTF-8");
        when(connection.getContentLength()).thenReturn(page.length);
        when(connection.getContentLengthLong()).thenReturn((long) page.length);
        when(connection.getInputStream()).thenReturn(body);
        when(connection.getErrorStream()).thenReturn(body);

        var cache = mock(ResponseCache.class);
        when(cache.limit()).thenReturn(1024L);
        var transport = new MetroHttpsTransport(endpoint, 1024) {
            @Override protected HttpsURLConnection openHttpsConnection(URL url) { return connection; }
            @Override protected ResponseCache cache(Packet request) { return cache; }
        };
        var dispatch = dispatch(transport, endpoint);
        // DELETE_ON_CLOSE can unlink a spill immediately. Check the actual file handle.
        try (var ignored = (java.io.Closeable) dispatch;
             var replay = new ResponseCache(1024, 1, directory).read(new ByteArrayInputStream(page), page.length)) {
            when(cache.read(body, page.length)).thenReturn(replay);
            var request = MessageFactory.newInstance().createMessage();
            assertThatThrownBy(() -> dispatch.invoke(request)).isInstanceOf(ClientTransportException.class);
            verify(cache).read(body, page.length);
            verify(connection).disconnect();
            assertThatThrownBy(replay::read).isInstanceOf(IOException.class);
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
    void shouldDefaultOnlyMissingSoap11XopStartInfo() throws Exception {
        String xop = "multipart/related; boundary=fixture; type=\"application/xop+xml\"";
        var inferred = new jakarta.activation.MimeType(MetroEbsClientBuilder.multipartContentType(xop));
        assertThat(inferred.getParameter("start-info")).isEqualTo("text/xml");
        assertThat(inferred.getParameter("boundary")).isEqualTo("fixture");

        String explicit = xop + "; start-info=\"application/soap+xml\"";
        assertThat(new jakarta.activation.MimeType(MetroEbsClientBuilder.multipartContentType(explicit))
                .getParameter("start-info")).isEqualTo("application/soap+xml");
        for (String other : List.of("multipart/related; boundary=fixture; type=\"text/xml\"",
                "multipart/mixed; boundary=fixture; type=\"application/xop+xml\"")) {
            assertThat(new jakarta.activation.MimeType(MetroEbsClientBuilder.multipartContentType(other))
                    .getParameter("start-info")).isNull();
        }
    }

    @Test
    void shouldNormalizeGatewayContentIds_beforeMatchingSignedAttachments() {
        assertThat(MetroEbsClientBuilder.contentId("urn%3Aexample%40fixture")).isEqualTo("urn:example@fixture");
        assertThatThrownBy(() -> MetroEbsClientBuilder.contentId("urn%XX")).isInstanceOf(IllegalArgumentException.class);
    }
}
