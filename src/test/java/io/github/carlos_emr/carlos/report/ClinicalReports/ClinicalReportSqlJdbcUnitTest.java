/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.ClinicalReports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;

import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;

@Tag("unit")
@DisplayName("Clinical report SQL JDBC boundary")
@ExtendWith(MockInvocationReleaseExtension.class)
class ClinicalReportSqlJdbcUnitTest {

    @Test
    @DisplayName("should reject unsafe numerator SQL before JDBC")
    void shouldRejectUnsafeNumeratorSql_beforeJdbc() {
        SQLNumerator numerator = new SQLNumerator();
        numerator.setSQL("select count(*) as count from demographic where demographic_no=${demographic_no}; drop table provider");

        assertThatThrownBy(() -> numerator.evaluate(null, "100"))
                .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(java.sql.SQLException.class);
    }

    @Test
    @DisplayName("should reject unsafe denominator SQL before JDBC")
    void shouldRejectUnsafeDenominatorSql_beforeJdbc() {
        SQLDenominator denominator = new SQLDenominator();
        denominator.setSQL("select demographic_no from demographic where provider_no=${provider_no}; drop table provider");
        Hashtable<String, String> replaceableValues = new Hashtable<>();
        replaceableValues.put("provider_no", "100");
        denominator.setReplaceableValues(replaceableValues);

        assertThatThrownBy(denominator::getDenominatorList)
                .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(java.sql.SQLException.class);
    }

    @Test
    @DisplayName("should parameterize numerator placeholders with regex metacharacters")
    void shouldParameterizeNumeratorPlaceholders_whenKeyContainsRegexMetacharacters() {
        SQLNumerator numerator = new SQLNumerator();
        numerator.processString = "demo+no";
        numerator.setSQL("select count(*) as count from demographic where demographic_no=${demo+no}");

        assertThat(numerator.parameterizedSqlForProcessString())
                .isEqualTo("select count(*) as count from demographic where demographic_no=?");
    }

    @Test
    void shouldFailVisibly_whenDenominatorTimesOut() {
        SQLDenominator denominator = new SQLDenominator();
        denominator.setSQL("select demographic_no from demographic");
        try (var queries = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.class)) {
            queries.when(() -> io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.identifierColumn(
                    org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(Object[].class)))
                    .thenThrow(new java.sql.SQLTimeoutException("synthetic timeout"));
            assertThatThrownBy(denominator::getDenominatorList).isInstanceOf(IllegalStateException.class)
                    .hasCauseInstanceOf(java.sql.SQLTimeoutException.class);
        }
    }

    @Test
    void shouldUseOnlyFirstMatchingRow_forNumeratorOutput() {
        SQLNumerator numerator = new SQLNumerator();
        numerator.setSQL("select demographic_no from demographic where demographic_no=${demographic_no}");
        numerator.parseOutputFields("demographic_no");
        var row = new io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.Row(
                java.util.Map.of("demographic_no", "42"), java.util.List.of("42"));
        var result = new io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.Result(
                java.util.List.of("demographic_no"), java.util.List.of(row));
        try (var queries = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.class)) {
            queries.when(() -> io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.readFirst(
                    org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(Object[].class))).thenReturn(result);
            assertThat(numerator.evaluate(null, "42")).isTrue();
            assertThat(numerator.getOutputValues()).containsEntry("demographic_no", "42");
            queries.verify(() -> io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.readFirst(
                    "select demographic_no from demographic where demographic_no=?", "42"));
        }
    }

    @Test
    void shouldAbortInsteadOfExcludingPatient_whenNumeratorTimesOut() {
        SQLNumerator numerator = new SQLNumerator();
        numerator.setSQL("select demographic_no from demographic");
        try (var queries = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.class)) {
            queries.when(() -> io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.readFirst(
                    org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(Object[].class)))
                    .thenThrow(new java.sql.SQLTimeoutException("synthetic timeout"));
            assertThatThrownBy(() -> numerator.evaluate(null, "42")).isInstanceOf(IllegalStateException.class)
                    .hasCauseInstanceOf(java.sql.SQLTimeoutException.class);
        }
    }

    @Test
    void shouldUseIdentifierBudgetAndSelectedColumn_forLargeClinicalPopulations() throws Exception {
        SQLDenominator denominator = new SQLDenominator();
        denominator.setSQL("select unrelated, demographic_no as patient from demographic where provider_no=${provider_no}");
        denominator.setResultString("patient");
        Hashtable<String, String> parameters = new Hashtable<>();
        parameters.put("provider_no", "42");
        denominator.setReplaceableValues(parameters);
        var rows = org.mockito.Mockito.mock(java.sql.ResultSet.class);
        var metadata = org.mockito.Mockito.mock(java.sql.ResultSetMetaData.class);
        org.mockito.Mockito.when(rows.getMetaData()).thenReturn(metadata);
        org.mockito.Mockito.when(rows.findColumn("patient")).thenReturn(2);
        org.mockito.Mockito.when(metadata.getColumnType(2)).thenReturn(java.sql.Types.INTEGER);
        var count = new java.util.concurrent.atomic.AtomicInteger();
        org.mockito.Mockito.when(rows.next()).thenAnswer(call -> count.getAndIncrement() < 10_001);
        org.mockito.Mockito.when(rows.getString(2)).thenReturn("  42  ").thenReturn(null).thenReturn("43");
        try (var jdbc = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.db.LegacyJdbcQuery.class)) {
            jdbc.when(() -> io.github.carlos_emr.carlos.db.LegacyJdbcQuery.getBoundedReportResultSet(
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(100_000),
                    org.mockito.ArgumentMatchers.eq(30), org.mockito.ArgumentMatchers.any(Object[].class))).thenReturn(rows);
            assertThat(denominator.getDenominatorList()).hasSize(10_001).startsWith("42", "", "43");
            jdbc.verify(() -> io.github.carlos_emr.carlos.db.LegacyJdbcQuery.trustedReportSelectSql(
                    "select unrelated, demographic_no as patient from demographic where provider_no=?"));
            jdbc.verify(() -> io.github.carlos_emr.carlos.db.LegacyJdbcQuery.getBoundedReportResultSet(
                    null, 100_000, 30, new Object[]{"42"}));
        }
        org.mockito.Mockito.verify(rows, org.mockito.Mockito.never()).getString(1);
        org.mockito.Mockito.verify(rows).close();
    }

    @Test
    void shouldRejectOversizedClinicalPopulations_insteadOfTruncatingIds() throws Exception {
        SQLDenominator denominator = new SQLDenominator();
        denominator.setSQL("select demographic_no from demographic");
        var rows = org.mockito.Mockito.mock(java.sql.ResultSet.class);
        var metadata = org.mockito.Mockito.mock(java.sql.ResultSetMetaData.class);
        org.mockito.Mockito.when(rows.getMetaData()).thenReturn(metadata);
        org.mockito.Mockito.when(rows.findColumn("demographic_no")).thenReturn(1);
        org.mockito.Mockito.when(metadata.getColumnType(1)).thenReturn(java.sql.Types.INTEGER);
        org.mockito.Mockito.when(rows.next()).thenReturn(true);
        org.mockito.Mockito.when(rows.getString(1)).thenReturn("42");
        try (var jdbc = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.db.LegacyJdbcQuery.class)) {
            jdbc.when(() -> io.github.carlos_emr.carlos.db.LegacyJdbcQuery.getBoundedReportResultSet(
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(100_000),
                    org.mockito.ArgumentMatchers.eq(30), org.mockito.ArgumentMatchers.any(Object[].class))).thenReturn(rows);
            assertThatThrownBy(denominator::getDenominatorList).isInstanceOf(IllegalStateException.class)
                    .hasCauseInstanceOf(io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery.LimitExceededException.class);
        }
        org.mockito.Mockito.verify(rows).close();
    }

    @Test
    @DisplayName("should bind the patient to a quoted placeholder, as the shipped numerators write it")
    void shouldBindThePatient_whenTheNumeratorQuotesThePlaceholder() {
        SQLNumerator numerator = new SQLNumerator();
        numerator.setSQL("select * from measurements m where m.demographicNo = '${demographic_no}' and m.type = 'A1C'");
        var row = new ConfiguredReportQuery.Row(Map.of("demographicNo", "42"), List.of("42"));
        var result = new ConfiguredReportQuery.Result(List.of("demographicNo"), List.of(row));
        try (var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.readFirst(anyString(), any(Object[].class))).thenReturn(result);

            assertThat(numerator.evaluate(null, "42")).isTrue();

            // Not "m.demographicNo = '?'", the text that every patient failed to match (#6942).
            queries.verify(() -> ConfiguredReportQuery.readFirst(
                    "select * from measurements m where m.demographicNo = ? and m.type = 'A1C'", "42"));
        }
    }

    @Test
    @DisplayName("should bind the provider to a quoted placeholder, as the shipped denominators write it")
    void shouldBindTheProvider_whenTheDenominatorQuotesThePlaceholder() {
        SQLDenominator denominator = new SQLDenominator();
        denominator.setSQL("select distinct demographic_no from demographic where patient_status = 'AC'"
                + " and provider_no = '${provider_no}'");
        Hashtable<String, String> values = new Hashtable<>();
        values.put("provider_no", "999998");
        denominator.setReplaceableValues(values);
        try (var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.identifierColumn(anyString(), anyString(), any(Object[].class)))
                    .thenReturn(List.of("42"));

            assertThat(denominator.getDenominatorList()).containsExactly("42");

            queries.verify(() -> ConfiguredReportQuery.identifierColumn(
                    "select distinct demographic_no from demographic where patient_status = 'AC' and provider_no = ?",
                    "demographic_no", "999998"));
        }
    }

    /** The ERROR lines a capture holds, as their messages. */
    private static List<String> errors(LogCapture log) {
        return log.events().stream().filter(event -> event.getLevel() == Level.ERROR)
                .map(event -> event.getMessage().getFormattedMessage()).toList();
    }

    /**
     * A row refusal or a deadline refusal (the user's to fix), or an ordinary query failure. Built before the
     * query class is mocked, so the refusal's own message is real.
     */
    private static SQLException failure(boolean refused, boolean timeout) {
        if (!refused) {
            return new SQLException("synthetic failure");
        }
        return timeout
                ? new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.TIME, 30,
                        new SQLTimeoutException("synthetic timeout"))
                : new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.ROWS, 10_000);
    }

    @ParameterizedTest(name = "refused: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should log a denominator failure as an error, but not a refusal, which the action logs as a warning")
    void shouldLogAnErrorOnlyForAFailure_whenTheDenominatorQueryThrows(boolean refused) {
        SQLDenominator denominator = new SQLDenominator();
        denominator.setSQL("select demographic_no from demographic");
        SQLException failure = failure(refused, false);
        try (LogCapture log = LogCapture.forLogger(SQLDenominator.class);
             var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.identifierColumn(anyString(), anyString(), any(Object[].class)))
                    .thenThrow(failure);
            assertThatThrownBy(denominator::getDenominatorList).isInstanceOf(IllegalStateException.class).hasCause(failure);
            assertThat(errors(log)).isEqualTo(refused ? List.of() : List.of("Clinical report denominator query failed"));
        }
    }

    @ParameterizedTest(name = "refused: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should log a numerator failure as an error, but not a deadline refusal")
    void shouldLogAnErrorOnlyForAFailure_whenTheNumeratorQueryThrows(boolean refused) {
        SQLNumerator numerator = new SQLNumerator();
        numerator.setSQL("select demographic_no from demographic");
        SQLException failure = failure(refused, true);
        try (LogCapture log = LogCapture.forLogger(SQLNumerator.class);
             var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.readFirst(anyString(), any(Object[].class))).thenThrow(failure);
            assertThatThrownBy(() -> numerator.evaluate(null, "42")).isInstanceOf(IllegalStateException.class).hasCause(failure);
            assertThat(errors(log)).isEqualTo(refused ? List.of() : List.of("Clinical report numerator query failed"));
        }
    }

    @ParameterizedTest(name = "count: {0}")
    @ValueSource(strings = {"0", "3"})
    @DisplayName("should count the patient in only when the count numerator, bound to the patient, finds rows")
    void shouldEvaluateTheCount_whenTheCountNumeratorQuotesThePlaceholder(String count) {
        SQLNumerator numerator = new SQLNumerator();
        numerator.setSQL("select count(*) as count from measurements m where m.demographicNo = '${demographic_no}'");
        var row = new ConfiguredReportQuery.Row(Map.of("count", count), List.of(count));
        var result = new ConfiguredReportQuery.Result(List.of("count"), List.of(row));
        try (var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.read(anyString(), any(Object[].class))).thenReturn(result);

            assertThat(numerator.evaluateOLD("42")).isEqualTo(!"0".equals(count));

            queries.verify(() -> ConfiguredReportQuery.read(
                    "select count(*) as count from measurements m where m.demographicNo = ?", "42"));
        }
    }

    @ParameterizedTest(name = "refused: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should log a count-based numerator failure as an error, but not a refusal")
    void shouldLogAnErrorOnlyForAFailure_whenTheCountNumeratorQueryThrows(boolean refused) {
        SQLNumerator numerator = new SQLNumerator();
        numerator.setSQL("select count(*) as count from demographic");
        SQLException failure = failure(refused, false);
        try (LogCapture log = LogCapture.forLogger(SQLNumerator.class);
             var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.read(anyString(), any(Object[].class))).thenThrow(failure);
            assertThatThrownBy(() -> numerator.evaluateOLD("42")).isInstanceOf(IllegalStateException.class).hasCause(failure);
            assertThat(errors(log)).isEqualTo(refused ? List.of() : List.of("Clinical report numerator query failed"));
        }
    }

    @Test
    @DisplayName("should log no error when a query never got a report session, which the report queue logs itself")
    void shouldLogNoError_whenNoReportSessionWasFree() {
        SQLException busy = new io.github.carlos_emr.carlos.utility.ReportCapacityException(4, 20);
        SQLDenominator denominator = new SQLDenominator();
        denominator.setSQL("select demographic_no from demographic");
        SQLNumerator numerator = new SQLNumerator();
        numerator.setSQL("select demographic_no from demographic");
        SQLNumerator countNumerator = new SQLNumerator();
        countNumerator.setSQL("select count(*) as count from demographic");
        try (LogCapture denominatorLog = LogCapture.forLogger(SQLDenominator.class);
             LogCapture numeratorLog = LogCapture.forLogger(SQLNumerator.class);
             var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.identifierColumn(anyString(), anyString(), any(Object[].class))).thenThrow(busy);
            queries.when(() -> ConfiguredReportQuery.readFirst(anyString(), any(Object[].class))).thenThrow(busy);
            queries.when(() -> ConfiguredReportQuery.read(anyString(), any(Object[].class))).thenThrow(busy);

            assertThatThrownBy(denominator::getDenominatorList).isInstanceOf(IllegalStateException.class).hasCause(busy);
            assertThatThrownBy(() -> numerator.evaluate(null, "42")).isInstanceOf(IllegalStateException.class).hasCause(busy);
            assertThatThrownBy(() -> countNumerator.evaluateOLD("42")).isInstanceOf(IllegalStateException.class).hasCause(busy);

            assertThat(errors(denominatorLog)).isEmpty();
            assertThat(errors(numeratorLog)).isEmpty();
        }
    }
}
