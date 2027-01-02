/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.MeasurementEntryController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** The window that sends measurements closes itself, unless something was refused. */
@Tag("integration")
@Tag("clinical")
class ProcessMeasurementsSubmissionJspIntegrationTest {
    private static final String PAGE =
            "/WEB-INF/jsp/encounter/oscarMeasurements/ProcessMeasurementsSubmission.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .controller(MeasurementEntryController.class, () -> newController(MeasurementEntryController.class))
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static void signIn(HttpServletRequest request) {
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
    }

    @Test
    void shouldStayOpenAndSayWhy_whenNothingWasEntered() throws Exception {
        Document page = server.open("/encounter/Measurements").post()
                .parameter("demographicNo", "1001").parameter("numType", "1").parameter("inputValue-0", " ")
                .render(ProcessMeasurementsSubmissionJspIntegrationTest::signIn).assertOk().document();

        assertThat(page.select(".action-errors li").eachText())
                .containsExactly("Enter at least one measurement before saving.");
        assertThat(page.select("[data-start=measurements.closeOnly]")).isEmpty();
        assertThat(page.select("button").eachText()).containsExactly("Back");
        assertThat(page.selectFirst("button").attr("data-on-click")).isEqualTo("go-back");
    }

    @Test
    void shouldCloseItself_whenNothingWasRefused() throws Exception {
        Document page = server.render(PAGE, ProcessMeasurementsSubmissionJspIntegrationTest::signIn)
                .assertOk().document();

        assertThat(page.body().hasAttr("onload")).isFalse();
        assertThat(page.select("[data-start=measurements.closeOnly]")).hasSize(1);
        assertThat(page.select(".action-errors, button")).isEmpty();
    }
}
