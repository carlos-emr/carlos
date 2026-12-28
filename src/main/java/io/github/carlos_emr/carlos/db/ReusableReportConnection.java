/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.db;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/**
 * Reuses a report session between the many short reads of one report. A clinical report runs each SQL
 * numerator once per patient, and a login costs far more than such a read.
 *
 * <p>A session is kept for a one second turn. The first read after that closes it and queues again, so a
 * long report shares the slots with other reports. Each read keeps its own deadline, which includes any
 * wait for a slot. A read that fails, expires or leaves rows unread aborts its session, and the next read
 * opens another. Nothing is opened before the first read.</p>
 *
 * <p>Use it from one thread and close it when the report ends. Session state left by a configured SELECT,
 * such as a user variable, can reach later reads of the same report but never another report.</p>
 *
 * @since 2026-12-28
 */
public final class ReusableReportConnection implements AutoCloseable {
    /** At most one login a second for each running report, and a waiting report soon gets its turn. */
    static final long TURN_NANOS = TimeUnit.SECONDS.toNanos(1);

    /** Opens one report session within an absolute {@link System#nanoTime()} deadline. */
    @FunctionalInterface
    interface Opener {
        Connection open(long deadlineNanos) throws SQLException;
    }

    private final Opener opener;
    private final LongSupplier nanoTime;
    private Connection idle;
    private long turnEnd;
    private boolean closed;

    /** Prepares reuse for one report without opening a session. */
    public ReusableReportConnection() {
        this(LegacyJdbcQuery::openReportConnection, System::nanoTime);
    }

    ReusableReportConnection(Opener opener, LongSupplier nanoTime) {
        this.opener = opener;
        this.nanoTime = nanoTime;
    }

    /**
     * Lends the session to one read. Closing the loan hands the session back for the next read, or
     * closes it if the read aborted it or the report has ended.
     *
     * @param deadlineNanos long absolute deadline of the read, on the {@link System#nanoTime()} clock
     * @return Connection loan that the read must close
     * @throws SQLException if a new session is needed and admission, login or the deadline fails
     */
    Connection borrow(long deadlineNanos) throws SQLException {
        Connection session = idle;
        idle = null;
        if (session != null && nanoTime.getAsLong() - turnEnd >= 0) {
            // Free the slot before queueing, or this report could wait for its own session.
            closeAfterReads(session);
            session = null;
        }
        if (session == null) {
            session = opener.open(deadlineNanos);
            turnEnd = nanoTime.getAsLong() + TURN_NANOS;
        }
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class}, new Loan(session));
    }

    /** Ends the report and frees its slot. */
    @Override public void close() {
        closed = true;
        if (idle != null) closeAfterReads(idle);
        idle = null;
    }

    private static void closeAfterReads(Connection session) {
        try {
            session.close();
        } catch (SQLException | RuntimeException failure) {
            // Every read on this session is complete and detached, so the report is still valid.
            // The gate aborts the session, and holds its slot until that succeeds.
            MiscUtils.getLogger().warn("Could not close reused report session ({})", failure.getClass().getSimpleName());
        }
    }

    /** One read's use of the session. An abort marks it unfit for the next read. */
    private final class Loan implements InvocationHandler {
        private final Connection session;
        private final AtomicBoolean returned = new AtomicBoolean();
        private volatile boolean aborted;

        Loan(Connection session) {
            this.session = session;
        }

        @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("close".equals(method.getName())) {
                if (returned.compareAndSet(false, true)) giveBack();
                return null;
            }
            if ("abort".equals(method.getName())) aborted = true;
            try {
                return method.invoke(session, args);
            } catch (InvocationTargetException failure) {
                throw failure.getCause();
            }
        }

        private void giveBack() throws SQLException {
            // After an abort the deadline closes the loan on its own thread, which must not touch idle.
            // Overlapping reads use a session each, and only the first one returned is kept.
            if (aborted || closed || idle != null) {
                session.close();
            } else {
                idle = session;
            }
        }
    }
}
