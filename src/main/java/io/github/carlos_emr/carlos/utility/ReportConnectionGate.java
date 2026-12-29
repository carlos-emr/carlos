/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.BooleanSupplier;

/**
 * One admission queue per clinical datasource. Only admitted reports can start a login.
 * Slots cover login, streaming, delayed abort and physical close, even after the caller leaves.
 * New reports wait in the order they came, up to a second limit. One that is already under way always
 * gets a place in the queue.
 *
 * @since 2026-12-28
 */
public final class ReportConnectionGate {
    @FunctionalInterface
    interface Initializer {
        Connection initialize(Connection raw, BooleanSupplier cancelled) throws SQLException;
    }

    private static final String DEADLINE_EXCEEDED = "Report acquisition deadline exceeded";

    private final CarlosConnectionFactory factory;
    private final Initializer initializer;
    private final int limit;
    private final int waitLimit;
    private final ArrayDeque<Object> waiting = new ArrayDeque<>();
    // Keep the same slot through login, setup, handoff and any asynchronous cleanup.
    private final Set<CompletableFuture<Lease>> active = new HashSet<>();
    private final CompletableFuture<Void> drained = new CompletableFuture<>();
    private final LongAdder rejected = new LongAdder();
    private final LongAdder timedOut = new LongAdder();
    private final LongAdder aborted = new LongAdder();
    private final LongAdder discarded = new LongAdder();
    private boolean closed;

    /**
     * @param limit int sessions that may exist at once
     * @param waitLimit int new reports that may wait while every slot is taken; 0 refuses them at once
     */
    ReportConnectionGate(int limit, int waitLimit, CarlosConnectionFactory factory, Initializer initializer) {
        this.limit = limit;
        this.waitLimit = waitLimit;
        this.factory = factory;
        this.initializer = initializer;
    }

    /**
     * Point-in-time queue and slot counts with cumulative, overlapping lifecycle counters.
     *
     * @param waiting int requests waiting for admission, excluding logins
     * @param active int slots occupied by login, setup, active use or unfinished cleanup
     * @param rejected long new reports refused because the slots and the wait queue were full
     * @param timedOut long acquisition timeouts and delivered leases aborted after their deadline
     * @param aborted long sessions on which cancellation was attempted, including failed attempts
     * @param discarded long sessions marked for disposal after cancellation or a failed close
     */
    public record Metrics(int waiting, int active, long rejected, long timedOut, long aborted, long discarded) { }

    synchronized Metrics metrics() {
        return new Metrics(waiting.size(), active.size(), rejected.sum(), timedOut.sum(),
                aborted.sum(), discarded.sum());
    }

    private static SQLTimeoutException timeout() {
        return new SQLTimeoutException(DEADLINE_EXCEEDED);
    }

    private synchronized void admit(CompletableFuture<Lease> login, long deadline, boolean started)
            throws SQLException, InterruptedException {
        if (closed) throw new SQLException("Report admission closed");
        // Count running and waiting reports together. After a close, the next report in line keeps its
        // place in the queue until its thread wakes, so the queue can look full while a slot is free.
        if (!started && waiting.size() + active.size() >= limit + waitLimit) {
            rejected.increment();
            throw new ReportCapacityException();
        }
        Object ticket = new Object();
        waiting.addLast(ticket);
        try {
            while (true) {
                if (closed) throw new SQLException("Report admission closed");
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    throw new SQLTimeoutException(DEADLINE_EXCEEDED, new ReportCapacityException());
                }
                if (waiting.getFirst() == ticket && active.size() < limit) {
                    active.add(login);
                    return;
                }
                TimeUnit.NANOSECONDS.timedWait(this, remaining);
            }
        } finally {
            waiting.remove(ticket);
            notifyAll();
        }
    }

    Lease open(long deadline) throws SQLException {
        return open(deadline, false);
    }

    /**
     * Waits for a slot, then logs in.
     *
     * @param deadline long absolute deadline on the {@link System#nanoTime()} clock
     * @param started boolean whether this report has already run a query; it then queues without being
     *                refused, because a refusal would throw away the work it has done
     */
    Lease open(long deadline, boolean started) throws SQLException {
        var login = new CompletableFuture<Lease>();
        try {
            admit(login, deadline, started);
            startLogin(login, deadline);
            Lease lease = login.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            if (deadline - System.nanoTime() <= 0) throw new TimeoutException();
            synchronized (this) {
                // Shutdown schedules disposal for every completed login, including this race.
                if (closed) throw new SQLException("Report admission closed");
                lease.handedOff = true;
                return lease;
            }
        } catch (SQLTimeoutException e) {
            timedOut.increment();
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            abandon(login);
            throw new SQLException("Interrupted acquiring report connection", e);
        } catch (TimeoutException _) {
            timedOut.increment();
            abandon(login);
            throw timeout();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof SQLTimeoutException) timedOut.increment();
            throw CarlosConnectionCheckout.unwrapExecutionFailure(e.getCause(), "Report connection failed");
        }
    }

    private void startLogin(CompletableFuture<Lease> login, long deadline) {
        try {
            Thread.startVirtualThread(() -> connect(login, deadline));
        } catch (RuntimeException | Error failure) {
            // A thread creation failure must not strand an admission slot.
            failed(login, failure);
            throw failure;
        }
    }

    private void abandon(CompletableFuture<Lease> login) {
        // A successful handoff racing the timeout must still have exactly one closer.
        if (!login.cancel(false)) login.thenAcceptAsync(Lease::discard, Thread::startVirtualThread);
    }

    private void failed(CompletableFuture<Lease> login, Throwable error) {
        released(login);
        login.completeExceptionally(error);
    }

    private Lease acquire(CompletableFuture<Lease> login, long deadline) throws SQLException {
        if (login.isDone() || deadline - System.nanoTime() <= 0) throw timeout();
        return new Lease(login, factory.createConnection(), deadline);
    }

    private void connect(CompletableFuture<Lease> login, long deadline) {
        Lease lease;
        try {
            lease = acquire(login, deadline);
        } catch (Throwable failure) {
            // Relay driver failures across the virtual thread boundary. No session was acquired.
            failed(login, failure);
            return;
        }
        offer(login, lease);
    }

    private void offer(CompletableFuture<Lease> login, Lease lease) {
        try {
            // Cancellation can interrupt a blocking init statement. Only the setup worker closes
            // the lease, so an abort cannot free capacity before the driver leaves setup.
            login.whenCompleteAsync((_, failure) -> {
                if (failure != null) lease.abortSetup();
            }, Thread::startVirtualThread);
            if (lease.cancelledDuringSetup()) throw timeout();
            lease.session.set(initializer.initialize(lease.connection(), lease::cancelledDuringSetup));
            if (lease.cancelledDuringSetup()) throw timeout();
        } catch (Throwable failure) {
            lease.failedSetup(failure);
            return;
        }
        // A cancellation between the last check and publication leaves cleanup with this worker.
        if (!login.complete(lease)) lease.discard();
    }

    synchronized CompletableFuture<Void> shutdown() {
        if (!closed) {
            closed = true;
            notifyAll();
            for (var login : active) {
                if (!login.completeExceptionally(new SQLException("Report admission closed"))) {
                    login.thenAcceptAsync(Lease::discard, Thread::startVirtualThread);
                }
            }
            if (active.isEmpty()) drained.complete(null);
        }
        return drained;
    }

    private synchronized void released(CompletableFuture<Lease> login) {
        active.remove(login);
        if (closed && active.isEmpty()) drained.complete(null);
        notifyAll();
    }

    /** One physical session and its slot, freed together. */
    final class Lease extends ForwardingConnection {
        private final CompletableFuture<Lease> login;
        // Cancellation can reach the raw connection while initialization is still blocked.
        // Publish the guarded handle only after setup succeeds. Abort and close remain serialized.
        private final AtomicReference<Connection> session;
        private final long openedAt = System.nanoTime();
        private volatile long deadline;
        private volatile boolean handedOff;
        private boolean retired;
        private boolean cancelled;
        private boolean abortSucceeded;
        private boolean markedDiscarded;
        private boolean retryPending;
        private int retryDelay = 1;

        Lease(CompletableFuture<Lease> login, Connection physical, long deadline) {
            this.login = login;
            this.session = new AtomicReference<>(physical);
            this.deadline = deadline;
        }

        /** Moves on to the next query of the report that holds this session. */
        void renew(long nextDeadline) {
            deadline = nextDeadline;
        }

        long heldNanos() {
            return System.nanoTime() - openedAt;
        }

        boolean cancelledDuringSetup() {
            return login.isDone() || deadline - System.nanoTime() <= 0;
        }

        @Override Connection connection() {
            return session.get();
        }

        private void failedSetup(Throwable failure) {
            if (login.isDone()) abortSetup();
            try {
                close();
            } catch (SQLException | RuntimeException | Error cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            } finally {
                login.completeExceptionally(failure);
            }
        }

        private void abortSetup() {
            try {
                abort(Runnable::run);
            } catch (SQLException | RuntimeException | Error failure) {
                MiscUtils.getLogger().warn("Report setup abort failed ({})", failure.getClass().getSimpleName());
            }
        }

        @Override public synchronized void abort(Executor executor) throws SQLException {
            if (retired || cancelled) return;
            cancelled = true;
            aborted.increment();
            if (handedOff && deadline - System.nanoTime() <= 0) timedOut.increment();
            // The deadline already dispatches on a virtual thread. Keep ownership until abort finishes.
            connection().abort(Runnable::run);
            abortSucceeded = true;
        }

        @Override public synchronized void close() throws SQLException {
            if (retired) return;
            if (cancelled) markDiscarded();
            try {
                connection().close();
            } catch (SQLException | RuntimeException | Error failure) {
                markDiscarded();
                terminateAfterFailedClose(failure);
                throw failure;
            }
            retire();
        }

        private void markDiscarded() {
            if (!markedDiscarded) discarded.increment();
            markedDiscarded = true;
        }

        private void terminateAfterFailedClose(Throwable failure) {
            if (!abortSucceeded) {
                try {
                    connection().abort(Runnable::run);
                } catch (SQLException | RuntimeException | Error abortFailure) {
                    if (abortFailure != failure) failure.addSuppressed(abortFailure);
                    scheduleRetry();
                    return;
                }
            }
            retire();
        }

        private void retire() {
            retired = true;
            released(login);
        }

        private void scheduleRetry() {
            if (retryPending) return;
            retryPending = true;
            CompletableFuture.delayedExecutor(retryDelay, TimeUnit.SECONDS, Thread::startVirtualThread)
                    .execute(this::retryClose);
            retryDelay = Math.min(30, retryDelay * 2);
        }

        private synchronized void retryClose() {
            retryPending = false;
            try {
                close();
            } catch (SQLException | RuntimeException | Error failure) {
                MiscUtils.getLogger().warn("Report close retry failed ({})", failure.getClass().getSimpleName());
            }
        }

        private void discard() {
            try (Lease lease = this) {
                lease.abort(Runnable::run);
            } catch (SQLException | RuntimeException | Error failure) {
                MiscUtils.getLogger().warn("Report cleanup failed ({})", failure.getClass().getSimpleName());
            }
        }
    }
}
