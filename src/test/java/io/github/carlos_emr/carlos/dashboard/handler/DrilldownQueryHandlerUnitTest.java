/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import java.io.InputStream;
import java.net.URL;
import java.util.List;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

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
 * Uses the diabetes_hba1c_in_range_test.xml template resource.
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

    private static final String FINAL_QUERY_STRING = "SELECT d.demographic_no AS 'Patient Id',d.first_name "
            + "AS 'First Name',d.last_name AS 'Last Name',CONCAT( month_of_birth, '-', date_of_birth, '-', year_of_birth ) "
            + "AS 'Date of Birth',a1c9number AS 'A1C 9 Months' FROM demographic d INNER JOIN dxresearch dxr "
            + "ON ( d.demographic_no = dxr.demographic_no) LEFT JOIN ( SELECT COUNT(*) "
            + "AS a1cnumber, demographicNo FROM measurements WHERE type LIKE \"A1C\" "
            + "AND ( DATE(dateObserved) BETWEEN DATE(?) AND now() ) AND demographicNo > 0 "
            + "AND providerNo LIKE ? GROUP BY demographicNo HAVING COUNT(demographicNo) > -1 ) A1C "
            + "ON (d.demographic_no = A1C.demographicNo) LEFT JOIN ( SELECT COUNT(*) AS 'a1c9number', demographicNo "
            + "FROM measurements WHERE type LIKE \"A1C\" AND demographicNo > 0 GROUP BY demographicNo "
            + "HAVING COUNT(demographicNo) > -1 ) A1C9 ON (d.demographic_no = A1C9.demographicNo) "
            + "WHERE d.patient_status LIKE ? AND dxr.coding_system LIKE \"icd9\" AND dxr.dxresearch_code "
            + "IN (?,?) AND dxr.status NOT LIKE \"%D%\" AND d.demographic_no > 0 AND d.last_name LIKE 'test' "
            + "AND ( ? <= ROUND( ABS( DATEDIFF( DATE( CONCAT(d.year_of_birth,\"-\",d.month_of_birth,\"-\",d.date_of_birth) ), "
            + "DATE( now() ) ) / 365.25 ) ) AND ? >= ROUND( ABS( DATEDIFF( DATE( CONCAT(d.year_of_birth,\"-\",d.month_of_birth,\"-\",d.date_of_birth) ), "
            + "DATE( now() ) ) / 365.25 ) ) )";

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
        URL url = Thread.currentThread().getContextClassLoader()
                .getResource("indicatorXMLTemplates/diabetes_hba1c_in_range_test.xml");
        byte[] byteArray;
        try (InputStream is = url.openStream()) {
            byteArray = IOUtils.toByteArray(is);
        }

        // Parse the template via IndicatorTemplateHandler
        IndicatorTemplateHandler indicatorTemplateHandler = new IndicatorTemplateHandler(byteArray);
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
    }

    @Test
    @DisplayName("should return built query matching expected SQL string")
    void shouldReturnBuiltQuery_matchingExpectedSqlString() {
        assertThat(drilldownQueryHandler.getQuery()).isEqualTo(FINAL_QUERY_STRING);
        assertThat(drilldownQueryHandler.getBoundQuery().parameters())
                .containsExactly("12-12-2012", "", "%AC%", "250", "430", 30L, 75L);
    }
}
