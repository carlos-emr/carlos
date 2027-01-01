/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prevention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicQueryFavouritesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prevention.pageUtil.PreventionReportDisplay;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("integration")
@Tag("web")
class PreventionReportingJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/prevention/PreventionReporting.jsp";

    @Test
    void shouldShowPendingBesideStatus_whenOnlyOnePapResultIsOutstanding(@TempDir Path directory) throws Exception {
        try (var server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "r")
                .bean(DemographicQueryFavouritesDao.class, mock(DemographicQueryFavouritesDao.class))
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(AppointmentManager.class, mock(AppointmentManager.class))
                .start()) {
            var page = server.render(PAGE, request -> {
                request.getSession().setAttribute("userrole", "doctor");
                request.getSession().setAttribute("user", "999998");
                var clinician = new LoggedInInfo();
                clinician.setLoggedInProvider(new Provider("999998"));
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), clinician);
                request.setAttribute("prevention", "PAP");
                request.setAttribute("returnReport", new ArrayList<>(List.of(
                        row(1, true), row(2, false), PreventionReportDisplay.unknownStatus(3))));
                request.setAttribute("unknownStatuses", 1);
                request.setAttribute("reportDemographics", Map.of(1, patient(1), 2, patient(2), 3, patient(3)));
            }).assertOk().document();

            var rows = page.select("#preventionTable tbody tr");
            assertThat(rows).hasSize(3);
            assertThat(rows.getFirst().select("td:has(.badge)").text()).isEqualTo("Up to date Result pending");
            assertThat(rows.get(1).select("td:has(.badge)").text()).isEqualTo("Up to date");
            assertThat(rows.getLast().select("td:has(.badge)").text()).isEqualTo("Status not known");
            assertThat(page.select(".alert-warning").text()).contains("Patients with an unknown prevention status: 1");
            assertThat(page.select("#preventionReportIncomplete")).isEmpty();
        }
    }

    private static PreventionReportDisplay row(int id, boolean pending) {
        var row = new PreventionReportDisplay();
        row.demographicNo = id;
        row.state = "Up to date";
        row.color = "green";
        row.papResultPending = pending;
        return row;
    }

    private static Demographic patient(int id) {
        var patient = new Demographic(id);
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        return patient;
    }
}
