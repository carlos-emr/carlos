/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Users who come back from ONE ID together share one download of ONE ID's keys, whether it succeeds
 * or fails. The transport is replaced, so that a download lasts exactly as long as a test needs.
 */
@Tag("unit")
@Tag("oneid")
@Tag("security")
@DisplayName("ONE ID keys: one download for all who wait")
class OneIdJwksCacheServiceUnitTest {

    private static final OneIdJwksCacheService.CacheKey KEY = new OneIdJwksCacheService.CacheKey(
            1L, "https://issuer.example.invalid", "https://issuer.example.invalid/jwks");
    private static String keySet1;
    private static String keySet2;

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-05T12:00:00Z"));
    private final AtomicInteger downloads = new AtomicInteger();
    private final AtomicReference<Supplier<String>> oneId = new AtomicReference<>();
    private final List<Thread> users = new ArrayList<>();
    /** Holds a download back until a test lets it end. */
    private final CountDownLatch release = new CountDownLatch(1);
    private final CountDownLatch started = new CountDownLatch(1);
    private OneIdPinnedHttpsTransport transport;
    private OneIdJwksCacheService keys;

    @BeforeAll
    static void makeKeys() throws Exception {
        KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
        rsa.initialize(2048);
        keySet1 = keySet("k1", (RSAPublicKey) rsa.generateKeyPair().getPublic());
        keySet2 = keySet("k2", (RSAPublicKey) rsa.generateKeyPair().getPublic());
    }

    @BeforeEach
    void connect() {
        transport = mock(OneIdPinnedHttpsTransport.class);
        when(transport.get(any(), any(), any(), any())).thenAnswer(call -> {
            downloads.incrementAndGet();
            return new OneIdPinnedHttpsTransport.HttpResponseData(200, "application/json",
                    oneId.get().get().getBytes(StandardCharsets.UTF_8), Map.of());
        });
        keys = new OneIdJwksCacheService(transport, new MovableClock());
    }

    @AfterEach
    void endEveryUser() {
        release.countDown();
        users.forEach(Thread::interrupt);
    }

    @Test
    @DisplayName("should give everyone who waits the failure of the one download, and not try again for each")
    void shouldShareTheFailure_whenSeveralUsersWaitForTheSameDownload() throws Exception {
        oneId.set(() -> {
            hold();
            throw timeout();
        });
        List<FutureTask<Optional<RSAPublicKey>>> answers = new ArrayList<>();
        answers.add(userAsksFor("k1"));
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        for (int user = 0; user < 4; user++) {
            answers.add(userAsksFor("k1"));
        }
        waitUntilAllUsersWait();
        release.countDown();

        for (FutureTask<Optional<RSAPublicKey>> answer : answers) {
            assertThatThrownBy(() -> answer.get(10, TimeUnit.SECONDS)).cause()
                    .isInstanceOf(OneIdTransportException.class);
        }
        assertThat(downloads).hasValue(1);
    }

    @Test
    @DisplayName("should ask ONE ID again a few seconds after a failure")
    void shouldAskAgain_aFewSecondsAfterAFailure() {
        oneId.set(() -> {
            throw timeout();
        });
        assertThatThrownBy(() -> keys.resolveSigningKey(KEY, "k1", null)).isInstanceOf(OneIdTransportException.class);
        oneId.set(() -> keySet1);

        pass(Duration.ofSeconds(4));
        assertThatThrownBy(() -> keys.resolveSigningKey(KEY, "k1", null)).isInstanceOf(OneIdTransportException.class);
        assertThat(downloads).hasValue(1);

        pass(Duration.ofSeconds(2));
        assertThat(keys.resolveSigningKey(KEY, "k1", null)).isPresent();
        assertThat(downloads).hasValue(2);
    }

    @Test
    @DisplayName("should find a new key for everyone who comes while its first download still runs")
    void shouldFindTheNewKey_whenAnotherUserIsStillFetchingIt() throws Exception {
        oneId.set(() -> keySet1);
        assertThat(keys.resolveSigningKey(KEY, "k1", null)).isPresent();
        oneId.set(() -> {
            hold();
            return keySet2;
        });

        FutureTask<Optional<RSAPublicKey>> first = userAsksFor("k2");
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        FutureTask<Optional<RSAPublicKey>> second = userAsksFor("k2");
        waitUntilAllUsersWait();
        release.countDown();

        assertThat(first.get(10, TimeUnit.SECONDS)).isPresent();
        assertThat(second.get(10, TimeUnit.SECONDS)).isPresent();
        assertThat(downloads).hasValue(2);
    }

    @Test
    @DisplayName("should give everyone who waits for a new key the failure of its download")
    void shouldShareTheFailure_whenTheDownloadForANewKeyFails() throws Exception {
        oneId.set(() -> keySet1);
        assertThat(keys.resolveSigningKey(KEY, "k1", null)).isPresent();
        oneId.set(() -> {
            hold();
            throw timeout();
        });

        FutureTask<Optional<RSAPublicKey>> first = userAsksFor("k2");
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        FutureTask<Optional<RSAPublicKey>> second = userAsksFor("k2");
        waitUntilAllUsersWait();
        release.countDown();

        assertThatThrownBy(() -> first.get(10, TimeUnit.SECONDS)).cause().isInstanceOf(OneIdTransportException.class);
        assertThatThrownBy(() -> second.get(10, TimeUnit.SECONDS)).cause().isInstanceOf(OneIdTransportException.class);
        assertThat(downloads).hasValue(2);
        assertThat(keys.resolveSigningKey(KEY, "k1", null)).as("the keys that are known still count").isPresent();
        pass(Duration.ofSeconds(59));
        assertThat(keys.resolveSigningKey(KEY, "k2", null)).as("one download a minute for new keys").isEmpty();
        assertThat(downloads).hasValue(2);
    }

    @Test
    @DisplayName("should answer a known key at once while the download for a new one runs")
    void shouldAnswerAKnownKeyAtOnce_whileANewOneIsFetched() throws Exception {
        oneId.set(() -> keySet1);
        assertThat(keys.resolveSigningKey(KEY, "k1", null)).isPresent();
        oneId.set(() -> {
            hold();
            return keySet2;
        });
        userAsksFor("k2");
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();

        assertThat(userAsksFor("k1").get(10, TimeUnit.SECONDS)).isPresent();
    }

    @Test
    @DisplayName("should give up when the download of another user takes longer than a download can")
    void shouldGiveUp_whenTheRunningDownloadDoesNotEnd() throws Exception {
        keys = new OneIdJwksCacheService(transport, new MovableClock(), Duration.ofMillis(50));
        oneId.set(() -> {
            hold();
            return keySet1;
        });
        FutureTask<Optional<RSAPublicKey>> first = userAsksFor("k1");
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(() -> keys.resolveSigningKey(KEY, "k1", null))
                .isInstanceOfSatisfying(OneIdTokenValidationException.class, refusal -> assertThat(refusal.getReason())
                        .isEqualTo(OneIdTokenValidationException.Reason.JWKS_UNAVAILABLE));

        release.countDown();
        assertThat(first.get(10, TimeUnit.SECONDS)).isPresent();
        assertThat(downloads).hasValue(1);
    }

    @Test
    @DisplayName("should ask for the next user when only the first one's request was interrupted")
    void shouldAskForTheNextUser_whenTheFirstOnesRequestWasInterrupted() throws Exception {
        oneId.set(() -> {
            hold();
            throw timeout();
        });
        FutureTask<Optional<RSAPublicKey>> first = userAsksFor("k1");
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        users.get(0).interrupt();
        assertThatThrownBy(() -> first.get(10, TimeUnit.SECONDS)).cause()
                .isInstanceOf(OneIdTransportException.class);
        oneId.set(() -> keySet1);

        assertThat(keys.resolveSigningKey(KEY, "k1", null)).isPresent();
    }

    private void hold() {
        started.countDown();
        try {
            release.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private FutureTask<Optional<RSAPublicKey>> userAsksFor(String kid) {
        FutureTask<Optional<RSAPublicKey>> answer = new FutureTask<>(() -> keys.resolveSigningKey(KEY, kid, null));
        Thread user = new Thread(answer, "user-" + users.size());
        user.setDaemon(true);
        users.add(user);
        user.start();
        return answer;
    }

    /** Returns once every user has either its answer or waits, for the download or for another user's. */
    private void waitUntilAllUsersWait() throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        for (Thread user : users) {
            while (user.getState() == Thread.State.NEW || user.getState() == Thread.State.RUNNABLE
                    || user.getState() == Thread.State.BLOCKED) {
                assertThat(System.nanoTime()).as("a user neither waits nor has an answer").isLessThan(end);
                Thread.sleep(5);
            }
        }
    }

    private void pass(Duration time) {
        now.updateAndGet(instant -> instant.plus(time));
    }

    private static OneIdTransportException timeout() {
        return new OneIdTransportException(OneIdTransportException.Category.AMBIGUOUS_NETWORK_TIMEOUT, true,
                "synthetic timeout");
    }

    private static String keySet(String kid, RSAPublicKey key) {
        return new JWKSet(new RSAKey.Builder(key).keyID(kid).keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256).build()).toString();
    }

    private final class MovableClock extends Clock {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }
}
