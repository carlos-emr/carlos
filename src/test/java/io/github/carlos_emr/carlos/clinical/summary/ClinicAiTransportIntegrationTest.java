/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The CARLOS side of the clinic AI machine link (design v2, L2 test list 1-10), over real loopback mutual TLS with FAKE keys
 * made per run. 127.0.0.1 stands in for the AI machine's private address.
 */
@Tag("integration")
@Tag("unit")
class ClinicAiTransportIntegrationTest {
    private static final char[] PASSWORD = "FAKE-test-password".toCharArray();
    private static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();

    @TempDir Path temp;
    private final List<String> served = new CopyOnWriteArrayList<>();
    private HttpsServer server;
    private KeyPair serverKeys;
    private KeyStore clientStore;
    private X509Certificate clientCertificate;

    static KeyPair ecKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        return generator.generateKeyPair();
    }

    static X509Certificate certificate(KeyPair keys, String cn, String ip, Instant from, Instant to) throws Exception {
        X500Name name = new X500Name("CN=" + cn);
        JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(name, BigInteger.valueOf(System.nanoTime()),
                Date.from(from), Date.from(to), name, keys.getPublic());
        if (ip != null) {
            builder.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(new GeneralName(GeneralName.iPAddress, ip)));
        }
        return new JcaX509CertificateConverter().getCertificate(
                builder.build(new JcaContentSignerBuilder("SHA256withECDSA").build(keys.getPrivate())));
    }

    static X509Certificate current(KeyPair keys, String cn, String ip) throws Exception {
        return certificate(keys, cn, ip, Instant.now().minusSeconds(60), Instant.now().plusSeconds(3600));
    }

    static String pin(KeyPair keys) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(keys.getPublic().getEncoded()));
    }

    @BeforeEach
    void setUp() throws Exception {
        serverKeys = ecKeys();
        KeyPair client = ecKeys();
        clientCertificate = current(client, "FAKE CARLOS client", null);
        clientStore = KeyStore.getInstance("PKCS12");
        clientStore.load(null, null);
        clientStore.setKeyEntry("carlos", client.getPrivate(), PASSWORD, new Certificate[] {clientCertificate});
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    /** The AI machine stand-in: TLS 1.3, a client certificate required and trusted only if it is CARLOS's. */
    private int serve(X509Certificate serverCertificate, int status, byte[] body, String location) throws Exception {
        KeyStore serverStore = KeyStore.getInstance("PKCS12");
        serverStore.load(null, null);
        serverStore.setKeyEntry("ai", serverKeys.getPrivate(), PASSWORD, new Certificate[] {serverCertificate});
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(serverStore, PASSWORD);
        KeyStore trusted = KeyStore.getInstance("PKCS12");
        trusted.load(null, null);
        trusted.setCertificateEntry("carlos", clientCertificate);
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(trusted);
        SSLContext context = SSLContext.getInstance("TLSv1.3");
        context.init(keys.getKeyManagers(), trust.getTrustManagers(), null);
        server = HttpsServer.create(new InetSocketAddress(LOOPBACK, 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(context) {
            @Override
            public void configure(HttpsParameters parameters) {
                var ssl = context.getDefaultSSLParameters();
                ssl.setNeedClientAuth(true);
                ssl.setProtocols(new String[] {"TLSv1.3"});
                parameters.setSSLParameters(ssl);
            }
        });
        server.createContext("/", exchange -> {
            served.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            exchange.getRequestBody().readAllBytes();
            if (location != null) exchange.getResponseHeaders().set("Location", location);
            exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        return server.getAddress().getPort();
    }

    private int serveJson(String json) throws Exception {
        return serve(current(serverKeys, "FAKE AI machine", "127.0.0.1"), 200, json.getBytes(StandardCharsets.UTF_8), null);
    }

    private ClinicAiTransport transport(int port, String pin) {
        return new ClinicAiTransport(LOOPBACK, port, pin, clientStore, PASSWORD);
    }

    @Test
    void shouldAcceptOnlyPrivateOrLoopbackIpLiterals_forTheMachineAddress() {
        for (String accepted : List.of("10.1.2.3", "172.16.0.5", "172.31.255.1", "192.168.1.20", "fd12::5", "127.0.0.1", "::1")) {
            assertThat(ClinicAiEndpoint.privateAddress(accepted).getHostAddress()).as(accepted).isNotBlank();
        }
        for (String refused : List.of("172.32.0.1", "8.8.8.8", "0.0.0.0", "::", "169.254.169.254", "fe80::1", "100.64.0.1",
                "224.0.0.1", "::ffff:8.8.8.8", "::ffff:10.0.0.1", "2001:4860::8888", "ai.clinic.lan", "localhost", "", " ",
                "10.0.0.256", "fe80::1%eth0", "[fd12::5]")) {
            // Only the three fixed texts, never the configured value.
            assertThatThrownBy(() -> ClinicAiEndpoint.privateAddress(refused)).as(refused)
                    .isInstanceOf(IllegalArgumentException.class)
                    .satisfies(error -> assertThat(error.getMessage()).isIn(
                            "The clinic AI machine address must be an IP address, not a name",
                            "The clinic AI machine address is not a valid IP address",
                            "The clinic AI machine address must be a private clinic address "
                                    + "(10/8, 172.16/12, 192.168/16, fc00::/7) or loopback"));
        }
        assertThatThrownBy(() -> ClinicAiEndpoint.privateAddress(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldReadTheHealthReport_withThePinnedKeyAndItsAddressInTheCertificate() throws Exception {
        int port = serveJson("{\"mode\":\"local\"}");
        try (ClinicAiTransport transport = transport(port, pin(serverKeys))) {
            assertThat(transport.get("/health", 5000).path("mode").asText()).isEqualTo("local");
            assertThat(transport.serverKeyShort()).isEqualTo(pin(serverKeys).substring(0, 12));
        }
        assertThat(served).containsExactly("GET /health");
    }

    @Test
    void shouldRefuseAnotherKey_beforeAnyRequestIsSent() throws Exception {
        int port = serveJson("{}");
        try (ClinicAiTransport transport = transport(port, pin(ecKeys()))) {
            assertThatThrownBy(() -> transport.post("/v1/document-summary", "{\"FAKE\":1}".getBytes(StandardCharsets.UTF_8), 5000))
                    .isInstanceOf(IOException.class);
        }
        assertThat(served).isEmpty();
    }

    @Test
    void shouldRefuseTheRightKey_whenItsCertificateNamesAnotherAddress() throws Exception {
        int port = serve(current(serverKeys, "FAKE AI machine", "10.9.9.9"), 200, "{}".getBytes(StandardCharsets.UTF_8), null);
        try (ClinicAiTransport transport = transport(port, pin(serverKeys))) {
            assertThatThrownBy(() -> transport.get("/health", 5000)).isInstanceOf(IOException.class);
        }
        assertThat(served).isEmpty();
    }

    @Test
    void shouldRefuseTheRightKey_whenItsCertificateIsExpiredOrNotYetValid() throws Exception {
        for (Instant[] period : new Instant[][] {
                {Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600)},
                {Instant.now().plusSeconds(3600), Instant.now().plusSeconds(7200)}}) {
            int port = serve(certificate(serverKeys, "FAKE AI machine", "127.0.0.1", period[0], period[1]), 200,
                    "{}".getBytes(StandardCharsets.UTF_8), null);
            try (ClinicAiTransport transport = transport(port, pin(serverKeys))) {
                assertThatThrownBy(() -> transport.get("/health", 5000)).isInstanceOf(IOException.class);
            }
            server.stop(0);
        }
        assertThat(served).isEmpty();
    }

    @Test
    void shouldNotFollowARedirect_andShouldIgnoreProxySystemProperties() throws Exception {
        int port = serve(current(serverKeys, "FAKE AI machine", "127.0.0.1"), 302, new byte[0], "/elsewhere");
        String[] keys = {"https.proxyHost", "https.proxyPort", "http.proxyHost", "http.proxyPort"};
        String[] saved = new String[keys.length];
        for (int i = 0; i < keys.length; i++) saved[i] = System.getProperty(keys[i]);
        System.setProperty("https.proxyHost", "192.0.2.1");
        System.setProperty("https.proxyPort", "3128");
        System.setProperty("http.proxyHost", "192.0.2.1");
        System.setProperty("http.proxyPort", "3128");
        try (ClinicAiTransport transport = transport(port, pin(serverKeys))) {
            assertThatThrownBy(() -> transport.get("/health", 5000)).isInstanceOf(IOException.class)
                    .hasMessage("Agent request rejected");
        } finally {
            for (int i = 0; i < keys.length; i++) {
                if (saved[i] == null) System.clearProperty(keys[i]); else System.setProperty(keys[i], saved[i]);
            }
        }
        // Reached directly (the proxy at 192.0.2.1 would have failed the connection), and only once: no redirect followed.
        assertThat(served).containsExactly("GET /health");
    }

    // Agent 1's L2 review, S2 (4 Dec 2026): the clinic machine's sends go through the model gate (#6503). These run the real
    // mutual-TLS transport: a cancel before the connection opens sends nothing, and one in flight closes the request.

    @Test
    void shouldSendNothing_whenTheGateCancelledTheCallBeforeItsConnectionOpened() throws Exception {
        int port = serveJson("{}");
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        SummaryLaneGate.Permit background = gate.acquire(SummaryLaneGate.Lane.BACKGROUND, 5_000);
        ExecutorService callers = Executors.newCachedThreadPool();
        try (ClinicAiTransport transport = transport(port, pin(serverKeys))) {
            Future<SummaryLaneGate.Permit> clinician = callers.submit(() -> gate.acquire(SummaryLaneGate.Lane.INTERACTIVE, 5_000));
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!background.cancelled() && System.nanoTime() < until) Thread.sleep(5);
            assertThat(background.cancelled()).isTrue();
            assertThatThrownBy(() -> transport.post("/v1/document-summary", "{}".getBytes(StandardCharsets.UTF_8), 5_000, background))
                    .isInstanceOf(SummaryLaneGate.ModelCallCancelledException.class);
            background.close();
            clinician.get(5, TimeUnit.SECONDS).close();
        } finally {
            callers.shutdownNow();
        }
        assertThat(served).isEmpty();
    }

    @Test
    void shouldNeverSendAnAbortedRequest_soACancelBetweenTheCheckAndTheSendIsNotLost() throws Exception {
        int port = serveJson("{}");
        try (ClinicAiTransport transport = transport(port, pin(serverKeys))) {
            HttpPost aborted = new HttpPost("https://127.0.0.1:" + port + "/v1/document-summary");
            aborted.setEntity(new ByteArrayEntity("{}".getBytes(StandardCharsets.UTF_8), ContentType.APPLICATION_JSON));
            aborted.cancel();   // what the permit's hook does when the cancel lands after post()'s own check
            // HttpClient itself refuses it unchecked ("Endpoint not acquired / already released"); the transport reports the
            // cancellation, so the gate's mapping (an IOException) is never bypassed.
            assertThatThrownBy(() -> transport.exchange(aborted, 5_000))
                    .isInstanceOf(SummaryLaneGate.ModelCallCancelledException.class);
        }
        assertThat(served).isEmpty();
    }

    @Test
    void shouldReportAnUncancelledRefusalAsTheErrorItIs_notAsACancellation() throws Exception {
        // Agent 2's review of #6513 (C1): only a request the gate cancelled becomes ModelCallCancelledException. A closed
        // connection pool also makes HttpClient refuse unchecked, and that must stay the error it is.
        int port = serveJson("{}");
        ClinicAiTransport transport = transport(port, pin(serverKeys));
        transport.close();
        HttpPost live = new HttpPost("https://127.0.0.1:" + port + "/v1/document-summary");
        live.setEntity(new ByteArrayEntity("{}".getBytes(StandardCharsets.UTF_8), ContentType.APPLICATION_JSON));
        assertThatThrownBy(() -> transport.exchange(live, 5_000))
                .isInstanceOf(IllegalStateException.class)
                .isNotInstanceOf(SummaryLaneGate.ModelCallCancelledException.class);
        assertThat(served).isEmpty();
    }

    @Test
    void shouldAbortABackgroundRequestInFlight_whenAClinicianArrives() throws Exception {
        int port = serveJson("{}");
        CountDownLatch arrived = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        server.createContext("/v1/hold", exchange -> {
            served.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            exchange.getRequestBody().readAllBytes();
            arrived.countDown();
            try {
                release.await(30, TimeUnit.SECONDS);   // a generation that would run a long time
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            byte[] answer = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, answer.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(answer);
            } catch (IOException closed) {
                // The client aborted: nothing to answer.
            }
        });
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        ExecutorService callers = Executors.newCachedThreadPool();
        try (ClinicAiTransport transport = transport(port, pin(serverKeys))) {
            ClinicAiExchange exchange = new ClinicAiExchange(timeout -> ClinicAiExchangeUnitTest.passing(), transport::post,
                    ClinicAiExchangeUnitTest.MODEL, ClinicAiExchangeUnitTest.DIGEST, ClinicAiExchangeUnitTest.CODE, "false",
                    System::currentTimeMillis, gate);
            Future<Object> background = callers.submit(() -> {
                try (SummaryLaneGate.LaneScope lane = SummaryLaneGate.enter(SummaryLaneGate.Lane.BACKGROUND)) {
                    return exchange.post("/v1/hold", "{}".getBytes(StandardCharsets.UTF_8), 30_000);
                }
            });
            assertThat(arrived.await(10, TimeUnit.SECONDS)).isTrue();
            long started = System.nanoTime();
            // The clinician's arrival closes the background request; the clinician is admitted once it is released.
            gate.acquire(SummaryLaneGate.Lane.INTERACTIVE, 10_000).close();
            assertThatThrownBy(() -> background.get(10, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(SummaryLaneGate.ModelCallCancelledException.class);
            assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).as("not the 30 s hold").isLessThan(5_000);
            assertThat(gate.cancellations()).isEqualTo(1);
        } finally {
            release.countDown();
            callers.shutdownNow();
        }
        assertThat(served).containsExactly("POST /v1/hold");
    }

    @Test
    void shouldRefuseAnOversizedAnswer_andMapTheGatewaysPrescreenRefusal() throws Exception {
        int port = serve(current(serverKeys, "FAKE AI machine", "127.0.0.1"), 200,
                new byte[ClinicalSummaryAgentProtocol.MAX_RESPONSE_BYTES + 10], null);
        try (ClinicAiTransport transport = transport(port, pin(serverKeys))) {
            assertThatThrownBy(() -> transport.get("/health", 5000)).isInstanceOf(IOException.class)
                    .hasMessage("Agent response too large");
        }
        server.stop(0);
        port = serve(current(serverKeys, "FAKE AI machine", "127.0.0.1"), 422,
                "{\"error\":\"prescreen_failed\",\"reason\":\"off\"}".getBytes(StandardCharsets.UTF_8), null);
        try (ClinicAiTransport transport = transport(port, pin(serverKeys))) {
            assertThatThrownBy(() -> transport.post("/v1/document-summary", "{}".getBytes(StandardCharsets.UTF_8), 5000))
                    .isInstanceOf(ClinicalSummaryAgentRefusedException.class);
        }
    }

    @Test
    void shouldOpenOnlyAnAbsoluteRegularKeystore_andNeverNameThePathOrPasswordInItsMessages() throws Exception {
        Path file = temp.resolve("carlos-client.p12");
        try (OutputStream output = Files.newOutputStream(file)) {
            clientStore.store(output, PASSWORD);
        }
        assertThat(ClinicAiTransport.loadKeystore(file.toString(), PASSWORD).isKeyEntry("carlos")).isTrue();
        Path link = Files.createSymbolicLink(temp.resolve("linked.p12"), file);
        for (String path : List.of("carlos-client.p12", link.toString(), temp.toString(), temp.resolve("missing.p12").toString())) {
            assertThatThrownBy(() -> ClinicAiTransport.loadKeystore(path, PASSWORD)).as(path)
                    .isInstanceOf(IllegalArgumentException.class)
                    .satisfies(error -> assertThat(error.getMessage()).doesNotContain(temp.toString()));
        }
        assertThatThrownBy(() -> ClinicAiTransport.loadKeystore(file.toString(), "wrong-FAKE".toCharArray()))
                .isInstanceOf(IllegalArgumentException.class)
                .satisfies(error -> assertThat(error.getMessage()).doesNotContain("wrong-FAKE").doesNotContain(temp.toString()));
        assertThatThrownBy(() -> new ClinicAiTransport(LOOPBACK, 443, "A".repeat(64), clientStore, PASSWORD))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClinicAiTransport(InetAddress.getByName("8.8.8.8"), 443, pin(serverKeys), clientStore, PASSWORD))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
