/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.sun.net.httpserver.HttpServer;
import io.github.carlos_emr.carlos.clinical.summary.SummaryLaneGate.Lane;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The promise of the background summaries design (v3, section 2) through the real HTTP transport: a clinician's model
 * call never waits for prepared work. A loopback stub stands in for the model server; a background call to it hangs
 * until the test ends, and a clinician's call answers after a fixed step time. FAKE requests only.
 *
 * <p>These tests use the process-wide gate, as production does. A background call may first wait out the grace period
 * after another test's clinician call in the same JVM, so the background call is only treated as in flight once the
 * stub has received it.
 */
@Tag("unit")
class SummaryLaneGateTransportUnitTest {
    private static final int STEP_MILLIS = 400;
    private static final byte[] REQUEST = "{\"fake\":true}".getBytes(StandardCharsets.UTF_8);
    private HttpServer server;
    private ExecutorService handlers;
    private final CountDownLatch backgroundArrived = new CountDownLatch(1);
    private final CountDownLatch releaseBackground = new CountDownLatch(1);

    @BeforeEach
    void startModelServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        handlers = Executors.newCachedThreadPool();
        server.setExecutor(handlers);
        server.createContext("/api/background", exchange -> {
            exchange.getRequestBody().readAllBytes();
            backgroundArrived.countDown();
            try {
                releaseBackground.await(60, TimeUnit.SECONDS); // a generation that would run a long time
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            answer(exchange);
        });
        server.createContext("/api/clinician", exchange -> {
            exchange.getRequestBody().readAllBytes();
            try {
                Thread.sleep(STEP_MILLIS); // one model step
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            answer(exchange);
        });
        server.start();
    }

    @AfterEach
    void stopModelServer() {
        releaseBackground.countDown();
        server.stop(0);
        handlers.shutdownNow();
    }

    @Test
    @DisplayName("should cancel a hanging background call and answer the clinician within about one model step")
    void shouldAnswerTheClinicianWithinOneStep_whenABackgroundCallHangs() throws Exception {
        int port = server.getAddress().getPort();
        CompletableFuture<Throwable> background = CompletableFuture.supplyAsync(() -> {
            try (SummaryLaneGate.LaneScope lane = SummaryLaneGate.enter(Lane.BACKGROUND)) {
                ClinicalSummaryAgentProtocol.post(port, "/api/background", REQUEST, 60_000);
                return null;
            } catch (Throwable failure) {
                return failure;
            }
        });
        assertThat(backgroundArrived.await(40, TimeUnit.SECONDS)).as("background call reached the model server").isTrue();

        long started = System.nanoTime();
        var answer = ClinicalSummaryAgentProtocol.post(port, "/api/clinician", REQUEST, 30_000);
        long waitedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

        assertThat(answer.path("ok").asBoolean()).isTrue();
        // The clinician's call took its own step and not the background call's (which would never end here).
        assertThat(waitedMillis).isLessThan(STEP_MILLIS + 1_500L);
        assertThat(background.get(10, TimeUnit.SECONDS)).isInstanceOf(SummaryLaneGate.ModelCallCancelledException.class);
    }

    @Test
    @DisplayName("should queue a second clinician behind the first for no longer than one model step, never refuse them")
    void shouldQueueTheSecondClinicianForOneStep_whenTwoAskAtOnce() throws Exception {
        int port = server.getAddress().getPort();
        CountDownLatch firstSent = new CountDownLatch(1);
        CompletableFuture<Long> first = CompletableFuture.supplyAsync(() -> timedCall(port, firstSent));
        assertThat(firstSent.await(5, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(50);
        long second = timedCall(port, new CountDownLatch(1));
        assertThat(first.get(10, TimeUnit.SECONDS)).isLessThan(STEP_MILLIS + 1_500L);
        // It waited for the first call's step, then ran its own: about two steps, not a refusal and not longer.
        assertThat(second).isBetween((long) STEP_MILLIS, 2L * STEP_MILLIS + 1_500L);
    }

    private static long timedCall(int port, CountDownLatch sent) {
        long started = System.nanoTime();
        sent.countDown();
        try {
            ClinicalSummaryAgentProtocol.post(port, "/api/clinician", REQUEST, 30_000);
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    }

    private static void answer(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
        byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
        try {
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        } catch (IOException closedByClient) {
            // The gate closed the background call's connection: nothing to answer.
        } finally {
            exchange.close();
        }
    }
}
