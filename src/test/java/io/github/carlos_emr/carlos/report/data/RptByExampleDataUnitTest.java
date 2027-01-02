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
package io.github.carlos_emr.carlos.report.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.StringReader;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLSyntaxErrorException;
import java.sql.SQLTimeoutException;
import java.sql.Types;
import java.util.Properties;

import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

@Tag("unit")
@Tag("report")
@Tag("security")
class RptByExampleDataUnitTest {
    private Connection connection;
    private PreparedStatement statement;
    private ResultSet resultSet;
    private ResultSetMetaData metadata;
    private RptByExampleData reportData;
    private Properties properties;

    @BeforeEach
    void setUp() throws SQLException {
        connection = mock(Connection.class);
        statement = mock(PreparedStatement.class);
        resultSet = mock(ResultSet.class);
        metadata = mock(ResultSetMetaData.class);
        reportData = new RptByExampleData(ignored -> connection);
        properties = new Properties();
        properties.setProperty("db_name", "oscar_mcmaster?useUnicode=true");

        when(connection.isReadOnly()).thenReturn(true);
        when(connection.prepareStatement("select demographic_no from demographic",
                ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.getMetaData()).thenReturn(metadata);
        when(metadata.getColumnCount()).thenReturn(1);
        when(metadata.getColumnLabel(1)).thenReturn("demographic_no");
        when(metadata.getColumnType(1)).thenReturn(Types.VARCHAR);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getCharacterStream(1)).thenAnswer(ignored -> new StringReader("42"));
    }

    @Test
    @DisplayName("executes once using a bounded read-only JDBC statement and restores connection state")
    void shouldExecuteBoundedReadOnlyQuery_whenConnectionStartsReadOnly() throws SQLException {
        Logger logger = mock(Logger.class);
        RptByExampleData.QueryResult result;
        try (MockedStatic<MiscUtils> miscUtils = mockStatic(MiscUtils.class)) {
            miscUtils.when(MiscUtils::getLogger).thenReturn(logger);
            result = reportData.execute(
                    "select demographic_no from demographic", properties, "999998");
        }

        assertThat(result.rowCount()).isEqualTo(1);
        assertThat(result.html()).contains("demographic_no").contains("42");
        verify(statement).setMaxRows(RptByExampleData.MAX_ROWS + 1);
        verify(statement).setQueryTimeout(RptByExampleData.QUERY_TIMEOUT_SECONDS);

        InOrder order = inOrder(connection, statement, resultSet);
        order.verify(connection).setReadOnly(true);
        order.verify(statement).executeQuery();
        order.verify(resultSet).close();
        order.verify(statement).close();
        order.verify(connection).setReadOnly(true);
        order.verify(connection).close();
        verify(logger).info(
                eq("Query-by-Example audit provider={} queryHash={} queryLength={} durationMs={} rowCount={} outcome={}"),
                eq("999998"), anyString(), eq(38), anyLong(), eq(1), eq("success"));
    }

    @Test
    void shouldPrepareTheLiveProjectionOnTheSameReadOnlyConnection_whenAClinicExtendsItsTable() throws SQLException {
        var lookup = stubMappingColumns();
        String projection = "SELECT `id`, `clinicType`, `oscarName`, `cvcSnomedId`, `preferCVC` FROM CVCMapping";
        when(connection.prepareStatement(projection, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY))
                .thenReturn(statement);
        when(metadata.getColumnLabel(1)).thenReturn("clinicType");

        var result = reportData.execute("SELECT * FROM CVCMapping", properties, "999998");
        assertThat(result.html()).contains("clinicType", "42");
        var order = inOrder(connection, lookup, statement);
        order.verify(connection).setReadOnly(true);
        order.verify(lookup).executeQuery();
        order.verify(lookup).close();
        order.verify(connection).prepareStatement(projection, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
        order.verify(statement).executeQuery();
        order.verify(connection).close();
    }

    @Test
    void shouldBindTheOriginalParametersAfterResolvingColumns_whenStreamingATemplate() throws SQLException {
        var lookup = stubMappingColumns();
        var database = mock(DatabaseMetaData.class);
        when(connection.getMetaData()).thenReturn(database);
        when(database.getDatabaseProductName()).thenReturn("MariaDB");
        var sql = QueryByExampleSqlValidator.validateTemplateStatement(
                "SELECT m.* FROM CVCMapping m WHERE m.id = ?", properties);
        String projection = "SELECT m.`id`, m.`clinicType`, m.`oscarName`, m.`cvcSnomedId`, m.`preferCVC` "
                + "FROM CVCMapping m WHERE m.id = ?";
        when(connection.prepareStatement(projection, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY))
                .thenReturn(statement);

        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
        try (var rows = LegacyJdbcQuery.getBoundedReportResultSet(connection, sql, 10, deadline, 42)) {
            assertThat(rows.next()).isTrue();
            // Closing an unconsumed stream intentionally aborts and releases it asynchronously.
            assertThat(rows.next()).isFalse();
        }
        var order = inOrder(lookup, statement);
        order.verify(lookup).close();
        order.verify(statement).setObject(1, 42);
        order.verify(statement).executeQuery();
        order.verify(statement).close();
    }

    private PreparedStatement stubMappingColumns() throws SQLException {
        var lookup = mock(PreparedStatement.class);
        var columns = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(lookup);
        when(lookup.executeQuery()).thenReturn(columns);
        when(columns.next()).thenReturn(true, true, true, true, true, false);
        when(columns.getString(1)).thenReturn("id", "clinicType", "oscarName", "cvcSnomedId", "preferCVC");
        return lookup;
    }

    @Test
    @DisplayName("restores a writable connection after a successful query")
    void shouldRestoreWritableConnection_whenQuerySucceeds() throws SQLException {
        when(connection.isReadOnly()).thenReturn(false);

        reportData.execute("select demographic_no from demographic", properties, "999998");

        InOrder order = inOrder(connection, statement, resultSet);
        order.verify(connection).setReadOnly(true);
        order.verify(statement).executeQuery();
        order.verify(resultSet).close();
        order.verify(statement).close();
        order.verify(connection).setReadOnly(false);
        order.verify(connection).close();
    }

    @Test
    @DisplayName("reports a read-only setup failure without executing SQL")
    void shouldNotExecuteQuery_whenReadOnlySetupFails() throws SQLException {
        SQLException setupFailure = new SQLException("read-only setup failed");
        when(connection.isReadOnly()).thenReturn(false);
        doThrow(setupFailure).when(connection).setReadOnly(true);

        assertThatThrownBy(() -> reportData.execute(
                "select demographic_no from demographic", properties, "999998"))
                .isSameAs(setupFailure);

        verify(connection).setReadOnly(false);
        verify(connection).close();
        verify(connection, never()).prepareStatement(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("restores connection state after an unchecked read-only setup failure")
    void shouldRestoreConnection_whenReadOnlySetupThrowsRuntimeException() throws SQLException {
        IllegalStateException setupFailure = new IllegalStateException("read-only setup failed");
        when(connection.isReadOnly()).thenReturn(false);
        doThrow(setupFailure).when(connection).setReadOnly(true);

        assertThatThrownBy(() -> reportData.execute(
                "select demographic_no from demographic", properties, "999998"))
                .isSameAs(setupFailure);

        verify(connection).setReadOnly(false);
        verify(connection).close();
        verify(connection, never()).prepareStatement(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("reports a connection restore failure after a successful query")
    void shouldReportRestoreFailure_whenQuerySucceeds() throws SQLException {
        SQLException restoreFailure = new SQLException("restore failed");
        when(connection.isReadOnly()).thenReturn(false);
        doThrow(restoreFailure).when(connection).setReadOnly(false);
        Logger logger = mock(Logger.class);

        try (MockedStatic<MiscUtils> miscUtils = mockStatic(MiscUtils.class)) {
            miscUtils.when(MiscUtils::getLogger).thenReturn(logger);

            assertThatThrownBy(() -> reportData.execute(
                    "select demographic_no from demographic", properties, "999998"))
                    .isSameAs(restoreFailure);
        }

        verify(statement).executeQuery();
        verify(connection).setReadOnly(false);
        verify(connection).close();
        verify(logger).info(
                eq("Query-by-Example audit provider={} queryHash={} queryLength={} durationMs={} rowCount={} outcome={}"),
                eq("999998"), anyString(), eq(38), anyLong(), eq(1), eq("failed"));
    }

    @Test
    @DisplayName("preserves a timeout when restoring connection state also fails")
    void shouldPreserveTimeout_whenReadOnlyRestoreFails() throws SQLException {
        SQLTimeoutException timeout = new SQLTimeoutException("timed out");
        SQLException restoreFailure = new SQLException("restore failed");
        when(connection.isReadOnly()).thenReturn(false);
        when(statement.executeQuery()).thenThrow(timeout);
        doThrow(restoreFailure).when(connection).setReadOnly(false);

        assertThatThrownBy(() -> reportData.execute(
                "select demographic_no from demographic", properties, "999998"))
                .isSameAs(timeout)
                .satisfies(thrown -> assertThat(thrown.getSuppressed()).containsExactly(restoreFailure));

        verify(connection).setReadOnly(false);
        verify(connection).close();
    }

    @Test
    @DisplayName("preserves query failure when restoring state throws an unchecked exception")
    void shouldPreserveQueryFailure_whenRestoreThrowsRuntimeException() throws SQLException {
        SQLException queryFailure = new SQLException("query failed");
        IllegalStateException restoreFailure = new IllegalStateException("restore failed");
        when(connection.isReadOnly()).thenReturn(false);
        when(statement.executeQuery()).thenThrow(queryFailure);
        doThrow(restoreFailure).when(connection).setReadOnly(false);

        assertThatThrownBy(() -> reportData.execute(
                "select demographic_no from demographic", properties, "999998"))
                .isSameAs(queryFailure)
                .satisfies(thrown -> assertThat(thrown.getSuppressed()).containsExactly(restoreFailure));

        verify(connection).setReadOnly(false);
        verify(connection).close();
    }

    @Test
    @DisplayName("preserves query failure when restoring an originally read-only connection also fails")
    void shouldPreserveQueryFailure_whenOriginallyReadOnlyRestoreFails() throws SQLException {
        SQLException queryFailure = new SQLException("query failed");
        SQLException restoreFailure = new SQLException("restore failed");
        when(statement.executeQuery()).thenThrow(queryFailure);
        org.mockito.Mockito.doNothing().doThrow(restoreFailure).when(connection).setReadOnly(true);

        assertThatThrownBy(() -> reportData.execute(
                "select demographic_no from demographic", properties, "999998"))
                .isSameAs(queryFailure)
                .satisfies(thrown -> assertThat(thrown.getSuppressed()).containsExactly(restoreFailure));

        verify(connection, times(2)).setReadOnly(true);
        verify(connection).close();
    }

    @Test
    @DisplayName("renders duplicate column labels using their positional values")
    void shouldRenderPositionalValues_whenColumnLabelsAreDuplicated() throws SQLException {
        when(metadata.getColumnCount()).thenReturn(2);
        when(metadata.getColumnLabel(1)).thenReturn("id");
        when(metadata.getColumnLabel(2)).thenReturn("id");
        when(metadata.getColumnType(2)).thenReturn(Types.VARCHAR);
        when(resultSet.getCharacterStream(1)).thenAnswer(ignored -> new StringReader("first"));
        when(resultSet.getCharacterStream(2)).thenAnswer(ignored -> new StringReader("second"));

        RptResultStruct.StructuredResult result;
        try (ResultSet closeableResultSet = resultSet) {
            result = RptResultStruct.getStructureWithCount(closeableResultSet);
        }

        assertThat(result.html()).contains("first").contains("second");
        assertThat(result.rowCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("renders numeric columns without requesting an unsupported character stream")
    void shouldRenderUsingStringValue_whenColumnIsNumeric() throws SQLException {
        when(metadata.getColumnType(1)).thenReturn(Types.INTEGER);
        when(resultSet.getString(1)).thenReturn("42");

        RptResultStruct.StructuredResult result = RptResultStruct.getStructureWithCount(resultSet);

        assertThat(result.html()).contains("42");
        verify(resultSet).getString(1);
        verify(resultSet, never()).getCharacterStream(1);
    }

    @Test
    @DisplayName("truncates encoded result output at the configured character budget")
    void shouldTruncateEncodedOutput_whenCellExceedsCharacterBudget() throws SQLException {
        when(resultSet.getCharacterStream(1)).thenAnswer(ignored -> new StringReader("<".repeat(1_000)));

        RptResultStruct.StructuredResult result;
        try (ResultSet closeableResultSet = resultSet) {
            result = RptResultStruct.getStructureWithCount(closeableResultSet, 128);
        }

        assertThat(result.truncated()).isTrue();
        assertThat(result.rowCount()).isEqualTo(1);
        assertThat(result.html()).hasSizeLessThanOrEqualTo(128).endsWith("</td></tr></table>");
        assertThat(result.html()).contains("&lt;");
        String cell = result.html().substring(result.html().indexOf("<td>") + 4, result.html().indexOf("</td>"));
        assertThat(cell).matches("(?:&lt;)*…");
    }

    @Test
    @DisplayName("reports omitted rows when the result exceeds the rendering row limit")
    void shouldReportRowLimit_whenResultContainsAnotherRow() throws SQLException {
        when(resultSet.next()).thenReturn(true, true);

        RptResultStruct.StructuredResult result;
        try (ResultSet closeableResultSet = resultSet) {
            result = RptResultStruct.getStructureWithCount(closeableResultSet, 1_000, 1);
        }

        assertThat(result.rowCount()).isEqualTo(1);
        assertThat(result.rowLimitReached()).isTrue();
        assertThat(result.html()).contains("42");
    }

    @Test
    @DisplayName("does not report omitted rows when the result exactly reaches the row limit")
    void shouldNotReportRowLimit_whenResultExactlyMatchesLimit() throws SQLException {
        RptResultStruct.StructuredResult result;
        try (ResultSet closeableResultSet = resultSet) {
            result = RptResultStruct.getStructureWithCount(closeableResultSet, 1_000, 1);
        }

        assertThat(result.rowCount()).isEqualTo(1);
        assertThat(result.rowLimitReached()).isFalse();
    }

    @Test
    @DisplayName("reports a database privilege refusal as access denied and audits it as denied")
    void shouldReportAccessDenied_whenDatabaseRefusesTable() throws SQLException {
        SQLSyntaxErrorException refused = new SQLSyntaxErrorException(
                "SELECT command denied to user 'carlos_report'@'localhost' for table `carlos`.`security`", "42000", 1142);
        when(statement.executeQuery()).thenThrow(refused);
        Logger logger = mock(Logger.class);
        when(logger.isWarnEnabled()).thenReturn(true);

        try (MockedStatic<MiscUtils> miscUtils = mockStatic(MiscUtils.class)) {
            miscUtils.when(MiscUtils::getLogger).thenReturn(logger);

            assertThatThrownBy(() -> reportData.execute(
                    "select demographic_no from demographic", properties, "999998"))
                    .isInstanceOf(QueryByExampleAccessDeniedException.class)
                    .hasCause(refused)
                    .satisfies(thrown -> assertThat(thrown.getMessage()).doesNotContain("carlos_report"));
        }

        verify(connection).close();
        verify(logger).warn(
                eq("Query-by-Example refused by reporting account privileges provider={} queryHash={} errorCode={}"),
                eq("999998"), anyString(), eq(1142));
        verify(logger).info(
                eq("Query-by-Example audit provider={} queryHash={} queryLength={} durationMs={} rowCount={} outcome={}"),
                eq("999998"), anyString(), eq(38), anyLong(), eq(0), eq("denied"));
    }

    @Test
    @DisplayName("recognizes column, FILE and H2 rights refusals as access denied")
    void shouldRecognizeAccessDenied_forPrivilegeErrorCodes() {
        assertThat(QueryByExampleAccessDeniedException.isAccessDenied(new SQLException("column", "42000", 1143))).isTrue();
        assertThat(QueryByExampleAccessDeniedException.isAccessDenied(new SQLException("file", "42000", 1227))).isTrue();
        assertThat(QueryByExampleAccessDeniedException.isAccessDenied(new SQLException("h2", "90096", 90096))).isTrue();
        assertThat(QueryByExampleAccessDeniedException.isAccessDenied(
                new SQLException("wrapped", new SQLException("table", "42000", 1142)))).isTrue();
        assertThat(QueryByExampleAccessDeniedException.isAccessDenied(new SQLException("syntax", "42000", 1064))).isFalse();
        assertThat(QueryByExampleAccessDeniedException.isAccessDenied(null)).isFalse();
    }

    @Test
    @DisplayName("audits an unavailable reporting account without running the query")
    void shouldAuditUnavailable_whenReportingAccountCannotBeUsed() throws SQLException {
        ReportingAccountUnavailableException unavailable =
                new ReportingAccountUnavailableException("db_reporting_username is not set");
        RptByExampleData unprovisioned = new RptByExampleData(ignored -> {
            throw unavailable;
        });
        Logger logger = mock(Logger.class);
        when(logger.isWarnEnabled()).thenReturn(true);

        try (MockedStatic<MiscUtils> miscUtils = mockStatic(MiscUtils.class)) {
            miscUtils.when(MiscUtils::getLogger).thenReturn(logger);

            assertThatThrownBy(() -> unprovisioned.execute(
                    "select demographic_no from demographic", properties, "999998"))
                    .isSameAs(unavailable);
        }

        verify(logger).info(
                eq("Query-by-Example audit provider={} queryHash={} queryLength={} durationMs={} rowCount={} outcome={}"),
                eq("999998"), anyString(), eq(38), anyLong(), eq(0), eq("unavailable"));
        verify(logger).warn(
                "Query-by-Example unavailable provider={} reason={}; see docs/query-by-example-least-privilege.md",
                "999998", "db_reporting_username is not set");
        verify(connection, never()).prepareStatement(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("never falls back to the application account when no reporting account is configured")
    void shouldNotUseApplicationAccount_whenReportingAccountIsNotConfigured() {
        try (MockedStatic<LegacyJdbcQuery> legacy = mockStatic(LegacyJdbcQuery.class,
                org.mockito.Mockito.CALLS_REAL_METHODS)) {
            assertThatThrownBy(() -> new RptByExampleData(mock(LoggedInInfo.class), mock(SecurityInfoManager.class),
                    mock(ReportCohortAccessResolver.class)).execute(
                    "select demographic_no from demographic", properties, "999998"))
                    .isInstanceOf(ReportingAccountUnavailableException.class);

            legacy.verify(LegacyJdbcQuery::getConnection, never());
        }
    }

    @Test
    @DisplayName("runs the query a substituted validator accepts, so the database boundary can be tested alone")
    void shouldUseSubstitutedValidator_whenOneIsProvided() throws SQLException {
        when(connection.prepareStatement("select * from security",
                ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)).thenReturn(statement);
        RptByExampleData withoutDenylist = new RptByExampleData(ignored -> connection,
                (sql, ignoredProperties) -> LegacyJdbcQuery.trustedSelectSql(sql));

        RptByExampleData.QueryResult result = withoutDenylist.execute("select * from security", properties, "999998");

        assertThat(result.rowCount()).isEqualTo(1);
        assertThatThrownBy(() -> reportData.execute("select * from security", properties, "999998"))
                .isInstanceOf(QueryByExampleValidationException.class);
    }

    @Test
    @DisplayName("rejects unsafe SQL before acquiring a database connection")
    void shouldRejectBeforeConnecting_whenSqlIsUnsafe() throws SQLException {
        assertThatThrownBy(() -> reportData.execute("delete from demographic", properties, "999998"))
                .isInstanceOf(QueryByExampleValidationException.class);

        verify(connection, never()).prepareStatement(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }
}
