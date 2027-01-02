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
package io.github.carlos_emr.carlos.report.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.QueryByExampleAccessDeniedException;
import io.github.carlos_emr.carlos.report.data.QueryByExampleScopeRefusedException;
import io.github.carlos_emr.carlos.report.data.QueryByExampleValidationException;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.report.data.ReportingAccountUnavailableException;
import io.github.carlos_emr.carlos.report.data.ReportingConnectionService;
import io.github.carlos_emr.carlos.report.data.RptByExampleData;
import io.github.carlos_emr.carlos.report.service.QueryByExampleService.Problem;
import io.github.carlos_emr.carlos.report.service.QueryByExampleService.Run;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Every Query by Example run leaves exactly one row in the {@code log} audit table, whatever its
 * outcome, written by the signed-in user in a transaction of its own. The row carries the query's hash,
 * length, duration, row count and outcome, never the SQL text, a result value or a patient.
 */
@DisplayName("Runs of Query by Example")
@Tag("unit")
@Tag("report")
class QueryByExampleServiceUnitTest extends CarlosUnitTestBase {
    /** A query whose text must never reach the audit row; the marker is what a leak would carry. */
    private static final String SQL = "select demographic_no from demographic where last_name = 'FAKE-QBE-MARKER'";
    private static final String HASH = sha256(SQL);

    private final QueryByExampleHistoryService history = mock(QueryByExampleHistoryService.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReportCohortAccessResolver cohortAccessResolver = mock(ReportCohortAccessResolver.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final QueryByExampleService queries = new QueryByExampleService(history, rights, cohortAccessResolver);
    private final Map<String, String> previous = new HashMap<>();

    @BeforeEach
    void setUp() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        configure(QueryByExampleService.ENABLED_PROPERTY, "true");
    }

    @AfterEach
    void restoreSettings() {
        previous.forEach(QueryByExampleServiceUnitTest::set);
    }

    @Test
    void shouldWriteOneSuccessRowWithTheQueryMetadataAndNoSqlText_whenTheQueryRuns() {
        RptByExampleData.QueryResult found = new RptByExampleData.QueryResult("<table></table>", 1, false, false, 23);

        assertThat(runReturning(found)).isEqualTo(new Run(found, null, false));

        verify(history).add("999998", SQL);
        assertThat(theOneAuditRow()).isEqualTo(
                "queryHash=" + HASH + " queryLength=" + SQL.length() + " durationMs=23 rowCount=1 outcome=success");
    }

    /** The user keeps the result, and the log says why the history is incomplete, without the query. */
    @Test
    void shouldWriteOneHistoryFailedRowInsteadOfASuccessRow_whenTheHistoryCannotBeSaved() {
        doThrow(new IllegalStateException("FAKE-QBE-MARKER not written")).when(history).add("999998", SQL);
        RptByExampleData.QueryResult found = new RptByExampleData.QueryResult("<table></table>", 4, false, false, 31);

        try (LogCapture log = LogCapture.forLogger(QueryByExampleService.class)) {
            assertThat(runReturning(found)).isEqualTo(new Run(found, null, true));

            assertThat(log.messages()).singleElement().asString()
                    .contains("history of Query by Example", "IllegalStateException").doesNotContain("FAKE-QBE-MARKER");
        }
        // One row per run: the run's final outcome, not a success row followed by a second one.
        assertThat(theOneAuditRow()).isEqualTo(
                "queryHash=" + HASH + " queryLength=" + SQL.length() + " durationMs=31 rowCount=4 outcome=history_failed");
    }

    static List<Arguments> refusedAndFailedRuns() {
        return List.of(
                Arguments.of(new QueryByExampleValidationException("Only SELECT statements are allowed"), "rejected",
                        Problem.INVALID),
                Arguments.of(new ReportingAccountUnavailableException("db_reporting_username is not set"), "unavailable",
                        Problem.ACCOUNT_UNAVAILABLE),
                Arguments.of(new QueryByExampleAccessDeniedException(new SQLException("SELECT command denied", "42000", 1142)),
                        "denied", Problem.ACCESS_DENIED),
                Arguments.of(new QueryByExampleScopeRefusedException(QueryByExampleScopeRefusedException.Reason.ACCOUNT_SCOPE),
                        "denied", Problem.ACCOUNT_SCOPE),
                Arguments.of(new QueryByExampleScopeRefusedException(
                        QueryByExampleScopeRefusedException.Reason.PATIENT_RESTRICTED_SHAPE),
                        "denied", Problem.PATIENT_RESTRICTED_SHAPE),
                Arguments.of(new SQLTimeoutException("Query execution was interrupted"), "timeout", Problem.TIMEOUT),
                Arguments.of(new SQLException("Unknown column", "42S22", 1054), "failed", Problem.FAILED),
                Arguments.of(new IllegalStateException("renderer failed"), "failed", Problem.FAILED));
    }

    @ParameterizedTest
    @MethodSource("refusedAndFailedRuns")
    void shouldWriteOneRowNamingTheOutcome_whenTheRunIsRefusedOrFails(Exception failure, String outcome, Problem problem) {
        try (MockedConstruction<RptByExampleData> reportData = mockConstruction(RptByExampleData.class,
                (mock, context) -> when(mock.execute(eq(SQL), any(Properties.class), eq("999998"))).thenThrow(failure))) {
            assertThat(queries.run(user, SQL)).isEqualTo(new Run(null, problem, false));
            assertThat(reportData.constructed()).hasSize(1);
        }

        assertThat(theOneAuditRow()).matches("queryHash=" + HASH + " queryLength=" + SQL.length()
                + " durationMs=\\d+ rowCount=0 outcome=" + Pattern.quote(outcome));
        verifyNoInteractions(history);
    }

    /** The row counts the rows that were shown, never those that were left out. */
    @Test
    void shouldNotCountTheRowsLeftOut_inTheAuditRow() {
        runReturning(new RptByExampleData.QueryResult("<table></table>", 3, false, false, 23, 2, false));

        assertThat(theOneAuditRow()).isEqualTo(
                "queryHash=" + HASH + " queryLength=" + SQL.length() + " durationMs=23 rowCount=3 outcome=success");
    }

    @Test
    void shouldWriteOneRejectedRow_whenNoSqlIsSubmitted() {
        assertThat(notRunning("   ")).isEqualTo(new Run(null, Problem.INVALID, false));

        assertThat(theOneAuditRow()).isEqualTo(
                "queryHash=" + sha256("   ") + " queryLength=3 durationMs=0 rowCount=0 outcome=rejected");
        verifyNoInteractions(history);
    }

    @Test
    void shouldWriteOneDisabledRow_whenQueryByExampleIsTurnedOff() {
        configure(QueryByExampleService.ENABLED_PROPERTY, "false");

        assertThat(notRunning(SQL)).isEqualTo(new Run(null, Problem.DISABLED, false));

        assertThat(theOneAuditRow()).isEqualTo(
                "queryHash=" + HASH + " queryLength=" + SQL.length() + " durationMs=0 rowCount=0 outcome=disabled");
        verifyNoInteractions(history);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" ", "TRUE", " yes ", "On"})
    void shouldRunTheQuery_withTheSettingOnOrAbsent(String setting) {
        configure(QueryByExampleService.ENABLED_PROPERTY, setting);

        assertThat(runReturning(new RptByExampleData.QueryResult("", 0, false, false, 1)).problem()).isNull();
    }

    @Test
    void shouldStillGiveTheResult_whenTheAuditRowCannotBeWritten() {
        logActionMock.when(() -> LogAction.addLogSynchronousInNewTransaction(any(LoggedInInfo.class), any(), any(), any(),
                any(), any())).thenThrow(new IllegalStateException("audit store unavailable"));
        RptByExampleData.QueryResult found = new RptByExampleData.QueryResult("<table></table>", 1, false, false, 23);

        // The query ran and its history was saved: an audit failure must not turn that into an error page.
        assertThat(runReturning(found)).isEqualTo(new Run(found, null, false));
        verify(history).add("999998", SQL);
    }

    /** Known from the settings, before anything is typed: no connection and no audit row. */
    @ParameterizedTest
    @CsvSource({"true,'',true", "true,carlos_report,false", "false,'',false"})
    void shouldKnowTheMissingAccount_beforeAQueryRuns(String enabled, String account, boolean missing) {
        configure(QueryByExampleService.ENABLED_PROPERTY, enabled);
        configure("db_uri", "jdbc:mysql://127.0.0.1:3306/");
        configure("db_name", "carlos?zeroDateTimeBehavior=round");
        configure("db_username", "carlos");
        configure(ReportingConnectionService.USERNAME_PROPERTY, account);
        configure(ReportingConnectionService.PASSWORD_PROPERTY, account.isEmpty() ? "" : "test-" + UUID.randomUUID());

        try (MockedConstruction<RptByExampleData> reportData = mockConstruction(RptByExampleData.class)) {
            assertThat(queries.knownProblem().orElse(null)).isEqualTo(missing ? Problem.ACCOUNT_UNAVAILABLE : null);
            assertThat(reportData.constructed()).isEmpty();
        }
        logActionMock.verifyNoInteractions();
    }

    /** What a query may show depends on the user and their rights, so both go into the run. */
    private Run runReturning(RptByExampleData.QueryResult result) {
        try (MockedConstruction<RptByExampleData> reportData = mockConstruction(RptByExampleData.class, (mock, context) -> {
            assertThat(context.arguments()).isEqualTo(List.of(user, rights, cohortAccessResolver));
            when(mock.execute(eq(SQL), any(Properties.class), eq("999998"))).thenReturn(result);
        })) {
            Run run = queries.run(user, SQL);
            assertThat(reportData.constructed()).hasSize(1);
            return run;
        }
    }

    private Run notRunning(String sql) {
        try (MockedConstruction<RptByExampleData> reportData = mockConstruction(RptByExampleData.class)) {
            Run run = queries.run(user, sql);
            assertThat(reportData.constructed()).isEmpty();
            return run;
        }
    }

    private void configure(String key, String value) {
        if (!previous.containsKey(key)) {
            previous.put(key, CarlosProperties.getInstance().getProperty(key));
        }
        set(key, value);
    }

    private static void set(String key, String value) {
        if (value == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, value);
        }
    }

    /**
     * The data of the single audit row the run wrote: read/query_by_example, by the signed-in
     * user, with no content id and no patient, in a transaction of its own (never the asynchronous
     * or caller-transaction variants), and no other audit call.
     */
    private String theOneAuditRow() {
        ArgumentCaptor<String> data = ArgumentCaptor.forClass(String.class);
        logActionMock.verify(() -> LogAction.addLogSynchronousInNewTransaction(eq(user), eq(LogConst.READ),
                eq(LogConst.CON_QUERY_BY_EXAMPLE), isNull(), isNull(), data.capture()));
        logActionMock.verifyNoMoreInteractions();
        assertThat(data.getValue()).doesNotContain("FAKE-QBE-MARKER", "select");
        return data.getValue();
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
