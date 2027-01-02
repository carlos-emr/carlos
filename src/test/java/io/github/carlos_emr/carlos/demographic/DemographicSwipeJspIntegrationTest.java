/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic;

import static org.assertj.core.api.Assertions.assertThat;

import ca.ontario.health.ebs.EbsFault;
import io.github.carlos_emr.carlos.integration.mchcv.HCMagneticStripe;
import io.github.carlos_emr.carlos.integration.mchcv.HCValidationResult;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders the window that a swiped health card opens. */
@DisplayName("Health card swipe window")
@Tag("integration")
@Tag("demographic")
class DemographicSwipeJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/demographic/demographicswipe.jsp";
    private static final String NOT_CHECKED = "The health card could not be checked, so it is not known whether it is valid.";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "w").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldGiveTheReasonAndTheCard_whenTheMinistryDidNotCheckTheCard() throws Exception {
        EbsFault fault = new EbsFault();
        fault.setCode("EHCAU0015");
        fault.setMessage("Expired <b>credentials</b>");
        HCValidationResult result = new HCValidationResult();
        result.setEbsFault(fault);

        Document page = swipe(result);

        assertThat(page.getElementById("card-validation-result").text()).startsWith(NOT_CHECKED)
                .endsWith("Reason: Expired <b>credentials</b> (EHCAU0015)");
        assertThat(page.body().text()).doesNotContain("Response action", "No description was returned");
        assertThat(page.select("input[name=hin]").val()).isEqualTo("9267294685");
        assertThat(page.select("input[data-confirm-card]")).hasSize(1);
    }

    @Test
    void shouldGiveNoReason_whenTheServiceGaveNone() throws Exception {
        assertThat(swipe(new HCValidationResult()).getElementById("card-validation-result").text())
                .startsWith(NOT_CHECKED).doesNotContain("Reason");
    }

    @Test
    void shouldShowTheMinistrysAnswer_whenTheCardWasChecked() throws Exception {
        HCValidationResult result = new HCValidationResult();
        result.setResponseCode("65");
        result.setResponseDescription("FAKE invalid version code");
        result.setResponseAction("FAKE action");

        Document page = swipe(result);

        assertThat(page.getElementById("card-validation-result").text()).isEqualTo("FAKE invalid version code");
        assertThat(page.body().text()).contains("(65) FAKE action");
    }

    private static Document swipe(HCValidationResult result) throws Exception {
        return server.render(PAGE, request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            HCMagneticStripe stripe = new HCMagneticStripe(
                    "%b6100549267294685^FOX/AMANDA                ^1501799219800407DKJACOB10010101?5");
            request.setAttribute("hcMagneticStripe", stripe);
            request.setAttribute("localCardCheck", false);
            request.setAttribute("validationResult", result);
            request.setAttribute("card",
                    io.github.carlos_emr.carlos.integration.mchcv.SwipeCardViewModel.of(stripe, result, false));
        }).assertOk().document();
    }
}
