/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * One report made of several queries, such as a clinical report that queries every patient.
 *
 * <p>Each query still opens, bounds and closes its own connection through
 * {@link CarlosDataSource#openReportConnection}. Within a run, that close keeps the database session for the
 * next query, so the report logs in once instead of once per query. A query that fails or outlives its
 * deadline is aborted as before, and its session is never used again.</p>
 *
 * <p>Sharing stays fair. A run that has held its session for a second gives it up when another report is
 * waiting, and queues again behind that report. Once its first query has been admitted, a run is not refused
 * for a full queue. Waiting for its turn never uses up a query's time limit.</p>
 *
 * <p>The calling thread runs every query. Queries started on another thread are not part of the run.</p>
 *
 * @since 2026-12-29
 */
public final class ReportRun {
    private static final ScopedValue<ReportRun> CURRENT = ScopedValue.newInstance();
    private static final long TURN_NANOS = TimeUnit.SECONDS.toNanos(1);
    /** A new report that is still in line by then is told that the server is busy. */
    public static final int FIRST_WAIT_SECONDS = 60;
    /** The packaged proxy stops waiting for a response after 300 seconds. */
    private static final int LONGEST_WAIT_SECONDS = 300;

    private final long turnNanos;
    /** Set once the run has had a session. Only the report's own thread uses it. */
    private CarlosDataSource source;
    // A cancelled query returns its session from another thread, so these three are guarded by this.
    private ReportConnectionGate.Lease session;
    private boolean lent;
    private boolean finished;

    private ReportRun(long turnNanos) {
        this.turnNanos = turnNanos;
    }

    /**
     * Runs a report's queries on one session, closed before this returns. A run inside another run is part of it.
     *
     * @param report ScopedValue.CallableOp the queries, and only the work that has to happen between them
     * @return T the report's own result
     * @throws X whatever the report throws
     * @throws SQLException if the session cannot be closed
     */
    public static <T, X extends Throwable> T call(ScopedValue.CallableOp<T, X> report) throws X, SQLException {
        return CURRENT.isBound() ? report.call() : call(TURN_NANOS, report);
    }

    static <T, X extends Throwable> T call(long turnNanos, ScopedValue.CallableOp<T, X> report)
            throws X, SQLException {
        var run = new ReportRun(turnNanos);
        try (Finish _ = run::finish) {
            return ScopedValue.where(CURRENT, run).call(report);
        }
    }

    @FunctionalInterface
    private interface Finish extends AutoCloseable {
        @Override void close() throws SQLException;
    }

    /**
     * Gives up the session until the next query needs one. Call this before long work that may not query at all.
     *
     * @throws SQLException if the session cannot be closed
     */
    public static void release() throws SQLException {
        if (CURRENT.isBound()) CURRENT.get().closeIdleSession();
    }

    /** Makes sure the current run holds a session for its next query, waiting in line if it has to. */
    static void awaitTurn(CarlosDataSource from) throws SQLException {
        if (CURRENT.isBound()) CURRENT.get().takeTurn(from);
    }

    /** Lends the current run's session, or opens one that belongs to the caller alone. */
    static Connection connect(CarlosDataSource from, long deadline) throws SQLException {
        return CURRENT.isBound() ? CURRENT.get().lend(from, deadline) : from.reportGate().open(deadline);
    }

    private Connection lend(CarlosDataSource from, long deadline) throws SQLException {
        var gate = from.reportGate();
        boolean started = source == from;
        if (needsItsOwnSession(from)) return gate.open(deadline, started);
        var idle = takeIdleSession();
        if (idle == null) {
            idle = gate.open(deadline, started);
            source = from;
        }
        idle.renew(deadline);
        return lendOut(idle);
    }

    private void takeTurn(CarlosDataSource from) throws SQLException {
        if (needsItsOwnSession(from)) return;
        var gate = from.reportGate();
        var idle = takeIdleSession();
        if (idle != null && idle.heldNanos() >= turnNanos && gate.metrics().waiting() > 0) {
            idle.close();
            idle = null;
        }
        if (idle == null) {
            boolean started = source != null;
            int wait = started ? LONGEST_WAIT_SECONDS : FIRST_WAIT_SECONDS;
            idle = gate.open(System.nanoTime() + TimeUnit.SECONDS.toNanos(wait), started);
            source = from;
        }
        keep(idle);
    }

    /** The run has one session. A query inside another query, or on another database, cannot use it. */
    private boolean needsItsOwnSession(CarlosDataSource from) {
        return isLent() || (source != null && source != from);
    }

    private synchronized boolean isLent() {
        return lent;
    }

    private synchronized Loan lendOut(ReportConnectionGate.Lease idle) {
        lent = true;
        return new Loan(idle);
    }

    private synchronized ReportConnectionGate.Lease takeIdleSession() {
        var idle = session;
        session = null;
        return idle;
    }

    private synchronized void keep(ReportConnectionGate.Lease idle) {
        session = idle;
    }

    private void closeIdleSession() throws SQLException {
        var idle = takeIdleSession();
        if (idle != null) idle.close();
    }

    private void finish() throws SQLException {
        synchronized (this) {
            finished = true;
        }
        closeIdleSession();
    }

    /** Keeps a returned session for the next query, unless its query was aborted or the report has ended. */
    private synchronized boolean takeBack(ReportConnectionGate.Lease returned, boolean aborted) {
        lent = false;
        if (aborted || finished) return false;
        session = returned;
        return true;
    }

    private enum LoanState { OPEN, ABORTED, CLOSED }

    /** One query's connection. Closing it returns the session to the run. */
    private final class Loan extends ForwardingConnection {
        private final ReportConnectionGate.Lease lease;
        private final AtomicReference<LoanState> state = new AtomicReference<>(LoanState.OPEN);

        private Loan(ReportConnectionGate.Lease lease) {
            this.lease = lease;
        }

        /** A closed handle must not reach a session that another query may be using by now. */
        @Override Connection connection() {
            return state.get() == LoanState.CLOSED ? CarlosDataSource.TrackingJdbcConnection.RETIRED : lease;
        }

        @Override public void abort(Executor executor) throws SQLException {
            if (state.compareAndSet(LoanState.OPEN, LoanState.ABORTED)) lease.abort(executor);
        }

        @Override public void close() throws SQLException {
            var last = state.getAndSet(LoanState.CLOSED);
            if (last != LoanState.CLOSED && !takeBack(lease, last == LoanState.ABORTED)) lease.close();
        }
    }
}
