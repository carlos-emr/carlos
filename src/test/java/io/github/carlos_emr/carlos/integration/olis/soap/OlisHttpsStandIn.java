/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.KeyStore;
import java.security.Principal;
import java.time.Clock;
import java.util.function.Function;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManagerFactory;

/**
 * Stand-in for OLIS on this computer: an HTTPS server that asks for a client certificate, keeps what it received
 * and answers what the test gives it. All names and certificates are FAKE.
 */
final class OlisHttpsStandIn implements AutoCloseable {

    /** A limit that only a stand-in without an answer reaches. */
    static final int PATIENT_SECONDS = 30;

    static final String HOST = "olis.fake.example";

    /** An answer: HTTP status, content type and body. */
    record Answer(int status, String contentType, byte[] body) {
        static Answer xml(int status, String body) {
            return new Answer(status, "text/xml; charset=utf-8", body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private final HttpsServer server;
    volatile byte[] receivedBody;
    volatile String receivedSoapAction;
    volatile String receivedContentType;
    volatile Principal receivedFrom;

    OlisHttpsStandIn(OlisTestCertificates serverCertificate, OlisTestCertificates trustedClients,
            Function<byte[], Answer> answers) throws Exception {
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(serverCertificate.keystore(), OlisTestCertificates.PASSWORD.toCharArray());
        KeyStore trusted = KeyStore.getInstance("PKCS12");
        trusted.load(null, null);
        trusted.setCertificateEntry("fake", trustedClients.certificate());
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(trusted);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keys.getKeyManagers(), trust.getTrustManagers(), null);

        server = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(context) {
            @Override
            public void configure(HttpsParameters parameters) {
                SSLParameters ssl = context.getDefaultSSLParameters();
                ssl.setNeedClientAuth(true);
                // The version the specification names; a refused client certificate ends its handshake.
                ssl.setProtocols(new String[] {"TLSv1.2"});
                parameters.setSSLParameters(ssl);
            }
        });
        server.createContext("/", exchange -> {
            receivedBody = exchange.getRequestBody().readAllBytes();
            receivedSoapAction = exchange.getRequestHeaders().getFirst("SOAPAction");
            receivedContentType = exchange.getRequestHeaders().getFirst("Content-Type");
            receivedFrom = ((com.sun.net.httpserver.HttpsExchange) exchange).getSSLSession().getPeerPrincipal();
            Answer answer = answers.apply(receivedBody);
            if (answer.contentType() != null) {
                exchange.getResponseHeaders().add("Content-Type", answer.contentType());
            }
            try (exchange) {
                exchange.sendResponseHeaders(answer.status(), answer.body().length == 0 ? -1 : answer.body().length);
                exchange.getResponseBody().write(answer.body());
            } catch (IOException clientHasLeft) {
                // A test about time limits closes the connection before the answer.
            }
        });
        server.start();
    }

    /** The real client, which finds the stand-in's name on this computer. */
    static MetroOlisSoapClient client(Clock clock) {
        return new MetroOlisSoapClient(clock, host -> new InetAddress[] {InetAddress.getLoopbackAddress()});
    }

    String url() {
        return url(server.getAddress().getPort());
    }

    static String url(int port) {
        return "https://" + HOST + ":" + port + "/olis";
    }

    /** Waits long for the answer: a full garbage collection of a busy test run can take seconds. */
    static OlisDecryptedSoapCredentials credentials(String url, OlisTestCertificates client,
            OlisTestCertificates signer, OlisTestCertificates trusted) throws Exception {
        return credentials(url, client, signer, trusted, PATIENT_SECONDS);
    }

    static OlisDecryptedSoapCredentials credentials(String url, OlisTestCertificates client,
            OlisTestCertificates signer, OlisTestCertificates trusted, int answerSeconds) throws Exception {
        return new OlisDecryptedSoapCredentials(
                url, "FAKE", "FAKE", null, null, PATIENT_SECONDS, answerSeconds, 262144,
                client.keystoreBytes(), OlisTestCertificates.PASSWORD.toCharArray(),
                signer.keystoreBytes(), OlisTestCertificates.PASSWORD.toCharArray(), trusted.pem());
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
