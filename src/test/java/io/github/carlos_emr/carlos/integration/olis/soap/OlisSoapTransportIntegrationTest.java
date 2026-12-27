/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsExchange;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.ByteArrayInputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

import static io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapEnvelopeCodec.HIAL_NS;
import static io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapEnvelopeCodec.SOAP_11_NS;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

/** Verify the bytes sent by the actual CXF Dispatch, including signatures after SAAJ serialization. */
@Tag("integration")
class OlisSoapTransportIntegrationTest {
    private static final int LIMIT = 8192;
    private static final String ANSWER = "MSH|fixture\rMSA|AA|fixture-1\r";
    private static final String FAULT = "<s:Fault><faultcode>s:Client</faultcode>"
            + "<faultstring>fixture fault text</faultstring></s:Fault>";
    private static final OlisSoapRequest QUERY = new OlisSoapRequest("fixture-1", "MSH|fixture");

    private record Reply(int status, String content, boolean chunked) { }
    private record Request(Certificate peer, String action, byte[] body) { }

    @Test
    void shouldPreserveSignedRequestsAndBoundBothResponsePaths_whenUsingCxfDispatch() throws Exception {
        var authority = OlisTestCertificates.authority("FAKE authority");
        var client = authority.issue("FAKE client", null);
        var server = authority.issue("FAKE OLIS", OlisHttpsStandIn.HOST);
        String success = signedResponse(server, authority);
        var requests = new ConcurrentLinkedQueue<Request>();
        var replies = new ConcurrentLinkedQueue<>(List.of(
                new Reply(200, success, false),
                new Reply(500, FAULT, false),
                new Reply(200, success + " ".repeat(LIMIT), false),
                new Reply(500, FAULT.replace("fixture fault text", "x".repeat(LIMIT)), true)));
        var https = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        https.setHttpsConfigurator(requireClientCertificate(server, authority.certificate()));
        https.createContext("/olis", exchange -> {
            try (exchange) {
                var session = ((HttpsExchange) exchange).getSSLSession();
                requests.add(new Request(session.getPeerCertificates()[0], exchange.getRequestHeaders().getFirst("SOAPAction"),
                        exchange.getRequestBody().readAllBytes()));
                Reply reply = replies.remove();
                byte[] body = ("<s:Envelope xmlns:s=\"" + SOAP_11_NS + "\" xmlns:h=\"" + HIAL_NS + "\">"
                        + "<s:Body>" + reply.content() + "</s:Body></s:Envelope>").getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/xml; charset=UTF-8");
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

            assertThat(requests).hasSize(4);
            for (Request request : requests) verifyRequest(request, client.certificate());
        } finally {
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
}
