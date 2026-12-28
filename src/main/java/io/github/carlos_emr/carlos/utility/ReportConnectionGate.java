/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;

/**
 * Bounds the database sessions that reports use outside the clinical pool, one queue per datasource.
 *
 * <p>At most {@code limit} sessions exist at once, and at most {@code waitLimit} more reports wait in
 * line for one. A slot covers login, streaming, delayed abort and physical close, even after the
 * caller leaves. Whoever gives a slot back hands it to the front of the line, so a report is refused
 * only when every slot and every place in the line is taken.</p>
 *
 * <p>A clinical report runs one short query per patient and numerator. A session whose query was read
 * to the end is therefore kept for a moment and lent to the next such query. Labels, templates and
 * billing jobs run SQL that can change a session, so each gets a new one.</p>
 *
 * <p>Lock order: a lease's monitor, then this gate's monitor.</p>
 *
 * @since 2026-12-28
 */
public final class ReportConnectionGate {
    /** Applies the datasource's settings once to a new session. */
    @FunctionalInterface
    interface Initializer {
        void initialize(Connection session, BooleanSupplier cancelled) throws SQLException;
    }

    /** An open session between two queries, and the {@link System#nanoTime()} at which it is closed. */
    private record Kept(Connection session, long until) {
        long remaining() {
            return until - System.nanoTime();
        }
    }

    /** One caller's place in the line, completed by the lease that ends its wait. */
    private static final class Request extends CompletableFuture<Lease> {
        private final long deadline;
        private final boolean reusable;

        Request(long deadline, boolean reusable) {
            this.deadline = deadline;
            this.reusable = reusable;
        }

        long remaining() {
            return deadline - System.nanoTime();
        }
    }

    private final int limit;
    private final int waitLimit;
    private final long keepNanos;
    private final CarlosConnectionFactory factory;
    private final Initializer initializer;
    private final UnaryOperator<Connection> guard;

    private final ArrayDeque<Request> waiting = new ArrayDeque<>();
    // Keep the same slot through login, setup, handoff and any asynchronous cleanup.
    private final Set<Request> active = new HashSet<>();
    // Newest first. These sessions and the ones being closed also occupy slots.
    private final ArrayDeque<Kept> idle = new ArrayDeque<>();
    private final Set<Request> closing = new HashSet<>();
    private boolean expiryPending;
    private boolean closed;
    private final CompletableFuture<Void> drained = new CompletableFuture<>();

    private final LongAdder logins = new LongAdder();
    private final LongAdder rejected = new LongAdder();
    private final LongAdder timedOut = new LongAdder();
    private final LongAdder aborted = new LongAdder();
    private final LongAdder discarded = new LongAdder();

    /**
     * @param limit int sessions that may exist at once
     * @param waitLimit int reports that may wait in line while every slot is taken
     * @param keep Duration for which a session stays open for the next configured query
     * @param factory CarlosConnectionFactory opens a physical session
     * @param initializer Initializer prepares each new session
     * @param guard UnaryOperator applies the import guards in force to each loan of a session
     */
    ReportConnectionGate(int limit, int waitLimit, Duration keep, CarlosConnectionFactory factory,
            Initializer initializer, UnaryOperator<Connection> guard) {
        this.limit = limit;
        this.waitLimit = waitLimit;
        keepNanos = keep.toNanos();
        this.factory = factory;
        this.initializer = initializer;
        this.guard = guard;
    }

    /**
     * Point-in-time queue and slot counts with cumulative, overlapping lifecycle counters.
     *
     * @param waiting int requests waiting in line for a slot
     * @param active int slots occupied by login, setup, active use or unfinished cleanup of a report
     * @param idle int open sessions waiting briefly for the next configured query
     * @param logins long physical sessions opened
     * @param rejected long requests refused because every slot and place in the line was taken
     * @param timedOut long acquisition timeouts and delivered leases aborted after their deadline
     * @param aborted long sessions on which cancellation was attempted, including failed attempts
     * @param discarded long sessions marked for disposal after cancellation or a failed close
     */
    public record Metrics(int waiting, int active, int idle, long logins, long rejected, long timedOut,
            long aborted, long discarded) { }

    synchronized Metrics metrics() {
        return new Metrics(waiting.size(), active.size(), idle.size(), logins.sum(), rejected.sum(),
                timedOut.sum(), aborted.sum(), discarded.sum());
    }

    private static SQLTimeoutException timeout(Throwable cause) {
        return new SQLTimeoutException("Report acquisition deadline exceeded", cause);
    }

    private static SQLException closedFailure() {
        return new SQLException("Report admission closed");
    }

    /** Gives an operator the numbers and the settings behind them. Never the report, its SQL or its user. */
    private void warnBusy(String event, ReportCapacityException refusal) {
        MiscUtils.getLogger().warn("{}: {}. Limits: db_report_max_active={}, db_report_max_waiting={}",
                event, refusal.getMessage(), limit, waitLimit);
    }

    /**
     * Opens a session.
     *
     * @param deadline long absolute deadline on the {@link System#nanoTime()} clock, including the wait in line
     * @param reusable boolean whether the caller only reads one query, so that the session may come
     *                 from, and go to, another such caller
     * @return Connection to close after use, or to abort first after any failure
     * @throws ReportCapacityException if every slot and every place in the line is taken
     * @throws SQLTimeoutException if the deadline passes first, caused by a {@link ReportCapacityException}
     *                             if the request was still in line
     * @throws SQLException if the login or setup fails, the caller is interrupted or the source closes
     */
    Connection open(long deadline, boolean reusable) throws SQLException {
        var request = new Request(deadline, reusable);
        try {
            join(request);
            Lease lease = request.get(request.remaining(), TimeUnit.NANOSECONDS);
            if (request.remaining() <= 0) throw new TimeoutException();
            synchronized (this) {
                // Shutdown schedules disposal for every completed login, including this race.
                if (closed) throw closedFailure();
                lease.handedOff = true;
                return lease;
            }
        } catch (ReportCapacityException refused) {
            rejected.increment();
            warnBusy("Report refused", refused);
            throw refused;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            leave(request);
            throw new SQLException("Interrupted acquiring report connection", e);
        } catch (TimeoutException _) {
            timedOut.increment();
            ReportCapacityException queued = leave(request);
            if (queued != null) warnBusy("Report timed out in line", queued);
            throw timeout(queued);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof SQLTimeoutException) timedOut.increment();
            throw CarlosConnectionCheckout.unwrapExecutionFailure(e.getCause(), "Report connection failed");
        }
    }

    // Create it with the monitor held, for numbers that belong together. Log it afterwards.
    private ReportCapacityException busy() {
        return new ReportCapacityException(active.size(), waiting.size());
    }

    private synchronized void join(Request request) throws SQLException, TimeoutException {
        if (closed) throw closedFailure();
        if (request.remaining() <= 0) throw new TimeoutException();
        if (active.size() + waiting.size() >= limit + waitLimit) throw busy();
        waiting.addLast(request);
        dispatch();
    }

    /**
     * Ends a request whose caller stopped waiting.
     *
     * @return ReportCapacityException if it was still in line, or null
     */
    private ReportCapacityException leave(Request request) {
        synchronized (this) {
            if (waiting.remove(request)) {
                dispatch();
                return busy();
            }
        }
        // A successful handoff racing the timeout must still have exactly one closer.
        if (!request.cancel(false)) request.thenAcceptAsync(Lease::discard, Thread::startVirtualThread);
        return null;
    }

    /** Gives free slots to the front of the line. Hold the monitor. */
    private void dispatch() {
        while (!waiting.isEmpty()) {
            Request next = waiting.getFirst();
            boolean lend = next.reusable && !idle.isEmpty() && idle.getFirst().remaining() > 0;
            if (!lend && active.size() + idle.size() + closing.size() >= limit) {
                // An idle session never holds up a report that needs a new one.
                if (closing.isEmpty() && !idle.isEmpty()) evict(idle.removeLast().session());
                return;
            }
            waiting.removeFirst();
            active.add(next);
            if (lend) next.complete(new Lease(next, idle.removeFirst().session()));
            else startLogin(next);
        }
    }

    private void startLogin(Request request) {
        try {
            Thread.startVirtualThread(() -> connect(request));
        } catch (RuntimeException | Error failure) {
            // A thread creation failure must not strand an admission slot.
            failed(request, failure);
        }
    }

    private void failed(Request request, Throwable error) {
        released(request, null);
        request.completeExceptionally(error);
    }

    private Lease acquire(Request request) throws SQLException {
        if (request.isDone() || request.remaining() <= 0) throw timeout(null);
        var lease = new Lease(request, factory.createConnection());
        logins.increment();
        return lease;
    }

    private void connect(Request request) {
        Lease lease;
        try {
            lease = acquire(request);
        } catch (Throwable failure) {
            // Relay driver failures across the virtual thread boundary. No session was acquired.
            failed(request, failure);
            return;
        }
        offer(request, lease);
    }

    private void offer(Request request, Lease lease) {
        try {
            // Cancellation can interrupt a blocking init statement. Only the setup worker closes
            // the lease, so an abort cannot free capacity before the driver leaves setup.
            request.whenCompleteAsync((_, failure) -> {
                if (failure != null) lease.abortSetup();
            }, Thread::startVirtualThread);
            if (lease.cancelledDuringSetup()) throw timeout(null);
            initializer.initialize(lease.session, lease::cancelledDuringSetup);
            if (lease.cancelledDuringSetup()) throw timeout(null);
        } catch (Throwable failure) {
            lease.failedSetup(failure);
            return;
        }
        // A cancellation between the last check and publication leaves cleanup with this worker.
        if (!request.complete(lease)) lease.discard();
    }

    synchronized CompletableFuture<Void> shutdown() {
        if (!closed) {
            closed = true;
            for (Request request : waiting) request.completeExceptionally(closedFailure());
            waiting.clear();
            for (Request request : active) {
                if (!request.completeExceptionally(closedFailure())) {
                    request.thenAcceptAsync(Lease::discard, Thread::startVirtualThread);
                }
            }
            drain();
        }
        return drained;
    }

    /** Takes a slot back, together with the session if another query may still use it. */
    private synchronized void released(Request request, Connection kept) {
        active.remove(request);
        closing.remove(request);
        if (kept != null) idle.addFirst(new Kept(kept, System.nanoTime() + keepNanos));
        if (closed) drain();
        else dispatch();
        scheduleExpiry();
    }

    private void drain() {
        while (!idle.isEmpty()) evict(idle.removeLast().session());
        if (active.isEmpty() && closing.isEmpty()) drained.complete(null);
    }

    /** Closes a kept session through the same failure handling as a lease. Hold the monitor. */
    private void evict(Connection session) {
        var request = new Request(0, false);
        closing.add(request);
        var lease = new Lease(request, session);
        try {
            Thread.startVirtualThread(lease::closeQuietly);
        } catch (RuntimeException | Error _) {
            lease.closeQuietly(); // The slot must come back even without a thread to close it on.
        }
    }

    // One timer at a time, however often sessions come and go.
    private void scheduleExpiry() {
        if (expiryPending || idle.isEmpty()) return;
        expiryPending = true;
        CompletableFuture.delayedExecutor(Math.max(0, idle.getLast().remaining()), TimeUnit.NANOSECONDS,
                Thread::startVirtualThread).execute(this::expireIdle);
    }

    private synchronized void expireIdle() {
        expiryPending = false;
        while (!idle.isEmpty() && idle.getLast().remaining() <= 0) evict(idle.removeLast().session());
        scheduleExpiry();
    }

    /** One loan of a session. After close it answers like any closed connection, even if the session lives on. */
    private final class Lease extends ForwardingConnection {
        private final Request request;
        private final Connection session;
        // The session inside the import guards of this loan. Guards end with the loan.
        private final Connection physical;
        private volatile boolean handedOff;
        private volatile boolean altered;
        private volatile boolean retired;
        private boolean cancelled;
        private boolean abortSucceeded;
        private boolean markedDiscarded;
        private boolean retryPending;
        private int retryDelay = 1;

        Lease(Request request, Connection session) {
            this.request = request;
            this.session = session;
            physical = guard.apply(session);
        }

        boolean cancelledDuringSetup() {
            return request.isDone() || request.remaining() <= 0;
        }

        private Connection loan() {
            return retired ? CarlosDataSource.TrackingJdbcConnection.RETIRED : physical;
        }

        /** Every method not named below may leave a trace on the session, so it is not lent again. */
        @Override Connection connection() {
            altered = true;
            return loan();
        }

        // FindSecBugs SQL_INJECTION_JDBC: a lease passes on the SQL of the report that holds it and adds none of its own.
        @SuppressFBWarnings(value = "SQL_INJECTION_JDBC",
                justification = "a lease passes on the SQL of the report that holds it and adds none of its own")
        @Override public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency)
                throws SQLException {
            return loan().prepareStatement(sql, resultSetType, resultSetConcurrency);
        }

        @Override public DatabaseMetaData getMetaData() throws SQLException {
            return loan().getMetaData();
        }

        @Override public boolean isClosed() throws SQLException {
            return loan().isClosed();
        }

        private void failedSetup(Throwable failure) {
            if (request.isDone()) abortSetup();
            try {
                close();
            } catch (SQLException | RuntimeException cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            } finally {
                request.completeExceptionally(failure);
            }
        }

        private void abortSetup() {
            try {
                abort(Runnable::run);
            } catch (SQLException | RuntimeException failure) {
                MiscUtils.getLogger().warn("Report setup abort failed ({})", failure.getClass().getSimpleName());
            }
        }

        @Override public synchronized void abort(Executor executor) throws SQLException {
            if (retired || cancelled) return;
            cancelled = true;
            aborted.increment();
            if (handedOff && request.remaining() <= 0) timedOut.increment();
            // The deadline already dispatches on a virtual thread. Keep ownership until abort finishes.
            physical.abort(Runnable::run);
            abortSucceeded = true;
        }

        @Override public synchronized void close() throws SQLException {
            if (retired) return;
            if (cancelled) markDiscarded();
            boolean keep;
            try {
                keep = reusable();
                if (!keep) physical.close();
            } catch (SQLException | RuntimeException failure) {
                markDiscarded();
                terminateAfterFailedClose(failure);
                throw failure;
            }
            retire(keep ? session : null);
        }

        // Auto-commit off means that a transaction is open, whoever began it. The import guard hides
        // its own one, so ask the session itself. Once that is on again, the guard holds nothing.
        private boolean reusable() throws SQLException {
            return request.reusable && handedOff && !altered && !markedDiscarded
                    && !session.isClosed() && session.getAutoCommit();
        }

        private void markDiscarded() {
            if (!markedDiscarded) discarded.increment();
            markedDiscarded = true;
        }

        private void terminateAfterFailedClose(Exception failure) {
            if (!abortSucceeded) {
                try {
                    physical.abort(Runnable::run);
                } catch (SQLException | RuntimeException abortFailure) {
                    if (abortFailure != failure) failure.addSuppressed(abortFailure);
                    scheduleRetry();
                    return;
                }
            }
            retire(null);
        }

        private void retire(Connection kept) {
            retired = true;
            released(request, kept);
        }

        private void scheduleRetry() {
            if (retryPending) return;
            retryPending = true;
            CompletableFuture.delayedExecutor(retryDelay, TimeUnit.SECONDS, Thread::startVirtualThread)
                    .execute(this::closeQuietly);
            retryDelay = Math.min(30, retryDelay * 2);
        }

        private synchronized void closeQuietly() {
            retryPending = false;
            try {
                close();
            } catch (SQLException | RuntimeException failure) {
                MiscUtils.getLogger().warn("Report close failed ({})", failure.getClass().getSimpleName());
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
