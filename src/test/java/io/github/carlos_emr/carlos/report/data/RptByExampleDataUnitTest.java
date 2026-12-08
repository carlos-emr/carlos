/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLSyntaxErrorException;
import java.sql.SQLTimeoutException;
import java.sql.Types;
import java.util.List;
import java.util.Properties;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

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
        RptByExampleData.QueryResult result;
        try (LogCapture log = LogCapture.forLogger(RptByExampleData.class)) {
            result = reportData.execute(
                    "select demographic_no from demographic", properties, "999998");
            assertAudit(log, 1, "success");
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

        try (LogCapture log = LogCapture.forLogger(RptByExampleData.class)) {
            assertThatThrownBy(() -> reportData.execute(
                    "select demographic_no from demographic", properties, "999998"))
                    .isSameAs(restoreFailure);
            assertAudit(log, 1, "failed");
        }

        verify(statement).executeQuery();
        verify(connection).setReadOnly(false);
        verify(connection).close();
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

        try (LogCapture log = LogCapture.forLogger(RptByExampleData.class)) {
            assertThatThrownBy(() -> reportData.execute(
                    "select demographic_no from demographic", properties, "999998"))
                    .isInstanceOf(QueryByExampleAccessDeniedException.class)
                    .hasCause(refused)
                    .satisfies(thrown -> assertThat(thrown.getMessage()).doesNotContain("carlos_report"));

            Object[] denied = logged(log, Level.WARN,
                    "Query-by-Example refused by reporting account privileges provider={} queryHash={} errorCode={}");
            assertThat(denied).hasSize(3);
            assertThat(denied[0]).isEqualTo("999998");
            assertThat(denied[1]).isInstanceOf(String.class);
            assertThat(denied[2]).isEqualTo(1142);
            assertAudit(log, 0, "denied");
        }

        verify(connection).close();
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
        try (LogCapture log = LogCapture.forLogger(RptByExampleData.class)) {
            assertThatThrownBy(() -> unprovisioned.execute(
                    "select demographic_no from demographic", properties, "999998"))
                    .isSameAs(unavailable);

            assertAudit(log, 0, "unavailable");
            assertThat(logged(log, Level.WARN,
                    "Query-by-Example unavailable provider={} reason={}; see docs/query-by-example-least-privilege.md"))
                    .containsExactly("999998", "db_reporting_username is not set");
        }
        verify(connection, never()).prepareStatement(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("never falls back to the application account when no reporting account is configured")
    void shouldNotUseApplicationAccount_whenReportingAccountIsNotConfigured() {
        try (MockedStatic<LegacyJdbcQuery> legacy = mockStatic(LegacyJdbcQuery.class,
                org.mockito.Mockito.CALLS_REAL_METHODS)) {
            assertThatThrownBy(() -> new RptByExampleData().execute(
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

    // Logged lines are read with LogCapture, never by a static mock of MiscUtils: a class first loaded inside such a
    // mock keeps the mock as its static logger for the rest of the Surefire fork, and later tests capturing that class's
    // log then see nothing (PathValidationUtils, through ProviderSignatureImage2ActionUnitTest).
    private static final String AUDIT =
            "Query-by-Example audit provider={} queryHash={} queryLength={} durationMs={} rowCount={} outcome={}";

    /** The parameters of the one event logged at {@code level} with exactly {@code format}. */
    private static Object[] logged(LogCapture log, Level level, String format) {
        List<LogEvent> matching = log.events().stream()
                .filter(event -> event.getLevel() == level && format.equals(event.getMessage().getFormat()))
                .toList();
        assertThat(matching).as("%s events logged as: %s", level, format).hasSize(1);
        return matching.get(0).getMessage().getParameters();
    }

    /** The one audit line for provider 999998 and the 38-character test query. */
    private static void assertAudit(LogCapture log, int rowCount, String outcome) {
        Object[] audit = logged(log, Level.INFO, AUDIT);
        assertThat(audit).hasSize(6);
        assertThat(audit[0]).isEqualTo("999998");
        assertThat(audit[1]).isInstanceOf(String.class);
        assertThat(audit[2]).isEqualTo(38);
        assertThat(audit[3]).isInstanceOf(Long.class);
        assertThat(audit[4]).isEqualTo(rowCount);
        assertThat(audit[5]).isEqualTo(outcome);
    }
}
