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
import io.github.carlos_emr.carlos.dashboard.query.Column;
import io.github.carlos_emr.carlos.dashboard.query.DrillDownAction;
import io.github.carlos_emr.carlos.dashboard.query.Parameter;
import io.github.carlos_emr.carlos.dashboard.query.RangeInterface;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Unit tests for {@link DrilldownQueryHandler}.
 *
 * <p>Tests that the drilldown query handler correctly stores and builds
 * queries from indicator template XML parameters, ranges, columns, and actions.
 *
 * <p>Migrated from legacy JUnit 4 DrilldownQueryHandlerTest.
 *
 * @since 2026-03-07
 */
@Tag("unit")
@Tag("dashboard")
@DisplayName("DrilldownQueryHandler unit tests")
class DrilldownQueryHandlerUnitTest {

    private static List<Column> columns;
    private static List<Parameter> parameters;
    private static List<RangeInterface> ranges;
    private static List<DrillDownAction> actions;
    private static DrilldownQueryHandler drilldownQueryHandler;
    private static MockedStatic<SpringUtils> springUtilsMock;

    private static final String FINAL_QUERY_STRING = "SELECT bin_id AS 'Bin ID',model AS 'Model',"
            + "maker_mark AS 'Maker''s mark',span AS 'Wingspan',units AS 'Units' "
            + "FROM (SELECT * FROM test_kites WHERE received >= DATE(?) AND carrier LIKE ?) AS shipment "
            + "WHERE colour LIKE ? AND model IN (?,?) AND span BETWEEN ? AND ?";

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

        columns = indicatorTemplateXML.getDrilldownDisplayColumns();
        ranges = indicatorTemplateXML.getDrilldownRanges();
        parameters = indicatorTemplateXML.getDrilldownParameters("null");
        actions = indicatorTemplateXML.getDrilldownActions();

        drilldownQueryHandler = new DrilldownQueryHandler();
        drilldownQueryHandler.setColumns(columns);
        drilldownQueryHandler.setParameters(parameters);
        drilldownQueryHandler.setRanges(ranges);
        drilldownQueryHandler.setActions(actions);
        drilldownQueryHandler.setQuery(indicatorTemplateXML.getDrilldownQuery());
    }

    @Test
    void shouldFormatOnlyMarkedContactColumns_whenBuildingTheDisplayTable() {
        String stored = "+14165550100;ext=02";
        var raw = java.util.Map.of("ID", "10", "Home", stored, "Note", stored);
        String[] visible = DrilldownQueryHandler.tableRow(raw, new String[]{"ID", "Home", "Note"},
                java.util.Set.of("Home"));
        assertThat(visible).containsExactly("10", "416-555-0100 ext. 02", stored);
        assertThat(raw.get("Home")).isEqualTo(stored);
    }

    @Test
    @DisplayName("should return columns matching those set from template")
    void shouldReturnColumns_matchingThoseSetFromTemplate() {
        assertThat(drilldownQueryHandler.getColumns()).isEqualTo(columns);
        assertThat(columns).extracting(Column::isPrimary).containsExactly(true, false, false, false, false);
    }

    @Test
    @DisplayName("should return ranges matching those set from template")
    void shouldReturnRanges_matchingThoseSetFromTemplate() {
        assertThat(drilldownQueryHandler.getRanges()).isEqualTo(ranges);
    }

    @Test
    @DisplayName("should return actions matching those set from template")
    void shouldReturnActions_matchingThoseSetFromTemplate() {
        assertThat(drilldownQueryHandler.getActions()).isEqualTo(actions);
        assertThat(actions).extracting(DrillDownAction::getId).containsExactly("inspect");
    }

    @Test
    @DisplayName("should return built query matching expected SQL string")
    void shouldReturnBuiltQuery_matchingExpectedSqlString() {
        AbstractQueryHandler.BoundQuery bound = drilldownQueryHandler.getBoundQuery();
        assertThat(bound).isNotNull();
        assertThat(drilldownQueryHandler.getQuery()).isEqualTo(bound.sql());
        assertThat(bound.sql()).isEqualTo(FINAL_QUERY_STRING);
        assertThat(bound.validationSql()).isEqualTo(FINAL_QUERY_STRING);
        assertThat(bound.inlinedExpressions()).isEmpty();
        assertThat(bound.parameters()).containsExactly("2026-05-01", "", "%blue%", "007", "012", 12L, 48L);
    }
}
