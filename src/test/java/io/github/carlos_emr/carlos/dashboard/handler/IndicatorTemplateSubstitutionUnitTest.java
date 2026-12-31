/**
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.dashboard.handler;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.core.io.ClassPathResource;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.dashboard.query.Column;
import io.github.carlos_emr.carlos.dashboard.query.Parameter;
import io.github.carlos_emr.carlos.dashboard.query.RangeInterface;
import io.github.carlos_emr.carlos.dashboard.query.RangeLowerLimit;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Checks that provider parameters, ranges and multi-value filters in synthetic indicator
 * templates produce the same SQL as the original substitution algorithm for ordinary inputs.
 *
 * @since 2026-09-24
 */
@DisplayName("Indicator template substitution parity")
@Tag("unit")
@Tag("dashboard")
class IndicatorTemplateSubstitutionUnitTest {

    private static final String PLACE_HOLDER_PATTERN = "(\\$){1}(\\{){1}( )*##( )*(\\}){1}";
    private static final String PROVIDER_NO = "999998";

    private static MockedStatic<SpringUtils> springUtilsMock;

    @BeforeAll
    static void setUpSpringUtils() {
        springUtilsMock = Mockito.mockStatic(SpringUtils.class);
        springUtilsMock.when(() -> SpringUtils.getBean(DashboardManager.class))
                .thenReturn(Mockito.mock(DashboardManager.class));
        springUtilsMock.when(() -> SpringUtils.getBean(DemographicExtDao.class))
                .thenReturn(Mockito.mock(DemographicExtDao.class));
    }

    @AfterAll
    static void closeSpringUtils() {
        if (springUtilsMock != null) {
            springUtilsMock.close();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"synthetic-template.xml", "synthetic-query.xml", "synthetic-shared.xml"})
    @DisplayName("should match legacy SQL substitution for synthetic templates")
    void shouldMatchLegacySubstitution_forSyntheticTemplate(String file) throws Exception {
        byte[] fixture = new ClassPathResource("dashboard/" + file).getContentAsByteArray();
        IndicatorTemplateXML xml = new IndicatorTemplateHandler(fixture).getIndicatorTemplateXML();
        xml.setProviderNo(PROVIDER_NO);

        List<Parameter> indicatorParameters = xml.getIndicatorParameters();
        List<RangeInterface> indicatorRanges = xml.getIndicatorRanges();
        List<Parameter> drilldownParameters = xml.getDrilldownParameters(null);
        List<RangeInterface> drilldownRanges = xml.getDrilldownRanges();

        String indicatorSql = assertParity(xml.getIndicatorQuery(), indicatorParameters, indicatorRanges);
        // Both algorithms could leave the same placeholder unresolved.
        assertThat(indicatorSql).doesNotContain("${");
        String drilldownSql = assertParity(xml.getDrilldownQuery(), drilldownParameters, drilldownRanges);
        assertThat(drilldownSql).doesNotContain("${");

        // Column definitions are substituted too (columns are expanded before parameters).
        StringBuilder columnText = new StringBuilder();
        for (List<Column> columns : List.of(nullSafe(xml.getDrilldownDisplayColumns()),
                nullSafe(xml.getDrilldownExportColumns()))) {
            for (Column column : columns) {
                columnText.append(column.getName()).append(" AS '").append(column.getTitle()).append("'\n");
            }
        }
        assertParity(columnText.toString(), drilldownParameters, drilldownRanges);
    }

    private static <T> List<T> nullSafe(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static String assertParity(String query, List<Parameter> parameters, List<RangeInterface> ranges) {
        if (query == null) {
            return null;
        }
        IndicatorQueryHandler handler = new IndicatorQueryHandler();
        String actual = query;
        String expected = query;
        if (parameters != null) {
            actual = handler.addParameters(parameters, actual);
            for (Parameter parameter : parameters) {
                expected = expected.replaceAll(pattern(parameter.getId()), legacyParseParameterValue(parameter.getValue()));
            }
        }
        if (ranges != null) {
            actual = handler.addRanges(ranges, actual);
            for (RangeInterface range : ranges) {
                String prefix = range instanceof RangeLowerLimit
                        ? IndicatorTemplateXML.RangeType.lowerLimit.name()
                        : IndicatorTemplateXML.RangeType.upperLimit.name();
                expected = expected.replaceAll(pattern(prefix + "\\." + range.getId().trim()), range.getValue());
            }
        }
        assertThat(actual).isEqualTo(expected);
        return actual;
    }

    private static String pattern(String id) {
        return PLACE_HOLDER_PATTERN.replace("##", id.trim());
    }

    /** Verbatim copy of the pre-hardening {@code parseParameterValue}. */
    private static String legacyParseParameterValue(String[] values) {
        if (values.length > 1) {
            StringBuilder stringBuilder = new StringBuilder("(");
            for (String value : values) {
                stringBuilder.append("'").append(value).append("',");
            }
            stringBuilder.deleteCharAt(stringBuilder.length() - 1);
            stringBuilder.append(")");
            return stringBuilder.toString();
        }
        return values[0].trim();
    }
}
