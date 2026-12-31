/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.dashboard.handler;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/** Executes both queries from one synthetic indicator against an isolated H2 database. */
@Tag("integration")
@Tag("dashboard")
@DisplayName("Dashboard indicator and drill-down provider selection")
class SyntheticIndicatorQueryIntegrationTest {

    static Stream<Arguments> providers() {
        return Stream.of(
                Arguments.of("999998", List.of(1, 3)),
                Arguments.of("999997", List.of(2)),
                Arguments.of("999996", List.of()));
    }

    @ParameterizedTest(name = "Provider {0} sees orders {1}")
    @MethodSource("providers")
    void shouldCountExactlyTheOrdersInTheDrilldown(String provider, List<Integer> expected) throws Exception {
        try (MockedStatic<SpringUtils> spring = Mockito.mockStatic(SpringUtils.class);
                SingleConnectionDataSource source = new SingleConnectionDataSource("jdbc:h2:mem:;MODE=MySQL", true)) {
            spring.when(() -> SpringUtils.getBean(DashboardManager.class)).thenReturn(Mockito.mock(DashboardManager.class));
            spring.when(() -> SpringUtils.getBean(DemographicExtDao.class)).thenReturn(Mockito.mock(DemographicExtDao.class));
            JdbcTemplate db = new JdbcTemplate(source);
            db.execute("CREATE TABLE test_open_orders (order_id INT PRIMARY KEY, carrier VARCHAR(10))");
            db.update("INSERT INTO test_open_orders VALUES (1, '999998'), (2, '999997'), (3, '999998')");

            byte[] fixture = new ClassPathResource("dashboard/synthetic-shared.xml").getContentAsByteArray();
            IndicatorTemplateHandler handler = new IndicatorTemplateHandler(fixture);
            assertThat(handler.isValidXML()).isTrue();
            IndicatorTemplateXML xml = handler.getIndicatorTemplateXML();
            xml.setProviderNo(provider);

            IndicatorQueryHandler summary = new IndicatorQueryHandler();
            summary.setParameters(xml.getIndicatorParameters());
            summary.setRanges(xml.getIndicatorRanges());
            DrilldownQueryHandler detail = new DrilldownQueryHandler();
            detail.setParameters(xml.getDrilldownParameters(null));
            detail.setRanges(xml.getDrilldownRanges());

            assertThat(run(db, summary.buildBoundQuery(xml.getIndicatorQuery()))).containsExactly(expected.size());
            assertThat(run(db, detail.buildBoundQuery(xml.getDrilldownQuery())))
                    .containsExactlyInAnyOrderElementsOf(expected);
        }
    }

    private static List<Integer> run(JdbcTemplate db, AbstractQueryHandler.BoundQuery query) {
        return db.queryForList(query.sql(), Integer.class, query.parameters().toArray());
    }
}
