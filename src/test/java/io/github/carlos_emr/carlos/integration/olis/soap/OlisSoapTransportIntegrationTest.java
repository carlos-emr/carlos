/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsExchange;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.utility.xml.BoundedXmlInputFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import javax.xml.stream.XMLStreamConstants;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapEnvelopeCodec.HIAL_NS;
import static io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapEnvelopeCodec.SOAP_11_NS;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Verify the bytes sent by the SOAP client, including signatures after serialization. */
@Tag("integration")
class OlisSoapTransportIntegrationTest {
    private static final int LIMIT = 65_536;
    private static final String ANSWER = "MSH|fixture\rMSA|AA|fixture-1\r";
    private static final String FAULT = "<s:Fault><faultcode>s:Client</faultcode>"
            + "<faultstring>fixture fault text</faultstring></s:Fault>";
    private static final OlisSoapRequest QUERY = new OlisSoapRequest("fixture-1", "MSH|fixture");

    private record Reply(int status, String content, boolean chunked, String type) {
        Reply(int status, String content, boolean chunked) {
            this(status, content, chunked, "text/xml; charset=UTF-8");
        }

        byte[] body() {
            return ("<s:Envelope xmlns:s=\"" + SOAP_11_NS + "\" xmlns:h=\"" + HIAL_NS + "\">"
                    + "<s:Body>" + content + "</s:Body></s:Envelope>")
                    .getBytes(type.endsWith("charset=UTF-32") ? java.nio.charset.StandardCharsets.UTF_32BE : UTF_8);
        }
    }
    private record Request(Certificate peer, String action, byte[] body) { }

    @Test
    void shouldPreserveSignedRequestsAndBoundBothResponsePaths_whenUsingHttps() throws Exception {
        var authority = OlisTestCertificates.authority("FAKE authority");
        var client = authority.issue("FAKE client", null);
        var server = authority.issue("FAKE OLIS", OlisHttpsStandIn.HOST);
        String success = signedResponse(server, authority);
        // Count the received UTF-8 bytes, including characters a serializer could expand to numeric references.
        String measured = success + "<!--" + "😀".repeat(32) + "-->";
        String atLimit = measured + " ".repeat(LIMIT - new Reply(200, measured, false).body().length);
        var requests = new ConcurrentLinkedQueue<Request>();
        var replies = new ConcurrentLinkedQueue<>(List.of(
                new Reply(200, success, false, "Text/Xml;; charset=\"UTF-8\"; ; note=a"),
                new Reply(500, FAULT, false, "TEXT/XML"),
                new Reply(500, FAULT, false, "text/xml; charset=UTF-32"),
                new Reply(200, atLimit + " ", false),
                new Reply(500, FAULT.replace("fixture fault text", "x".repeat(LIMIT)), true),
                new Reply(200, atLimit + " ", true),
                new Reply(200, atLimit, false),
                new Reply(200, atLimit, true),
                new Reply(200, success, false, "text/html"),
                new Reply(200, "<other/>", false),
                new Reply(202, success, false),
                new Reply(500, success, false),
                new Reply(503, success, true)));
        var https = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        https.setHttpsConfigurator(requireClientCertificate(server, authority.certificate()));
        https.createContext("/olis", exchange -> {
            try (exchange) {
                var session = ((HttpsExchange) exchange).getSSLSession();
                requests.add(new Request(session.getPeerCertificates()[0], exchange.getRequestHeaders().getFirst("SOAPAction"),
                        exchange.getRequestBody().readAllBytes()));
                Reply reply = replies.remove();
                byte[] body = reply.body();
                exchange.getResponseHeaders().set("Content-Type", reply.type());
                exchange.sendResponseHeaders(reply.status(), reply.chunked() ? 0 : body.length);
                exchange.getResponseBody().write(body);
            }
        });
        https.start();
        String endpoint = OlisHttpsStandIn.url(https.getAddress().getPort());
        try (var credentials = new OlisDecryptedSoapCredentials(endpoint, "fixture", "fixture", "fixture", "Test",
                5, 10, LIMIT, client.keystoreBytes(), OlisTestCertificates.PASSWORD.toCharArray(),
                client.keystoreBytes(), OlisTestCertificates.PASSWORD.toCharArray(), authority.pem())) {
            var transport = OlisHttpsStandIn.client(Clock.systemUTC());
            var successReply = transport.send(QUERY, credentials);
            assertThat(successReply.success()).isTrue();
            assertThat(successReply.httpStatus()).isEqualTo(200);
            assertThat(successReply.hl7ResponsePayload()).isEqualTo(ANSWER);
            var fault = transport.send(QUERY, credentials);
            assertThat(fault.success()).isFalse();
            assertThat(fault.httpStatus()).isEqualTo(500);
            assertThat(fault.faultCategory()).isEqualTo("SOAP_FAULT");
            assertThat(fault.faultCode()).isEqualTo("Client");
            assertThat(fault.hl7ResponsePayload()).isNull();
            var utf32Fault = transport.send(QUERY, credentials);
            assertThat(utf32Fault.faultCategory()).isEqualTo("SOAP_FAULT");
            assertThat(utf32Fault.faultCode()).isEqualTo("Client");

            var fixed = transport.send(QUERY, credentials);
            assertThat(fixed.success()).isFalse();
            assertThat(fixed.httpStatus()).isEqualTo(200);
            assertThat(fixed.faultCategory()).isEqualTo("SOAP_RESPONSE_TOO_LARGE");
            assertThat(fixed.faultCode()).isEqualTo("RESPONSE_TOO_LARGE");
            assertThat(fixed.hl7ResponsePayload()).isNull();

            // The byte cap prevents reading the remote Client fault, leaving only the HTTP error.
            var chunked = transport.send(QUERY, credentials);
            assertThat(chunked.success()).isFalse();
            assertThat(chunked.httpStatus()).isEqualTo(500);
            assertThat(chunked.faultCategory()).isEqualTo("HTTP_ERROR");
            assertThat(chunked.faultCode()).isEqualTo("HTTP_500");
            assertThat(chunked.hl7ResponsePayload()).isNull();

            var oversized = transport.send(QUERY, credentials);
            assertThat(oversized.faultCategory()).isEqualTo("SOAP_RESPONSE_TOO_LARGE");
            assertThat(oversized.hl7ResponsePayload()).isNull();

            // Only wire bytes count.
            for (String framing : List.of("fixed", "chunked")) {
                var accepted = transport.send(QUERY, credentials);
                assertThat(accepted.success()).as(framing).isTrue();
                assertThat(accepted.hl7ResponsePayload()).isEqualTo(ANSWER);
            }
            var mislabeled = transport.send(QUERY, credentials);
            assertThat(mislabeled.faultCode()).isEqualTo("INVALID_CONTENT_TYPE");
            assertThat(mislabeled.hl7ResponsePayload()).isNull();
            assertThat(transport.send(QUERY, credentials).faultCode()).isEqualTo("MISSING_PAYLOAD");

            // Even a correctly signed answer must not turn an acknowledgement or HTTP error into success.
            for (int status : List.of(202, 500, 503)) {
                var rejected = transport.send(QUERY, credentials);
                assertThat(rejected.success()).isFalse();
                assertThat(rejected.httpStatus()).isEqualTo(status);
                assertThat(rejected.faultCategory()).isEqualTo("HTTP_ERROR");
                assertThat(rejected.faultCode()).isEqualTo("HTTP_" + status);
                assertThat(rejected.hl7ResponsePayload()).isNull();
            }
            assertThat(requests).hasSize(13);
            for (Request request : requests) verifyRequest(request, client.certificate());
        } finally {
            https.stop(0);
        }
    }

    @Test
    void shouldDistinguishUnusableSoapRepliesFromHttpFailures_whenThePeerCannotCompleteAQuery() throws Exception {
        var authority = OlisTestCertificates.authority("FAKE authority");
        var client = authority.issue("FAKE client", null);
        var server = authority.issue("FAKE OLIS", OlisHttpsStandIn.HOST);
        var https = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        https.setHttpsConfigurator(requireClientCertificate(server, authority.certificate()));
        // A declared length of zero selects chunked encoding. A negative length sends no entity.
        record Case(String name, int status, String type, byte[] bytes, long length, String expected) { }
        String xml = "text/xml; charset=UTF-8";
        byte[] prefix = "<s:Envelope".getBytes(UTF_8);
        byte[] incomplete = ("<s:Envelope xmlns:s=\"" + SOAP_11_NS + "\"><s:Body><partial>").getBytes(UTF_8);
        byte[] empty = new byte[0];
        byte[] html = "<html><body>offline</body></html>".getBytes(UTF_8);
        byte[] plain = "Unavailable".getBytes(UTF_8);
        byte[] json = "{\"error\":\"offline\"}".getBytes(UTF_8);
        var stalled = new Case("stalled fault", 500, xml, prefix, 256, "HTTP_500");
        var noHeaders = new Case("no headers", 0, null, empty, -1, "NO_ANSWER_IN_TIME");
        var cases = List.of(
                new Case("truncated", 200, xml, prefix, 256, "CLOSED_WITHOUT_ANSWER"),
                new Case("no bytes", 200, xml, empty, 256, "CLOSED_WITHOUT_ANSWER"),
                new Case("empty", 200, xml, empty, -1, "EMPTY_RESPONSE"),
                new Case("no content", 204, xml, empty, -1, "HTTP_204"),
                new Case("malformed", 200, xml, prefix, prefix.length, "XML_PARSE_ERROR"),
                new Case("incomplete XML", 200, xml, incomplete, incomplete.length, "XML_PARSE_ERROR"),
                new Case("HTML success page", 200, "text/html", html, html.length, "INVALID_CONTENT_TYPE"),
                new Case("HTML error page", 500, "text/html", html, html.length, "HTTP_500"),
                new Case("plain error", 500, "text/plain", plain, plain.length, "HTTP_500"),
                new Case("JSON error", 200, "application/json", json, json.length, "INVALID_CONTENT_TYPE"),
                new Case("empty 503", 503, null, empty, -1, "HTTP_503"),
                new Case("chunked 503", 503, xml, empty, 0, "HTTP_503"),
                new Case("HTML gateway error", 502, "text/html", html, html.length, "HTTP_502"),
                new Case("empty acknowledgement", 202, xml, empty, -1, "HTTP_202"),
                stalled, noHeaders);
        var scenarios = new ConcurrentLinkedQueue<>(cases);
        var bodyTimeout = new CountDownLatch(1);
        var headerTimeout = new CountDownLatch(1);
        https.createContext("/olis", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                var reply = scenarios.remove();
                if (reply == noHeaders) {
                    headerTimeout.await(20, TimeUnit.SECONDS);
                    return;
                }
                if (reply.type() != null) exchange.getResponseHeaders().set("Content-Type", reply.type());
                exchange.sendResponseHeaders(reply.status(), reply.length());
                if (reply.bytes().length > 0) exchange.getResponseBody().write(reply.bytes());
                exchange.getResponseBody().flush();
                if (reply == stalled) bodyTimeout.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        https.start();
        var transport = OlisHttpsStandIn.client(Clock.systemUTC());
        String endpoint = OlisHttpsStandIn.url(https.getAddress().getPort());
        try (var credentials = OlisHttpsStandIn.credentials(endpoint, client, client, authority, 3)) {
            for (var scenario : cases) {
                assertThat(scenarios.element()).isSameAs(scenario);
                if (scenario == noHeaders) {
                    assertThatExceptionOfType(OlisTransportException.class).as(scenario.name())
                            .isThrownBy(() -> transport.send(QUERY, credentials))
                            .satisfies(error -> assertThat(error.getDiagnosticCode()).isEqualTo(scenario.expected()));
                } else {
                    var response = transport.send(QUERY, credentials);
                    assertThat(response.success()).as(scenario.name()).isFalse();
                    assertThat(response.httpStatus()).as(scenario.name()).isEqualTo(scenario.status());
                    if (scenario.status() != 200) {
                        assertThat(response.faultCategory()).as(scenario.name()).isEqualTo("HTTP_ERROR");
                    }
                    assertThat(response.faultCode()).as(scenario.name()).isEqualTo(scenario.expected());
                    assertThat(response.hl7ResponsePayload()).as(scenario.name()).isNull();
                }
                if (scenario == stalled) bodyTimeout.countDown();
            }
            assertThat(scenarios).isEmpty();
        } finally {
            bodyTimeout.countDown();
            headerTimeout.countDown();
            https.stop(0);
        }
    }

    private static String signedResponse(OlisTestCertificates server, OlisTestCertificates authority) throws Exception {
        String response = "<Response xmlns=\"" + HIAL_NS + "\"><Content><![CDATA[" + ANSWER + "]]></Content></Response>";
        try (var credentials = OlisHttpsStandIn.credentials(OlisHttpsStandIn.url(443), server, server, authority)) {
            String signed = Base64.getEncoder().encodeToString(OlisSignedMessage.sign(response.getBytes(UTF_8), credentials));
            return "<h:HIALResponse><ClientTransactionID>" + QUERY.clientTransactionId() + "</ClientTransactionID>"
                    + "<SignedResponse><SignedData>" + signed + "</SignedData></SignedResponse></h:HIALResponse>";
        }
    }

    private static void verifyRequest(Request request, X509Certificate certificate) throws Exception {
        assertThat(request.peer()).isEqualTo(certificate);
        assertThat(request.action()).isEqualTo("\"" + OlisSoapEnvelopeCodec.OLIS_SOAP_ACTION + "\"");
        var document = OlisSoapEnvelopeCodec.newHardenedDocumentBuilder().parse(new ByteArrayInputStream(request.body()));
        var body = (Element) document.getElementsByTagNameNS(SOAP_11_NS, "Body").item(0);
        var hial = (Element) body.getElementsByTagNameNS(HIAL_NS, "HIALRequest").item(0);
        assertThat(hial.getElementsByTagName("ClientTransactionID").item(0).getTextContent())
                .isEqualTo(QUERY.clientTransactionId());
        String signed = hial.getElementsByTagName("SignedData").item(0).getTextContent();
        assertThat(OlisSignedMessage.open(signed, List.of(certificate), Instant.now()))
                .isEqualTo(OlisSoapEnvelopeCodec.requestMessage(QUERY.hl7Payload()));
    }

    private static HttpsConfigurator requireClientCertificate(OlisTestCertificates server, Certificate authority) throws Exception {
        var keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(server.keystore(), OlisTestCertificates.PASSWORD.toCharArray());
        var peers = KeyStore.getInstance("PKCS12");
        peers.load(null, null);
        peers.setCertificateEntry("test-authority", authority);
        var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(peers);
        var tls = SSLContext.getInstance("TLS");
        tls.init(keys.getKeyManagers(), trust.getTrustManagers(), null);
        return new HttpsConfigurator(tls) {
            @Override public void configure(HttpsParameters parameters) {
                var options = tls.getDefaultSSLParameters();
                options.setNeedClientAuth(true);
                options.setProtocols(new String[] {"TLSv1.2"});
                parameters.setSSLParameters(options);
            }
        };
    }

    @Test
    void shouldRejectDtdAndDeeplyNestedReplies_asXmlParseErrors() throws Exception {
        var authority = OlisTestCertificates.authority("FAKE authority");
        var client = authority.issue("FAKE client", null);
        var server = authority.issue("FAKE OLIS", OlisHttpsStandIn.HOST);
        String dtdReply = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<!DOCTYPE envelope [<!ENTITY x \"y\">]>"
                + "<s:Envelope xmlns:s=\"" + SOAP_11_NS + "\"><s:Body/></s:Envelope>";
        String deepReply = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<s:Envelope xmlns:s=\"" + SOAP_11_NS + "\"><s:Body>"
                + "<a>".repeat(120) + "x" + "</a>".repeat(120)
                + "</s:Body></s:Envelope>";
        var replies = new ConcurrentLinkedQueue<>(List.of(dtdReply, deepReply, dtdReply));
        var https = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        https.setHttpsConfigurator(requireClientCertificate(server, authority.certificate()));
        https.createContext("/olis", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                byte[] body = replies.remove().getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/xml; charset=UTF-8");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        https.start();
        var transport = OlisHttpsStandIn.client(Clock.systemUTC());
        String endpoint = OlisHttpsStandIn.url(https.getAddress().getPort());
        try (var credentials = OlisHttpsStandIn.credentials(endpoint, client, client, authority)) {
            for (String scenario : List.of("DTD reply", "deep nesting reply")) {
                var response = transport.send(QUERY, credentials);
                assertThat(response.success()).as(scenario).isFalse();
                assertThat(response.faultCode()).as(scenario).isEqualTo("XML_PARSE_ERROR");
            }
            // The JDK normally rejects a DOCTYPE before delivering an event. The OLIS guard
            // must also stop immediately and close a reader that reports the event instead.
            var reader = mock(BoundedXmlInputFactory.ReaderHandle.class);
            when(reader.hasNext()).thenReturn(true, false);
            when(reader.next()).thenReturn(XMLStreamConstants.DTD);
            try (var factory = mockStatic(BoundedXmlInputFactory.class)) {
                factory.when(() -> BoundedXmlInputFactory.createReader(any(InputStream.class), eq("UTF-8")))
                        .thenReturn(reader);
                var response = transport.send(QUERY, credentials);
                assertThat(response.success()).isFalse();
                assertThat(response.faultCode()).isEqualTo("XML_PARSE_ERROR");
                verify(reader).hasNext();
                verify(reader).next();
                verify(reader).close();
            }
        } finally {
            https.stop(0);
        }
    }

    @Test
    void shouldFailWithoutConnecting_whenNoAddressesWereValidated() {
        var attempt = mock(OlisSoapClient.PinnedAttempt.class);
        var addresses = new InetAddress[0];
        assertThatExceptionOfType(java.io.IOException.class)
                .isThrownBy(() -> OlisSoapClient.connectWithFailover(addresses, 10, System::nanoTime, attempt))
                .withMessage("No validated IP addresses available");
        org.mockito.Mockito.verifyNoInteractions(attempt);
    }

    @Test
    void shouldShareOneConnectDeadline_whenMultiplePinnedAddressesFail() {
        var loopback = InetAddress.getLoopbackAddress();
        var addresses = new InetAddress[]{loopback, loopback, loopback, loopback};
        var now = new AtomicLong(Long.MAX_VALUE - 1_000_000L);
        var timeouts = new ArrayList<Integer>();
        var attempts = new ArrayList<Socket>();
        assertThatExceptionOfType(SocketTimeoutException.class).isThrownBy(() ->
                OlisSoapClient.connectWithFailover(addresses, 10, now::get, (socket, address, remaining) -> {
                    attempts.add(socket);
                    timeouts.add(remaining);
                    now.addAndGet(4_750_000L);
                    throw new SocketException("Connection refused");
                }));
        assertThat(timeouts).containsExactly(10, 6, 1);
        assertThat(attempts).doesNotHaveDuplicates().allMatch(Socket::isClosed);
    }

    @Test
    void shouldShareOneConnectTimeoutAcrossResolvedAddresses() throws SocketTimeoutException {
        long deadline = TimeUnit.SECONDS.toNanos(10);
        assertThat(OlisSoapClient.remainingConnectMillis(deadline, 0)).isEqualTo(10_000);
        assertThat(OlisSoapClient.remainingConnectMillis(deadline, TimeUnit.MILLISECONDS.toNanos(7_500)))
                .isEqualTo(2_500);
        assertThat(OlisSoapClient.remainingConnectMillis(deadline, deadline - 1)).isOne();
        assertThatExceptionOfType(SocketTimeoutException.class)
                .isThrownBy(() -> OlisSoapClient.remainingConnectMillis(deadline, deadline));
        assertThatExceptionOfType(SocketTimeoutException.class)
                .isThrownBy(() -> OlisSoapClient.remainingConnectMillis(deadline, deadline + 1));
    }

    @Test
    void shouldPinZeroArgSocketAndFailClosedOnUnpinnedTargets_inPinnedTlsSocketFactory() throws Exception {
        var authority = OlisTestCertificates.authority("FAKE authority");
        var client = authority.issue("FAKE client", null);
        var server = authority.issue("FAKE OLIS", OlisHttpsStandIn.HOST);
        String okBody = signedResponse(server, authority);
        var loopback = InetAddress.getByName("127.0.0.1");
        var https = HttpsServer.create(new InetSocketAddress(loopback, 0), 0);
        https.setHttpsConfigurator(requireClientCertificate(server, authority.certificate()));
        https.createContext("/olis", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                byte[] body = okBody.getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/xml; charset=UTF-8");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        https.start();
        var transport = OlisHttpsStandIn.client(Clock.systemUTC());
        var unpinned = InetAddress.getByName("127.0.0.2");
        String endpoint = OlisHttpsStandIn.url(https.getAddress().getPort());
        try (var credentials = OlisHttpsStandIn.credentials(endpoint, client, client, authority)) {
            var deadPortSocket = new java.net.ServerSocket(0, 1, loopback);
            int closedPort = deadPortSocket.getLocalPort();
            deadPortSocket.close();

            var factory = transport.tlsSocketFactory(credentials, "127.0.0.1", new InetAddress[]{loopback}, null);
            assertThat(factory.getSupportedCipherSuites()).isNotEmpty();
            try (var plain = factory.createSocket()) {
                assertThat(plain).isInstanceOf(OlisSoapClient.PinnedPlainSocket.class);
                plain.setSoTimeout(5000);
                plain.setTcpNoDelay(true);
                // Pass an unpinned/rebound address in SocketAddress; PinnedPlainSocket must ignore it and use pinnedAddrs.
                plain.connect(new InetSocketAddress(unpinned, https.getAddress().getPort()), 5000);
                assertThat(plain.isConnected()).isTrue();
                assertThat(plain.getInetAddress()).isEqualTo(loopback);
                assertThat(plain.getPort()).isEqualTo(https.getAddress().getPort());
                assertThat(plain.getSoTimeout()).isEqualTo(5000);
                assertThat(plain.getTcpNoDelay()).isTrue();
                try (var wrapped = factory.createSocket(plain, "127.0.0.1", https.getAddress().getPort(), true)) {
                    assertThat(wrapped).isInstanceOf(javax.net.ssl.SSLSocket.class);
                    assertThat(((javax.net.ssl.SSLSocket) wrapped).getEnabledProtocols())
                            .containsAnyOf("TLSv1.2", "TLSv1.3");
                }
            }

            // Fail closed on unpinned hosts and addresses across every overload.
            assertThatExceptionOfType(java.io.IOException.class)
                    .isThrownBy(() -> factory.createSocket("evil.example.invalid", https.getAddress().getPort()));
            assertThatExceptionOfType(java.io.IOException.class)
                    .isThrownBy(() -> factory.createSocket("evil.example.invalid", https.getAddress().getPort(), loopback, 0));
            assertThatExceptionOfType(java.io.IOException.class)
                    .isThrownBy(() -> factory.createSocket(unpinned, https.getAddress().getPort()));
            assertThatExceptionOfType(java.io.IOException.class)
                    .isThrownBy(() -> factory.createSocket(unpinned, https.getAddress().getPort(), loopback, 0));
            try (var rawUnpinned = new java.net.Socket(java.net.Proxy.NO_PROXY)) {
                rawUnpinned.connect(new InetSocketAddress(loopback, https.getAddress().getPort()), 5000);
                assertThatExceptionOfType(java.io.IOException.class)
                        .isThrownBy(() -> factory.createSocket(rawUnpinned, "evil.example.invalid", https.getAddress().getPort(), true));
                assertThat(rawUnpinned.isClosed()).isTrue();
            }

            // Unconnected PinnedPlainSocket fails closed when wrapped.
            var unconnected = factory.createSocket();
            assertThat(unconnected.getSoTimeout()).isZero();
            assertThat(unconnected.getTcpNoDelay()).isFalse();
            assertThat(unconnected.getInetAddress()).isNull();
            assertThat(unconnected.getPort()).isZero();
            assertThat(unconnected.getRemoteSocketAddress()).isNull();
            assertThat(unconnected.getLocalPort()).isEqualTo(-1);
            assertThat(unconnected.getLocalAddress()).isNotNull();
            assertThat(unconnected.getLocalSocketAddress()).isNull();
            assertThat(unconnected.isBound()).isFalse();
            assertThat(unconnected.isConnected()).isFalse();
            assertThat(unconnected.isClosed()).isFalse();
            unconnected.bind(new InetSocketAddress(loopback, 0));
            assertThat(unconnected.isBound()).isTrue();
            assertThat(unconnected.getLocalSocketAddress()).isNotNull();
            assertThatExceptionOfType(java.io.IOException.class)
                    .isThrownBy(() -> factory.createSocket(unconnected, "127.0.0.1", closedPort, true));
            assertThatExceptionOfType(java.io.IOException.class)
                    .isThrownBy(() -> unconnected.connect(new java.net.SocketAddress() { }));
            unconnected.close();
            assertThat(unconnected.isClosed()).isTrue();
            assertThatExceptionOfType(java.io.IOException.class)
                    .isThrownBy(() -> unconnected.connect(new InetSocketAddress(loopback, closedPort)));

            // Multi-IP failover: first candidate refuses on closed port or unreachable IP, second succeeds.
            try (var echoServer = new java.net.ServerSocket(0, 1, loopback)) {
                int livePort = echoServer.getLocalPort();
                var failoverFactory = transport.tlsSocketFactory(
                        credentials, "127.0.0.1", new InetAddress[]{unpinned, loopback}, null);
                try (var failover = failoverFactory.createSocket()) {
                    failover.bind(new InetSocketAddress(loopback, 0));
                    failover.connect(new InetSocketAddress(unpinned, livePort));
                    assertThat(failover.isConnected()).isTrue();
                    assertThat(failover.isBound()).isTrue();
                    assertThat(failover.getRemoteSocketAddress()).isNotNull();
                    assertThat(failover.getLocalAddress()).isEqualTo(loopback);
                    assertThat(failover.getLocalPort()).isPositive();
                    assertThat(failover.getLocalSocketAddress()).isNotNull();
                    assertThat(failover.getInputStream()).isNotNull();
                    assertThat(failover.getOutputStream()).isNotNull();
                    failover.setSoTimeout(2000);
                    failover.setTcpNoDelay(false);
                    failover.shutdownInput();
                    failover.shutdownOutput();
                }
            }

            // Positive pinned createSocket overloads and unpinned 0-arg factory path.
            try (var s1 = factory.createSocket("127.0.0.1", https.getAddress().getPort());
                 var s2 = factory.createSocket("127.0.0.1", https.getAddress().getPort(), loopback, 0);
                 var s3 = factory.createSocket(loopback, https.getAddress().getPort());
                 var s4 = factory.createSocket(loopback, https.getAddress().getPort(), loopback, 0)) {
                assertThat(s1).isInstanceOf(javax.net.ssl.SSLSocket.class);
                assertThat(s2).isInstanceOf(javax.net.ssl.SSLSocket.class);
                assertThat(s3).isInstanceOf(javax.net.ssl.SSLSocket.class);
                assertThat(s4).isInstanceOf(javax.net.ssl.SSLSocket.class);
            }
            var unpinnedFactory = transport.tlsSocketFactory(credentials, "127.0.0.1", null, null);
            try (var plainUnpinned = unpinnedFactory.createSocket()) {
                assertThat(plainUnpinned).isNotInstanceOf(OlisSoapClient.PinnedPlainSocket.class);
            }
        } finally {
            https.stop(0);
        }
    }
}
