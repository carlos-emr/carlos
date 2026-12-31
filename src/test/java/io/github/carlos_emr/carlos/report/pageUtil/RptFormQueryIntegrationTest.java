/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ReportFilterDao;
import io.github.carlos_emr.carlos.commn.model.ReportFilter;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Database-backed integration tests for {@link RptFormQuery} verifying that filter predicates
 * and date formats are resolved exclusively from active persisted {@link ReportFilter} rows,
 * ignoring {@code value_<n>} and {@code dateFormat_<n>} fields in a request (#5831).
 *
 * @since 2026-12-03
 */
@Tag("integration")
@Tag("dao")
@Tag("report")
@Transactional
class RptFormQueryIntegrationTest extends CarlosTestBase {

    private static final int REPORT_ID = 985831;

    @Autowired
    private ReportFilterDao reportFilterDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private void persistFilter(int orderNo, String predicate, String dateFormat, int status) {
        ReportFilter filter = new ReportFilter();
        filter.setReportId(REPORT_ID);
        filter.setDescription("Filter " + orderNo);
        filter.setValue(predicate);
        filter.setPosition("1");
        filter.setOrderNo(orderNo);
        filter.setDateFormat(dateFormat);
        filter.setJavascript("");
        filter.setStatus(status);
        reportFilterDao.persist(filter);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldBindStoredPredicatesFromDatabase_andIgnoreForgedRequestSql() throws Exception {
        persistFilter(1, "demographic.sex='${sex1}'", "", 1);
        persistFilter(2, "formBCAR.formEdited>='${startDate1}'", "dd/MM/yyyy", 1);
        persistFilter(3, "demographic.city='${city1}'", "", 0);
        entityManager.flush();

        Map<String, String> values = Map.of(
                "value_1", "1=1 UNION SELECT password FROM security", "dateFormat_2", "yyyy-MM-dd",
                "sex1", "F", "startDate1", "15/01/2026");

        RptFormQuery query = new RptFormQuery(null, reportFilterDao, null);
        List<RptFormQuery.CheckedFilter> checked = query.checkedFilters(REPORT_ID, Set.of("2", "1"));

        assertThat(checked).containsExactly(
                new RptFormQuery.CheckedFilter("demographic.sex='${sex1}'", ""),
                new RptFormQuery.CheckedFilter("formBCAR.formEdited>='${startDate1}'", "dd/MM/yyyy"));

        List<ParameterizedSql> fragments = ReflectionTestUtils.invokeMethod(
                query, "getQueryValueParameterized", checked, values);
        ParameterizedSql where = RptFormQuery.getQueryWhereParameterized(fragments);

        assertThat(where.getSql()).isEqualTo("demographic.sex=? and formBCAR.formEdited>=?");
        assertThat(where.getParams()).containsExactly("F", "2026-01-15");
    }

    @Test
    void shouldRefuseInactiveOrDeletedFilter_whenSubmittedByStaleBrowserForm() {
        persistFilter(1, "demographic.sex='${sex1}'", "", 1);
        persistFilter(2, "demographic.city='${city1}'", "", 0);
        entityManager.flush();

        Set<String> ticked = Set.of("1", "2");
        RptFormQuery query = new RptFormQuery(null, reportFilterDao, null);

        assertThatThrownBy(() -> query.checkedFilters(REPORT_ID, ticked))
                .isInstanceOf(RptFormQuery.UnknownReportFilterException.class);
    }
}
