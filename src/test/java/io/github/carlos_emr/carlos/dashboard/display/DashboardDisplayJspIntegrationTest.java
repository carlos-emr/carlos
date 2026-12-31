/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dashboard.display;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.dashboard.display.beans.DashboardBean;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/** The page of a dashboard, drawn by Jasper, and what comes for an indicator that does not exist. */
@Tag("integration")
@Tag("dashboard")
class DashboardDisplayJspIntegrationTest {

    private static final DashboardManager DASHBOARDS = mock(DashboardManager.class);
    private static final SecurityInfoManager RIGHTS = mock(SecurityInfoManager.class);
    @TempDir static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/web/dashboard/display/DashboardDisplay.jsp")
                .controller(DashboardController.class,
                        () -> new DashboardController(RIGHTS, DASHBOARDS, mock(ProviderManager2.class)))
                .grantRole("doctor", "x", RIGHTS)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void allowEverything() {
        reset(DASHBOARDS, RIGHTS);
        when(RIGHTS.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
    }

    @Test
    void shouldLeadToItsEntryInTheDashboardManager_fromTheHeading() throws Exception {
        DashboardBean dashboard = new DashboardBean();
        dashboard.setId(17);
        dashboard.setName("FAKE dashboard");
        when(DASHBOARDS.getDashboard(any(), eq(17))).thenReturn(dashboard);

        var page = server.open("/web/dashboard/display/DashboardDisplay").parameter("dashboardId", "17")
                .render(prepared -> { }).assertOk().document();

        assertThat(page.selectFirst("a[title=Dashboard Manager]").attr("href"))
                .isEqualTo("/carlos/web/dashboard/admin/DashboardManager?dashboardId=17");
    }

    @ParameterizedTest
    @CsvSource({"/web/dashboard/display/DisplayIndicator,indicatorId",
            "/web/dashboard/display/DrilldownDisplay,indicatorTemplateId"})
    void shouldAnswer404_forAnIndicatorThatDoesNotExist(String address, String parameter) throws Exception {
        assertThat(server.open(address).post().parameter(parameter, "43").render(prepared -> { }).status()).isEqualTo(404);
    }

    @Test
    void shouldRefuseTheChart_withoutTheRightToTheDataBehindIt() throws Exception {
        when(RIGHTS.hasPrivilege(any(), eq("_dashboardDrilldown"), any(), any())).thenReturn(false);

        assertThat(server.open("/web/dashboard/display/DisplayIndicator").post().parameter("indicatorId", "17")
                .render(prepared -> { }).status()).isEqualTo(403);
    }
}
