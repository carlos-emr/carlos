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
