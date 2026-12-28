/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.db;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.TimeUnit;

/**
 * Owns one abortable JDBC session from admission through the last Jasper or CSV read.
 * Publish results only after the session closes successfully.
 *
 * <p>A printout can run several queries, and a template's time limit is for each of them. The job as a
 * whole has its own limit, {@link #MAX_SECONDS}, which includes the wait for a session.</p>
 *
 * @since 2026-12-28
 */
public final class ReportSession implements AutoCloseable {
    /** The packaged proxy stops waiting for a response after 300 seconds, so a longer job is never delivered. */
    public static final int MAX_SECONDS = 300;
    /** A job still in line by then is told that the server is busy, well before the proxy gives up on it. */
    private static final int MAX_WAIT_SECONDS = 60;

    private final Connection connection;
    private final ReportQueryDeadline deadline;

    /**
     * Waits for a session, no longer than one query may run, and starts the job's own time limit
     * before that wait. The caller applies the query limit to its statements.
     *
     * @param querySeconds String the seconds a template allows one query, with surrounding whitespace
     *        allowed; null when it sets none. Zero or less turns off only the limit on the query. A
     *        template that allows one query more than {@link #MAX_SECONDS} gets that long for the job
     * @param defaultSeconds int positive seconds for one query when the template sets no limit
     * @return ReportSession caller-owned session for try-with-resources
     * @throws NumberFormatException if a supplied setting is not a decimal integer
     * @throws SQLException if admission, login, session setup or the deadline fails
     */
    public static ReportSession open(String querySeconds, int defaultSeconds) throws SQLException {
        int seconds = querySeconds == null ? defaultSeconds : Integer.parseInt(querySeconds.trim());
        if (seconds <= 0) seconds = defaultSeconds;
        return start(Math.min(seconds, MAX_WAIT_SECONDS), Math.max(seconds, MAX_SECONDS));
    }

    static ReportSession start(int waitSeconds, int jobSeconds) throws SQLException {
        long now = System.nanoTime();
        long end = now + TimeUnit.SECONDS.toNanos(jobSeconds);
        Connection connection = LegacyJdbcQuery.openReportConnection(now + TimeUnit.SECONDS.toNanos(waitSeconds));
        try {
            return new ReportSession(connection, end);
        } catch (SQLException | RuntimeException | Error failure) {
            try (connection) {
                throw failure;
            }
        }
    }

    private ReportSession(Connection connection, long end) throws SQLException {
        this.connection = connection;
        deadline = new ReportQueryDeadline(connection, end);
    }

    /**
     * Provides access for the lifetime of this session. Close the session after use.
     *
     * @return Connection borrowed JDBC handle owned by this session
     */
    public Connection connection() {
        return connection;
    }

    /**
     * Finishes the report. An expired job can defer physical cleanup until abort completes.
     *
     * @throws java.sql.SQLTimeoutException if the deadline passes before close completes
     * @throws SQLException if synchronous session cleanup fails
     */
    @Override public void close() throws SQLException {
        deadline.finishReport();
    }
}
