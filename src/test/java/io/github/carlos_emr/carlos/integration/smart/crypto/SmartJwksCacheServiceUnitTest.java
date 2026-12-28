/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwksCacheService.Download;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.service.SmartReplayProtectionService;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Key sets that a partner application publishes at an address, as the token endpoint uses them.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("security")
@Timeout(60)
@DisplayName("Published key sets of SMART applications")
class SmartJwksCacheServiceUnitTest {

    private static final String TOKEN_URL = "https://emr.example.test/carlos/fhir/r4/smart/token";
    private static final Instant START = Instant.parse("2026-12-21T12:00:00Z");

    private volatile Instant now = START;
    private final AtomicInteger downloads = new AtomicInteger();
    private volatile Callable<Download> partnerServer;
    private ECKey partnerKey;
    private SmartClient client;
    private SmartJwtAssertionVerifier verifier;

    @BeforeEach
    void setUp() throws Exception {
        partnerKey = newKey("FAKE-kid-1");
        client = new SmartClient();
        client.setClientId("FAKE-client");
        client.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        client.setJwksUri("https://partner.example.test/jwks");
        client.setLastUpdateDate(START);
        partnerServer = () -> keySet(null, partnerKey);
        SmartJtiReplayDao replays = mock(SmartJtiReplayDao.class);
        when(replays.recordIfFresh(any(), any(), any(), any())).thenReturn(true);
        Clock clock = ((InstantSource) () -> now).withZone(ZoneOffset.UTC);
        verifier = new SmartJwtAssertionVerifier(new SmartReplayProtectionService(null, replays),
                new SmartJwksCacheService(uri -> {
                    downloads.incrementAndGet();
                    try {
                        return partnerServer.call();
                    } catch (Exception e) {
                        throw new IllegalStateException("FAKE partner server failed", e);
                    }
                }, clock), clock);
    }

    @Test
    @DisplayName("should not download the keys again for every forged assertion")
    void shouldLimitDownloads_forManyForgedAssertions() throws Exception {
        ECKey forgedWithSameId = newKey("FAKE-kid-1");
        ECKey forgedWithOtherId = newKey("FAKE-kid-unknown");
        for (int i = 0; i < 10; i++) {
            assertRefused(forgedWithSameId);
            assertRefused(forgedWithOtherId);
        }
        assertAccepted(partnerKey);
        assertThat(downloads.get()).isLessThanOrEqualTo(2);

        now = START.plus(Duration.ofMinutes(5));
        for (int i = 0; i < 10; i++) {
            assertRefused(forgedWithOtherId);
        }
        assertThat(downloads.get()).isLessThanOrEqualTo(3);
    }

    @Test
    @DisplayName("should download the keys once for requests that arrive at the same time")
    void shouldDownloadOnce_forRequestsAtTheSameTime() throws Exception {
        CountDownLatch asked = new CountDownLatch(1);
        CountDownLatch answer = new CountDownLatch(1);
        partnerServer = () -> {
            asked.countDown();
            answer.await(20, TimeUnit.SECONDS);
            return keySet(null, partnerKey);
        };
        List<String> assertions = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            assertions.add(assertion(partnerKey));
        }
        try (ExecutorService requests = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> answers = new ArrayList<>();
            for (String assertion : assertions) {
                answers.add(requests.submit(() -> verify(assertion)));
            }
            assertThat(asked.await(20, TimeUnit.SECONDS)).isTrue();
            answer.countDown();
            for (Future<?> request : answers) {
                request.get(20, TimeUnit.SECONDS);
            }
        }
        assertThat(downloads.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("should go on accepting the right key for a while when the partner's key server is down")
    void shouldAcceptRightKey_whenKeyServerIsDown() throws Exception {
        assertAccepted(partnerKey);
        partnerServer = () -> null;

        now = START.plus(Duration.ofMinutes(11));
        assertAccepted(partnerKey);
        assertAccepted(partnerKey);
        assertThat(downloads.get()).as("a failed download is not repeated at once").isEqualTo(2);

        now = START.plus(Duration.ofMinutes(69));
        assertAccepted(partnerKey);
        now = START.plus(Duration.ofMinutes(71));
        assertRefused(partnerKey);

        partnerServer = () -> keySet(null, partnerKey);
        now = now.plus(Duration.ofSeconds(31));
        assertAccepted(partnerKey);
    }

    @Test
    @DisplayName("should answer with the keys at hand while another request waits for the partner's server")
    void shouldNotWait_whenOutdatedKeysAreAtHand() throws Exception {
        assertAccepted(partnerKey);
        CountDownLatch asked = new CountDownLatch(1);
        CountDownLatch answer = new CountDownLatch(1);
        partnerServer = () -> {
            asked.countDown();
            answer.await(20, TimeUnit.SECONDS);
            return keySet(null, partnerKey);
        };
        now = START.plus(Duration.ofMinutes(11));
        String slow = assertion(partnerKey);
        String quick = assertion(partnerKey);
        try (ExecutorService requests = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> waiting = requests.submit(() -> verify(slow));
            assertThat(asked.await(20, TimeUnit.SECONDS)).isTrue();

            requests.submit(() -> verify(quick)).get(5, TimeUnit.SECONDS);
            assertThat(waiting.isDone()).isFalse();

            answer.countDown();
            waiting.get(20, TimeUnit.SECONDS);
        }
        assertThat(downloads.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("should accept a key at once that the partner has published in place of the old one")
    void shouldAcceptNewKey_whenPartnerReplacedIt() throws Exception {
        assertAccepted(partnerKey);
        ECKey next = newKey("FAKE-kid-2");
        partnerServer = () -> keySet(null, next);
        now = START.plus(Duration.ofSeconds(61));

        assertAccepted(next);

        assertRefused(partnerKey);
        assertAccepted(next);
        assertThat(downloads.get()).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "none", value = {
            "none | 600", "public | 600", "s-maxage=5 | 600", "max-age=0 | 60", "no-store | 60",
            "no-cache, max-age=1800 | 60", "public, MAX-AGE=1800, must-revalidate | 1800", "max-age=\"120\" | 120",
            "max-age=86400 | 3600", "max-age=99999999999999999999 | 3600", "max-age=FAKE | 600"})
    @DisplayName("should keep the keys as long as the partner's Cache-Control header says, within bounds")
    void shouldKeepKeys_asLongAsPartnerSays(String cacheControl, long seconds) throws Exception {
        partnerServer = () -> keySet(cacheControl, partnerKey);
        assertAccepted(partnerKey);
        now = START.plusSeconds(seconds - 1);
        assertAccepted(partnerKey);
        assertThat(downloads.get()).isEqualTo(1);
        now = START.plusSeconds(seconds);
        assertAccepted(partnerKey);
        assertThat(downloads.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("should refuse the application when its address gives no usable key set, and ask again later")
    void shouldAskAgainLater_whenAnswerIsNoKeySet() throws Exception {
        JWK publicKey = partnerKey.toPublicJWK();
        List<Callable<Download>> unusable = List.of(
                () -> null,
                () -> new Download(null, null),
                () -> new Download("<html>FAKE</html>", null),
                () -> new Download("{\"keys\":\"FAKE\"}", null),
                () -> new Download(new JWKSet(Collections.nCopies(33, publicKey)).toString(), null),
                () -> new Download(" ".repeat(256 * 1024) + keySet(null, partnerKey).json(), null),
                () -> {
                    throw new SmartProtocolException(400, "invalid_request", "jwks_uri resolved to private IP");
                });
        int expected = 0;
        for (Callable<Download> answer : unusable) {
            partnerServer = answer;
            now = now.plus(Duration.ofSeconds(31));
            assertRefused(partnerKey);
            assertRefused(partnerKey);
            assertThat(downloads.get()).isEqualTo(++expected);
        }
        partnerServer = () -> keySet(null, partnerKey);
        now = now.plus(Duration.ofSeconds(31));
        assertAccepted(partnerKey);
    }

    @Test
    @DisplayName("should ask the new address at once when the registration of the application has changed")
    void shouldAskNewAddress_whenRegistrationChanges() throws Exception {
        assertAccepted(partnerKey);
        ECKey next = newKey("FAKE-kid-1");
        partnerServer = () -> keySet(null, next);
        client.setJwksUri("https://partner.example.test/other-jwks");
        client.setLastUpdateDate(START.plusSeconds(1));
        now = START.plusSeconds(2);

        assertAccepted(next);
        assertRefused(partnerKey);
    }

    @Test
    @DisplayName("should end a download that a slow server keeps alive byte by byte, and close its connection")
    void shouldEndDownload_whenServerSendsTooSlowly() throws Exception {
        CountDownLatch closed = new CountDownLatch(1);
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread.ofVirtual().start(() -> {
                try (Socket connection = server.accept()) {
                    var out = connection.getOutputStream();
                    out.write("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    for (int i = 0; i < 100; i++) {
                        out.write(' ');
                        out.flush();
                        Thread.sleep(50);
                    }
                } catch (IOException | InterruptedException e) {
                    closed.countDown();
                }
            });
            URI address = new URI("http", null, server.getInetAddress().getHostAddress(), server.getLocalPort(),
                    "/jwks", null, null);
            Download download = SmartJwksCacheService.withinLimit(() -> SmartJwksCacheService.read(
                    (HttpURLConnection) address.toURL().openConnection()), Duration.ofMillis(500));

            assertThat(download).isNull();
            assertThat(closed.await(20, TimeUnit.SECONDS)).as("the connection is closed").isTrue();
        }
    }

    @Test
    @DisplayName("should pin HTTPS connections to the validated IP address and harden TLS protocols and SNI")
    void shouldPinConnectionToValidatedAddress_andEnforceTlsHardening() throws Exception {
        var delegate = SSLContext.getDefault().getSocketFactory();
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            InetAddress loopback = server.getInetAddress();
            int port = server.getLocalPort();
            var factory = new SmartJwksCacheService.PinnedTlsSocketFactory(
                    delegate, "partner.example.test", new InetAddress[] {loopback}, 2_000);

            CountDownLatch accepted = new CountDownLatch(1);
            Thread.ofVirtual().start(() -> {
                try (Socket ignored = server.accept()) {
                    accepted.countDown();
                } catch (IOException ignored) {
                    // Closed at end of test
                }
            });

            // Connects directly to the pinned loopback address without resolving partner.example.test.
            try (Socket plain = factory.createSocket()) {
                plain.connect(InetSocketAddress.createUnresolved("partner.example.test", port), 2_000);
                assertThat(accepted.await(10, TimeUnit.SECONDS)).isTrue();
                try (SSLSocket wrapped = (SSLSocket) factory.createSocket(plain, "partner.example.test", port, true)) {
                    assertThat(wrapped.getEnabledProtocols()).isNotEmpty().allMatch(p -> p.equals("TLSv1.2") || p.equals("TLSv1.3"));
                    assertThat(wrapped.getSSLParameters().getEndpointIdentificationAlgorithm()).isEqualTo("HTTPS");
                    assertThat(wrapped.getSSLParameters().getServerNames())
                            .containsExactly(new SNIHostName("partner.example.test"));
                }
            }

            // Mismatched host or non-pinned address is refused fail-closed.
            try (Socket rejected = factory.createSocket()) {
                assertThatThrownBy(() -> rejected.connect(
                        InetSocketAddress.createUnresolved("other.example.test", port), 2_000))
                        .isInstanceOf(IOException.class);
            }
            assertThatThrownBy(() -> factory.createSocket("other.example.test", port))
                    .isInstanceOf(IOException.class);
            InetAddress otherAddress = InetAddress.getByName("127.0.0.2");
            assertThatThrownBy(() -> factory.createSocket(otherAddress, port))
                    .isInstanceOf(IOException.class);

            HttpsURLConnection connection = SmartJwksCacheService.openPinnedConnection(
                    new URI("https://partner.example.test:" + port + "/jwks"),
                    new InetAddress[] {loopback},
                    delegate);
            assertThat(connection.getSSLSocketFactory())
                    .isInstanceOf(SmartJwksCacheService.PinnedTlsSocketFactory.class);
            connection.disconnect();
        }
    }

    private void verify(String assertion) {
        verifier.verify(client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, assertion, TOKEN_URL);
    }

    private void assertAccepted(ECKey key) throws Exception {
        String assertion = assertion(key);
        assertThatCode(() -> verify(assertion)).doesNotThrowAnyException();
    }

    private void assertRefused(ECKey key) throws Exception {
        String assertion = assertion(key);
        assertThatThrownBy(() -> verify(assertion)).isInstanceOfSatisfying(SmartProtocolException.class, refused -> {
            assertThat(refused.getHttpStatus()).isEqualTo(401);
            assertThat(refused.getErrorCode()).isEqualTo("invalid_client");
        });
    }

    private String assertion(ECKey key) throws Exception {
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.ES384).keyID(key.getKeyID()).build(),
                new JWTClaimsSet.Builder().issuer("FAKE-client").subject("FAKE-client").audience(TOKEN_URL)
                        .jwtID(UUID.randomUUID().toString()).expirationTime(Date.from(now.plusSeconds(120))).build());
        jwt.sign(new ECDSASigner(key));
        return jwt.serialize();
    }

    private static ECKey newKey(String kid) throws Exception {
        return new ECKeyGenerator(Curve.P_384).keyID(kid).generate();
    }

    private static Download keySet(String cacheControl, ECKey key) {
        return new Download(new JWKSet(key.toPublicJWK()).toString(), cacheControl);
    }
}
