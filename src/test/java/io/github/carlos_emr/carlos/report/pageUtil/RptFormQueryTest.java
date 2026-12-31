/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ReportFilterDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.ReportFilter;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;

/**
 * Unit tests for {@link RptFormQuery} verifying strict bare-table allowlisting
 * against {@link EncounterFormDao} (rejecting cross-schema dots and unlisted tables)
 * and bind-parameter ordering across WHERE fragments (source #6628).
 */
@Tag("unit")
@Tag("report")
class RptFormQueryTest {

    private final ReportFilterDao reportFilters = mock(ReportFilterDao.class);
    private final EncounterFormDao encounterForms = mock(EncounterFormDao.class);
    private final RptFormQuery query = new RptFormQuery(null, reportFilters, encounterForms);

    @BeforeEach
    void registerEncounterFormAllowlist() {
        EncounterForm bcar = new EncounterForm();
        bcar.setFormTable("formBCAR");
        when(encounterForms.findAll()).thenReturn(List.of(bcar));
    }

    @Test
    @DisplayName("should reject dotted cross-schema report table names")
    void shouldRejectTableNames_withSchemaPrefix() {
        assertThatThrownBy(() -> query.validateTableName("schema.formBCAR"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid table name");
    }

    @Test
    @DisplayName("should reject unlisted non-form tables such as security")
    void shouldRejectUnlistedTableNames_whenNotInEncounterFormAllowlist() {
        assertThatThrownBy(() -> query.validateTableName("security"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid table name");
    }

    @Test
    @DisplayName("should accept demographic and allowlisted encounter form tables")
    void shouldAcceptAllowlistedBareTableNames_forFormAndDemographic() {
        query.validateTableName("demographic");
        query.validateTableName("formBCAR");
        query.validateTableName("  formBCAR  ");
    }

    @Test
    @DisplayName("should reject report table aliases because columns are qualified later")
    void shouldRejectTableAliases_whenColumnsAreQualifiedLater() {
        assertThatThrownBy(() -> query.validateTableName("formBCAR f"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid table name");
    }

    @Test
    @DisplayName("should reject injected report table names")
    void shouldRejectInjectedTableNames_whenTableNameContainsSql() {
        assertThatThrownBy(() -> query.validateTableName("formBCAR f, demographic d OR 1=1"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid table name");
    }

    @Test
    @DisplayName("should reject report table names with more than one dot")
    void shouldRejectTableNames_whenNameHasMultipleDots() {
        assertThatThrownBy(() -> query.validateTableName("db.schema.formBCAR"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid table name");
    }

    @Test
    @DisplayName("should reject dotted report table names even when whitespace-padded")
    void shouldRejectTableNames_whenPaddedNameHasDots() {
        assertThatThrownBy(() -> query.validateTableName("  schema.formBCAR  "))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid table name");
        assertThatThrownBy(() -> query.validateTableName("  db.schema.formBCAR  "))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid table name");
    }

    @Test
    @DisplayName("should return empty ParameterizedSql when fragment list is empty")
    void shouldReturnEmpty_whenFragmentListEmpty() {
        ParameterizedSql result = RptFormQuery.getQueryWhereParameterized(Collections.emptyList());

        assertThat(result.getSql()).isEmpty();
        assertThat(result.getParams()).isEmpty();
    }

    @Test
    @DisplayName("should return single fragment unchanged when only one fragment provided")
    void shouldReturnSingleFragment_unchanged() {
        ParameterizedSql frag = new ParameterizedSql("a=?", Arrays.asList("alpha"));

        ParameterizedSql result = RptFormQuery.getQueryWhereParameterized(
                Collections.singletonList(frag));

        assertThat(result.getSql()).isEqualTo("a=?");
        assertThat(result.getParams()).containsExactly("alpha");
    }

    @Test
    @DisplayName("should join multiple fragments with AND and preserve param order across fragments")
    void shouldJoinFragments_andPreserveParamOrder() {
        ParameterizedSql f1 = new ParameterizedSql("a=?", Arrays.asList("alpha"));
        ParameterizedSql f2 = new ParameterizedSql("b=? and c=?", Arrays.asList("bravo", "charlie"));
        ParameterizedSql f3 = new ParameterizedSql("d=?", Arrays.asList("delta"));

        ParameterizedSql result = RptFormQuery.getQueryWhereParameterized(Arrays.asList(f1, f2, f3));

        // SQL: fragments joined by " and "
        assertThat(result.getSql()).isEqualTo("a=? and b=? and c=? and d=?");
        // Params: flattened left-to-right, fragment order preserved
        assertThat(result.getParams()).containsExactly("alpha", "bravo", "charlie", "delta");
    }

    @Test
    @DisplayName("should satisfy ParameterizedSql invariant: ?-count equals param count")
    void shouldSatisfyPlaceholderCountInvariant_whenJoining() {
        ParameterizedSql f1 = new ParameterizedSql("a=?", Arrays.asList(1));
        ParameterizedSql f2 = new ParameterizedSql("b in (?,?,?)", Arrays.asList(2, 3, 4));

        ParameterizedSql result = RptFormQuery.getQueryWhereParameterized(Arrays.asList(f1, f2));

        long qCount = result.getSql().chars().filter(c -> c == '?').count();
        assertThat(qCount).isEqualTo(result.getParams().size());
    }

    @Test
    @DisplayName("should preserve binding ordering for fragments containing mixed quoted and unquoted placeholders")
    void shouldPreserveOrdering_forMixedQuotedUnquoted() {
        // Simulates what getWhereValueClauseParameterized would produce:
        // 'last_name=?' gets the string, 'age>?' gets the numeric
        ParameterizedSql lastNameFrag = new ParameterizedSql(
                "demographic.last_name=?", Arrays.asList("Smith"));
        ParameterizedSql ageFrag = new ParameterizedSql(
                "demographic.age>?", Arrays.asList("42"));

        ParameterizedSql result = RptFormQuery.getQueryWhereParameterized(
                Arrays.asList(lastNameFrag, ageFrag));

        assertThat(result.getSql()).isEqualTo("demographic.last_name=? and demographic.age>?");
        List<Object> params = result.getParams();
        assertThat(params).hasSize(2);
        assertThat(params.get(0)).isEqualTo("Smith"); // parent placeholder first
        assertThat(params.get(1)).isEqualTo("42");    // child placeholder second
    }

    @Test
    @DisplayName("should skip blank fragments to avoid stray conjunctions")
    void shouldSkipBlankFragments_toAvoidStrayConjunctions() {
        ParameterizedSql blank = new ParameterizedSql("", Collections.emptyList());
        ParameterizedSql f1 = new ParameterizedSql("a=?", Arrays.asList("alpha"));
        ParameterizedSql f2 = new ParameterizedSql("b=?", Arrays.asList("bravo"));

        // Blank fragment in between non-empty ones — should be skipped
        ParameterizedSql result = RptFormQuery.getQueryWhereParameterized(
                Arrays.asList(blank, f1, blank, f2, blank));

        assertThat(result.getSql()).isEqualTo("a=? and b=?");
        assertThat(result.getParams()).containsExactly("alpha", "bravo");
    }

    @Test
    @DisplayName("should return empty when all fragments are blank")
    void shouldReturnEmpty_whenAllFragmentsBlank() {
        ParameterizedSql blank1 = new ParameterizedSql("", Collections.emptyList());
        ParameterizedSql blank2 = new ParameterizedSql("  ", Collections.emptyList());

        ParameterizedSql result = RptFormQuery.getQueryWhereParameterized(
                Arrays.asList(blank1, blank2));

        assertThat(result.getSql()).isEmpty();
        assertThat(result.getParams()).isEmpty();
    }

    // ---- #5831: filter predicates come from the stored report filters, never the request ----

    private static ReportFilter storedFilter(int orderNo, String predicate, String dateFormat) {
        ReportFilter filter = new ReportFilter();
        filter.setOrderNo(orderNo);
        filter.setValue(predicate);
        filter.setDateFormat(dateFormat);
        return filter;
    }

    private void store(ReportFilter... filters) {
        when(reportFilters.findByReportIdAndStatus(7, 1)).thenReturn(List.of(filters));
    }

    @Test
    @DisplayName("should use the stored predicate of a ticked filter")
    void shouldUseStoredPredicate_ofATickedFilter() {
        store(storedFilter(2, "demographic.sex=${sex1}", ""));

        assertThat(query.checkedFilters(7, Set.of("2")))
                .containsExactly(new RptFormQuery.CheckedFilter("demographic.sex=${sex1}", ""));
    }

    @Test
    @DisplayName("should return only ticked filters, in stored order")
    void shouldReturnTickedFilters_inStoredOrder() {
        store(storedFilter(1, "a=${a1}", ""), storedFilter(2, "b=${b1}", ""), storedFilter(3, "c>=${startDate1}", "yyyy-MM-dd"));

        assertThat(query.checkedFilters(7, new LinkedHashSet<>(List.of("3", "1")))).containsExactly(
                new RptFormQuery.CheckedFilter("a=${a1}", ""),
                new RptFormQuery.CheckedFilter("c>=${startDate1}", "yyyy-MM-dd"));
    }

    @Test
    @DisplayName("should read a stored filter without a predicate or a date format as empty text")
    void shouldReadMissingText_asEmpty() {
        store(storedFilter(1, null, null), storedFilter(2, "  a=1 ", " yyyy "));

        assertThat(query.checkedFilters(7, Set.of("1", "2"))).containsExactly(
                new RptFormQuery.CheckedFilter("", ""), new RptFormQuery.CheckedFilter("a=1", "yyyy"));
    }

    @Test
    @DisplayName("should keep the first stored filter when two share an order number")
    void shouldKeepFirstStoredFilter_whenOrderNumbersRepeat() {
        store(storedFilter(1, "first=1", ""), storedFilter(1, "second=1", ""));

        assertThat(query.checkedFilters(7, Set.of("1")))
                .containsExactly(new RptFormQuery.CheckedFilter("first=1", ""));
    }

    @Test
    @DisplayName("should refuse a ticked filter the report does not define")
    void shouldRefuseTickedFilter_whenReportDoesNotDefineIt() {
        store(storedFilter(1, "a=1", ""));
        Set<String> ticked = Set.of("1", "99");

        assertThatThrownBy(() -> query.checkedFilters(7, ticked)).isInstanceOf(RptFormQuery.UnknownReportFilterException.class);
    }

    @Test
    @DisplayName("should return no filters when nothing is ticked")
    void shouldReturnNoFilters_whenNothingIsTicked() {
        store(storedFilter(1, "a=1", ""));

        assertThat(query.checkedFilters(7, Set.of())).isEmpty();
    }
}
