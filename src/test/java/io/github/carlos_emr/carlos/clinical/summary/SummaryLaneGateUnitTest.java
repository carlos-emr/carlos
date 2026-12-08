/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import io.github.carlos_emr.carlos.clinical.summary.SummaryLaneGate.Lane;
import io.github.carlos_emr.carlos.clinical.summary.SummaryLaneGate.ModelServerBusyException;
import io.github.carlos_emr.carlos.clinical.summary.SummaryLaneGate.Permit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The gate's order on its own: clinicians first and in arrival order, background work held back for the grace period
 * and cancelled when a clinician arrives, a fixed message when no slot frees in time. Each test builds its own gate, so
 * nothing here depends on the process-wide one other tests use.
 */
@Tag("unit")
class SummaryLaneGateUnitTest {
    private static final long WAIT = 5_000;
    /**
     * Callers that block in the gate get their own threads: on the common pool, which has one thread fewer than the
     * machine has CPUs, three blocked callers cannot all start on a small CI runner or a one-core run.
     */
    private final ExecutorService callers = Executors.newCachedThreadPool();

    @AfterEach
    void stopCallers() {
        callers.shutdownNow();
    }

    @Test
    @DisplayName("should admit waiting clinicians before waiting background work, in arrival order")
    void shouldAdmitCliniciansFirst_whenBothLanesWait() throws Exception {
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        List<String> order = new CopyOnWriteArrayList<>();
        Permit first = gate.acquire(Lane.INTERACTIVE, WAIT);
        CompletableFuture<Void> background = waitAndRecord(gate, Lane.BACKGROUND, "background", order);
        awaitWaiting(gate, 0);
        CompletableFuture<Void> second = waitAndRecord(gate, Lane.INTERACTIVE, "second", order);
        // "second" must be queued before "third" starts: their threads may start in either order (agent 2 saw third first on one core).
        awaitTrue(() -> gate.waitingInteractive() == 1);
        CompletableFuture<Void> third = waitAndRecord(gate, Lane.INTERACTIVE, "third", order);
        awaitWaiting(gate, 2);
        first.close();
        CompletableFuture.allOf(background, second, third).get(WAIT, TimeUnit.MILLISECONDS);
        assertThat(order).containsExactly("second", "third", "background");
    }

    @Test
    @DisplayName("should cancel a background call in flight when a clinician arrives, and admit the clinician once it is released")
    void shouldCancelTheBackgroundCall_whenAClinicianArrives() throws Exception {
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        Permit background = gate.acquire(Lane.BACKGROUND, WAIT);
        AtomicInteger closedConnections = new AtomicInteger();
        background.onCancel(closedConnections::incrementAndGet);
        CompletableFuture<Permit> clinician = CompletableFuture.supplyAsync(() -> acquireUnchecked(gate, Lane.INTERACTIVE), callers);
        awaitTrue(background::cancelled);
        // The hook runs off the gate's monitor, so it may land a moment after the cancel; it runs exactly once.
        awaitTrue(() -> closedConnections.get() == 1);
        Thread.sleep(50);
        assertThat(closedConnections).hasValue(1);
        assertThat(gate.cancellations()).isEqualTo(1);
        assertThat(clinician).isNotDone();
        background.close(); // the background thread's call failed on the closed connection and released its slot
        try (Permit admitted = clinician.get(WAIT, TimeUnit.MILLISECONDS)) {
            assertThat(admitted.lane()).isEqualTo(Lane.INTERACTIVE);
        }
    }

    @Test
    @DisplayName("should run a cancel hook at once when the permit was cancelled before the hook was registered")
    void shouldCloseTheConnectionAtOnce_whenCancelledBeforeItOpened() throws Exception {
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        Permit background = gate.acquire(Lane.BACKGROUND, WAIT);
        CompletableFuture<Permit> clinician = CompletableFuture.supplyAsync(() -> acquireUnchecked(gate, Lane.INTERACTIVE), callers);
        awaitTrue(background::cancelled);
        AtomicInteger closedConnections = new AtomicInteger();
        background.onCancel(closedConnections::incrementAndGet);
        assertThat(closedConnections).hasValue(1);
        background.close();
        clinician.get(WAIT, TimeUnit.MILLISECONDS).close();
    }

    @Test
    @DisplayName("should hold background work back for the grace period after a clinician's call")
    void shouldHoldBackgroundBack_duringTheGracePeriod() throws Exception {
        SummaryLaneGate gate = new SummaryLaneGate(1, 400);
        Permit clinician = gate.acquire(Lane.INTERACTIVE, WAIT);
        // The grace period runs from the clinician's release, on the gate's own clock (System.nanoTime), so a time taken
        // just before the release is an exact lower bound: no timing slack, however slow the machine.
        long beforeRelease = System.nanoTime();
        clinician.close();
        assertThatThrownBy(() -> gate.acquire(Lane.BACKGROUND, 50)).isInstanceOf(ModelServerBusyException.class);
        long admitted;
        try (Permit background = gate.acquire(Lane.BACKGROUND, WAIT)) {
            admitted = System.nanoTime();
            assertThat(background.lane()).isEqualTo(Lane.BACKGROUND);
        }
        assertThat(admitted - beforeRelease).isGreaterThanOrEqualTo(TimeUnit.MILLISECONDS.toNanos(400));
    }

    @Test
    @DisplayName("should refuse with a fixed message when no slot frees in time")
    void shouldRefuseWithAFixedMessage_whenNoSlotFreesInTime() throws Exception {
        SummaryLaneGate gate = new SummaryLaneGate(1, 0);
        try (Permit held = gate.acquire(Lane.INTERACTIVE, WAIT)) {
            assertThatThrownBy(() -> gate.acquire(Lane.INTERACTIVE, 50)).isInstanceOf(ModelServerBusyException.class)
                    .hasMessage("The AI model is busy with other requests. Try again in a moment.");
            assertThat(held.cancelled()).isFalse(); // a clinician's call is never cancelled
        }
        gate.acquire(Lane.INTERACTIVE, 50).close(); // the refused waiter left no ticket behind
    }

    @Test
    @DisplayName("should run a thread in the lane it entered and restore the previous lane afterwards")
    void shouldRestoreThePreviousLane_whenTheScopeCloses() {
        assertThat(SummaryLaneGate.currentLane()).isEqualTo(Lane.INTERACTIVE);
        try (SummaryLaneGate.LaneScope outer = SummaryLaneGate.enter(Lane.BACKGROUND)) {
            assertThat(SummaryLaneGate.currentLane()).isEqualTo(Lane.BACKGROUND);
            try (SummaryLaneGate.LaneScope inner = SummaryLaneGate.enter(Lane.INTERACTIVE)) {
                assertThat(SummaryLaneGate.currentLane()).isEqualTo(Lane.INTERACTIVE);
            }
            assertThat(SummaryLaneGate.currentLane()).isEqualTo(Lane.BACKGROUND);
        }
        assertThat(SummaryLaneGate.currentLane()).isEqualTo(Lane.INTERACTIVE);
    }

    @Test
    @DisplayName("should let only generating calls occupy the model")
    void shouldGateOnlyGeneratingCalls_byPathAndBody() {
        assertThat(ClinicalSummaryAgentProtocol.generates("/api/generate", new byte[1])).isTrue();
        assertThat(ClinicalSummaryAgentProtocol.generates("/v1/document-summary", new byte[1])).isTrue();
        assertThat(ClinicalSummaryAgentProtocol.generates("/api/show", new byte[1])).isFalse();
        assertThat(ClinicalSummaryAgentProtocol.generates("/api/tags", null)).isFalse();
    }

    @Test
    @DisplayName("should tell a background worker its call gave way to a clinician, apart from a failure")
    void shouldThrowBackgroundCallCancelled_whenTheModelCallWasCancelled() {
        assertThatThrownBy(() -> new DocumentSummaryService(failingAgent(new SummaryLaneGate.ModelCallCancelledException()))
                .summarize("Repeat blood work planned."))
                .isInstanceOf(BackgroundCallCancelledException.class);
        // An ordinary transport failure stays the generic refusal, never the cancellation a worker would retry.
        assertThatThrownBy(() -> new DocumentSummaryService(failingAgent(new java.io.IOException("closed")))
                .summarize("Repeat blood work planned."))
                .isInstanceOf(ClinicalSummaryGenerationException.class)
                .isNotInstanceOf(BackgroundCallCancelledException.class);
    }

    @Test
    @DisplayName("should tell a background worker the model was busy, and a clinician the fixed busy message")
    void shouldThrowBackgroundServerBusy_onlyInTheBackgroundLane() {
        DocumentSummaryService busy = new DocumentSummaryService(failingAgent(new ModelServerBusyException()));
        try (SummaryLaneGate.LaneScope background = SummaryLaneGate.enter(Lane.BACKGROUND)) {
            assertThatThrownBy(() -> busy.summarize("Repeat blood work planned."))
                    .isInstanceOf(BackgroundServerBusyException.class);
        }
        assertThatThrownBy(() -> busy.summarize("Repeat blood work planned."))
                .isExactlyInstanceOf(ClinicalSummaryGenerationException.class)
                .hasMessage("The AI model is busy with other requests. Try again in a moment.");
    }

    private static ClinicalSummaryAgent failingAgent(java.io.IOException failure) {
        return new ClinicalSummaryAgent() {
            @Override public String displayName() { return "Stub"; }
            @Override public com.fasterxml.jackson.databind.JsonNode generate(com.fasterxml.jackson.databind.JsonNode request)
                    throws java.io.IOException {
                throw failure;
            }
        };
    }

    private CompletableFuture<Void> waitAndRecord(SummaryLaneGate gate, Lane lane, String name, List<String> order) {
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<Void> done = CompletableFuture.runAsync(() -> {
            started.countDown();
            try (Permit permit = acquireUnchecked(gate, lane)) {
                order.add(name);
            }
        }, callers);
        try {
            assertThat(started.await(WAIT, TimeUnit.MILLISECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
        return done;
    }

    private static Permit acquireUnchecked(SummaryLaneGate gate, Lane lane) {
        try {
            return gate.acquire(lane, WAIT);
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    /** Waits until {@code count} clinicians are queued (the background waiter is not counted). */
    private static void awaitWaiting(SummaryLaneGate gate, int count) throws InterruptedException {
        awaitTrue(() -> gate.waitingInteractive() == count);
        Thread.sleep(50); // let a background waiter reach its wait as well
    }

    private static void awaitTrue(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > until) throw new AssertionError("Condition not reached in time");
            Thread.sleep(5);
        }
    }
}
