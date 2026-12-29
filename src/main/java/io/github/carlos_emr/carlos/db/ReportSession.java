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
 * @since 2026-12-28
 */
public final class ReportSession implements AutoCloseable {
    private final Connection connection;
    private final ReportQueryDeadline deadline;

    /**
     * Begins the report deadline before waiting for a slot. A nonpositive template setting
     * can disable its statement timeout, but the outer deadline still uses the default.
     * A {@link ReportRun} already under way, such as a batch of labels, waits for its turn first.
     *
     * @param configuredSeconds String optional integer seconds, with surrounding whitespace allowed
     * @param defaultSeconds int positive budget when the setting is absent or nonpositive
     * @return ReportSession caller-owned session for try-with-resources
     * @throws NumberFormatException if a supplied setting is not a decimal integer
     * @throws SQLException if admission, login, session setup or the deadline fails
     */
    public static ReportSession open(String configuredSeconds, int defaultSeconds) throws SQLException {
        int seconds = configuredSeconds == null ? defaultSeconds : Integer.parseInt(configuredSeconds.trim());
        ReportRun.awaitTurn();
        // A template may disable its own statement timeout. The outer job remains bounded.
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds > 0 ? seconds : defaultSeconds);
        Connection connection = LegacyJdbcQuery.openReportConnection(end);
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
