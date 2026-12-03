/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * One gate for every call that makes the model generate, whichever feature asks (document summary, chart overview,
 * chart-update proposals), so a clinician's request is never stuck behind machine work (background summaries design
 * v3, section 2; {@code for-ben/carlos-ai-background-summaries-design-v3-20261203.md}).
 *
 * <p>Two lanes. {@link Lane#INTERACTIVE} is a clinician who pressed a button: admitted first, in arrival order. {@link
 * Lane#BACKGROUND} is prepared work: admitted only when no clinician is waiting or being served and none was in the
 * last grace period, so a clinician working through an inbox never has machine work slipped between two requests.
 *
 * <p>When a clinician arrives and every slot is held, each background call in flight is <em>cancelled</em>: its
 * permit runs the hook its holder registered, which closes the HTTP connection (a non-streamed model call has no
 * other way to stop it). So a clinician waits at most for interactive calls ahead of them plus the time the model
 * server takes to notice a closed connection, never for a background call to finish.
 *
 * <p>The gate holds the model server, not a feature: it is taken per model call, not per document, so a background
 * job never holds the model for more than one call and is asked again before each next step. Ollama's own queue is
 * first in, first out, which is why the order is decided here and the server gets one call at a time per slot.
 * That holds for the direct Ollama adapter. Through a gateway ({@code agent=http}) one call is the gateway's whole
 * document pipeline (pre-screen, draft, review), so one permit covers several model steps, and closing the connection
 * frees CARLOS but does not stop the gateway's own model calls until it next writes (an L1 follow-up).
 *
 * <p>The lane travels with the thread, like {@link GenerationDeadline}: a background worker enters
 * {@link Lane#BACKGROUND} for its whole job, and a pipeline's worker threads enter the lane of the thread that
 * started them. A thread that entered nothing is {@link Lane#INTERACTIVE}, so every existing caller keeps priority.
 *
 * <p>Nothing about a call's content passes through the gate: it never sees a request, a document or an identifier.
 */
public final class SummaryLaneGate {

    /** Who is asking: a clinician now, or prepared work that can wait and can be cancelled. */
    public enum Lane { INTERACTIVE, BACKGROUND }

    /** Model calls in flight per model server. One by default: a second call on the same CPU or GPU only slows both. */
    static final int DEFAULT_SLOTS = 1;
    /** No background call starts within this long of a clinician's call (design v3, section 2). */
    static final long DEFAULT_GRACE_MILLIS = 20_000;

    private static final ThreadLocal<Lane> CURRENT = new ThreadLocal<>();
    private static final SummaryLaneGate SHARED = new SummaryLaneGate(DEFAULT_SLOTS, DEFAULT_GRACE_MILLIS);

    private final int slots;
    private final long graceNanos;
    private final ArrayDeque<Object> waitingInteractive = new ArrayDeque<>();
    private final List<Permit> held = new ArrayList<>();
    private boolean interactiveSeen;
    private long lastInteractiveNanos;
    private long cancellations;

    SummaryLaneGate(int slots, long graceMillis) {
        if (slots < 1 || graceMillis < 0) throw new IllegalArgumentException("Invalid gate configuration");
        this.slots = slots;
        this.graceNanos = TimeUnit.MILLISECONDS.toNanos(graceMillis);
    }

    /** The process-wide gate every model call passes. */
    static SummaryLaneGate shared() {
        return SHARED;
    }

    /** The lane of the calling thread; {@link Lane#INTERACTIVE} unless a scope entered another. */
    public static Lane currentLane() {
        Lane lane = CURRENT.get();
        return lane == null ? Lane.INTERACTIVE : lane;
    }

    /** Runs the calling thread in {@code lane} until the returned scope is closed (the previous lane comes back). */
    public static LaneScope enter(Lane lane) {
        if (lane == null) throw new IllegalArgumentException("A lane is required");
        LaneScope scope = new LaneScope(CURRENT.get());
        CURRENT.set(lane);
        return scope;
    }

    /**
     * Waits for a slot in the calling thread's lane.
     *
     * @param maxWaitMillis how long the caller may wait; the call's own timeout or the generation's time left
     * @return a permit to close when the model call ends (try-with-resources)
     * @throws ModelServerBusyException when no slot came free in time (a fixed message for the clinician). For a
     *     background caller this means "try later", not a failure of the work: clinicians kept the model busy.
     * @throws InterruptedException when the waiting thread is interrupted
     */
    Permit acquire(long maxWaitMillis) throws ModelServerBusyException, InterruptedException {
        return acquire(currentLane(), maxWaitMillis);
    }

    Permit acquire(Lane lane, long maxWaitMillis) throws ModelServerBusyException, InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.max(0, maxWaitMillis));
        return lane == Lane.INTERACTIVE ? acquireInteractive(deadline) : acquireBackground(deadline);
    }

    private synchronized Permit acquireInteractive(long deadline) throws ModelServerBusyException, InterruptedException {
        Object ticket = new Object();
        waitingInteractive.addLast(ticket);
        try {
            while (true) {
                if (waitingInteractive.peekFirst() == ticket && held.size() < slots) {
                    waitingInteractive.removeFirst();
                    return admit(Lane.INTERACTIVE);
                }
                // A clinician is waiting: no background call keeps a slot (each holder's own thread then releases it).
                cancelBackground();
                awaitUntil(deadline);
            }
        } finally {
            waitingInteractive.remove(ticket);
            notifyAll();
        }
    }

    private synchronized Permit acquireBackground(long deadline) throws ModelServerBusyException, InterruptedException {
        while (true) {
            long graceLeft = graceLeftNanos();
            if (waitingInteractive.isEmpty() && held.size() < slots && graceLeft <= 0 && noInteractiveHeld()) {
                return admit(Lane.BACKGROUND);
            }
            awaitUntil(graceLeft > 0 ? Math.min(deadline, System.nanoTime() + graceLeft) : deadline, deadline);
        }
    }

    private Permit admit(Lane lane) {
        Permit permit = new Permit(this, lane);
        held.add(permit);
        if (lane == Lane.INTERACTIVE) markInteractive();
        return permit;
    }

    private void awaitUntil(long deadline) throws ModelServerBusyException, InterruptedException {
        awaitUntil(deadline, deadline);
    }

    /** Waits until {@code wakeAt} at most; refuses once {@code deadline} has passed. */
    private void awaitUntil(long wakeAt, long deadline) throws ModelServerBusyException, InterruptedException {
        long now = System.nanoTime();
        if (now - deadline >= 0) throw new ModelServerBusyException();
        long millis = Math.max(1, TimeUnit.NANOSECONDS.toMillis(wakeAt - now));
        wait(millis);
    }

    private long graceLeftNanos() {
        if (!interactiveSeen) return 0;
        return graceNanos - (System.nanoTime() - lastInteractiveNanos);
    }

    private boolean noInteractiveHeld() {
        for (Permit permit : held) {
            if (permit.lane == Lane.INTERACTIVE) return false;
        }
        return true;
    }

    private void markInteractive() {
        interactiveSeen = true;
        lastInteractiveNanos = System.nanoTime();
    }

    private void cancelBackground() {
        for (Permit permit : held) {
            if (permit.lane == Lane.BACKGROUND && permit.markCancelled()) {
                cancellations++;
                Runnable hook = permit.onCancel;
                // Not under this monitor: disconnect() may drain a response body, and every caller of the gate would wait
                // for it. A hook registered after this point runs at registration instead (Permit#onCancel).
                if (hook != null) Thread.startVirtualThread(() -> Permit.runSafely(hook));
            }
        }
    }

    private synchronized void release(Permit permit) {
        if (held.remove(permit)) {
            // The grace period counts from the end of a clinician's call as well as its start.
            if (permit.lane == Lane.INTERACTIVE) markInteractive();
            notifyAll();
        }
    }

    /** Clinicians waiting for a slot now; for metrics and tests. */
    synchronized int waitingInteractive() {
        return waitingInteractive.size();
    }

    /** Background calls cancelled for a clinician since start-up: a count for the clinic's metrics, nothing more. */
    synchronized long cancellations() {
        return cancellations;
    }

    /** One admitted model call. Close it when the call ends, whatever happened. */
    static final class Permit implements AutoCloseable {
        private final SummaryLaneGate gate;
        private final Lane lane;
        private boolean cancelled;
        private Runnable onCancel;

        private Permit(SummaryLaneGate gate, Lane lane) {
            this.gate = gate;
            this.lane = lane;
        }

        Lane lane() {
            return lane;
        }

        /** True once a clinician's arrival took this background call's slot. */
        boolean cancelled() {
            synchronized (gate) {
                return cancelled;
            }
        }

        /**
         * What cancels this call in flight: closing its connection. Runs at once when the permit is already cancelled,
         * so a cancel that arrives between admission and the connection opening is never lost.
         */
        void onCancel(Runnable hook) {
            boolean runNow;
            synchronized (gate) {
                onCancel = hook;
                runNow = cancelled;
            }
            if (runNow) runSafely(hook);
        }

        private boolean markCancelled() {
            if (cancelled) return false;
            cancelled = true;
            return true;
        }

        private static void runSafely(Runnable hook) {
            try {
                hook.run();
            } catch (RuntimeException ignored) {
                // Closing a connection that is already closed: the holder's call fails either way and releases its slot.
            }
        }

        @Override
        public void close() {
            gate.release(this);
        }
    }

    /** Restores the lane that was current before {@link #enter(Lane)}. */
    public static final class LaneScope implements AutoCloseable {
        private final Lane previous;

        private LaneScope(Lane previous) {
            this.previous = previous;
        }

        @Override
        public void close() {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    /** No slot came free in time. The message is fixed text for the clinician; nothing about the call is in it. */
    static final class ModelServerBusyException extends IOException {
        ModelServerBusyException() {
            super("The AI model is busy with other requests. Try again in a moment.");
        }
    }

    /** A background call was stopped so a clinician's request could run. Never shown to a clinician. */
    static final class ModelCallCancelledException extends IOException {
        ModelCallCancelledException() {
            super("Background model call cancelled for a clinician's request");
        }
    }
}
