/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Regression tests for the legacy JDBC transition boundary.
 *
 * @since 2026-05-07
 */
@Tag("unit")
@Tag("database")
@DisplayName("LegacyJdbcQuery transition boundary")
class LegacyJdbcQueryUnitTest extends CarlosUnitTestBase {

    @AfterEach
    void releaseLegacyJdbcResources() {
        LegacyJdbcQuery.releaseThreadResources();
    }

    @Test
    @DisplayName("shouldAllowSelectOnlyQueries_forAdminReportBoundary")
    void shouldAllowSelectOnlyQueries_forAdminReportBoundary() {
        assertThatCode(() -> validateSafeSelectQuery("select demographic_no from demographic"))
                .doesNotThrowAnyException();
        assertThatCode(() -> validateSafeSelectQuery(
                "select 'update delete create drop' as instruction from demographic"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("shouldCreateTrustedSql_forValidatedSelectOnlyQueries")
    void shouldCreateTrustedSql_forValidatedSelectOnlyQueries() {
        assertThatCode(() -> LegacyJdbcQuery.trustedSelectSql("select demographic_no from demographic"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("shouldRejectUnsafeQueries_forTrustedSql")
    void shouldRejectUnsafeQueries_forTrustedSql() {
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedSelectSql("select * from demographic; drop table provider"))
                .isInstanceOf(SQLException.class);
    }

    @Test
    @DisplayName("shouldAllowUnion_forTrustedReportSql")
    void shouldAllowUnion_forTrustedReportSql() {
        assertThatCode(() -> LegacyJdbcQuery.trustedReportSelectSql(
                "select demographic_no from demographic union select demographic_no from provider"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should let only a parser-checked report SELECT begin with WITH")
    void shouldAcceptAWithClause_onlyForAParsedReportSelect() {
        String withClause = "with patients as (select demographic_no from demographic) "
                + "select demographic_no from patients";

        assertThatCode(() -> LegacyJdbcQuery.trustedParsedReportSelectSql(withClause)).doesNotThrowAnyException();
        assertThatCode(() -> LegacyJdbcQuery.trustedParsedReportSelectSql("  WITH\npatients AS (SELECT 1) SELECT * FROM patients"))
                .doesNotThrowAnyException();
        // The text checks cannot tell a WITH that begins a SELECT from one that begins an UPDATE or a
        // DELETE (MySQL 8), so every caller that has not parsed the statement still refuses it.
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedReportSelectSql(withClause))
                .isInstanceOf(SQLException.class).hasMessage("Only SELECT statements are allowed");
        assertThatThrownBy(() -> LegacyJdbcQuery.validateReportSelectQuery(withClause))
                .isInstanceOf(SQLException.class).hasMessage("Only SELECT statements are allowed");
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedSelectSql(withClause))
                .isInstanceOf(SQLException.class).hasMessage("Only SELECT statements are allowed");
    }

    @Test
    @DisplayName("should keep every other report SELECT check for a parser-checked statement")
    void shouldKeepTheOtherReportChecks_forAParsedReportSelect() {
        // A word that only begins with "with" is not the WITH keyword.
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedParsedReportSelectSql("withdraw from demographic"))
                .isInstanceOf(SQLException.class).hasMessage("Only SELECT statements are allowed");
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedParsedReportSelectSql("update demographic set sex = 'F'"))
                .isInstanceOf(SQLException.class).hasMessage("Only SELECT statements are allowed");
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedParsedReportSelectSql(
                "with p as (select 1) select * from p; delete from demographic"))
                .isInstanceOf(SQLException.class).hasMessageContaining("Unsafe SQL detected");
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedParsedReportSelectSql(
                "with p as (select load_file('/tmp/FAKE-file') as f) select f from p"))
                .isInstanceOf(SQLException.class).hasMessageContaining("Unsafe SQL detected");
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedParsedReportSelectSql(" "))
                .isInstanceOf(SQLException.class).hasMessage("SQL query must not be empty");
    }

    @Test
    @DisplayName("shouldRejectStatementSeparator_forTrustedReportSql")
    void shouldRejectStatementSeparator_forTrustedReportSql() {
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedReportSelectSql(
                "select demographic_no from demographic; select provider_no from provider"))
                .isInstanceOf(SQLException.class);
    }

    @Test
    @DisplayName("should reject unsafe parameterized report SQL before JDBC")
    void shouldRejectUnsafeParameterizedReportSql_beforeJdbcBoundary() {
        ParameterizedSql query = new ParameterizedSql(
                "select demographic_no from demographic; drop table provider",
                List.of());

        assertThatThrownBy(() -> LegacyJdbcQuery.getPreparedResultSet(query))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("Unsafe SQL detected");
    }

    @Test
    @DisplayName("should allow trailing semicolon and semicolon literals for report SQL")
    void shouldAllowTrailingSemicolonAndSemicolonLiterals_forTrustedReportSql() {
        assertThatCode(() -> LegacyJdbcQuery.trustedReportSelectSql(
                "select group_concat(name separator ';') from provider;"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should reject SQL comments outside quoted literals")
    void shouldRejectSqlCommentsOutsideQuotedLiterals_forTrustedReportSql() {
        assertThatCode(() -> LegacyJdbcQuery.trustedReportSelectSql(
                "select '-- not a comment' as value from demographic"))
                .doesNotThrowAnyException();
        assertThatCode(() -> LegacyJdbcQuery.trustedReportSelectSql(
                "select '#' as value from demographic"))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedReportSelectSql(
                "select demographic_no from demographic -- comment"))
                .isInstanceOf(SQLException.class);
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedReportSelectSql(
                "select demographic_no from demographic # comment"))
                .isInstanceOf(SQLException.class);
    }

    @Test
    @DisplayName("shouldRejectUnsafeQueries_forAdminReportBoundary")
    void shouldRejectUnsafeQueries_forAdminReportBoundary() {
        assertThatThrownBy(() -> validateSafeSelectQuery("select * from demographic UnIoN select * from provider"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("UNION");
    }

    @Test
    @DisplayName("should reject SQL-mode-dependent backslash quote escapes")
    void shouldRejectBackslashQuotedSql_whenSqlModeIsUnknown() {
        String ambiguousSql = "select 'safe\\' union select provider_no from provider";

        assertThatThrownBy(() -> LegacyJdbcQuery.trustedSelectSql(ambiguousSql))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("comment or statement separator");
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedReportSelectSql(ambiguousSql))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("comment or statement separator");
        assertThat(LegacyJdbcQuery.containsUnsafeSqlControlToken(ambiguousSql)).isTrue();
    }

    @Test
    @DisplayName("should accept backslash escapes that cannot end the literal, as in a clinic's own eForm query")
    void shouldAcceptBackslashEscapes_whenTheyCannotEndTheLiteral() {
        // A clinic's own eForm field joins chart notes or address lines with "\n".
        // NO_BACKSLASH_ESCAPES changes what such a literal contains, never where it ends, so these
        // statements have the same structure under every sql_mode.
        List<String> modeIndependentSql = List.of(
                "select group_concat(concat(ifnull(note, \"Please contact support\"), \"\\n\") separator ' ')"
                        + " as familyHistory from casemgmt_note",
                "select concat(b.address1, if(b.address1 = '', '', '\\n'), b.city) as address from billingreferral b",
                "select 'a\\\\' as trailingBackslash from demographic",
                "select '\\t\\\\n' as escapes from demographic");

        for (String sql : modeIndependentSql) {
            assertThat(LegacyJdbcQuery.containsUnsafeSqlControlToken(sql)).as(sql).isFalse();
            assertThatCode(() -> LegacyJdbcQuery.trustedReportSelectSql(sql)).as(sql).doesNotThrowAnyException();
            assertThatCode(() -> LegacyJdbcQuery.trustedSelectSql(sql)).as(sql).doesNotThrowAnyException();
        }
    }

    @Test
    @DisplayName("should reject a backslash run that can escape the closing quote")
    void shouldRejectBackslashRun_whenItCanEscapeTheClosingQuote() {
        // An odd run of backslashes before the active quote escapes it under the default sql_mode
        // and is plain text under NO_BACKSLASH_ESCAPES, so the literal ends in a different place
        // and the rest of the statement is parsed differently.
        List<String> modeDependentSql = List.of(
                "select 'safe\\\\\\' union select provider_no from provider",
                "select \"safe\\\" union select provider_no from provider",
                "select 'safe\\'' as value from provider");

        for (String sql : modeDependentSql) {
            assertThat(LegacyJdbcQuery.containsUnsafeSqlControlToken(sql)).as(sql).isTrue();
            assertThatThrownBy(() -> LegacyJdbcQuery.trustedReportSelectSql(sql)).as(sql)
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("comment or statement separator");
        }
    }

    @Test
    @DisplayName("should still find a comment that follows a literal ending in an escaped backslash")
    void shouldRejectComment_whenLiteralEndsInEscapedBackslash() {
        // 'a\\' ends at its third quote in every sql_mode, so the comment after it is real SQL.
        assertThatThrownBy(() -> LegacyJdbcQuery.trustedReportSelectSql(
                "select 'a\\\\' as value from demographic -- hidden"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("comment or statement separator");
    }

    @Test
    @DisplayName("shouldRejectBlockedPatterns_forAdminReportBoundary")
    void shouldRejectBlockedPatterns_forAdminReportBoundary() {
        List<String> unsafeSql = List.of(
                "select * from demographic; select * from provider",
                "select * from demographic -- comment",
                "select * from demographic /* comment */",
                "selective * from demographic",
                "select * from demographic where last_name = 'x' or '1'='1'",
                "select * from demographic where last_name = \"x\" or \"1\"=\"1\"",
                "select * from demographic where 1 = 1 or 1=1",
                "select * from demographic insert into provider values (1)",
                "select * from demographic update provider set last_name = 'x'",
                "select * from demographic delete from provider",
                "select * from demographic drop table provider",
                "select * from demographic alter table provider",
                "select * from demographic create table x",
                "select * from demographic truncate table provider",
                "select * from demographic grant all on provider to user",
                "select * from demographic revoke all on provider from user",
                "select * from demographic exec sp_test",
                "select * from demographic execute sp_test",
                "select * from demographic call sp_test",
                "select * from demographic merge into provider",
                "select * from demographic commit",
                "select * from demographic rollback",
                "select * from demographic into outfile '/tmp/out'",
                "select load_file('/tmp/secret')",
                "select * from demographic load data infile '/tmp/in'");

        for (String sql : unsafeSql) {
            assertThatThrownBy(() -> validateSafeSelectQuery(sql))
                    .as(sql)
                    .isInstanceOf(SQLException.class);
        }
    }

    @Test
    @DisplayName("should refuse file-access clauses whatever whitespace separates their words")
    void shouldRejectFileAccessClauses_withAnyWhitespaceBetweenWords() {
        // MariaDB accepts a newline or a tab between INTO and OUTFILE as readily as a space.
        List<String> fileAccess = List.of(
                "select * from demographic into\noutfile '/tmp/out'",
                "select * from demographic INTO\tOUTFILE '/tmp/out'",
                "select * from demographic into  \r\n dumpfile '/tmp/out'",
                "select * from demographic load\ndata infile '/tmp/in'");

        for (String sql : fileAccess) {
            assertThatThrownBy(() -> validateSafeSelectQuery(sql)).as("generic: %s", sql)
                    .isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> LegacyJdbcQuery.trustedReportSelectSql(sql)).as("report: %s", sql)
                    .isInstanceOf(SQLException.class);
        }
        // A column that merely starts with the word is not a file-access clause.
        assertThatCode(() -> LegacyJdbcQuery.trustedReportSelectSql("select into_date, loaded from demographic"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("shouldRejectDirectSqlExecutionBoundary")
    void shouldReject_directSqlExecutionBoundary() {
        assertThatThrownBy(() -> LegacyJdbcQuery.queryResults("select demographic_no from demographic"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("Direct SQL execution is disabled");
    }

    @Test
    @DisplayName("shouldAvoidDeprecatedHandlers_inProductionCallers")
    void shouldAvoidDeprecatedHandlers_inProductionCallers() throws Exception {
        List<Path> offenders = new ArrayList<>();
        for (Path sourceRoot : List.of(Path.of("src", "main", "java"), Path.of("src", "main", "webapp"))) {
            try (Stream<Path> files = Files.walk(sourceRoot)) {
                offenders.addAll(files
                    .filter(this::isProductionSourceFile)
                    .filter(this::usesDeprecatedDatabaseBoundary)
                    .toList());
            }
        }

        assertThat(offenders).isEmpty();
    }

    @Test
    @DisplayName("shouldAvoidRawEFormUtilSqlOverloads_inProductionCallers")
    void shouldAvoidRawEFormUtilSqlOverloads_inProductionCallers() throws Exception {
        List<Path> offenders = new ArrayList<>();
        for (Path sourceRoot : List.of(Path.of("src", "main", "java"), Path.of("src", "main", "webapp"))) {
            try (Stream<Path> files = Files.walk(sourceRoot)) {
                offenders.addAll(files
                    .filter(this::isProductionSourceFile)
                    .filter(path -> !path.endsWith(Path.of("eform", "EFormUtil.java")))
                    .filter(this::usesRawEFormUtilSqlOverload)
                    .toList());
            }
        }

        assertThat(offenders).isEmpty();
    }

    @Test
    @DisplayName("shouldDisallowRawAdminSqlBoundary_inProductionCallers")
    void shouldDisallowRawAdminSqlBoundary_inProductionCallers() throws Exception {
        Path sourceRoot = Path.of("src", "main", "java");
        try (Stream<Path> files = Files.walk(sourceRoot)) {
            List<Path> offenders = files
                    .filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.endsWith(Path.of("db", "LegacyJdbcQuery.java")))
                    .filter(this::usesRawAdminSqlBoundary)
                    .toList();

            assertThat(offenders).isEmpty();
        }
    }

    @Test
    @DisplayName("should ignore unregister when no thread resources are tracked")
    void shouldIgnoreUnregister_whenNoThreadResourcesAreTracked() {
        LegacyJdbcQuery.releaseThreadResources();
        AtomicBoolean closed = new AtomicBoolean(false);
        AutoCloseable resource = () -> closed.set(true);

        assertThatCode(() -> LegacyJdbcQuery.unregisterThreadResource(resource)).doesNotThrowAnyException();
        assertThatCode(LegacyJdbcQuery::releaseThreadResources).doesNotThrowAnyException();
        assertThat(closed).isFalse();
    }

    @Test
    @DisplayName("should release acquired connection when getConnection registration fails")
    void shouldReleaseAcquiredConnection_whenGetConnectionRegistrationFails() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        List<Connection> connections = mockConnections(51);
        when(dataSource.getConnection()).thenReturn(connections.get(0),
                connections.subList(1, connections.size()).toArray(new Connection[0]));
        registerMock(DataSource.class, dataSource);

        for (int i = 0; i < 50; i++) {
            assertThatCode(LegacyJdbcQuery::getConnection).doesNotThrowAnyException();
        }

        Connection overflowConnection = connections.get(50);
        assertThatThrownBy(LegacyJdbcQuery::getConnection)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("resource limit exceeded");
        verify(overflowConnection).close();
    }

    @Test
    @DisplayName("should release acquired connection when procExecute registration fails")
    void shouldReleaseAcquiredConnection_whenProcExecuteRegistrationFails() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        List<Connection> connections = mockConnections(51);
        when(dataSource.getConnection()).thenReturn(connections.get(0),
                connections.subList(1, connections.size()).toArray(new Connection[0]));
        registerMock(DataSource.class, dataSource);

        for (int i = 0; i < 50; i++) {
            assertThatCode(LegacyJdbcQuery::getConnection).doesNotThrowAnyException();
        }

        Connection overflowConnection = connections.get(50);
        assertThatThrownBy(() -> LegacyJdbcQuery.procExecute("test_proc", new String[] {"value"}))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("resource limit exceeded");
        verify(overflowConnection).close();
        verify(overflowConnection, never()).prepareCall(anyString());
    }

    @Test
    @DisplayName("should close CAISI result set and statement together")
    void shouldClose_caisiResultSetAndStatementTogether() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        PreparedStatement ps = mock(PreparedStatement.class);
        ResultSet releasingResultSet = StatementClosingResultSet.wrap(rs, ps);

        try (LegacyJdbcQuery.CaisiResult ignored = new LegacyJdbcQuery.CaisiResult(releasingResultSet)) {
            // Resource ownership belongs to the holder.
        }

        InOrder order = inOrder(rs, ps);
        order.verify(rs).close();
        order.verify(ps).close();
    }

    @Test
    @DisplayName("should not expose CAISI statement")
    void shouldNotExpose_caisiStatement() {
        assertThat(LegacyJdbcQuery.CaisiResult.class.getMethods())
                .noneMatch(method -> "statement".equals(method.getName()));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"MySQL,-2147483648", "MariaDB,1", "H2,100"})
    void shouldSetStreamingReportBudgets_beforeExecutingAndReleaseResources(String product, int fetchSize) throws Exception {
        var source = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet rs = mock(ResultSet.class);
        registerMock(DataSource.class, source);
        when(source.openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong())).thenReturn(connection);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn(product);
        when(connection.prepareStatement("select ?", ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY))
                .thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rs);

        try (ResultSet owned = LegacyJdbcQuery.getBoundedReportResultSet(
                LegacyJdbcQuery.trustedReportSelectSql("select ?"), 101,
                System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(7), "synthetic")) {
            assertThat(owned.next()).isFalse();
            InOrder order = inOrder(statement);
            order.verify(statement).setMaxRows(101);
            order.verify(statement).setFetchSize(fetchSize);
            order.verify(statement).setObject(1, "synthetic");
            order.verify(statement).setQueryTimeout(7);
            order.verify(statement).executeQuery();
        }
        verify(rs).close();
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void shouldCancelAndReleaseReportQuery_afterExecutionTimeout() throws Exception {
        var source = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        registerMock(DataSource.class, source);
        when(source.openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong())).thenReturn(connection);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("MySQL");
        when(connection.prepareStatement("select 1", ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY))
                .thenReturn(statement);
        when(statement.executeQuery()).thenThrow(new java.sql.SQLTimeoutException("synthetic timeout"));
        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(
                LegacyJdbcQuery.trustedReportSelectSql("select 1"), 10, System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(1)))
                .isInstanceOf(java.sql.SQLTimeoutException.class);
        verify(connection, org.mockito.Mockito.timeout(1000)).abort(org.mockito.ArgumentMatchers.any());
        verify(connection, org.mockito.Mockito.timeout(1000)).close();
        verify(statement).close();
        verify(statement, never()).cancel();
    }

    @Test
    void shouldRejectBoundClinicalTransaction_beforeReportCheckout() throws Exception {
        var source = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        registerMock(DataSource.class, source);
        org.springframework.transaction.support.TransactionSynchronizationManager.bindResource(source, new Object());
        try {
            assertThatThrownBy(() -> LegacyJdbcQuery.openReportConnection(Long.MAX_VALUE))
                    .isInstanceOf(SQLException.class).hasMessageContaining("clinical transaction");
            verify(source, never()).openReportConnection(org.mockito.ArgumentMatchers.anyLong());
            verify(source, never()).getConnection();
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.unbindResource(source);
        }
    }

    @Test
    void shouldRefuseExpiredReport_beforeAcquiringConnection() throws Exception {
        var source = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        registerMock(DataSource.class, source);
        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(
                LegacyJdbcQuery.trustedReportSelectSql("select 1"), 10, System.nanoTime() - 1))
                .isInstanceOf(java.sql.SQLTimeoutException.class);
        verify(source, never()).openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong());
    }

    private List<Connection> mockConnections(int count) {
        List<Connection> connections = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            connections.add(mock(Connection.class));
        }
        return connections;
    }

    @Test
    void shouldApplyBudgetsAndReleaseResources_whenBoundedReportTimesOut() throws Exception {
        var dataSource = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(dataSource.openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong())).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("MySQL");
        when(connection.prepareStatement(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt())).thenReturn(statement);
        when(statement.executeQuery()).thenThrow(new java.sql.SQLTimeoutException("synthetic timeout"));
        registerMock(DataSource.class, dataSource);

        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(
                LegacyJdbcQuery.trustedReportSelectSql("select 1 where 1=?"), 10, 2, 1))
                .isInstanceOf(java.sql.SQLTimeoutException.class);

        InOrder order = inOrder(statement, connection);
        order.verify(connection).prepareStatement("select 1 where 1=?", ResultSet.TYPE_FORWARD_ONLY,
                ResultSet.CONCUR_READ_ONLY);
        order.verify(statement).setMaxRows(11);
        order.verify(statement).setFetchSize(Integer.MIN_VALUE);
        order.verify(statement).setObject(1, 1);
        order.verify(statement).setQueryTimeout(2);
        order.verify(statement).executeQuery();
        verify(connection, org.mockito.Mockito.timeout(1000)).close();
        order.verify(connection).abort(org.mockito.ArgumentMatchers.any());
        order.verify(statement).close();
        order.verify(connection).close();
    }

    @Test
    void shouldPreserveQuotedQuestionMarks_forLegacyBoundedReports() throws Exception {
        var source = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ResultSet rows = mock(ResultSet.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        registerMock(DataSource.class, source);
        when(source.openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong())).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("H2");
        when(connection.prepareStatement("select '?' as label, ? as value", ResultSet.TYPE_FORWARD_ONLY,
                ResultSet.CONCUR_READ_ONLY)).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);

        try (ResultSet result = LegacyJdbcQuery.getBoundedReportResultSet(
                LegacyJdbcQuery.trustedReportSelectSql("select '?' as label, ? as value"), 10, 2, "bound")) {
            assertThat(result.next()).isFalse();
        }

        verify(statement).setObject(1, "bound");
        verify(statement).setMaxRows(11);
        verify(connection).close();
    }

    @Test
    void shouldRefuseExpiredReport_afterConnectionAcquisition() throws Exception {
        var source = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        Connection connection = mock(Connection.class);
        var clock = new java.util.concurrent.atomic.AtomicLong(100);
        long deadline = 200;
        registerMock(DataSource.class, source);
        when(source.openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong())).thenAnswer(invocation -> {
            clock.set(deadline);
            return connection;
        });
        var sql = LegacyJdbcQuery.trustedReportSelectSql("select 1");

        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(
                sql, 10, deadline, clock::get))
                .isInstanceOf(java.sql.SQLTimeoutException.class);

        verify(source).openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong());
        verify(connection, never()).prepareStatement(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt());
        verify(connection).close();
    }

    @Test
    void shouldInterruptStatementPreparation_whenReportDeadlineExpires() throws Exception {
        var source = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        CountDownLatch aborted = new CountDownLatch(1);
        registerMock(DataSource.class, source);
        when(source.openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong())).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("MySQL");
        org.mockito.Mockito.doAnswer(invocation -> {
            aborted.countDown();
            return null;
        }).when(connection).abort(org.mockito.ArgumentMatchers.any());
        when(connection.prepareStatement("select 1", ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY))
                .thenAnswer(invocation -> {
                    assertThat(aborted.await(5, TimeUnit.SECONDS)).isTrue();
                    return statement;
                });

        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(
                LegacyJdbcQuery.trustedReportSelectSql("select 1"), 1,
                System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500)))
                .isInstanceOf(java.sql.SQLTimeoutException.class);

        verify(statement, never()).executeQuery();
        verify(connection, org.mockito.Mockito.timeout(1000)).close();
        verify(statement).close();
    }

    @Test
    void shouldUseTheCurrentProjection_whenPreparingAValidatedCursor() throws SQLException {
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        registerMock(DataSource.class, source);
        when(source.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("select id, clinicType from CVCMapping",
                ResultSet.TYPE_SCROLL_SENSITIVE, ResultSet.CONCUR_READ_ONLY)).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        var preview = LegacyJdbcQuery.trustedSelectSql("select id from CVCMapping")
                .withReportProjection(current -> {
                    assertThat(current).isSameAs(connection);
                    return LegacyJdbcQuery.trustedSelectSql("select id, clinicType from CVCMapping");
                });

        try (var result = LegacyJdbcQuery.getPreparedResultSet(preview)) {
            assertThat(result.next()).isFalse();
        }
        verify(rows).close();
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void shouldStopBeforePreparingThePreview_whenTheProjectionLookupFails() throws SQLException {
        var connection = mock(Connection.class);
        var failure = new SQLException("Column metadata unavailable");
        var preview = LegacyJdbcQuery.trustedReportSelectSql("select id from CVCMapping")
                .withReportProjection(current -> { throw failure; });
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(connection, preview, 10, deadline))
                .isSameAs(failure);
        verify(connection, never()).prepareStatement(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void shouldRejectInvalidBudgets_beforeAcquiringReportConnection() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        registerMock(DataSource.class, dataSource);
        var sql = LegacyJdbcQuery.trustedReportSelectSql("select 1");
        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(sql, 0, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(sql, 1, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(sql, Integer.MAX_VALUE, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(sql, 0, Long.MAX_VALUE))
                .isInstanceOf(IllegalArgumentException.class);
        verify(dataSource, never()).getConnection();
    }

    private boolean usesDeprecatedDatabaseBoundary(Path path) {
        try {
            String content = Files.readString(path);
            // Raw text is intentional: production comments, strings, and JavaDoc that
            // mention removed APIs should be updated to LegacyJdbcQuery terminology.
            return content.matches("(?s).*\\b(?:DBHandler|DBPreparedHandler)\\b.*")
                    || content.contains("getThreadLocalDbConnection");
        } catch (Exception e) {
            throw new IllegalStateException("Unable to inspect " + path, e);
        }
    }

    private boolean isProductionSourceFile(Path path) {
        String fileName = path.toString();
        return fileName.endsWith(".java") || fileName.endsWith(".jsp") || fileName.endsWith(".jspf");
    }

    private boolean usesRawEFormUtilSqlOverload(Path path) {
        try {
            String content = Files.readString(path);
            int start = 0;
            while ((start = findNextEFormUtilValueCall(content, start)) >= 0) {
                int openParen = content.indexOf('(', start);
                int closeParen = findClosingParen(content, openParen);
                if (closeParen < 0) {
                    return true;
                }
                List<String> arguments = topLevelArguments(content, openParen + 1, closeParen);
                if (arguments.size() == 2 && !isParameterizedSqlArgument(content, start, arguments.get(1))) {
                    return true;
                }
                start = closeParen + 1;
            }
            return false;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to inspect " + path, e);
        }
    }

    private int findNextEFormUtilValueCall(String content, int start) {
        ParseState state = ParseState.CODE;
        for (int i = start; i < content.length(); i++) {
            if (state == ParseState.CODE
                    && (content.startsWith("EFormUtil.getValues(", i)
                            || content.startsWith("EFormUtil.getJsonValues(", i))) {
                return i;
            }
            state = nextState(state, content, i, content.length());
        }
        return -1;
    }

    private boolean isParameterizedSqlArgument(String content, int callStart, String argument) {
        String trimmed = argument.trim();
        if (trimmed.startsWith("new ParameterizedSql(")
                || trimmed.startsWith("DatabaseAP.parameterizeSql(")
                || trimmed.startsWith("parameterizeAllFields(")
                || trimmed.contains(".parameterizeAllFields(")) {
            return true;
        }
        if (!trimmed.matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
            return false;
        }
        String precedingContent = content.substring(0, callStart);
        String identifier = Pattern.quote(trimmed);
        return Pattern.compile("\\bParameterizedSql\\s+" + identifier + "\\b")
                .matcher(precedingContent)
                .find();
    }

    private boolean usesRawAdminSqlBoundary(Path path) {
        try {
            String content = Files.readString(path);
            int start = 0;
            while ((start = findNextRawAdminSqlBoundaryCall(content, start)) >= 0) {
                int openParen = content.indexOf('(', start);
                int closeParen = findClosingParen(content, openParen);
                if (closeParen < 0 || countTopLevelArguments(content, openParen + 1, closeParen) == 1) {
                    return true;
                }
                start = closeParen + 1;
            }
            return false;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to inspect " + path, e);
        }
    }

    private int findNextRawAdminSqlBoundaryCall(String content, int start) {
        ParseState state = ParseState.CODE;
        for (int i = start; i < content.length(); i++) {
            if (state == ParseState.CODE && content.startsWith("LegacyJdbcQuery.queryResults(", i)) {
                return i;
            }
            state = nextState(state, content, i, content.length());
        }
        return -1;
    }

    private int findClosingParen(String content, int openParen) {
        int depth = 0;
        ParseState state = ParseState.CODE;
        for (int i = openParen; i < content.length(); i++) {
            char current = content.charAt(i);
            state = nextState(state, content, i, content.length());
            if (state != ParseState.CODE) {
                continue;
            }
            if (current == '(') {
                depth++;
            } else if (current == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private int countTopLevelArguments(String content, int start, int end) {
        int depth = 0;
        int count = content.substring(start, end).trim().isEmpty() ? 0 : 1;
        ParseState state = ParseState.CODE;
        for (int i = start; i < end; i++) {
            char current = content.charAt(i);
            state = nextState(state, content, i, end);
            if (state != ParseState.CODE) {
                continue;
            }
            if (current == '(' || current == '[' || current == '{') {
                depth++;
            } else if (current == ')' || current == ']' || current == '}') {
                depth--;
            } else if (current == ',' && depth == 0) {
                count++;
            }
        }
        return count;
    }

    private List<String> topLevelArguments(String content, int start, int end) {
        List<String> arguments = new ArrayList<>();
        int depth = 0;
        int argumentStart = start;
        ParseState state = ParseState.CODE;
        for (int i = start; i < end; i++) {
            char current = content.charAt(i);
            state = nextState(state, content, i, end);
            if (state != ParseState.CODE) {
                continue;
            }
            if (current == '(' || current == '[' || current == '{') {
                depth++;
            } else if (current == ')' || current == ']' || current == '}') {
                depth--;
            } else if (current == ',' && depth == 0) {
                arguments.add(content.substring(argumentStart, i).trim());
                argumentStart = i + 1;
            }
        }

        String lastArgument = content.substring(argumentStart, end).trim();
        if (!lastArgument.isEmpty()) {
            arguments.add(lastArgument);
        }
        return arguments;
    }

    private ParseState nextState(ParseState state, String content, int index, int end) {
        char current = content.charAt(index);
        char next = index + 1 < end ? content.charAt(index + 1) : '\0';
        if (state == ParseState.LINE_COMMENT) {
            return current == '\n' ? ParseState.CODE : state;
        }
        if (state == ParseState.BLOCK_COMMENT) {
            return current == '*' && next == '/' ? ParseState.CODE : state;
        }
        if (state == ParseState.STRING) {
            return current == '"' && !isEscaped(content, index) ? ParseState.CODE : state;
        }
        if (state == ParseState.CHARACTER) {
            return current == '\'' && !isEscaped(content, index) ? ParseState.CODE : state;
        }
        if (state == ParseState.TEXT_BLOCK_OPENING_1) {
            return ParseState.TEXT_BLOCK_OPENING_2;
        }
        if (state == ParseState.TEXT_BLOCK_OPENING_2) {
            return ParseState.TEXT_BLOCK;
        }
        if (state == ParseState.TEXT_BLOCK_CLOSING_1) {
            return ParseState.TEXT_BLOCK_CLOSING_2;
        }
        if (state == ParseState.TEXT_BLOCK_CLOSING_2) {
            return ParseState.CODE;
        }
        if (state == ParseState.TEXT_BLOCK) {
            return isTextBlockDelimiter(content, index, end) ? ParseState.TEXT_BLOCK_CLOSING_1 : state;
        }
        if (current == '/' && next == '/') {
            return ParseState.LINE_COMMENT;
        }
        if (current == '/' && next == '*') {
            return ParseState.BLOCK_COMMENT;
        }
        if (isTextBlockDelimiter(content, index, end)) {
            return ParseState.TEXT_BLOCK_OPENING_1;
        }
        if (current == '"') {
            return ParseState.STRING;
        }
        if (current == '\'') {
            return ParseState.CHARACTER;
        }
        return ParseState.CODE;
    }

    private boolean isEscaped(String content, int index) {
        int backslashes = 0;
        for (int i = index - 1; i >= 0 && content.charAt(i) == '\\'; i--) {
            backslashes++;
        }
        return backslashes % 2 == 1;
    }

    private boolean isTextBlockDelimiter(String content, int index, int end) {
        return index + 2 < end
                && content.charAt(index) == '"'
                && content.charAt(index + 1) == '"'
                && content.charAt(index + 2) == '"'
                && !isEscaped(content, index);
    }

    private enum ParseState {
        CODE,
        LINE_COMMENT,
        BLOCK_COMMENT,
        STRING,
        CHARACTER,
        TEXT_BLOCK,
        TEXT_BLOCK_OPENING_1,
        TEXT_BLOCK_OPENING_2,
        TEXT_BLOCK_CLOSING_1,
        TEXT_BLOCK_CLOSING_2
    }

    private void validateSafeSelectQuery(String sql) throws Exception {
        LegacyJdbcQuery.validateSafeSelectQuery(sql);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(delimiter = '|', value = {
            "select last_name from demographic where demographic_no = ? | true",
            "select @total := count(*) from demographic | false",
            "select @@session.sql_mode | false",
            "select GET_LOCK('report', 1) | false",
            "select Get_Lock ('report', 1) | false"})
    void shouldShareASession_onlyForSqlThatLeavesNothingBehind(String sql, boolean shared) throws Exception {
        var source = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        registerMock(DataSource.class, source);
        SQLException stop = new SQLException("The session was requested");
        when(source.openReportConnection(org.mockito.ArgumentMatchers.anyLong())).thenThrow(stop);
        when(source.openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong())).thenThrow(stop);

        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(
                LegacyJdbcQuery.trustedReportSelectSql(sql), 10, 2)).isSameAs(stop);

        verify(source, org.mockito.Mockito.times(shared ? 1 : 0))
                .openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong());
        verify(source, org.mockito.Mockito.times(shared ? 0 : 1))
                .openReportConnection(org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void shouldNotShareASession_forSqlThatIsCompletedOnTheConnection() throws Exception {
        var source = mock(io.github.carlos_emr.carlos.utility.CarlosDataSource.class);
        registerMock(DataSource.class, source);
        SQLException stop = new SQLException("The session was requested");
        when(source.openReportConnection(org.mockito.ArgumentMatchers.anyLong())).thenThrow(stop);
        var sql = LegacyJdbcQuery.trustedReportSelectSql("select 1");

        assertThatThrownBy(() -> LegacyJdbcQuery.getBoundedReportResultSet(
                sql.withReportProjection(connection -> sql), 10, 2)).isSameAs(stop);

        verify(source, never()).openReportQueryConnection(org.mockito.ArgumentMatchers.anyLong());
    }
}
