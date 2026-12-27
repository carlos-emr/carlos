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
import io.github.carlos_emr.carlos.integration.olis.soap.OlisHl7AndSoapUnitTest.TestKeyMaterial;
import org.apache.wss4j.common.WSS4JConstants;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import javax.xml.crypto.dsig.Reference;
import javax.xml.crypto.dsig.XMLSignature;
import javax.xml.crypto.dsig.XMLSignatureFactory;
import javax.xml.crypto.dsig.dom.DOMValidateContext;
import java.io.ByteArrayInputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.Charset;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapEnvelopeCodec.HIAL_NS;
import static io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapEnvelopeCodec.SOAP_11_NS;
import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mockStatic;

/** Verify the bytes sent by the actual Metro Dispatch, including signatures after SAAJ serialization. */
@Tag("integration")
class OlisSoapTransportIntegrationTest {
    private static final int LIMIT = 65_536; // Minimum supported OLIS configuration.
    private static final String SUCCESS = "<h:HIALResponse><h:ServerTransactionID>fixture-1</h:ServerTransactionID>"
            + "<h:Payload>MSH|fixture</h:Payload></h:HIALResponse>";
    private static final String FAULT = "<s:Fault><faultcode>s:Client</faultcode>"
            + "<faultstring>fixture fault text</faultstring></s:Fault>";
    private static final OlisSoapRequest QUERY = new OlisSoapRequest(
            "fixture-1", "fixture", "Test", "PRACTITIONER", "Test", "MSH|fixture");

    private record Reply(int status, String content, boolean chunked, String type, Charset charset) {
        byte[] body() {
            return ("<s:Envelope xmlns:s=\"" + SOAP_11_NS + "\" xmlns:h=\"" + HIAL_NS + "\">"
                    + "<s:Body>" + content + "</s:Body></s:Envelope>").getBytes(charset);
        }
    }
    private record Request(Certificate peer, String action, byte[] body) { }

    private static String sizedPayload(int bytes) {
        var template = new Reply(200, SUCCESS, false, "text/xml; charset=UTF-8", UTF_8);
        return "MSH|fixture" + "x".repeat(bytes - template.body().length);
    }

    private static Reply sizedSuccess(int bytes, boolean chunked) {
        var reply = new Reply(200, SUCCESS.replace("MSH|fixture", sizedPayload(bytes)),
                chunked, "text/xml; charset=UTF-8", UTF_8);
        assertThat(reply.body()).hasSize(bytes);
        return reply;
    }

    @Test
    void shouldPreserveSignedRequestsAndBoundBothResponsePaths_whenUsingMetroDispatch() throws Exception {
        verifyTransport(new MetroOlisSoapClient(Clock.systemUTC(), false));
    }

    @Test
    void shouldReturnAuditableFaultsOnlyAfterResponseHeaders_whenThePeerStopsSending() throws Exception {
        var client = OlisHl7AndSoapUnitTest.generateEphemeralTestMaterial(Instant.now(), false);
        var server = OlisHl7AndSoapUnitTest.generateEphemeralTestMaterial(Instant.now(), true);
        var certificate = store(client).getCertificate("fake-olis-alias");
        var https = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        https.setHttpsConfigurator(requireClientCertificate(server, certificate));
        var scenarios = new ConcurrentLinkedQueue<>(List.of(
                "truncated", "no bytes", "empty", "no content", "malformed", "incomplete XML", "stalled fault",
                "empty 503", "chunked 503", "empty 202", "no headers"));
        var bodyTimeout = new CountDownLatch(1);
        var headerTimeout = new CountDownLatch(1);
        https.createContext("/OLIS", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                String scenario = scenarios.remove();
                if ("no headers".equals(scenario)) {
                    headerTimeout.await(20, TimeUnit.SECONDS);
                    return;
                }
                if ("empty 503".equals(scenario)) {
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                exchange.getResponseHeaders().set("Content-Type", "text/xml; charset=UTF-8");
                byte[] prefix = "<s:Envelope".getBytes(UTF_8);
                switch (scenario) {
                    case "empty" -> exchange.sendResponseHeaders(200, -1);
                    case "no content" -> exchange.sendResponseHeaders(204, -1);
                    case "chunked 503" -> exchange.sendResponseHeaders(503, 0);
                    case "empty 202" -> exchange.sendResponseHeaders(202, -1);
                    case "malformed", "incomplete XML" -> {
                        byte[] xml = "malformed".equals(scenario) ? prefix :
                                ("<s:Envelope xmlns:s=\"" + SOAP_11_NS + "\"><s:Body><partial>").getBytes(UTF_8);
                        exchange.sendResponseHeaders(200, xml.length);
                        exchange.getResponseBody().write(xml);
                    }
                    default -> {
                        boolean stall = "stalled fault".equals(scenario);
                        exchange.sendResponseHeaders(stall ? 500 : 200, 256);
                        if (!"no bytes".equals(scenario)) exchange.getResponseBody().write(prefix);
                        exchange.getResponseBody().flush();
                        if (stall) bodyTimeout.await(20, TimeUnit.SECONDS);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        https.start();
        var transport = new MetroOlisSoapClient(Clock.systemUTC(), false);
        URI loopback = URI.create("https://127.0.0.1:" + https.getAddress().getPort() + "/OLIS");
        String endpoint = "https://olis.example.invalid/OLIS";
        try (var routes = mockStatic(OlisSoapEndpointValidator.class);
             var credentials = new OlisDecryptedSoapCredentials(endpoint, "fixture", "fixture", "fixture", "Test",
                     5, 3, LIMIT, client.pkcs12Bytes(), client.password().toCharArray(),
                     client.pkcs12Bytes(), client.password().toCharArray(), server.certPem())) {
            routes.when(() -> OlisSoapEndpointValidator.validateEndpointUrl(endpoint)).thenReturn(loopback);
            while (!"empty 503".equals(scenarios.element())) {
                String scenario = scenarios.element();
                var response = transport.send(QUERY, credentials);
                assertThat(response.success()).as(scenario).isFalse();
                assertThat(response.httpStatus()).as(scenario).isEqualTo(500);
                assertThat(response.faultCategory()).as(scenario).isEqualTo("SOAP_FAULT");
                assertThat(response.faultCode()).as(scenario).isEqualTo("no bytes".equals(scenario) ? "Server" : "Client");
                assertThat(response.hl7ResponsePayload()).as(scenario).isNull();
            }
            bodyTimeout.countDown();
            for (String scenario : List.of("empty 503", "chunked 503", "empty 202")) {
                assertThat(scenarios.element()).isEqualTo(scenario);
                assertThatExceptionOfType(OlisTransportException.class).isThrownBy(() -> transport.send(QUERY, credentials))
                        .satisfies(error -> assertThat(error.getDiagnosticCode()).isEqualTo("SOAP_DISPATCH_FAILED"));
            }
            assertThatExceptionOfType(OlisTransportException.class).isThrownBy(() -> transport.send(QUERY, credentials))
                    .satisfies(error -> assertThat(error.getDiagnosticCode()).isEqualTo("SOAP_TIMEOUT"));
            assertThat(scenarios).isEmpty();
        } finally {
            bodyTimeout.countDown();
            headerTimeout.countDown();
            https.stop(0);
        }
    }

    static void verifyTransport(OlisSoapTransport transport) throws Exception {
        var client = OlisHl7AndSoapUnitTest.generateEphemeralTestMaterial(Instant.now(), false);
        var server = OlisHl7AndSoapUnitTest.generateEphemeralTestMaterial(Instant.now(), true);
        var certificate = store(client).getCertificate("fake-olis-alias");
        var requests = new ConcurrentLinkedQueue<Request>();
        var replies = new ConcurrentLinkedQueue<>(List.of(
                new Reply(200, SUCCESS.replace("MSH|fixture", "MSH|Québec"), false,
                        "Text/Xml;; charset=\"ISO-8859-1\"; ; note=a", ISO_8859_1),
                new Reply(500, FAULT, false, "TEXT/XML", UTF_8),
                new Reply(200, SUCCESS, false, "text/html; charset=UTF-8", UTF_8),
                new Reply(200, "<h:HIALResponse/>", false, "text/xml; charset=UTF-8", UTF_8),
                sizedSuccess(LIMIT + 1, false),
                sizedSuccess(LIMIT + 1, true),
                new Reply(500, FAULT.replace("fixture fault text", "x".repeat(LIMIT)), true,
                        "text/xml; charset=UTF-8", UTF_8),
                sizedSuccess(65_500, false),
                sizedSuccess(LIMIT, false),
                sizedSuccess(LIMIT, true)));
        var https = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        https.setHttpsConfigurator(requireClientCertificate(server, certificate));
        https.createContext("/OLIS", exchange -> {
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
        URI loopback = URI.create("https://127.0.0.1:" + https.getAddress().getPort() + "/OLIS");
        // Route only this synthetic URL to the local fixture. Keep peer and host verification enabled.
        String endpoint = "https://olis.example.invalid/OLIS";
        try (var routes = mockStatic(OlisSoapEndpointValidator.class);
             var credentials = new OlisDecryptedSoapCredentials(endpoint, "fixture", "fixture", "fixture", "Test",
                     5, 10, LIMIT, client.pkcs12Bytes(), client.password().toCharArray(),
                     client.pkcs12Bytes(), client.password().toCharArray(), server.certPem())) {
            routes.when(() -> OlisSoapEndpointValidator.validateEndpointUrl(endpoint)).thenReturn(loopback);
            var success = transport.send(QUERY, credentials);
            assertThat(success.success()).isTrue();
            assertThat(success.serverTransactionId()).isEqualTo("fixture-1");
            assertThat(success.hl7ResponsePayload()).isEqualTo("MSH|Québec");
            var fault = transport.send(QUERY, credentials);
            assertThat(fault.success()).isFalse();
            assertThat(fault.faultCategory()).isEqualTo("SOAP_FAULT");
            assertThat(fault.faultCode()).isEqualTo("Client");
            assertThat(fault.hl7ResponsePayload()).isNull();
            assertThatExceptionOfType(OlisTransportException.class).isThrownBy(() -> transport.send(QUERY, credentials))
                    .satisfies(error -> assertThat(error.getDiagnosticCode()).isEqualTo("SOAP_DISPATCH_FAILED"));
            assertThatExceptionOfType(OlisTransportException.class).isThrownBy(() -> transport.send(QUERY, credentials))
                    .satisfies(error -> assertThat(error.getDiagnosticCode()).isEqualTo("MISSING_PAYLOAD"));
            for (String response : List.of("fixed-length success", "chunked success", "chunked fault")) {
                // The adapter maps oversized responses to a local Server fault.
                // A remote Client fault would survive if the chunked response were accepted.
                var rejected = transport.send(QUERY, credentials);
                assertThat(rejected.success()).as(response).isFalse();
                assertThat(rejected.httpStatus()).as(response).isEqualTo(500);
                assertThat(rejected.faultCode()).as(response).isEqualTo("Server");
                assertThat(rejected.faultCategory()).as(response).isEqualTo("SOAP_FAULT");
                assertThat(rejected.hl7ResponsePayload()).as(response).isNull();
            }
            // Metro can add a namespace and an empty Header when serializing this headerless response.
            // Only the actual HTTP entity counts toward the configured limit.
            for (String response : List.of("near limit", "fixed-length at limit", "chunked at limit")) {
                String expected = sizedPayload(replies.element().body().length);
                var accepted = transport.send(QUERY, credentials);
                assertThat(accepted.success()).as(response).isTrue();
                assertThat(accepted.serverTransactionId()).as(response).isEqualTo("fixture-1");
                assertThat(accepted.hl7ResponsePayload()).as(response).isEqualTo(expected);
            }
            assertThat(requests).hasSize(10);
            for (Request request : requests) verifyRequest(request, certificate);
        } finally {
            https.stop(0);
        }
    }

    private static void verifyRequest(Request request, Certificate certificate) throws Exception {
        assertThat(request.peer()).isEqualTo(certificate);
        assertThat(request.action()).isEqualTo("\"" + OlisSoapEnvelopeCodec.OLIS_SOAP_ACTION + "\"");
        var document = OlisSoapEnvelopeCodec.newHardenedDocumentBuilder().parse(new ByteArrayInputStream(request.body()));
        var signature = document.getElementsByTagNameNS(XMLSignature.XMLNS, "Signature").item(0);
        var context = new DOMValidateContext(certificate.getPublicKey(), signature);
        var body = (Element) document.getElementsByTagNameNS(SOAP_11_NS, "Body").item(0);
        var timestamp = (Element) document.getElementsByTagNameNS(WSS4JConstants.WSU_NS, "Timestamp").item(0);
        context.setIdAttributeNS(body, WSS4JConstants.WSU_NS, "Id");
        context.setIdAttributeNS(timestamp, WSS4JConstants.WSU_NS, "Id");
        var signed = XMLSignatureFactory.getInstance("DOM").unmarshalXMLSignature(context);
        assertThat(signed.validate(context)).isTrue();
        assertThat(signed.getSignedInfo().getReferences()).extracting(Reference::getURI).containsExactlyInAnyOrder(
                "#" + body.getAttributeNS(WSS4JConstants.WSU_NS, "Id"),
                "#" + timestamp.getAttributeNS(WSS4JConstants.WSU_NS, "Id"));
        assertThat(body.getElementsByTagNameNS(HIAL_NS, "Payload").item(0).getTextContent()).isEqualTo(QUERY.hl7Payload());
    }

    private static HttpsConfigurator requireClientCertificate(TestKeyMaterial server, Certificate client) throws Exception {
        var keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store(server), server.password().toCharArray());
        var peers = KeyStore.getInstance("PKCS12");
        peers.load(null, null);
        peers.setCertificateEntry("client", client);
        var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(peers);
        var tls = SSLContext.getInstance("TLS");
        tls.init(keys.getKeyManagers(), trust.getTrustManagers(), null);
        return new HttpsConfigurator(tls) {
            @Override public void configure(HttpsParameters parameters) {
                var options = tls.getDefaultSSLParameters();
                options.setNeedClientAuth(true);
                parameters.setSSLParameters(options);
            }
        };
    }

    private static KeyStore store(TestKeyMaterial material) throws Exception {
        var result = KeyStore.getInstance("PKCS12");
        result.load(new ByteArrayInputStream(material.pkcs12Bytes()), material.password().toCharArray());
        return result;
    }
}
