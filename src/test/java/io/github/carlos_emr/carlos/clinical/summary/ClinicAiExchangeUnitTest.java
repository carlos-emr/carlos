/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The clinic AI machine's health gate (design v2, L2 test list 11-12): nothing is sent unless the report passes. */
@Tag("unit")
class ClinicAiExchangeUnitTest {
    // Package-visible, with passing(): ClinicAiTransportIntegrationTest builds a gated exchange over a real transport with them.
    static final String DIGEST = "ab".repeat(32);
    static final String MODEL = "qwen3.5:35b";
    static final String CODE = "cd".repeat(32);
    private final AtomicLong clock = new AtomicLong(1_000_000L);
    private final AtomicInteger healthReads = new AtomicInteger();
    private final List<String> sent = new ArrayList<>();

    static ObjectNode passing() {
        ObjectNode report = ClinicalSummaryAgentProtocol.JSON.createObjectNode();
        report.put("service", "carlos-clinic-ai-gateway").put("mode", "local").put("upstream", "ollama-local")
                .put("model", MODEL).put("digest", DIGEST).put("ollama_version", "0.12.0").put("num_ctx", 32768)
                .put("prescreen", true).put("prescreen_fence", false).put("real_text_permitted", true)
                .put("code_sha256", CODE);
        return report;
    }

    private ClinicAiExchange exchange(JsonNode report) {
        return exchange(report, "false");
    }

    private ClinicAiExchange exchange(JsonNode report, String prescreenFence) {
        return new ClinicAiExchange(timeout -> {
            healthReads.incrementAndGet();
            return report;
        }, (path, body, timeout, permit) -> {
            sent.add(path);
            return ClinicalSummaryAgentProtocol.JSON.createObjectNode();
        }, MODEL, DIGEST, CODE, prescreenFence, clock::get, new SummaryLaneGate(1, 0));
    }

    private void send(ClinicAiExchange exchange) throws IOException {
        exchange.post("/v1/document-summary", "{\"FAKE\":1}".getBytes(StandardCharsets.UTF_8), 1000);
    }

    @Test
    void shouldSend_whenTheMachineReportsTheConfiguredLocalModel() throws IOException {
        ClinicAiExchange exchange = exchange(passing());
        send(exchange);
        assertThat(sent).containsExactly("/v1/document-summary");
        assertThat(exchange.modelIdentity()).isEqualTo(MODEL + "@" + DIGEST.substring(0, 12));
        assertThat(exchange.gatewayCodeShort()).isEqualTo(CODE.substring(0, 12));
        assertThat(exchange.prescreenFenceLabel()).isEqualTo("off");
    }

    /**
     * Review by agent 4, rated SHOULD by agent 2 (4 Dec 2026): the machine must report the gateway code the freeze measured. A
     * gateway updated on the machine after the freeze (another prompt, schema or check) is refused; the refusal is not cached.
     */
    @Test
    void shouldSendNothing_whenTheGatewayCodeIsNotTheConfiguredOne() throws IOException {
        List<Consumer<ObjectNode>> breaks = List.of(
                report -> report.put("code_sha256", "ef".repeat(32)),
                report -> report.remove("code_sha256"),
                report -> report.put("code_sha256", CODE.toUpperCase(java.util.Locale.ROOT)),
                report -> report.put("code_sha256", CODE.substring(0, 12)),
                report -> report.putNull("code_sha256"),
                report -> report.put("code_sha256", 1));
        for (Consumer<ObjectNode> broken : breaks) {
            ObjectNode report = passing();
            broken.accept(report);
            ClinicAiExchange exchange = exchange(report);
            int before = healthReads.get();
            assertThatThrownBy(() -> send(exchange)).as(report.toString())
                    .isInstanceOf(IOException.class).hasMessage(ClinicAiExchange.UNAVAILABLE);
            assertThatThrownBy(() -> send(exchange)).isInstanceOf(IOException.class);
            assertThat(healthReads.get() - before).as("a failure is read again, never cached").isEqualTo(2);
        }
        assertThat(sent).isEmpty();
        send(exchange(passing()));
        assertThat(sent).containsExactly("/v1/document-summary");
    }

    /**
     * Agent 1's SHOULD, required by the supervisor (4 Dec 2026): the gateway's pre-screen fence changes the answers and sits
     * in its private config, outside code_sha256. A gateway restarted with the other fence value, or one that does not report
     * the fence as a JSON boolean, is refused at every send, and the refusal is not cached.
     */
    @Test
    void shouldSendNothing_whenTheGatewayFenceIsNotTheConfiguredOne() throws IOException {
        List<Consumer<ObjectNode>> breaks = List.of(
                report -> report.put("prescreen_fence", true),
                report -> report.remove("prescreen_fence"),
                report -> report.put("prescreen_fence", "false"),
                report -> report.put("prescreen_fence", 0),
                report -> report.putNull("prescreen_fence"));
        for (Consumer<ObjectNode> broken : breaks) {
            ObjectNode report = passing();
            broken.accept(report);
            ClinicAiExchange exchange = exchange(report);
            int before = healthReads.get();
            assertThatThrownBy(() -> send(exchange)).as(report.toString())
                    .isInstanceOf(IOException.class).hasMessage(ClinicAiExchange.UNAVAILABLE);
            assertThatThrownBy(() -> send(exchange)).isInstanceOf(IOException.class);
            assertThat(healthReads.get() - before).as("a failure is read again, never cached").isEqualTo(2);
        }
        // Configured on: a machine running with the fence off is refused, one running with it on is used.
        assertThatThrownBy(() -> send(exchange(passing(), "true"))).isInstanceOf(IOException.class);
        assertThat(sent).isEmpty();
        ClinicAiExchange fenced = exchange(passing().put("prescreen_fence", true), "true");
        send(fenced);
        assertThat(fenced.prescreenFenceLabel()).isEqualTo("on");
        assertThat(sent).containsExactly("/v1/document-summary");
    }

    @Test
    void shouldSendNothing_whenAnyHealthFieldIsWrongOrMissing() {
        List<Consumer<ObjectNode>> breaks = List.of(
                report -> report.put("service", "carlos-summary-gateway"),
                report -> report.put("mode", "cloud"),
                report -> report.put("upstream", "openrouter"),
                report -> report.put("model", "qwen3.5:35b-cloud"),
                report -> report.put("digest", "cd".repeat(32)),
                report -> report.put("prescreen", false),
                report -> report.put("prescreen", "true"),
                report -> report.put("real_text_permitted", false),
                report -> report.remove("real_text_permitted"),
                report -> report.remove("digest"),
                report -> report.putNull("mode"));
        for (Consumer<ObjectNode> broken : breaks) {
            ObjectNode report = passing();
            broken.accept(report);
            assertThatThrownBy(() -> send(exchange(report))).as(report.toString())
                    .isInstanceOf(IOException.class).hasMessage(ClinicAiExchange.UNAVAILABLE);
        }
        assertThat(sent).isEmpty();
    }

    @Test
    void shouldSendNothing_whenTheHealthReportCannotBeRead() {
        for (JsonNode report : List.<JsonNode>of(ClinicalSummaryAgentProtocol.JSON.createArrayNode(),
                ClinicalSummaryAgentProtocol.JSON.getNodeFactory().textNode("ok"))) {
            assertThatThrownBy(() -> send(exchange(report))).isInstanceOf(IOException.class)
                    .hasMessage(ClinicAiExchange.UNAVAILABLE);
        }
        ClinicAiExchange unreachable = new ClinicAiExchange(timeout -> {
            throw new IOException("Connect to 192.168.1.50:11437 failed");
        }, (path, body, timeout, permit) -> {
            sent.add(path);
            return null;
        }, MODEL, DIGEST, CODE, "false", clock::get);
        // The fixed message only: no address, no cause text.
        assertThatThrownBy(() -> send(unreachable)).isInstanceOf(IOException.class).hasMessage(ClinicAiExchange.UNAVAILABLE);
        assertThat(sent).isEmpty();
    }

    @Test
    void shouldTrustAPassingReportForSixtySeconds_andNeverCacheAFailure() throws IOException {
        ObjectNode report = passing();
        ClinicAiExchange exchange = exchange(report);
        send(exchange);
        clock.addAndGet(59_000);
        send(exchange);
        assertThat(healthReads).hasValue(1);
        report.put("real_text_permitted", false);   // the machine changed inside the window
        clock.addAndGet(1_000);                       // 60 s after the passing read: read again, and refuse
        assertThatThrownBy(() -> send(exchange)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> send(exchange)).isInstanceOf(IOException.class);
        assertThat(healthReads).hasValue(3);
        assertThat(sent).hasSize(2);
        report.put("real_text_permitted", true);
        send(exchange);
        assertThat(sent).hasSize(3);
    }

    @Test
    void shouldReadHealthAgain_whenTheClockStepsBack() throws IOException {
        ClinicAiExchange exchange = exchange(passing());
        send(exchange);
        clock.addAndGet(-3_600_000);
        send(exchange);
        assertThat(healthReads).hasValue(2);
    }

    @Test
    void shouldRefuseAnInvalidModelDigestCodeOrFence_forTheConfiguration() {
        for (String digest : List.of("", "AB".repeat(32), "ab".repeat(31), "zz".repeat(32))) {
            assertThatThrownBy(() -> new ClinicAiExchange(t -> null, (p, b, t, g) -> null, MODEL, digest, CODE, "false", clock::get))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        for (String model : List.of("", " ", "qwen\n", "x".repeat(201))) {
            assertThatThrownBy(() -> new ClinicAiExchange(t -> null, (p, b, t, g) -> null, model, DIGEST, CODE, "false", clock::get))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        java.util.Arrays.asList(null, "", "CD".repeat(32), "cd".repeat(31), "zz".repeat(32)).forEach(code ->
                assertThatThrownBy(() -> new ClinicAiExchange(t -> null, (p, b, t, g) -> null, MODEL, DIGEST, code, "false", clock::get))
                        .as(String.valueOf(code)).isInstanceOf(IllegalArgumentException.class)
                        .hasMessage("The clinic AI gateway code hash must be 64 lower-case hex characters"));
        // No default: the freeze measured one fence setting, so the operator must name it exactly.
        java.util.Arrays.asList(null, "", "TRUE", "False", "yes", "1", " false").forEach(fence ->
                assertThatThrownBy(() -> new ClinicAiExchange(t -> null, (p, b, t, g) -> null, MODEL, DIGEST, CODE, fence, clock::get))
                        .as(String.valueOf(fence)).isInstanceOf(IllegalArgumentException.class)
                        .hasMessage("The clinic AI pre-screen fence setting must be true or false"));
    }

    // Agent 1's L2 review, S2 (4 Dec 2026): the clinic machine runs the one model the loopback agents share, so its sends
    // go through the same gate (#6503): clinicians first, and a background summary cancelled for one.

    private ClinicAiExchange gated(SummaryLaneGate gate, ClinicAiExchange.Health health, ClinicAiExchange.Send send) {
        return new ClinicAiExchange(health, send, MODEL, DIGEST, CODE, "false", clock::get, gate);
    }

    private static void awaitTrue(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < until) Thread.sleep(5);
        assertThat(condition.getAsBoolean()).isTrue();
    }

    @Test
    void shouldSendInsideAModelGatePermit_andReleaseItAfterwards() throws Exception {
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        List<SummaryLaneGate.Permit> permits = new ArrayList<>();
        ClinicAiExchange exchange = gated(gate, timeout -> passing(), (path, body, timeout, permit) -> {
            permits.add(permit);
            return ClinicalSummaryAgentProtocol.JSON.createObjectNode();
        });
        send(exchange);
        assertThat(permits).hasSize(1).doesNotContainNull();
        assertThat(permits.get(0).lane()).isEqualTo(SummaryLaneGate.Lane.INTERACTIVE);
        // Released: the next caller is admitted at once.
        gate.acquire(SummaryLaneGate.Lane.INTERACTIVE, 100).close();
    }

    @Test
    void shouldQueueBehindAnotherCall_andSendNothing_whenNoSlotFreesInTime() throws Exception {
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        ClinicAiExchange exchange = gated(gate, timeout -> passing(), (path, body, timeout, permit) -> {
            sent.add(path);
            return ClinicalSummaryAgentProtocol.JSON.createObjectNode();
        });
        try (SummaryLaneGate.Permit other = gate.acquire(SummaryLaneGate.Lane.INTERACTIVE, 1_000)) {
            assertThatThrownBy(() -> exchange.post("/v1/document-summary", "{}".getBytes(StandardCharsets.UTF_8), 300))
                    .isInstanceOf(SummaryLaneGate.ModelServerBusyException.class);
        }
        assertThat(sent).isEmpty();
        send(exchange);
        assertThat(sent).containsExactly("/v1/document-summary");
    }

    @Test
    void shouldCancelABackgroundSendInFlight_whenAClinicianArrives() throws Exception {
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        CountDownLatch sending = new CountDownLatch(1);
        CountDownLatch aborted = new CountDownLatch(1);
        ClinicAiExchange exchange = gated(gate, timeout -> passing(), (path, body, timeout, permit) -> {
            permit.onCancel(aborted::countDown);   // ClinicAiTransport registers request::cancel here
            sending.countDown();
            try {
                assertThat(aborted.await(10, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            throw new IOException("Connection closed");   // what an aborted request reports
        });
        ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            Future<Object> background = caller.submit(() -> {
                try (SummaryLaneGate.LaneScope lane = SummaryLaneGate.enter(SummaryLaneGate.Lane.BACKGROUND)) {
                    send(exchange);
                    return null;
                }
            });
            assertThat(sending.await(5, TimeUnit.SECONDS)).isTrue();
            // The clinician's arrival aborts the background request and gets the slot when it is released.
            gate.acquire(SummaryLaneGate.Lane.INTERACTIVE, 5_000).close();
            assertThat(aborted.getCount()).isZero();
            assertThatThrownBy(() -> background.get(5, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(SummaryLaneGate.ModelCallCancelledException.class);
        } finally {
            caller.shutdownNow();
        }
    }

    @Test
    void shouldFailAtOnce_whenTheMachineIsDown_withoutQueueingAtTheGate() throws Exception {
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        ClinicAiExchange exchange = gated(gate, timeout -> {
            throw new IOException("Connect to 192.168.1.50:11437 failed");
        }, (path, body, timeout, permit) -> {
            sent.add(path);
            return null;
        });
        try (SummaryLaneGate.Permit other = gate.acquire(SummaryLaneGate.Lane.INTERACTIVE, 1_000)) {
            long started = System.nanoTime();
            assertThatThrownBy(() -> exchange.post("/v1/document-summary", "{}".getBytes(StandardCharsets.UTF_8), 5_000))
                    .isInstanceOf(IOException.class).hasMessage(ClinicAiExchange.UNAVAILABLE);
            assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isLessThan(2_000);
            assertThat(gate.waitingInteractive()).isZero();
        }
        assertThat(sent).isEmpty();
    }

    @Test
    void shouldTakeTheHealthReReadOffTheSendsTime_soTheCallNeverRunsPastItsBudget() throws Exception {
        // Agent 4's review of #6513: the re-read after admission spends the same budget as the wait and the send.
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        List<Integer> sendTimeouts = new ArrayList<>();
        ClinicAiExchange exchange = gated(gate, timeout -> {
            if (healthReads.incrementAndGet() == 2) {
                try {
                    Thread.sleep(400);   // the lapsed report is read again, slowly
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            return passing();
        }, (path, body, timeout, permit) -> {
            sendTimeouts.add(timeout);
            return ClinicalSummaryAgentProtocol.JSON.createObjectNode();
        });
        ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            Future<Object> queued;
            try (SummaryLaneGate.Permit other = gate.acquire(SummaryLaneGate.Lane.INTERACTIVE, 1_000)) {
                queued = caller.submit(() -> exchange.post("/v1/document-summary",
                        "{}".getBytes(StandardCharsets.UTF_8), 2_000));
                awaitTrue(() -> gate.waitingInteractive() == 1);
                clock.addAndGet(61_000);                        // the passing report expires while it queues
            }
            queued.get(5, TimeUnit.SECONDS);
        } finally {
            caller.shutdownNow();
        }
        assertThat(healthReads).hasValue(2);
        assertThat(sendTimeouts).hasSize(1);
        assertThat(sendTimeouts.get(0)).as("2 s budget less the 400 ms re-read").isLessThanOrEqualTo(1_600);
    }

    @Test
    void shouldReadHealthAgain_whenThePassingReportExpiredWhileTheCallQueued() throws Exception {
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        ObjectNode report = passing();
        ClinicAiExchange exchange = gated(gate, timeout -> {
            healthReads.incrementAndGet();
            return report;
        }, (path, body, timeout, permit) -> {
            sent.add(path);
            return ClinicalSummaryAgentProtocol.JSON.createObjectNode();
        });
        ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            Future<Object> queued;
            try (SummaryLaneGate.Permit other = gate.acquire(SummaryLaneGate.Lane.INTERACTIVE, 1_000)) {
                queued = caller.submit(() -> {
                    send(exchange);
                    return null;
                });
                awaitTrue(() -> gate.waitingInteractive() == 1);
                assertThat(healthReads).hasValue(1);
                clock.addAndGet(61_000);                        // the passing report expires while it queues
                report.put("real_text_permitted", false);       // and the machine changed meanwhile
            }
            assertThatThrownBy(() -> queued.get(5, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
                    .cause().isInstanceOf(IOException.class).hasMessage(ClinicAiExchange.UNAVAILABLE);
            assertThat(healthReads).hasValue(2);
            assertThat(sent).isEmpty();
        } finally {
            caller.shutdownNow();
        }
    }
}
