/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Migrated from legacy JUnit 4 test to JUnit 5 for the CARLOS EMR project (2026).
 */
package io.github.carlos_emr.carlos.dashboard.handler;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.core.io.ClassPathResource;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.dashboard.display.beans.GraphPlot;
import io.github.carlos_emr.carlos.dashboard.query.Parameter;
import io.github.carlos_emr.carlos.dashboard.query.RangeInterface;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Unit tests for {@link IndicatorQueryHandler}.
 *
 * <p>Tests query building from XML template parameters and ranges, and
 * the creation of graph plot data from query result maps.
 *
 * <p>Migrated from legacy JUnit 4 IndicatorQueryHandlerTest.
 *
 * @since 2026-03-07
 */
@Tag("unit")
@Tag("dashboard")
@DisplayName("IndicatorQueryHandler unit tests")
class IndicatorQueryHandlerUnitTest {

    private static final String EXPECTED_QUERY = "SELECT SUM(units > 8) AS surplus, SUM(units > 0) AS stocked "
            + "FROM (SELECT * FROM test_kites WHERE received >= DATE('2026-05-01') AND carrier LIKE '') AS shipment "
            + "WHERE model = \"007\" AND colour LIKE '%blue%' AND span BETWEEN 12 AND 48;";

    private static final String EXPECTED_BOUND_QUERY = "SELECT SUM(units > ?) AS surplus, SUM(units > ?) AS stocked "
            + "FROM (SELECT * FROM test_kites WHERE received >= DATE(?) AND carrier LIKE ?) AS shipment "
            + "WHERE model = ? AND colour LIKE '%blue%' AND span BETWEEN ? AND ?;";

    private static List<Parameter> parameters;
    private static List<RangeInterface> ranges;
    private static IndicatorQueryHandler indicatorQueryHandler;
    private static String altQueryString;
    private static List<GraphPlot[]> graphPlotList;
    private static MockedStatic<SpringUtils> springUtilsMock;

    @AfterAll
    static void tearDownAfterAll() {
        if (springUtilsMock != null) {
            springUtilsMock.close();
        }
    }

    @BeforeAll
    static void setUpBeforeAll() throws IOException {
        springUtilsMock = Mockito.mockStatic(SpringUtils.class);
        springUtilsMock.when(() -> SpringUtils.getBean(DashboardManager.class))
                .thenReturn(Mockito.mock(DashboardManager.class));
        springUtilsMock.when(() -> SpringUtils.getBean(DemographicExtDao.class))
                .thenReturn(Mockito.mock(DemographicExtDao.class));
        var fixture = new ClassPathResource("dashboard/synthetic-query.xml");

        // Parse the template via IndicatorTemplateHandler
        IndicatorTemplateHandler indicatorTemplateHandler = new IndicatorTemplateHandler(fixture.getContentAsByteArray());
        IndicatorTemplateXML indicatorTemplateXML = indicatorTemplateHandler.getIndicatorTemplateXML();
        String queryString = indicatorTemplateXML.getIndicatorQuery();

        parameters = indicatorTemplateXML.getIndicatorParameters();
        ranges = indicatorTemplateXML.getIndicatorRanges();

        indicatorQueryHandler = new IndicatorQueryHandler();

        // Build the query string step by step (same as legacy test)
        altQueryString = indicatorQueryHandler.filterQueryString(queryString);
        altQueryString = indicatorQueryHandler.addParameters(parameters, altQueryString);
        altQueryString = indicatorQueryHandler.addRanges(ranges, altQueryString);

        // Compare manual substitution with the JDBC query built by setQuery.
        indicatorQueryHandler.setParameters(parameters);
        indicatorQueryHandler.setRanges(ranges);
        indicatorQueryHandler.setQuery(queryString);

        // Create graph plots from mock results
        List<Object> results = new ArrayList<>();
        HashMap<Object, Object> resultmap = new HashMap<>();
        resultmap.put("", 1);
        resultmap.put("dennis", 2);
        resultmap.put("key", 3);
        resultmap.put("Unit", 4);
        resultmap.put("DOUBLE", 5);
        results.add(resultmap);

        graphPlotList = IndicatorQueryHandler.createGraphPlots(results);
    }

    @Test
    @DisplayName("should return parameters matching those set from template")
    void shouldReturnParameters_matchingThoseSetFromTemplate() {
        assertThat(indicatorQueryHandler.getParameters()).isEqualTo(parameters);
        assertThat(parameters).extracting(Parameter::getId)
                .containsExactly("provider", "since", "model", "target", "empty");
    }

    @Test
    @DisplayName("should build parameterized JDBC query with ordered bind values")
    void shouldReturnBuiltQuery_matchingExpectedSqlString() {
        AbstractQueryHandler.BoundQuery bound = indicatorQueryHandler.getBoundQuery();
        assertThat(bound).isNotNull();
        assertThat(indicatorQueryHandler.getQuery()).isEqualTo(bound.sql());
        assertThat(bound.sql()).isEqualTo(EXPECTED_BOUND_QUERY);
        assertThat(bound.validationSql()).isEqualTo(EXPECTED_BOUND_QUERY);
        assertThat(bound.inlinedExpressions()).isEmpty();
        assertThat(bound.parameters()).containsExactly(8L, 0L, "2026-05-01", "", "007", 12L, 48L);
    }

    @Test
    @DisplayName("should return ranges matching those set from template")
    void shouldReturnRanges_matchingThoseSetFromTemplate() {
        assertThat(indicatorQueryHandler.getRanges()).isEqualTo(ranges);
    }

    @Test
    @DisplayName("should return manually built query matching expected SQL string")
    void shouldReturnManuallyBuiltQuery_matchingExpectedSqlString() {
        assertThat(altQueryString).isEqualTo(EXPECTED_QUERY);
    }

    @Test
    void shouldKeepOriginalCounts_whenDisplayUsesPercentages() {
        var counts = new java.util.LinkedHashMap<String, Object>();
        counts.put("first", 2);
        counts.put("second", 6);

        var plots = IndicatorQueryHandler.createGraphPlots(List.of(counts), false).getFirst();

        assertThat(plots).extracting(GraphPlot::getNumerator).containsExactly(25.0, 75.0);
        assertThat(counts).containsEntry("first", 2).containsEntry("second", 6);
    }

    @Test
    @DisplayName("should return graph plots with total numerator of 14")
    void shouldReturnGraphPlots_withTotalNumeratorOf14() {
        Double total = 0.0;
        for (GraphPlot[] plot : graphPlotList) {
            Double subtotal = 0.0;
            for (GraphPlot graphPlot : plot) {
                subtotal = subtotal + graphPlot.getNumerator();
            }
            total = total + subtotal;
        }
        assertThat(total).isEqualTo(Double.valueOf(14));
    }

    @Test
    @DisplayName("createOriginalGraphPlots emits strict JSON for several rows, odd labels and null values")
    void shouldEmitStrictJson_forOriginalGraphPlotsOfAnyShape() throws Exception {
        java.util.Map<String, Object> first = new java.util.LinkedHashMap<>();
        first.put("A", new java.math.BigDecimal("1"));
        first.put("it's \"B\"", 2L);
        java.util.Map<String, Object> second = new java.util.LinkedHashMap<>();
        second.put("C", null);
        second.put("D", 3.5);

        String json = IndicatorQueryHandler.createOriginalGraphPlots(List.of(first, second));

        com.fasterxml.jackson.databind.JsonNode tree = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
        assertThat(tree.get("results")).hasSize(4);
        assertThat(tree.at("/results/0/A").asInt()).isEqualTo(1);
        assertThat(tree.at("/results/1").fieldNames().next()).isEqualTo("it's \"B\"");
        assertThat(tree.at("/results/1").elements().next().asInt()).isEqualTo(2);
        assertThat(tree.at("/results/2/C").isNull()).isTrue();
        assertThat(tree.at("/results/3/D").asDouble()).isEqualTo(3.5);
    }

    @Test
    @DisplayName("createOriginalGraphPlots is valid JSON with no rows or a row without columns")
    void shouldEmitEmptyResults_whenThereAreNoRowsOrColumns() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        assertThat(mapper.readTree(IndicatorQueryHandler.createOriginalGraphPlots(List.of())).get("results")).isEmpty();
        assertThat(mapper.readTree(IndicatorQueryHandler.createOriginalGraphPlots(List.of(new HashMap<String, Object>())))
                .get("results")).isEmpty();
    }
}
