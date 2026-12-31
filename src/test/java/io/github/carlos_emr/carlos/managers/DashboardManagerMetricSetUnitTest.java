/**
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
package io.github.carlos_emr.carlos.managers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.IndicatorTemplateDao;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/** The indicator behind a chart of the shared outcomes dashboard, which knows only names. */
@Tag("unit")
@Tag("dashboard")
class DashboardManagerMetricSetUnitTest extends CarlosUnitTestBase {

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final DashboardManagerImpl manager = spy(new DashboardManagerImpl());

    /** Reading a template makes the objects that look for its excluded patients. */
    @BeforeEach
    void setUp() {
        createAndRegisterMock(DashboardManager.class);
        createAndRegisterMock(DemographicExtDao.class);
    }

    @Test
    void shouldFindTheSharedIndicator_forTheWholeChart() throws Exception {
        doReturn(List.of(indicator(1, "Other metric", "Seen"), indicator(2, "FAKE metric", "Seen")))
                .when(manager).getIndicatorLibrary(user, true);

        assertThat(manager.findIndicatorOfMetricSet(user, "FAKE metric", "null").getId()).isEqualTo(2);
    }

    @Test
    void shouldFindTheIndicatorOfTheSlice_forItsLabel() throws Exception {
        doReturn(List.of(indicator(1, "Other metric", "Due"), indicator(2, "FAKE metric", "Seen"), indicator(3, "FAKE metric", "Due")))
                .when(manager).getIndicatorLibrary(user, false);

        assertThat(manager.findIndicatorOfMetricSet(user, "FAKE metric", "Due").getId()).isEqualTo(3);
        assertThat(manager.findIndicatorOfMetricSet(user, "FAKE metric", "Overdue")).isNull();
    }

    @Test
    void shouldRefuse_whenTheUserMayNotReadTheLibrary() {
        doReturn(null).when(manager).getIndicatorLibrary(any(), anyBoolean());

        assertThatThrownBy(() -> manager.findIndicatorOfMetricSet(user, "FAKE metric", "null"))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_dashboardManager)");
    }

    @Test
    void shouldFindNothing_forAnIndicatorThatDoesNotExist() {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(user, "_dashboardDrilldown", SecurityInfoManager.READ, null)).thenReturn(true);
        ReflectionTestUtils.setField(manager, "securityInfoManager", rights);
        ReflectionTestUtils.setField(manager, "indicatorTemplateDao", mock(IndicatorTemplateDao.class));

        assertThat(manager.getIndicatorTemplateXML(user, 43)).isNull();
        assertThat(manager.getDrilldownData(user, 43, "999998", "null")).isNull();
        assertThat(manager.getIndicatorPanel(user, 43)).isNull();
        assertThat(manager.getIndicatorPanelForProvider(user, "999998", 43)).isNull();
    }

    private static IndicatorTemplate indicator(int id, String metricSet, String label) throws IOException {
        IndicatorTemplate indicator = new IndicatorTemplate();
        indicator.setId(id);
        indicator.setTemplate(new ClassPathResource("dashboard/synthetic-shared.xml").getContentAsString(StandardCharsets.UTF_8)
                .replace("Synthetic Metric Set", metricSet)
                .replace("<definition>", "<metricLabel>" + label + "</metricLabel><definition>"));
        return indicator;
    }
}
