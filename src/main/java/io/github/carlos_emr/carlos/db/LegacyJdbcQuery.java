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

package io.github.carlos_emr.carlos.db;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

import javax.sql.DataSource;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.datasource.DataSourceUtils;

import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Spring-managed JDBC boundary for legacy callers that still consume open
 * {@link ResultSet} instances.
 *
 * <p>This class exists as a transition layer for legacy screens whose public
 * APIs expose {@code ResultSet}. New code should use typed DAOs/services instead
 * of returning JDBC cursors.</p>
 */
public final class LegacyJdbcQuery {
    private static final Pattern FILE_ACCESS_CLAUSE = Pattern.compile(
            "\\binto\\s+(?:outfile|dumpfile)\\b|\\bload_file\\b|\\bload\\s+data\\b");
    /** User variables and named locks outlive the statement that sets them. */
    private static final Pattern SESSION_STATE = Pattern.compile("@|get_lock", Pattern.CASE_INSENSITIVE);
    private static final int MAX_THREAD_RESOURCES_BEFORE_WARNING = 10;
    private static final int MAX_THREAD_RESOURCES_BEFORE_EXCEPTION = 50;
    private static final ThreadLocal<Deque<AutoCloseable>> THREAD_RESOURCES = new ThreadLocal<>();

    private LegacyJdbcQuery() {
    }

    /** Resolves a validated report's projection using its execution connection. */
    @FunctionalInterface
    public interface ReportProjection {
        TrustedSql resolve(Connection connection) throws SQLException;
    }

    /**
     * SQL text that has passed the legacy report-query validation boundary.
     * Dynamic report code must construct one of these before reaching JDBC.
     */
    public static final class TrustedSql {
        private final String sql;
        private final ReportProjection projection;

        private TrustedSql(String sql, ReportProjection projection) {
            this.sql = sql;
            this.projection = projection;
        }

        /** Offline validation text. Use forReport on the reporting connection before execution. */
        public String sql() {
            return sql;
        }

        /** A live projection must itself pass SELECT validation before JDBC can use it. */
        public TrustedSql withReportProjection(ReportProjection projection) {
            return new TrustedSql(sql, Objects.requireNonNull(projection));
        }

        public TrustedSql forReport(Connection connection) throws SQLException {
            return projection == null ? this : projection.resolve(Objects.requireNonNull(connection));
        }
    }

    /**
     * Owns the live {@link ResultSet} returned by legacy CAISI query paths.
     *
     * <p>The contained result set is mutable, cursor-based, and not thread-safe.
     * Callers must close this wrapper, preferably with try-with-resources; closing
     * it closes the result set and releases the statement/connection resources
     * registered for the legacy query.</p>
     *
     * @param resultSet result set cursor returned by the CAISI query
     */
    public record CaisiResult(ResultSet resultSet) implements AutoCloseable {
        public CaisiResult {
            Objects.requireNonNull(resultSet, "resultSet");
        }

        @Override
        public void close() throws SQLException {
            resultSet.close();
        }
    }

    public interface LegacyJdbcParameter {
        Object jdbcValue();
    }

    public static TrustedSql trustedSelectSql(String sql) throws SQLException {
        validateSafeSelectQuery(sql);
        return new TrustedSql(sql, null);
    }

    public static TrustedSql trustedReportSelectSql(String sql) throws SQLException {
        validateReportSelectQuery(sql);
        return new TrustedSql(sql, null);
    }

    /**
     * A report template SELECT that a SQL parser has already read as one SELECT statement whose
     * WITH clause, if it has one, defines SELECT queries only ({@code QueryByExampleSqlValidator}
     * reads it so before calling this). Such a statement may begin with {@code WITH}; every other
     * check of {@link #validateReportSelectQuery} still applies. The text checks alone never accept
     * {@code WITH}: on MySQL 8 a WITH clause can begin an UPDATE or a DELETE too, which only the
     * parser tells apart, so every other caller keeps {@link #trustedReportSelectSql}.
     *
     * @param sql a statement the caller has parsed and checked as one SELECT
     * @return the statement, marked trusted
     * @throws SQLException when the statement fails a report SELECT check
     */
    public static TrustedSql trustedParsedReportSelectSql(String sql) throws SQLException {
        checkReportSelectQuery(sql, true);
        return new TrustedSql(sql, null);
    }

    public static ResultSet getPreparedResultSet(String sql, Object... params) throws SQLException {
        return getPreparedResultSet(sql, false, params);
    }

    public static ResultSet getPreparedResultSet(ParameterizedSql sql) throws SQLException {
        return getPreparedResultSet(trustedReportSelectSql(sql.getSql()), false, sql.getParamsArray());
    }

    /**
     * Streams a validated legacy report using an exact JDBC row ceiling and absolute deadline.
     * Unlike {@link ParameterizedSql}, this path preserves quoted question marks in legacy SQL.
     * Callers requesting a complete result include one overflow sentinel in {@code maxRows};
     * first-row and metadata reads need no sentinel.
     *
     * <p>Admission and physical login consume the same deadline as streaming.
     * Once acquired, the dedicated report connection is interrupted at the
     * deadline, including during statement setup and result consumption.</p>
     *
     * @param sql validated report SELECT
     * @param maxRows positive JDBC row ceiling, including any caller-required overflow sentinel
     * @param deadlineNanos absolute deadline from {@link System#nanoTime()}
     * @param params JDBC-bound query values
     * @return owned cursor that releases its statement and managed connection when closed
     * @throws SQLException if acquisition, setup, execution or the deadline fails
     */
    public static ResultSet getBoundedReportResultSet(TrustedSql sql, int maxRows, long deadlineNanos,
            Object... params) throws SQLException {
        return getBoundedReportResultSet(sql, maxRows, deadlineNanos, System::nanoTime, params);
    }

    static ResultSet getBoundedReportResultSet(TrustedSql sql, int maxRows, long deadlineNanos,
            LongSupplier nanoTime, Object... params) throws SQLException {
        checkReportBounds(maxRows, deadlineNanos, nanoTime);
        var source = isolatedReportSource();
        // One clinical report runs a short query per patient, so consecutive queries may share a
        // session. SQL that can leave something behind for the next one still gets its own.
        boolean ownSession = sql.projection != null || SESSION_STATE.matcher(sql.sql()).find();
        Connection connection = ownSession
                ? source.openReportConnection(deadlineNanos) : source.openReportQueryConnection(deadlineNanos);
        return openBoundedReportCursor(connection, true, sql, maxRows, deadlineNanos, nanoTime, params);
    }

    /**
     * Acquires a dedicated, new application-account session for a report. A clinical transaction
     * or a connection bound to the current thread precludes isolated report work.
     *
     * @param deadlineNanos long absolute deadline on the {@link System#nanoTime()} clock
     * @return Connection caller-owned session to close after the last report operation
     * @throws SQLException if isolation is unavailable, admission fails or the deadline expires
     */
    public static Connection openReportConnection(long deadlineNanos) throws SQLException {
        return isolatedReportSource().openReportConnection(deadlineNanos);
    }

    private static CarlosDataSource isolatedReportSource() throws SQLException {
        var source = dataSource();
        if (!(source instanceof CarlosDataSource clinical)) {
            throw new SQLException("Isolated report connections unavailable");
        }
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                || org.springframework.transaction.support.TransactionSynchronizationManager.hasResource(source)) {
            throw new SQLException("Report cannot run inside a clinical transaction");
        }
        return clinical;
    }

    /**
     * Streams a bounded report on a caller-owned connection. Closing the result closes its statement.
     * The caller closes the connection, which may be aborted if the absolute deadline expires.
     */
    public static ResultSet getBoundedReportResultSet(Connection connection, TrustedSql sql, int maxRows,
            long deadlineNanos, Object... params) throws SQLException {
        checkReportBounds(maxRows, deadlineNanos, System::nanoTime);
        return openBoundedReportCursor(connection, false, sql, maxRows, deadlineNanos, System::nanoTime, params);
    }

    private static void checkReportBounds(int maxRows, long deadlineNanos, LongSupplier nanoTime)
            throws SQLTimeoutException {
        if (maxRows < 1) {
            throw new IllegalArgumentException("Report row limit must be positive");
        }
        if (deadlineNanos - nanoTime.getAsLong() <= 0) {
            throw new SQLTimeoutException("Report query deadline exceeded");
        }
    }

    private static void closeFailedReport(PreparedStatement statement, Connection ownedConnection) {
        try (ownedConnection) {
            closeStatement(statement);
        } catch (SQLException | RuntimeException failure) {
            MiscUtils.getLogger().warn("Failed report cleanup ({})", failure.getClass().getSimpleName());
        }
    }

    private static ResultSet openBoundedReportCursor(Connection connection, boolean owned,
            TrustedSql sql, int maxRows, long deadlineNanos, LongSupplier nanoTime, Object... params)
            throws SQLException {
        PreparedStatement ps = null;
        ReportQueryDeadline deadline = null;
        try {
            if (deadlineNanos - nanoTime.getAsLong() <= 0) {
                throw new SQLTimeoutException("Report query deadline exceeded");
            }
            deadline = new ReportQueryDeadline(connection, deadlineNanos);
            ps = prepareStreamingReportStatement(connection, sql.forReport(connection));
            ps.setMaxRows(maxRows);
            // MySQL Connector/J uses a negative streaming sentinel. MariaDB Connector/J
            // streams with a positive fetch size, including on native connections.
            ps.setFetchSize(switch (connection.getMetaData().getDatabaseProductName()) {
                case "MySQL" -> Integer.MIN_VALUE;
                case "MariaDB" -> 1;
                case null, default -> Math.min(100, maxRows);
            });
            bindParams(ps, params);
            long remainingNanos = deadlineNanos - nanoTime.getAsLong();
            if (remainingNanos <= 0) {
                throw new SQLTimeoutException("Report query deadline exceeded");
            }
            // JDBC uses integer seconds; only this fallback rounds up. The timer
            // retains the original absolute deadline, including acquisition/setup.
            ps.setQueryTimeout(Math.clamp(
                    (remainingNanos + TimeUnit.SECONDS.toNanos(1) - 1) / TimeUnit.SECONDS.toNanos(1),
                    1, Integer.MAX_VALUE));
            ResultSet rs = ps.executeQuery(); // NOSONAR javasecurity:S3649 -- validated, parameterized report boundary
            ResultSet ownedResult = owned ? StatementClosingResultSet.wrapReport(rs, ps, connection)
                    : StatementClosingResultSet.wrap(rs, ps);
            return registerThreadResource(ReportQueryDeadline.wrap(ownedResult, deadline));
        } catch (SQLException | RuntimeException | Error e) {
            PreparedStatement failedStatement = ps;
            Runnable cleanup = () -> closeFailedReport(failedStatement, owned ? connection : null);
            if (deadline == null) {
                cleanup.run();
            } else {
                deadline.discard(cleanup);
            }
            if (deadline != null && deadline.isExpired() && e instanceof SQLException) {
                throw new SQLTimeoutException("Report query deadline exceeded", e);
            }
            throw e;
        }
    }

    /** Configures an open reporting connection under its request deadline. */
    @FunctionalInterface
    public interface ReportConnectionSetup {
        /**
         * Applies settings to the caller-owned reporting connection.
         *
         * @param connection the open reporting connection
         * @throws SQLException if the settings cannot be applied
         */
        void configure(Connection connection) throws SQLException;
    }

    /** Interrupts reporting connection setup at the same absolute deadline as its statements. */
    public static void configureBoundedReportConnection(Connection connection, long deadlineNanos,
            ReportConnectionSetup setup) throws SQLException {
        try (var deadline = new ReportQueryDeadline(connection, deadlineNanos)) {
            try {
                setup.configure(connection);
            } catch (SQLException e) {
                if (deadline.isExpired() || deadlineNanos - System.nanoTime() <= 0) {
                    throw new SQLTimeoutException("Report query deadline exceeded", e);
                }
                throw e;
            }
            if (deadline.isExpired() || deadlineNanos - System.nanoTime() <= 0) {
                throw new SQLTimeoutException("Report query deadline exceeded");
            }
        }
    }

    @SuppressFBWarnings(
            value = {"SQL_INJECTION_JDBC", "SQL_PREPARED_STATEMENT_GENERATED_FROM_NONCONSTANT_STRING"},
            justification = "Only TrustedSql created by structural SELECT validation reaches this preparation sink")
    private static PreparedStatement prepareStreamingReportStatement(Connection connection, TrustedSql sql)
            throws SQLException {
        // codeql[java/sql-injection] -- TrustedSql is constructed only after SELECT validation; values are bound by the caller.
        return connection.prepareStatement(sql.sql(), ResultSet.TYPE_FORWARD_ONLY,
                ResultSet.CONCUR_READ_ONLY); // nosemgrep: java.lang.security.audit.formatted-sql-string-deepsemgrep.formatted-sql-string-deepsemgrep -- validated TrustedSql boundary
    }

    public static ResultSet getPreparedResultSet(TrustedSql sql, Object... params) throws SQLException {
        return getPreparedResultSet(sql, false, params);
    }

    /**
     * Obtains a Spring-managed JDBC connection for legacy APIs that require a
     * {@link Connection} parameter.
     *
     * <p>The returned object is a proxy around a connection obtained through
     * {@link DataSourceUtils}, so it participates in Spring transaction
     * synchronization. Calling {@link Connection#close()} on the proxy releases
     * it through {@link DataSourceUtils}; callers should always use
     * try-with-resources.</p>
     *
     * @return a connection participating in Spring transaction synchronization
     * @throws SQLException if a Spring-managed JDBC connection cannot be acquired
     */
    public static Connection getConnection() throws SQLException {
        DataSource dataSource = dataSource();
        Connection connection = getRequiredConnection(dataSource);
        try {
            return registerThreadResource(releasingConnection(connection, dataSource));
        } catch (RuntimeException e) {
            DataSourceUtils.releaseConnection(connection, dataSource);
            throw e;
        }
    }

    /**
     * Executes caller-owned legacy SQL with JDBC-bound values.
     *
     * <p>This overload intentionally does not validate the SQL text because it is
     * used by migrated legacy call sites where the SQL shape is assembled from
     * server-owned constants or separately allowlisted identifiers. New dynamic
     * SQL boundaries should prefer {@link #trustedSelectSql(String)} or
     * {@link #trustedReportSelectSql(String)} and then call the
     * {@link TrustedSql} overload.</p>
     */
    public static ResultSet getPreparedResultSet(String sql, boolean updatable, Object... params) throws SQLException { // nosemgrep: formatted-sql-string -- legacy SQL shape is owned by callers; values are bound below
        return getPreparedResultSetLegacyRaw(sql, updatable, params);
    }

    public static ResultSet getPreparedResultSet(TrustedSql sql, boolean updatable, Object... params) throws SQLException {
        return getPreparedResultSetValidated(sql, updatable, params);
    }

    /**
     * Bounded streaming compatibility path for server-configured reports.
     * Callers must close the result, detect the extra sentinel row, and enforce their output budget.
     * This retains the managed legacy datasource; Query by Example uses its separate reporting account.
     */
    public static ResultSet getBoundedReportResultSet(TrustedSql sql, int maximumRows, int timeoutSeconds,
            Object... params) throws SQLException {
        if (maximumRows < 1 || maximumRows == Integer.MAX_VALUE || timeoutSeconds < 1) {
            throw new IllegalArgumentException("Invalid report query budget");
        }
        long deadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
        return getBoundedReportResultSet(sql, maximumRows + 1, deadlineNanos, params);
    }

    private static ResultSet getPreparedResultSetValidated(TrustedSql sql, boolean updatable, Object... params) throws SQLException {
        DataSource dataSource = dataSource();
        Connection connection = getRequiredConnection(dataSource);
        PreparedStatement ps = null;
        try {
            // codeql[java/sql-injection] -- TrustedSql is constructed only after legacy SELECT validation; values are bound below.
            ps = connection.prepareStatement(sql.forReport(connection).sql(), ResultSet.TYPE_SCROLL_SENSITIVE, // nosemgrep: java.lang.security.audit.formatted-sql-string-deepsemgrep.formatted-sql-string-deepsemgrep -- TrustedSql is constructed only after legacy SELECT validation; values are bound below
                    updatable ? ResultSet.CONCUR_UPDATABLE : ResultSet.CONCUR_READ_ONLY);
            bindParams(ps, params);
            ResultSet rs = ps.executeQuery(); // NOSONAR javasecurity:S3649 -- parameterized query boundary
            return registerThreadResource(StatementClosingResultSet.wrap(rs, ps, connection, dataSource));
        } catch (SQLException | RuntimeException e) {
            closeStatement(ps);
            DataSourceUtils.releaseConnection(connection, dataSource);
            throw e;
        }
    }

    private static ResultSet getPreparedResultSetLegacyRaw(String sql, boolean updatable, Object... params) throws SQLException {
        DataSource dataSource = dataSource();
        Connection connection = getRequiredConnection(dataSource);
        PreparedStatement ps = null;
        try {
            // codeql[java/sql-injection] -- Raw legacy overload is restricted to caller-owned SQL shape; request-driven SQL uses TrustedSql or ParameterizedSql.
            ps = connection.prepareStatement(sql, ResultSet.TYPE_SCROLL_SENSITIVE, // nosemgrep: java.lang.security.audit.formatted-sql-string-deepsemgrep.formatted-sql-string-deepsemgrep -- raw legacy overload is restricted to caller-owned SQL shape; values are bound below
                    updatable ? ResultSet.CONCUR_UPDATABLE : ResultSet.CONCUR_READ_ONLY);
            bindParams(ps, params);
            ResultSet rs = ps.executeQuery(); // NOSONAR javasecurity:S3649 -- parameterized query boundary
            return registerThreadResource(StatementClosingResultSet.wrap(rs, ps, connection, dataSource));
        } catch (SQLException | RuntimeException e) {
            closeStatement(ps);
            DataSourceUtils.releaseConnection(connection, dataSource);
            throw e;
        }
    }

    public static void procExecute(String procName, String[] params) throws SQLException {
        validateProcName(procName);
        StringBuilder sql = new StringBuilder("{call ").append(procName).append('(');
        if (params != null && params.length > 0) {
            StringBuilder prms = new StringBuilder();
            for (int i = 0; i < params.length; i++) {
                prms.append("?,");
            }
            sql.append(prms.substring(0, prms.length() - 1));
        }
        sql.append(")}");

        DataSource dataSource = dataSource();
        Connection connection = getRequiredConnection(dataSource);
        AutoCloseable connectionResource;
        try {
            connectionResource = registerThreadResource(
                    () -> DataSourceUtils.releaseConnection(connection, dataSource));
        } catch (RuntimeException e) {
            DataSourceUtils.releaseConnection(connection, dataSource);
            throw e;
        }
        try (CallableStatement stmt = connection.prepareCall(sql.toString())) {
            if (params != null) {
                for (int i = 0; i < params.length; i++) {
                    stmt.setString(i + 1, params[i]);
                }
            }
            stmt.execute();
        } finally {
            try {
                DataSourceUtils.releaseConnection(connection, dataSource);
            } finally {
                unregisterThreadResource(connectionResource);
            }
        }
    }

    public static ResultSet queryResults(String preparedSQL, String[] params, int[] intParams) throws SQLException {
        Object[] allParams = new Object[params.length + intParams.length];
        System.arraycopy(params, 0, allParams, 0, params.length);
        for (int i = 0; i < intParams.length; i++) {
            allParams[params.length + i] = intParams[i];
        }
        return getPreparedResultSet(preparedSQL, allParams);
    }

    public static ResultSet queryResults(String preparedSQL, int param) throws SQLException {
        return getPreparedResultSet(preparedSQL, param);
    }

    public static ResultSet queryResults(String preparedSQL, int[] params) throws SQLException {
        Object[] allParams = new Object[params.length];
        for (int i = 0; i < params.length; i++) {
            allParams[i] = params[i];
        }
        return getPreparedResultSet(preparedSQL, allParams);
    }

    public static ResultSet queryResults(String preparedSQL, String param) throws SQLException {
        return getPreparedResultSet(preparedSQL, param);
    }

    public static ResultSet queryResults(String preparedSQL, String[] params) throws SQLException {
        return getPreparedResultSet(preparedSQL, (Object[]) params);
    }

    public static ResultSet queryResults(String preparedSQL, LegacyJdbcParameter[] params) throws SQLException {
        return getPreparedResultSet(preparedSQL, toObjects(params));
    }

    public static ResultSet queryResults(String preparedSQL) throws SQLException {
        String sqlState = preparedSQL == null ? "null" : "provided";
        throw new SQLException("Direct SQL execution is disabled for " + sqlState
                + " SQL; use parameterized query overloads.");
    }

    public static ResultSet queryResultsPaged(String preparedSQL, String param, int offset) throws SQLException {
        return advance(queryResults(preparedSQL, param), offset);
    }

    public static ResultSet queryResultsPaged(String preparedSQL, String[] params, int offset) throws SQLException {
        return advance(queryResults(preparedSQL, params), offset);
    }

    public static ResultSet queryResultsPaged(String preparedSQL, LegacyJdbcParameter[] params, int offset) throws SQLException {
        return advance(queryResults(preparedSQL, params), offset);
    }

    public static CaisiResult queryResultsCaisi(String preparedSQL, int param) throws SQLException {
        return queryResultsCaisi(preparedSQL, new Object[] { param });
    }

    public static CaisiResult queryResultsCaisi(String preparedSQL, String param) throws SQLException {
        return queryResultsCaisi(preparedSQL, new Object[] { param });
    }

    public static CaisiResult queryResultsCaisi(String preparedSQL, String[] params) throws SQLException {
        return queryResultsCaisi(preparedSQL, (Object[]) params);
    }

    /**
     * Strict SELECT validator for generic legacy SQL boundaries. It rejects
     * UNION, stacked statements, comments, DML/DDL/control keywords, and file
     * access functions because these call sites do not have a report-template
     * review process.
     */
    public static void validateSafeSelectQuery(String sql) throws SQLException {
        if (sql == null || sql.trim().isEmpty()) {
            throw new SQLException("SQL query must not be empty");
        }

        String normalized = sql.trim().toLowerCase(Locale.ROOT);
        if (!startsWithSqlWord(normalized, "select")) {
            throw new SQLException("Only SELECT statements are allowed");
        }

        if (containsUnsafeSqlControlToken(sql)) {
            throw new SQLException("Unsafe SQL detected: comment or statement separator");
        }

        // Defense-in-depth for obvious legacy admin-query tautologies only; JDBC
        // parameter binding and the structural checks above remain the primary SQLi controls.
        if (normalized.contains("' or '") || normalized.contains("\" or \"") || normalized.contains(" or 1=1")) {
            throw new SQLException("Potential SQL injection pattern detected");
        }

        String normalizedSqlSyntax = stripQuotedSqlSections(sql).toLowerCase(Locale.ROOT);
        if (containsSqlWord(normalizedSqlSyntax, "union")) {
            throw new SQLException("Unsafe SQL detected: UNION not permitted");
        }

        String[] blockedWords = {"insert", "update", "delete", "drop", "alter", "create", "truncate",
                "grant", "revoke", "exec", "execute", "call", "merge", "commit", "rollback"};
        for (String word : blockedWords) {
            if (containsSqlWord(normalizedSqlSyntax, word)) {
                throw new SQLException("Unsafe SQL detected: prohibited keyword");
            }
        }

        if (containsFileAccessClause(normalizedSqlSyntax)) {
            throw new SQLException("Unsafe SQL detected: prohibited keyword");
        }
    }

    /**
     * SELECT validator for curated report-template SQL. It still rejects stacked
     * statements, comments, and file access phrases, but intentionally allows
     * UNION because existing report templates use UNION for legitimate reporting
     * queries and are handled at the report-template boundary.
     */
    public static void validateReportSelectQuery(String sql) throws SQLException {
        checkReportSelectQuery(sql, false);
    }

    /**
     * The report SELECT checks; with {@code parsedWithClause}, the statement may begin with
     * {@code WITH} (see {@link #trustedParsedReportSelectSql}).
     */
    private static void checkReportSelectQuery(String sql, boolean parsedWithClause) throws SQLException {
        if (sql == null || sql.trim().isEmpty()) {
            throw new SQLException("SQL query must not be empty");
        }

        String normalized = sql.trim().toLowerCase(Locale.ROOT);
        if (!startsWithSqlWord(normalized, "select") && !(parsedWithClause && startsWithSqlWord(normalized, "with"))) {
            throw new SQLException("Only SELECT statements are allowed");
        }

        if (containsUnsafeSqlControlToken(sql)) {
            throw new SQLException("Unsafe SQL detected: comment or statement separator");
        }

        // Quoted literals are data ("SELECT 'load_file' AS label" reads no file), as in the
        // generic validator; the control-token scan above already refused anything ambiguous.
        if (containsFileAccessClause(stripQuotedSqlSections(sql).toLowerCase(Locale.ROOT))) {
            throw new SQLException("Unsafe SQL detected: prohibited keyword");
        }
    }

    /**
     * File reads and writes the SELECT validators refuse. MariaDB accepts any whitespace
     * between the words of {@code INTO OUTFILE}, {@code INTO DUMPFILE} and {@code LOAD DATA}
     * (a newline or a tab as readily as one space), so they are matched as tokens separated by
     * whitespace, not as literal single-spaced phrases. Comments, the other separator MariaDB
     * accepts there, are refused before this runs.
     *
     * @param lowerCaseSql SQL already folded to lower case
     */
    private static boolean containsFileAccessClause(String lowerCaseSql) {
        return FILE_ACCESS_CLAUSE.matcher(lowerCaseSql).find();
    }

    private static Object[] toObjects(LegacyJdbcParameter[] params) {
        Object[] values = new Object[params.length];
        for (int i = 0; i < params.length; i++) {
            values[i] = params[i] == null ? null : params[i].jdbcValue();
        }
        return values;
    }

    /**
     * Detects statement separators and SQL comments outside quoted literals.
     *
     * <p>A single trailing semicolon is allowed for legacy eForm/report templates
     * because the bundled AP SQL historically included it. Semicolons inside
     * quoted literals, such as {@code GROUP_CONCAT(... SEPARATOR ';')}, are data
     * and are not treated as stacked statements.</p>
     *
     * <p>A backslash escape is unsafe only where it could escape the literal's
     * closing quote, because only then does the literal end in a different place
     * under {@code NO_BACKSLASH_ESCAPES}. Escapes such as {@code '\n'} are data.</p>
     */
    public static boolean containsUnsafeSqlControlToken(String sql) {
        if (sql == null) {
            return false;
        }
        return new SqlControlTokenScanner(sql).containsUnsafeControlToken();
    }

    private static final class SqlControlTokenScanner {
        private final String sql;
        private int position;
        private char quote;

        private SqlControlTokenScanner(String sql) {
            this.sql = sql;
        }

        private boolean containsUnsafeControlToken() {
            for (position = 0; position < sql.length(); position++) {
                char current = sql.charAt(position);
                char next = nextChar();
                if (insideQuotedLiteral()) {
                    if (isStringLiteralBackslash(current)) {
                        if (backslashRunEscapesClosingQuote()) {
                            return true;
                        }
                        continue;
                    }
                    skipQuotedLiteralToken(current, next);
                } else if (opensQuotedLiteral(current)) {
                    quote = current;
                } else if (isUnsafeControlToken(current, next)) {
                    return true;
                }
            }
            return false;
        }

        private char nextChar() {
            return position + 1 < sql.length() ? sql.charAt(position + 1) : '\0';
        }

        private boolean insideQuotedLiteral() {
            return quote != '\0';
        }

        private void skipQuotedLiteralToken(char current, char next) {
            if (current == quote && next == quote) {
                position++;
            } else if (current == quote) {
                quote = '\0';
            }
        }

        /** A backslash inside a string literal; backtick identifiers have no escapes in any mode. */
        private boolean isStringLiteralBackslash(char current) {
            return quote != '`' && current == '\\';
        }

        /**
         * Consumes the run of backslashes starting at {@code position} and reports whether it makes
         * the end of the literal depend on the server's sql_mode.
         *
         * <p>Under the default sql_mode each backslash escapes the character after it; under
         * {@code NO_BACKSLASH_ESCAPES} it is plain text. The two readings end the literal in
         * different places only when an ODD run sits directly before the literal's own quote: the
         * default mode reads an escaped quote and keeps going, while {@code NO_BACKSLASH_ESCAPES}
         * ends the literal there and parses the rest as SQL ({@code 'safe\' union select ...}).
         * Any other run, such as the {@code '\n'} a clinic's eForm query joins rows with, or an
         * escaped backslash before the closing quote, ends the literal at the same quote in both
         * modes and changes only its content, so it is not a control token.</p>
         *
         * @return true when the literal's end depends on the sql_mode
         */
        private boolean backslashRunEscapesClosingQuote() {
            int runEnd = position;
            while (runEnd < sql.length() && sql.charAt(runEnd) == '\\') {
                runEnd++;
            }
            boolean oddRun = (runEnd - position) % 2 == 1;
            boolean beforeClosingQuote = runEnd < sql.length() && sql.charAt(runEnd) == quote;
            // Resume on the character after the run: the loop increment moves past runEnd - 1.
            position = runEnd - 1;
            return oddRun && beforeClosingQuote;
        }

        private static boolean opensQuotedLiteral(char current) {
            return current == '\'' || current == '"' || current == '`';
        }

        private boolean isUnsafeControlToken(char current, char next) {
            return (current == '-' && next == '-')
                    || current == '#'
                    || (current == '/' && next == '*')
                    || (current == '*' && next == '/')
                    || (current == ';' && hasNonWhitespaceAfter(position + 1));
        }

        private boolean hasNonWhitespaceAfter(int start) {
            for (int i = start; i < sql.length(); i++) {
                if (!Character.isWhitespace(sql.charAt(i))) {
                    return true;
                }
            }
            return false;
        }
    }

    private static void bindParams(PreparedStatement ps, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            Object p = params[i];
            if (p == null) {
                ps.setNull(i + 1, Types.NULL);
            } else {
                ps.setObject(i + 1, p);
            }
        }
    }

    private static CaisiResult queryResultsCaisi(String preparedSQL, Object[] params) throws SQLException {
        DataSource dataSource = dataSource();
        Connection connection = getRequiredConnection(dataSource);
        PreparedStatement ps = null;
        try {
            ps = connection.prepareStatement(preparedSQL);
            bindParams(ps, params);
            ResultSet rs = ps.executeQuery();
            ResultSet releasingResultSet = StatementClosingResultSet.wrap(rs, ps, connection, dataSource);
            return new CaisiResult(registerThreadResource(releasingResultSet));
        } catch (SQLException | RuntimeException e) {
            closeStatement(ps);
            DataSourceUtils.releaseConnection(connection, dataSource);
            throw e;
        }
    }

    private static Connection releasingConnection(Connection delegate, DataSource dataSource) {
        AtomicBoolean released = new AtomicBoolean(false);
        InvocationHandler handler = new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
                if ("close".equals(method.getName())) {
                    if (released.compareAndSet(false, true)) {
                        try {
                            DataSourceUtils.releaseConnection(delegate, dataSource);
                        } finally {
                            unregisterThreadResource((AutoCloseable) proxy);
                        }
                    }
                    return null;
                }
                try {
                    return method.invoke(delegate, args);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            }
        };
        return (Connection) Proxy.newProxyInstance(delegate.getClass().getClassLoader(),
                new Class<?>[] { Connection.class }, handler);
    }

    private static Connection getRequiredConnection(DataSource dataSource) throws SQLException {
        try {
            return DataSourceUtils.getConnection(dataSource);
        } catch (CannotGetJdbcConnectionException e) {
            throw new SQLException("Unable to acquire legacy JDBC connection", e);
        }
    }

    /**
     * Request-end safety net for legacy callers that still expose {@link ResultSet}
     * across layers. Explicit try-with-resources remains the primary ownership model.
     */
    public static void releaseThreadResources() {
        Deque<AutoCloseable> resources = THREAD_RESOURCES.get();
        if (resources == null || resources.isEmpty()) {
            THREAD_RESOURCES.remove();
            return;
        }

        THREAD_RESOURCES.remove();
        while (!resources.isEmpty()) {
            AutoCloseable resource = resources.removeLast();
            try {
                resource.close();
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error closing legacy JDBC resource", e);
            }
        }
    }

    private static <T extends AutoCloseable> T registerThreadResource(T resource) {
        Deque<AutoCloseable> resources = THREAD_RESOURCES.get();
        if (resources == null) {
            resources = new ArrayDeque<>();
            THREAD_RESOURCES.set(resources);
        }
        if (resources.size() >= MAX_THREAD_RESOURCES_BEFORE_EXCEPTION) {
            throw new IllegalStateException("Legacy JDBC thread resource limit exceeded; refusing to register additional resources");
        }
        resources.add(resource);
        if (resources.size() == MAX_THREAD_RESOURCES_BEFORE_WARNING + 1) {
            MiscUtils.getLogger().warn(
                    "Legacy JDBC thread resource count exceeded {}; a caller may be leaking ResultSet or Connection objects",
                    MAX_THREAD_RESOURCES_BEFORE_WARNING);
        }
        return resource;
    }

    static void unregisterThreadResource(AutoCloseable resource) {
        Deque<AutoCloseable> resources = THREAD_RESOURCES.get();
        if (resources == null) {
            return;
        }
        resources.removeIf(candidate -> candidate == resource);
        if (resources.isEmpty()) {
            THREAD_RESOURCES.remove();
        }
    }

    private static ResultSet advance(ResultSet rs, int offset) throws SQLException {
        for (int i = 1; i <= offset; i++) {
            if (!rs.next()) {
                break;
            }
        }
        return rs;
    }

    private static void validateProcName(String procName) throws SQLException {
        if (procName == null || procName.isEmpty()) {
            throw new SQLException("Stored procedure name must not be null or empty");
        }
        // Dots are intentionally allowed for legacy schema-qualified procedure names.
        if (!procName.matches("[a-zA-Z0-9_.]+")) {
            throw new SQLException(
                    "Stored procedure name contains invalid characters; only letters, digits, underscores and dots are allowed");
        }
    }

    private static boolean containsSqlWord(String sql, String word) {
        int index = sql.indexOf(word);
        while (index >= 0) {
            int before = index - 1;
            int after = index + word.length();
            boolean leftBoundary = before < 0 || !isSqlIdentifierPart(sql.charAt(before));
            boolean rightBoundary = after >= sql.length() || !isSqlIdentifierPart(sql.charAt(after));
            if (leftBoundary && rightBoundary) {
                return true;
            }
            index = sql.indexOf(word, index + 1);
        }
        return false;
    }

    /**
     * Masks quoted sections while preserving input length for keyword checks.
     * The control-token scanner rejects, before this method is called, every string literal whose
     * end depends on MySQL's {@code NO_BACKSLASH_ESCAPES} mode: an odd run of backslashes directly
     * before the closing quote. Any other backslash leaves the closing quote where both modes put
     * it, so this method treats backslashes as ordinary characters and masks the same span.
     * This intentionally differs from the Query-by-Example validator's scanner, which must match
     * JSqlParser's configured parsing. The two scanners must not be merged.
     */
    private static String stripQuotedSqlSections(String sql) {
        StringBuilder stripped = new StringBuilder(sql.length());
        char quote = '\0';
        int i = 0;
        while (i < sql.length()) {
            char current = sql.charAt(i);
            char next = i + 1 < sql.length() ? sql.charAt(i + 1) : '\0';
            if (quote == '\0') {
                quote = sqlQuoteDelimiter(current);
                stripped.append(quote == '\0' ? current : ' ');
                i++;
            } else if (isSqlEscapedPair(quote, current, next)) {
                stripped.append("  ");
                i += 2;
            } else {
                if (current == quote) {
                    quote = '\0';
                }
                stripped.append(' ');
                i++;
            }
        }
        return stripped.toString();
    }

    private static boolean isSqlEscapedPair(char quote, char current, char next) {
        return current == quote && next == quote;
    }

    private static char sqlQuoteDelimiter(char candidate) {
        return candidate == '\'' || candidate == '"' || candidate == '`' ? candidate : '\0';
    }

    private static boolean startsWithSqlWord(String sql, String word) {
        return sql.startsWith(word)
                && (sql.length() == word.length() || !isSqlIdentifierPart(sql.charAt(word.length())));
    }

    private static boolean isSqlIdentifierPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    private static DataSource dataSource() {
        return SpringUtils.getBean(DataSource.class);
    }

    private static void closeStatement(Statement statement) {
        if (statement != null) {
            try {
                statement.close();
            } catch (SQLException ignored) {
                // Preserve the original query exception.
                MiscUtils.getLogger().debug("Failed to close statement", ignored);
            }
        }
    }
}
