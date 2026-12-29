/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.db;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.TimeUnit;

import io.github.carlos_emr.carlos.utility.ReportRun;

/**
 * Owns one abortable JDBC session from admission through the last Jasper or CSV read.
 * Publish results only after the session closes successfully.
 *
 * <p>A printout can run several queries, and a template's time limit is for each of them. The job as a
 * whole has its own limit, which includes the wait in line.</p>
 *
 * @since 2026-12-28
 */
public final class ReportSession implements AutoCloseable {
    /** The packaged proxy stops waiting for a response after 300 seconds, so a longer job is never delivered. */
    private static final int JOB_SECONDS = 300;

    private final Connection connection;
    private final ReportQueryDeadline deadline;

    /**
     * Waits in line for a session and limits the whole job to {@value #JOB_SECONDS} seconds. The caller
     * applies the limit for one query to its statements. A {@link ReportRun}, such as a batch of labels,
     * waits for its turn first.
     *
     * @param querySeconds String the seconds a template allows one query, with surrounding whitespace
     *        allowed. Null or blank means that it sets none, as in Jasper. A longer limit than the job's
     *        extends the job to it
     * @return ReportSession caller-owned session for try-with-resources
     * @throws NumberFormatException if a supplied setting is not a decimal integer
     * @throws SQLException if admission, login, session setup or the deadline fails
     */
    public static ReportSession open(String querySeconds) throws SQLException {
        int seconds = querySeconds == null || querySeconds.isBlank() ? 0 : Integer.parseInt(querySeconds.trim());
        LegacyJdbcQuery.awaitReportTurn();
        return start(ReportRun.FIRST_WAIT_SECONDS, Math.max(seconds, JOB_SECONDS));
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
