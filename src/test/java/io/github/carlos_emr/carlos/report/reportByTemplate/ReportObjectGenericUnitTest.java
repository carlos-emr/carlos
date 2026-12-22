/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.reportByTemplate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

@Tag("unit")
@DisplayName("Report template SQL parameterization")
class ReportObjectGenericUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should bind wildcard text outside the SQL literal")
    void shouldBind_wildcardTextOutsideSqlLiteral() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from demographic where last_name like '%{name}%'",
                Map.of("name", new String[] {"Smith"}));

        assertThat(sql.getSql()).isEqualTo("select * from demographic where last_name like ?");
        assertThat(sql.getParams()).containsExactly("%Smith%");
    }

    @Test
    @DisplayName("should preserve escaped quotes in wildcard literals")
    void shouldPreserve_escapedQuotesInWildcardLiterals() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from demographic where last_name like 'O''%{name}%'",
                Map.of("name", new String[] {"Brien"}));

        assertThat(sql.getSql()).isEqualTo("select * from demographic where last_name like ?");
        assertThat(sql.getParams()).containsExactly("O'%Brien%");
    }

    @Test
    @DisplayName("should expand quoted list placeholders")
    void shouldExpand_quotedListPlaceholders() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from provider where provider_no in ('{providers}')",
                Map.of("providers", new String[] {"1", "2"}));

        assertThat(sql.getSql()).isEqualTo("select * from provider where provider_no in (?,?)");
        assertThat(sql.getParams()).containsExactly("1", "2");
    }

    @Test
    @DisplayName("should reject empty checkbox selections")
    void shouldReject_emptyCheckboxSelections() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from provider where provider_no in ({providers})",
                Map.of("providers:check", new String[] {""}));

        assertThat(sql.getSql()).isEmpty();
        assertThat(sql.getParams()).isEmpty();
    }

    @Test
    @DisplayName("should reject empty direct parameter values")
    void shouldReject_emptyDirectParameterValues() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from provider where provider_no in ({providers})",
                Map.of("providers", new String[0]));

        assertThat(sql.getSql()).isEmpty();
        assertThat(sql.getParams()).isEmpty();
    }

    @Test
    @DisplayName("should reject empty list parameter values")
    void shouldReject_emptyListParameterValues() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from provider where provider_no in ({providers})",
                Map.of("providers:list", new String[0]));

        assertThat(sql.getSql()).isEmpty();
        assertThat(sql.getParams()).isEmpty();
    }

    @Test
    @DisplayName("should reject a submitted report when a required parameter is absent")
    void shouldReject_whenRequiredParameterIsAbsent() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select provider_no from provider where provider_no in ({providers})", Map.of());

        assertThat(sql.getSql()).isEmpty();
        assertThat(sql.getParams()).isEmpty();
    }

    @Test
    @DisplayName("should fill every placeholder of one quoted value and bind it once")
    void shouldFillEveryPlaceholder_whenOneQuotedValueHoldsSeveral() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from appointment where appointment_date >= '{year}-{month}-01' and provider_no = {provider}",
                Map.of("year", new String[] {"2026"}, "month", new String[] {"03"}, "provider", new String[] {"999998"}));

        assertThat(sql.getSql()).isEqualTo("select * from appointment where appointment_date >= ? and provider_no = ?");
        assertThat(sql.getParams()).containsExactly("2026-03-01", "999998");
    }

    @Test
    @DisplayName("should keep the wildcards and escaped quotes between shared placeholders")
    void shouldKeepTheTextBetween_whenWildcardsSurroundSharedPlaceholders() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from demographic where last_name like 'O''%{prefix}%{suffix}%'",
                Map.of("prefix", new String[] {"FA"}, "suffix", new String[] {"KE"}));

        assertThat(sql.getSql()).isEqualTo("select * from demographic where last_name like ?");
        assertThat(sql.getParams()).containsExactly("O'%FA%KE%");
    }

    @Test
    @DisplayName("should refuse a list that shares a quoted value with another placeholder")
    void shouldReject_whenAListSharesAQuotedValue() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from appointment where appointment_date >= '{year}-{month}-01'",
                Map.of("year", new String[] {"2025", "2026"}, "month", new String[] {"03"}));

        assertThat(sql.getSql()).isEmpty();
        assertThat(sql.getParams()).isEmpty();
    }

    @Test
    @DisplayName("should refuse when a later placeholder of a shared quoted value has a field but no value")
    void shouldReject_whenASharedPlaceholderHasNoValue() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from appointment where appointment_date >= '{year}-{month}-01'",
                Map.of("year", new String[] {"2026"}, "month:check", new String[] {""}));

        assertThat(sql.getSql()).isEmpty();
        assertThat(sql.getParams()).isEmpty();
    }

    @Test
    @DisplayName("should keep brace text the request has no field for as part of the shared value")
    void shouldKeepBraceText_whenTheRequestHasNoFieldForIt() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        // A regular expression's count after a placeholder was bound as written before shared
        // values were filled; it must still be.
        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from demographic where hin regexp '^{prefix}[0-9]{2}$'",
                Map.of("prefix", new String[] {"FAKE"}));

        assertThat(sql.getSql()).isEqualTo("select * from demographic where hin regexp ?");
        assertThat(sql.getParams()).containsExactly("^FAKE[0-9]{2}$");
    }

    @Test
    @DisplayName("should fill the request's placeholders and keep other brace text in one shared value")
    void shouldFillOnlyRequestPlaceholders_whenBraceTextSharesTheValue() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from demographic where hin regexp '^{prefix}[0-9]{2,3}{suffix}$'",
                Map.of("prefix", new String[] {"FA"}, "suffix", new String[] {"KE"}));

        assertThat(sql.getSql()).isEqualTo("select * from demographic where hin regexp ?");
        assertThat(sql.getParams()).containsExactly("^FA[0-9]{2,3}KE$");
    }

    @Test
    @DisplayName("should leave a later placeholder the request has no field for as written, as before")
    void shouldLeaveThePlaceholderText_whenTheRequestHasNoFieldForALaterOne() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from appointment where appointment_date >= '{year}-{month}-01'",
                Map.of("year", new String[] {"2026"}));

        assertThat(sql.getSql()).isEqualTo("select * from appointment where appointment_date >= ?");
        assertThat(sql.getParams()).containsExactly("2026-{month}-01");
    }

    @Test
    @DisplayName("should still expand a list whose quoted value ends in brace text the request has no field for")
    void shouldExpandTheList_whenItsQuotedValueEndsInBraceText() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        // The list binds as it did before shared values were filled: one value per entry, each with
        // the text around the placeholder. Only a later placeholder the request fills refuses a list.
        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from billingservice where service_code regexp '^{codes}[0-9]{2}'",
                Map.of("codes:list", new String[] {"A0, B1"}));

        assertThat(sql.getSql()).isEqualTo("select * from billingservice where service_code regexp ?,?");
        assertThat(sql.getParams()).containsExactly("^A0[0-9]{2}", "^B1[0-9]{2}");
    }

    @Test
    @DisplayName("should keep the spaces inside each value of a list field and drop those around it")
    void shouldKeepTheSpacesInsideEachValue_whenAListIsTypedWithSpaces() {
        ReportObjectGeneric report = new ReportObjectGeneric();
        String[] typed = {" FAKE Clinic North ,FAKE  South,, \tFAKE East "};

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from site where name in ({sites})",
                Map.of("sites:list", typed));

        assertThat(sql.getSql()).isEqualTo("select * from site where name in (?,?,?)");
        assertThat(sql.getParams()).containsExactly("FAKE Clinic North", "FAKE  South", "FAKE East");
        // The request's own value is left as it was sent.
        assertThat(typed).containsExactly(" FAKE Clinic North ,FAKE  South,, \tFAKE East ");
    }

    @Test
    @DisplayName("should bind one list value with a space in it as one value")
    void shouldBindTheWholeValue_whenAListHoldsOneValueWithASpace() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from demographic where last_name in ('{names}')",
                Map.of("names:list", new String[] {"FAKE Van Patient"}));

        assertThat(sql.getSql()).isEqualTo("select * from demographic where last_name in (?)");
        assertThat(sql.getParams()).containsExactly("FAKE Van Patient");
    }

    @Test
    @DisplayName("should not run a report whose list field holds only commas and spaces")
    void shouldReject_whenAListFieldHoldsNoValue() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from provider where provider_no in ({providers})",
                Map.of("providers:list", new String[] {" , ,\t"}));

        assertThat(sql.getSql()).isEmpty();
        assertThat(sql.getParams()).isEmpty();
    }

    @Test
    @DisplayName("should bind a brace that is never closed after the only placeholder as written")
    void shouldKeepAnUnclosedBrace_whenItFollowsTheOnlyPlaceholder() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from demographic where last_name like '{name}%{'",
                Map.of("name", new String[] {"FAKE"}));

        assertThat(sql.getSql()).isEqualTo("select * from demographic where last_name like ?");
        assertThat(sql.getParams()).containsExactly("FAKE%{");
    }

    @Test
    @DisplayName("should not run a report whose list field arrives with no text")
    void shouldReject_whenAListFieldArrivesWithoutText() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        for (String[] sent : new String[][] {{}, {null}}) {
            ParameterizedSql sql = report.parameterizeTemplateSql(
                    "select * from provider where provider_no in ({providers})",
                    Map.of("providers:list", sent));

            assertThat(sql.getSql()).isEmpty();
            assertThat(sql.getParams()).isEmpty();
        }
    }

    @Test
    @DisplayName("should fill a later placeholder of a shared value from a list field with one value")
    void shouldFillTheSharedValue_whenALaterPlaceholderIsAListFieldWithOneValue() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from appointment where appointment_date >= '{year}-{month}-01'",
                Map.of("year", new String[] {"2026"}, "month:list", new String[] {" 03 "}));

        assertThat(sql.getSql()).isEqualTo("select * from appointment where appointment_date >= ?");
        assertThat(sql.getParams()).containsExactly("2026-03-01");
    }

    @Test
    @DisplayName("should refuse a later placeholder of a shared value that has more than one value")
    void shouldReject_whenALaterSharedPlaceholderHasSeveralValues() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from appointment where appointment_date >= '{year}-{month}-01'",
                Map.of("year", new String[] {"2026"}, "month", new String[] {"03", "04"}));

        assertThat(sql.getSql()).isEmpty();
        assertThat(sql.getParams()).isEmpty();
    }

    @Test
    @DisplayName("should keep a brace that is never closed in a shared value as written")
    void shouldKeepAnUnclosedBrace_whenItFollowsSharedPlaceholders() {
        ReportObjectGeneric report = new ReportObjectGeneric();

        ParameterizedSql sql = report.parameterizeTemplateSql(
                "select * from demographic where last_name like '{first}{second}%{'",
                Map.of("first", new String[] {"FA"}, "second", new String[] {"KE"}));

        assertThat(sql.getSql()).isEqualTo("select * from demographic where last_name like ?");
        assertThat(sql.getParams()).containsExactly("FAKE%{");
    }

    @Test
    @DisplayName("should split sequenced SQL only on semicolons outside literals")
    void shouldSplit_sequencedSqlOnlyOutsideLiterals() {
        assertThat(ReportObjectGeneric.splitSequencedSql(
                "select group_concat(name separator ';') from provider;select 'it'';works' as value"))
                .containsExactly(
                        "select group_concat(name separator ';') from provider",
                        "select 'it'';works' as value");
    }

    @Test
    @DisplayName("should ignore whitespace-only trailing sequenced SQL parts")
    void shouldIgnore_whitespaceOnlyTrailingSequencedSqlParts() {
        assertThat(ReportObjectGeneric.splitSequencedSql("select * from provider;\n  \t"))
                .containsExactly("select * from provider");
    }
    @Test
    void shouldPreserveLegacyJoinedValues_withNullElementsAndNullText() {
        try (var construction = org.mockito.Mockito.mockConstruction(ReportManager.class,
                (manager, context) -> org.mockito.Mockito.when(manager.getSQL("test"))
                        .thenReturn("select '{values}';select {values}"))) {
            ReportObjectGeneric report = new ReportObjectGeneric("test", "test");
            Map<String, String[]> params = Map.of("values", new String[] {"one", null, "null"});
            assertThat(report.getPreparedSQL(params))
                    .isEqualTo("select 'one','null','null';select one,null,null");
            assertThat(report.getPreparedSQL(0, params)).isEqualTo("select 'one','null','null'");
            assertThat(report.getPreparedSQL(1, params)).isEqualTo("select one,null,null");
        }
    }

    @Test
    void shouldPreserveEmptyLegacySelections_withNoJoinedElements() {
        try (var construction = org.mockito.Mockito.mockConstruction(ReportManager.class,
                (manager, context) -> org.mockito.Mockito.when(manager.getSQL("test"))
                        .thenReturn("select '{values}';select {values}"))) {
            ReportObjectGeneric report = new ReportObjectGeneric("test", "test");
            Map<String, String[]> params = Map.of("values", new String[0]);
            assertThat(report.getPreparedSQL(params)).isEqualTo("select '';select ");
            assertThat(report.getPreparedSQL(0, params)).isEqualTo("select ''");
            assertThat(report.getPreparedSQL(1, params)).isEqualTo("select ");
        }
    }

}
