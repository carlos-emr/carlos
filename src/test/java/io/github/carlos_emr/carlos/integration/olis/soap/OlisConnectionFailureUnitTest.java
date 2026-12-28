/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLHandshakeException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * What CARLOS records when a query over HL7 does not succeed: a connection that fails is told apart from an answer
 * of OLIS. The real client talks to a stand-in for OLIS on this computer.
 */
@Tag("unit")
@DisplayName("OLIS HL7 connection failures")
class OlisConnectionFailureUnitTest {

    private static final OlisSoapRequest QUERY = new OlisSoapRequest("FAKE-TX-1", "MSH|FAKE\r");
    private static final Instant NOW = Instant.now();

    private static OlisTestCertificates authority;
    private static OlisTestCertificates server;
    private static OlisTestCertificates client;

    @BeforeAll
    static void issueCertificates() {
        authority = OlisTestCertificates.authority("FAKE authority");
        server = authority.issue("FAKE OLIS", OlisHttpsStandIn.HOST);
        client = authority.issue("FAKE client", null);
    }

    @Test
    void shouldSayCertificateRefused_forAnUnknownAuthority() throws Exception {
        OlisTestCertificates stranger = OlisTestCertificates.authority("FAKE stranger");

        assertFailure(connect(stranger.issue("FAKE OLIS", OlisHttpsStandIn.HOST), client),
                "CERTIFICATE_REFUSED", "SERVER_CERTIFICATE_REFUSED");
    }

    @Test
    void shouldSayCertificateRefused_forTheCertificateOfAnotherHost() throws Exception {
        assertFailure(connect(authority.issue("FAKE OLIS", "other.fake.example"), client),
                "CERTIFICATE_REFUSED", "SERVER_CERTIFICATE_REFUSED");
    }

    @Test
    void shouldSayCertificateExpired_forAnOldServerCertificate() throws Exception {
        OlisTestCertificates old = authority.issue("FAKE OLIS", OlisHttpsStandIn.HOST,
                NOW.minus(Duration.ofDays(60)), NOW.minus(Duration.ofDays(1)));

        assertFailure(connect(old, client), "CERTIFICATE_EXPIRED", "SERVER_CERTIFICATE_EXPIRED");
    }

    @Test
    void shouldSayCertificateRefused_whenOlisDoesNotAcceptTheClinicsCertificate() throws Exception {
        OlisTestCertificates stranger = OlisTestCertificates.authority("FAKE stranger");

        OlisTransportException failure = connect(server, stranger.issue("FAKE client", null));

        // The JDK offers no certificate that the server would not accept, so a TLS 1.2 server answers with the general
        // alert "handshake_failure". Whether it arrives before the server closes the connection is a matter of luck.
        assertThat(failure.getDiagnosticCode())
                .isIn("CLIENT_CERTIFICATE_REFUSED", "TLS_HANDSHAKE_FAILED", "CLOSED_DURING_HANDSHAKE");
        assertThat(OlisFailureCause.isCertificateProblem(failure.getErrorCategory())).isTrue();
        assertThat(OlisFailureCause.mayHaveReachedOlis(failure)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "certificate_unknown,  CERTIFICATE_REFUSED,    CLIENT_CERTIFICATE_REFUSED",
            "unknown_ca,           CERTIFICATE_REFUSED,    CLIENT_CERTIFICATE_REFUSED",
            "certificate_expired,  CERTIFICATE_EXPIRED,    CLIENT_CERTIFICATE_EXPIRED",
            "handshake_failure,    TLS_OR_SIGNATURE_ERROR, TLS_HANDSHAKE_FAILED"})
    void shouldNameTheClinicsCertificate_forTheAlertOfTheServer(String alert, String category, String code) {
        assertFailure(OlisFailureCause.of(new IllegalStateException(
                new SSLHandshakeException("Received fatal alert: " + alert)), false), category, code);
    }

    @Test
    void shouldTellALostAnswer_fromAConnectionThatNeverStood() {
        SocketException closed = new SocketException("Connection reset");
        SocketTimeoutException late = new SocketTimeoutException("Read timed out");

        assertThat(OlisFailureCause.mayHaveReachedOlis(OlisFailureCause.of(closed, true))).isTrue();
        assertThat(OlisFailureCause.mayHaveReachedOlis(OlisFailureCause.of(closed, false))).isFalse();
        assertThat(OlisFailureCause.mayHaveReachedOlis(OlisFailureCause.of(late, true))).isTrue();
        assertThat(OlisFailureCause.mayHaveReachedOlis(OlisFailureCause.of(late, false))).isFalse();
    }

    @Test
    void shouldNotAskOlis_withAnExpiredCertificateOfTheClinic() throws Exception {
        OlisTestCertificates old = authority.issue("FAKE client", null,
                NOW.minus(Duration.ofDays(60)), NOW.minus(Duration.ofDays(1)));
        try (OlisHttpsStandIn olis = new OlisHttpsStandIn(server, authority, body -> fault())) {
            assertFailure(failure(olis.url(), old, client), "CERTIFICATE_EXPIRED", "CLIENT_CERTIFICATE_EXPIRED");
            assertFailure(failure(olis.url(), client, old), "CERTIFICATE_EXPIRED", "SIGNING_CERTIFICATE_EXPIRED");
            assertThat(olis.receivedBody).isNull();
        }
    }

    @Test
    void shouldSayConnectionRefused_whenNothingListens() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = socket.getLocalPort();
        }

        assertFailure(failure(OlisHttpsStandIn.url(port), client, client), "TRANSPORT_ERROR", "CONNECTION_REFUSED");
    }

    @Test
    void shouldSayTimeout_whenOlisDoesNotAnswerInTime() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        try (OlisHttpsStandIn olis = new OlisHttpsStandIn(server, authority, body -> {
            try {
                done.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return fault();
        })) {
            assertFailure(failure(olis.url(), client, client, 2), "TIMEOUT", "NO_ANSWER_IN_TIME");
        } finally {
            done.countDown();
        }
    }

    @Test
    void shouldSayHostUnknown_forANameThatDoesNotResolve() throws Exception {
        try (OlisDecryptedSoapCredentials credentials = OlisHttpsStandIn.credentials(
                "https://olis.fake.invalid/olis", client, client, authority)) {
            assertFailure(catchThrowableOfType(OlisTransportException.class,
                    () -> new MetroOlisSoapClient(Clock.systemUTC()).send(QUERY, credentials)),
                    "HOST_UNKNOWN", "DNS_RESOLUTION_FAILED");
        }
    }

    @Test
    void shouldReportTheFaultAndItsStatus_whenOlisAnswersWithASoapFault() throws Exception {
        assertAnswer(fault(), 500, "SOAP_FAULT", "Server");
    }

    @Test
    void shouldReportTheHttpStatus_whenAServerInBetweenAnswers() throws Exception {
        assertAnswer(new OlisHttpsStandIn.Answer(503, "text/html", "<html>FAKE</html>".getBytes()),
                503, "HTTP_ERROR", "HTTP_503");
        assertAnswer(new OlisHttpsStandIn.Answer(302, "text/html", new byte[0]), 302, "HTTP_ERROR", "HTTP_302");
    }

    @Test
    void shouldSayTooLarge_forAnAnswerAboveTheLimit() throws Exception {
        assertAnswer(OlisHttpsStandIn.Answer.xml(200, "<a>" + "x".repeat(300_000) + "</a>"),
                200, "SOAP_RESPONSE_TOO_LARGE", "RESPONSE_TOO_LARGE");
    }

    private static OlisHttpsStandIn.Answer fault() {
        return OlisHttpsStandIn.Answer.xml(500, "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<s:Body><s:Fault><faultcode>s:Server</faultcode><faultstring>FAKE text</faultstring></s:Fault>"
                + "</s:Body></s:Envelope>");
    }

    private static void assertAnswer(OlisHttpsStandIn.Answer answer, int status, String category, String code)
            throws Exception {
        try (OlisHttpsStandIn olis = new OlisHttpsStandIn(server, authority, body -> answer);
                OlisDecryptedSoapCredentials credentials =
                        OlisHttpsStandIn.credentials(olis.url(), client, client, authority)) {
            OlisSoapResponse response = OlisHttpsStandIn.client(Clock.systemUTC()).send(QUERY, credentials);

            assertThat(response.success()).isFalse();
            assertThat(response.faultCategory()).isEqualTo(category);
            assertThat(response.faultCode()).isEqualTo(code);
            assertThat(response.httpStatus()).isEqualTo(status);
        }
    }

    private static OlisTransportException connect(OlisTestCertificates serverCertificate,
            OlisTestCertificates clientCertificate) throws Exception {
        try (OlisHttpsStandIn olis = new OlisHttpsStandIn(serverCertificate, authority, body -> fault())) {
            return failure(olis.url(), clientCertificate, client);
        }
    }

    private static OlisTransportException failure(String url, OlisTestCertificates clientCertificate,
            OlisTestCertificates signer) throws Exception {
        return failure(url, clientCertificate, signer, OlisHttpsStandIn.PATIENT_SECONDS);
    }

    private static OlisTransportException failure(String url, OlisTestCertificates clientCertificate,
            OlisTestCertificates signer, int answerSeconds) throws Exception {
        try (OlisDecryptedSoapCredentials credentials =
                OlisHttpsStandIn.credentials(url, clientCertificate, signer, authority, answerSeconds)) {
            return catchThrowableOfType(OlisTransportException.class,
                    () -> OlisHttpsStandIn.client(Clock.systemUTC()).send(QUERY, credentials));
        }
    }

    private static void assertFailure(OlisTransportException failure, String category, String code) {
        assertThat(failure).as("a failed connection is not an answer of OLIS").isNotNull();
        assertThat(failure.getErrorCategory() + "/" + failure.getDiagnosticCode()).isEqualTo(category + "/" + code);
    }
}
