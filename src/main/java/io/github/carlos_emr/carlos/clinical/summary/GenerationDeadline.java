/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.net.SocketTimeoutException;
import java.time.Duration;

/**
 * One wall-clock budget for a whole summary generation (#3630 review F3).
 *
 * <p>Generation holds a process-wide permit and a request thread for as long as it runs. Each model call has its own
 * timeout (10 minutes by default, up to 30), and a chart is split into several passes, so a hung or slow agent could
 * hold the permit for passes times the call timeout while every other user was told "an agent is already generating".
 * The agent's HTTP calls cannot be interrupted, so the budget is enforced where they can: every call's read timeout
 * is cut to the time left, and no new call starts once it is spent. The permit is therefore free within about one
 * connect timeout of the deadline, wherever the generation was.
 *
 * <p>A client that closes its browser is not observed (a blocking action has no signal for it); the deadline is what
 * releases the permit in that case. The deadline travels with the thread: the request thread installs it, and the
 * pipeline's worker threads enter the same one.
 */
final class GenerationDeadline {
    private static final ThreadLocal<GenerationDeadline> CURRENT = new ThreadLocal<>();
    private final long deadlineNanos;

    private GenerationDeadline(Duration limit) {
        this.deadlineNanos = System.nanoTime() + limit.toNanos();
    }

    /** Installs a new deadline on this thread until the returned scope is closed. */
    static Scope begin(Duration limit) {
        return new GenerationDeadline(limit).enter();
    }

    /** The deadline this thread runs under, or null when none was installed (nothing else is limited then). */
    static GenerationDeadline current() {
        return CURRENT.get();
    }

    /** Makes this deadline the current one on the calling thread (a pipeline worker) until the scope is closed. */
    Scope enter() {
        Scope scope = new Scope(CURRENT.get());
        CURRENT.set(this);
        return scope;
    }

    long remainingMillis() {
        return Math.max(0, (deadlineNanos - System.nanoTime()) / 1_000_000);
    }

    /** Throws when the current thread's deadline has passed; does nothing without one. */
    static void check() throws SocketTimeoutException {
        GenerationDeadline deadline = CURRENT.get();
        if (deadline != null && deadline.remainingMillis() <= 0) throw expired();
    }

    /** A call's read timeout, cut to the time left; throws when none is left. */
    static int clamp(int timeoutMs) throws SocketTimeoutException {
        GenerationDeadline deadline = CURRENT.get();
        if (deadline == null) return timeoutMs;
        long left = deadline.remainingMillis();
        if (left <= 0) throw expired();
        return (int) Math.min(timeoutMs, left);
    }

    static SocketTimeoutException expired() {
        // A fixed text: the service maps any SocketTimeoutException to its "timed out" sentence.
        return new SocketTimeoutException("Generation deadline reached");
    }

    /** Restores the deadline that was current before {@link #enter()}. */
    static final class Scope implements AutoCloseable {
        private final GenerationDeadline previous;

        private Scope(GenerationDeadline previous) {
            this.previous = previous;
        }

        @Override
        public void close() {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }
}
