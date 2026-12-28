/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.LongAdder;

/**
 * One admission queue per clinical datasource. Only admitted reports can start a login.
 * Slots cover login, streaming, delayed abort and physical close, even after the caller leaves.
 */
public final class ReportConnectionGate {
    @FunctionalInterface
    interface SessionFactory {
        Connection create(java.util.function.BooleanSupplier cancelled) throws SQLException;
    }

    private final SessionFactory factory;
    private final int limit;
    private final ArrayDeque<Object> waiting = new ArrayDeque<>();
    private final Set<CompletableFuture<Lease>> connecting = new HashSet<>();
    private final Set<Lease> leases = new HashSet<>();
    private final LongAdder rejected = new LongAdder();
    private final LongAdder timedOut = new LongAdder();
    private final LongAdder aborted = new LongAdder();
    private final LongAdder discarded = new LongAdder();
    private boolean closed;

    ReportConnectionGate(int limit, SessionFactory factory) {
        if (limit < 1 || limit > 64) throw new IllegalArgumentException("Invalid report connection limit (1-64)");
        this.limit = limit;
        this.factory = factory;
    }

    public record Metrics(int waiting, int active, long rejected, long timedOut, long aborted, long discarded) { }

    synchronized Metrics metrics() {
        return new Metrics(waiting.size(), connecting.size() + leases.size(), rejected.sum(), timedOut.sum(),
                aborted.sum(), discarded.sum());
    }

    private static SQLTimeoutException timeout() {
        return new SQLTimeoutException("Report acquisition deadline exceeded");
    }

    private synchronized void admit(CompletableFuture<Lease> login, long deadline)
            throws SQLException, InterruptedException {
        if (closed) throw new SQLException("Report admission closed");
        if (waiting.size() >= limit) {
            rejected.increment();
            throw new SQLTransientConnectionException("Report capacity exhausted");
        }
        Object ticket = new Object();
        waiting.addLast(ticket);
        try {
            while (true) {
                if (closed) throw new SQLException("Report admission closed");
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) throw timeout();
                if (waiting.getFirst() == ticket && leases.size() + connecting.size() < limit) {
                    connecting.add(login);
                    return;
                }
                TimeUnit.NANOSECONDS.timedWait(this, remaining);
            }
        } finally {
            waiting.remove(ticket);
            notifyAll();
        }
    }

    Connection open(long deadline) throws SQLException {
        var login = new CompletableFuture<Lease>();
        try {
            admit(login, deadline);
            try {
                Thread.startVirtualThread(() -> connect(login, deadline));
            } catch (RuntimeException | Error failure) {
                failed(login, failure);
                throw failure;
            }
            Lease lease = login.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            if (deadline - System.nanoTime() <= 0) throw new TimeoutException();
            lease.handedOff = true;
            return lease;
        } catch (SQLTimeoutException e) {
            timedOut.increment();
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            abandon(login);
            throw new SQLException("Interrupted acquiring report connection", e);
        } catch (TimeoutException e) {
            timedOut.increment();
            abandon(login);
            throw timeout();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof SQLTimeoutException) timedOut.increment();
            throw CarlosConnectionCheckout.unwrapExecutionFailure(e.getCause(), "Report connection failed");
        }
    }

    private void abandon(CompletableFuture<Lease> login) {
        // A successful handoff racing the timeout must still have exactly one closer.
        if (!login.cancel(false)) login.thenAcceptAsync(Lease::discard, Thread::startVirtualThread);
    }

    private synchronized void failed(CompletableFuture<Lease> login, Throwable error) {
        connecting.remove(login);
        login.completeExceptionally(error);
        notifyAll();
    }

    private void connect(CompletableFuture<Lease> login, long deadline) {
        try {
            if (login.isDone() || deadline - System.nanoTime() <= 0) {
                failed(login, login.isDone() ? new SQLException("Report cancelled") : timeout());
                return;
            }
            Lease lease = new Lease(factory.create(() -> login.isDone() || deadline - System.nanoTime() <= 0), deadline);
            synchronized (this) {
                connecting.remove(login);
                leases.add(lease);
                if (!closed && login.complete(lease)) return;
            }
            lease.discard();
        } catch (Throwable failure) {
            failed(login, failure);
        }
    }

    synchronized void shutdown() {
        if (closed) return;
        closed = true;
        notifyAll();
        for (var login : connecting) login.completeExceptionally(new SQLException("Report admission closed"));
        for (var lease : leases) Thread.startVirtualThread(lease::discard);
    }

    private synchronized void released(Lease lease) {
        leases.remove(lease);
        notifyAll();
    }

    private final class Lease extends ForwardingConnection {
        private final Connection physical;
        private final long deadline;
        private volatile boolean handedOff;
        private boolean retired;
        private boolean cancelled;

        Lease(Connection physical, long deadline) {
            this.physical = physical;
            this.deadline = deadline;
        }

        @Override Connection connection() {
            return physical;
        }

        @Override public synchronized void abort(Executor executor) throws SQLException {
            if (retired || cancelled) return;
            cancelled = true;
            aborted.increment();
            if (handedOff && deadline - System.nanoTime() <= 0) timedOut.increment();
            // The deadline already dispatches on a virtual thread. Keep ownership until abort finishes.
            physical.abort(Runnable::run);
        }

        @Override public synchronized void close() throws SQLException {
            if (retired) return;
            retired = true;
            try {
                physical.close();
            } catch (SQLException | RuntimeException failure) {
                if (!cancelled) discarded.increment();
                try {
                    physical.abort(Runnable::run);
                } catch (SQLException | RuntimeException abortFailure) {
                    failure.addSuppressed(abortFailure);
                }
                throw failure;
            } finally {
                if (cancelled) discarded.increment();
                released(this);
            }
        }

        private void discard() {
            try (Lease lease = this) {
                lease.abort(Runnable::run);
            } catch (SQLException | RuntimeException failure) {
                MiscUtils.getLogger().warn("Report cleanup failed ({})", failure.getClass().getSimpleName());
            }
        }
    }
}
