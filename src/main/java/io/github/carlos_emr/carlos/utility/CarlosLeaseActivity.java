/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lock-free activity monitor for pooled JDBC leases eligible for abandoned-connection reclamation.
 *
 * <p>A single {@link AtomicLong} packs four fields so hot-path {@link #enter()} / {@link #leave()}
 * transitions never acquire a monitor lock while still preventing ABA and detach races against
 * {@link #claimIfIdle(long)}:</p>
 * <ul>
 *   <li>Bit 63: {@code RETIRED} flag</li>
 *   <li>Bit 62: {@code DETACHED} flag (async owner took responsibility; immune to idle reclamation)</li>
 *   <li>Bits 48..61: 14-bit in-flight JDBC operation counter</li>
 *   <li>Bits 0..47: 48-bit monotonic completion epoch incremented on every {@link #leave()}</li>
 * </ul>
 *
 * <p>{@link #leave()} writes {@link #lastUsedNanos} before updating {@link #state}, establishing
 * happens-before with {@link #claimIfIdle(long)} when it observes zero in-flight operations.</p>
 *
 * @since 2026-12-25
 */
final class CarlosLeaseActivity {

    private static final long RETIRED_BIT = Long.MIN_VALUE;
    private static final long DETACHED_BIT = 1L << 62;
    private static final int IN_FLIGHT_SHIFT = 48;
    private static final long IN_FLIGHT_ONE = 1L << IN_FLIGHT_SHIFT;
    private static final long IN_FLIGHT_MASK = 0x3FFF_0000_0000_0000L;
    private static final long NON_IDLE_MASK = RETIRED_BIT | DETACHED_BIT | IN_FLIGHT_MASK;
    private static final long EPOCH_MASK = 0x0000_FFFF_FFFF_FFFFL;

    private final AtomicLong state = new AtomicLong();
    private volatile long lastUsedNanos = System.nanoTime();

    @FunctionalInterface
    interface SqlSupplier<T> {
        T get() throws SQLException;
    }

    @FunctionalInterface
    interface SqlRunnable {
        void run() throws SQLException;
    }

    /**
     * Enters an in-flight JDBC boundary operation unless this lease has already been retired.
     *
     * @return {@code true} if entered, {@code false} if the lease is retired
     */
    boolean enter() {
        while (true) {
            long current = state.get();
            if (current < 0L) {
                return false;
            }
            if ((current & IN_FLIGHT_MASK) == IN_FLIGHT_MASK) {
                throw new IllegalStateException("Too many concurrent JDBC operations on a single lease");
            }
            if (state.compareAndSet(current, current + IN_FLIGHT_ONE)) {
                return true;
            }
        }
    }

    /**
     * Completes an in-flight JDBC operation and refreshes the idle timestamp before publishing
     * the decremented in-flight count and incremented epoch.
     */
    void leave() {
        lastUsedNanos = System.nanoTime();
        while (true) {
            long current = state.get();
            if ((current & IN_FLIGHT_MASK) == 0L) {
                return;
            }
            long nextEpoch = (current + 1L) & EPOCH_MASK;
            long next = ((current & NON_IDLE_MASK) - IN_FLIGHT_ONE) | nextEpoch;
            if (state.compareAndSet(current, next)) {
                return;
            }
        }
    }

    /**
     * Read-only pre-check indicating whether the lease currently appears idle beyond
     * {@code timeoutNanos} without mutating retirement state.
     *
     * @param timeoutNanos idle threshold in nanoseconds
     * @return {@code true} if unretired, not detached, no operation is in flight, and idle duration meets threshold
     */
    boolean isIdle(long timeoutNanos) {
        long current = state.get();
        return (current & NON_IDLE_MASK) == 0L
                && (System.nanoTime() - lastUsedNanos) >= timeoutNanos;
    }

    /**
     * Atomically marks this lease retired only if it is neither retired nor detached, no operation
     * is in flight, no activity completed between observation and CAS, and elapsed idle time meets
     * {@code timeoutNanos}.
     *
     * @param timeoutNanos idle threshold in nanoseconds
     * @return {@code true} if this call transitioned the lease into the retired state
     */
    boolean claimIfIdle(long timeoutNanos) {
        long current = state.get();
        if ((current & NON_IDLE_MASK) != 0L) {
            return false;
        }
        if ((System.nanoTime() - lastUsedNanos) < timeoutNanos) {
            return false;
        }
        return state.compareAndSet(current, current | RETIRED_BIT);
    }

    /** Atomically marks this lease detached from idle reclamation without blocking. */
    void detach() {
        state.getAndUpdate(current -> current | DETACHED_BIT);
    }

    /** Returns whether this lease has been detached from idle reclamation. */
    boolean isDetached() {
        return (state.get() & DETACHED_BIT) != 0L;
    }

    /** Unconditionally marks this lease retired. */
    void retire() {
        state.getAndUpdate(current -> current | RETIRED_BIT);
    }

    /** Returns whether this lease has been retired. */
    boolean isRetired() {
        return state.get() < 0L;
    }

    void enterOrThrow() throws SQLException {
        if (!enter()) {
            throw retiredException();
        }
    }

    <T> T run(SqlSupplier<T> action) throws SQLException {
        enterOrThrow();
        try {
            return action.get();
        } finally {
            leave();
        }
    }

    void runVoid(SqlRunnable action) throws SQLException {
        enterOrThrow();
        try {
            action.run();
        } finally {
            leave();
        }
    }

    static SQLException retiredException() {
        return new SQLException("JDBC lease retired", "08003");
    }
}
