/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.lab;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("lab")
class CumulativeLabGridRenderIntegrationTest {
    @Test
    void shouldRenderCompleteEscapedObservationsInLatestAndDatedCells(@TempDir Path directory) throws Exception {
        String grid = "/WEB-INF/jsp/lab/CumulativeLabValues3.jsp";
        String latest = "No result available <follow-up> & review after the next scheduled appointment";
        int patient = 1001;
        var measurements = mock(MeasurementDao.class);
        when(measurements.findMeasurementsByDemographicIdAndLocationCode(patient, "14647-2")).thenReturn(List.of(
                new Object[]{latest, "2026-11-01 09:00:00", "103", "N", MeasurementsExt.TEXT_VALUE_TYPE},
                new Object[]{"Indeterminate", "2026-10-31 08:00:00", "103", "U", MeasurementsExt.TEXT_VALUE_TYPE},
                new Object[]{"5.7", "2025-10-31 09:00:00", "102", "N", null},
                new Object[]{"Not detected", "2023-12-29 09:00:00", "101", "N", MeasurementsExt.TEXT_VALUE_TYPE}));
        var security = mock(SecurityInfoManager.class);
        var login = new LoggedInInfo();
        when(security.isAllowedAccessToPatientRecord(login, patient)).thenReturn(true);
        when(security.hasPrivilege(login, "_lab", SecurityInfoManager.READ, Integer.toString(patient))).thenReturn(true);
        try (var server = JspRenderServer.builder(directory).jsp(grid)
                .file("/WEB-INF/measurements.xml", "<measures><map loinc_code=\"14647-2\" name=\"CHOLESTEROL\"/></measures>")
                .grantRole("doctor", "r", security)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(MeasurementDao.class, measurements).start()) {
            var page = server.request(grid).parameter("demographic_no", Integer.toString(patient)).render(request -> {
                request.getSession().setAttribute("user", "999998");
                request.getSession().setAttribute("userrole", "doctor");
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
            }).assertOk();
            var table = page.document().getElementById("cumulativeLabTable");
            assertThat(table).isNotNull();
            var cells = table.select("tbody tr td");
            assertThat(cells).hasSize(7);
            assertThat(cells.get(0).text()).isEqualTo("CHOLESTEROL");
            assertObservation(cells.get(1), latest, true);
            var headers = table.select("thead [data-seg-id]");
            assertThat(headers.eachAttr("data-seg-id")).containsExactlyInAnyOrder("101", "102", "103", "103");
            assertThat(table.select("tbody td.abn-U abbr")).hasSize(1);
            for (int column = 0; column < headers.size(); column++) {
                String report = headers.get(column).attr("data-seg-id");
                var cell = cells.get(column + 3);
                if (report.equals("103") && headers.get(column).attr("title").startsWith("2026-10-31")) {
                    assertThat(cell.hasClass("abn-U")).isTrue();
                    assertThat(cell.select("abbr").text()).isEqualTo("?");
                    assertThat(cell.select("abbr").attr("title")).isNotBlank();
                    var observation = cell.clone();
                    observation.select("abbr").remove();
                    assertObservation(observation, "Indeterminate", true);
                    continue;
                }
                String expected = switch (report) {
                    case "101" -> "Not detected";
                    case "102" -> "5.7";
                    case "103" -> latest;
                    default -> throw new AssertionError(report);
                };
                assertObservation(cell, expected, !report.equals("102"));
            }
            assertThat(table.select("follow-up")).isEmpty();
        }
    }

    private static void assertObservation(Element cell, String literal, boolean textResult) {
        var copy = cell.clone();
        var labels = copy.select("[data-carlos-lab-text-result]");
        assertThat(labels).hasSize(textResult ? 1 : 0);
        labels.remove();
        assertThat(copy.text()).isEqualTo(literal);
    }
}
