/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.db;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.TimeUnit;

/** Owns a single abortable JDBC session from admission through the last Jasper or CSV read. */
public final class ReportSession implements AutoCloseable {
    private final Connection connection;
    private final ReportQueryDeadline deadline;

    public static ReportSession open(String configuredSeconds, int defaultSeconds) throws SQLException {
        int seconds = configuredSeconds == null ? defaultSeconds : Integer.parseInt(configuredSeconds.trim());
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

    public Connection connection() {
        return connection;
    }

    @Override public void close() throws SQLException {
        deadline.finishReport();
    }
}
