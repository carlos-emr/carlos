/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.util.Properties;
import java.util.function.Supplier;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.report.data.QueryByExampleAccessDeniedException;
import io.github.carlos_emr.carlos.report.data.QueryByExampleSqlValidator;
import io.github.carlos_emr.carlos.report.data.QueryByExampleValidationException;
import io.github.carlos_emr.carlos.report.data.ReportingAccountUnavailableException;
import io.github.carlos_emr.carlos.report.data.ReportingConnectionService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Executes Report by Template statements on the dedicated reporting account.
 *
 * @since 2026-12-04
 */
class ReportTemplateQueryService {
    @FunctionalInterface
    interface ConnectionProvider {
        Connection open(Properties properties, long deadlineNanos) throws SQLException;
    }

    @FunctionalInterface
    interface StatementValidator {
        LegacyJdbcQuery.TrustedSql validate(String sql, Properties properties) throws SQLException;
    }

    /** One report run or template configuration request. Closes the reporting connection. */
    interface Run extends AutoCloseable {
        ResultSet query(String sql, Object[] params, int maxRows, long deadlineNanos) throws SQLException;

        @Override
        void close();
    }

    private final ConnectionProvider connections;
    private final StatementValidator validator;
    private final Supplier<Properties> properties;

    ReportTemplateQueryService() {
        this(new ReportingConnectionService()::openConnection,
                QueryByExampleSqlValidator::validateTemplateStatement, CarlosProperties::getInstance);
    }

    ReportTemplateQueryService(ConnectionProvider connections, StatementValidator validator,
            Supplier<Properties> properties) {
        this.connections = connections;
        this.validator = validator;
        this.properties = properties;
    }

    Run open(int timeoutSeconds) {
        return new ReportingRun(timeoutSeconds);
    }

    /** Returns the fixed user-facing explanation for a reporting refusal. */
    static String refusalMessage(SQLException failure) {
        return switch (failure) {
            case QueryByExampleValidationException e -> "This report template was refused: " + e.getMessage()
                    + ". An administrator must correct the template.";
            case ReportingAccountUnavailableException ignored -> "Report by Template is unavailable because the "
                    + "read-only reporting database account could not be used. Contact your administrator.";
            case QueryByExampleAccessDeniedException ignored -> "This report reads data that reports may not access. "
                    + "An administrator must correct the template. If it uses *, name the columns it needs instead.";
            case SQLTransientConnectionException e when e.getErrorCode() == 1040 ->
                    "The database is busy. Try again shortly.";
            case SQLTransientConnectionException e when isConnectionLimit(e) ->
                    "Too many reports are running at the moment. Try again shortly.";
            default -> null;
        };
    }

    /** JDBC messages and stacks can include SQL text and values. Log only safe diagnostics. */
    static String diagnostic(Exception failure) {
        if (failure instanceof ReportingAccountUnavailableException unavailable) {
            return LogSafe.sanitize(unavailable.getMessage());
        }
        if (failure instanceof SQLException sqlFailure) {
            return failure.getClass().getSimpleName() + ", SQLState=" + LogSafe.sanitize(sqlFailure.getSQLState())
                    + ", errorCode=" + sqlFailure.getErrorCode();
        }
        return failure.getClass().getSimpleName();
    }

    private static boolean isConnectionLimit(SQLException e) {
        return e.getErrorCode() == 1226 || e.getErrorCode() == 1203 || e.getErrorCode() == 1040;
    }

    private final class ReportingRun implements Run {
        private final int timeoutSeconds;
        private Properties configuration;
        private Connection connection;
        private boolean closed;

        private ReportingRun(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        @Override
        public ResultSet query(String sql, Object[] params, int maxRows, long deadlineNanos) throws SQLException {
            if (closed) {
                throw new SQLException("The reporting connection has been closed");
            }
            if (deadlineNanos - System.nanoTime() <= 0) {
                throw new SQLTimeoutException("Report query deadline exceeded");
            }
            if (configuration == null) {
                configuration = properties.get();
            }
            LegacyJdbcQuery.TrustedSql trusted = validator.validate(sql, configuration);
            try {
                if (connection == null) {
                    connection = connect(deadlineNanos);
                }
                return LegacyJdbcQuery.getBoundedReportResultSet(connection, trusted, maxRows, deadlineNanos, params);
            } catch (SQLException e) {
                if (e instanceof ReportingAccountUnavailableException || e instanceof SQLTimeoutException) {
                    throw e;
                }
                if (QueryByExampleAccessDeniedException.isAccessDenied(e)) {
                    throw new QueryByExampleAccessDeniedException(e);
                }
                if (e.getErrorCode() == 1969) {
                    // MariaDB ER_STATEMENT_TIMEOUT, if the session limit fires before JDBC's timer.
                    throw new SQLTimeoutException("Report query deadline exceeded", e);
                }
                throw e;
            }
        }

        private Connection connect(long deadlineNanos) throws SQLException {
            Connection opened;
            try {
                opened = connections.open(configuration, deadlineNanos);
            } catch (SQLException e) {
                if (isConnectionLimit(e)) {
                    throw new SQLTransientConnectionException("Reporting account connection limit reached",
                            e.getSQLState(), e.getErrorCode(), e);
                }
                throw e;
            }
            try {
                LegacyJdbcQuery.configureBoundedReportConnection(opened, deadlineNanos, ready -> {
                    ready.setReadOnly(true);
                    if ("MariaDB".equals(ready.getMetaData().getDatabaseProductName())) {
                        try (PreparedStatement statement = ready.prepareStatement("SET SESSION max_statement_time = ?")) {
                            statement.setInt(1, timeoutSeconds);
                            statement.execute();
                        }
                    }
                });
                return opened;
            } catch (SQLException | RuntimeException e) {
                try {
                    opened.close();
                } catch (SQLException closeFailure) {
                    e.addSuppressed(closeFailure);
                }
                throw e;
            }
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            if (connection != null) {
                try {
                    connection.close();
                } catch (SQLException e) {
                    MiscUtils.getLogger().warn("Could not close template reporting connection ({})",
                            e.getClass().getSimpleName());
                }
            }
        }
    }
}
