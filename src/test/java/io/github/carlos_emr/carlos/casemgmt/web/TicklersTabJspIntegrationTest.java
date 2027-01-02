/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.JspRenderServer.RenderedPage;

import static org.assertj.core.api.Assertions.assertThat;

/** The tab with the ticklers of a patient in the older case management view. */
@Tag("integration")
@Tag("casemgmt")
class TicklersTabJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/casemgmt/ticklers.jsp";

    @TempDir
    static Path directory;

    @Test
    @DisplayName("should show what somebody typed into a tickler as text")
    void shouldShowMessageAndNamesAsText_whenTheyLookLikeHtml() throws Exception {
        ClassicChartViewModel.TicklerRow row = new ClassicChartViewModel.TicklerRow(
                "FAKE-<b>Writer,Ann", "", "", "FAKE-<i>Reader,Ann", "Active",
                "FAKE call <img src=x onerror=alert(1)> & ask", false, true);
        ClassicChartViewModel.ClientHistoryData history = new ClassicChartViewModel.ClientHistoryData(
                "", "", "", "", "", "", "", "", "", "", "");
        ClassicChartViewModel model = new ClassicChartViewModel(
                JspRenderServer.CONTEXT_PATH, "101", "999998", null, null, "Ticklers",
                List.of(), "", "", "", "", "", false, true, true, true, false, false,
                true, true, true, true, true, false, "summary", "", "", true, false,
                List.of(), List.of(), List.of(), history, List.of(), List.of(), List.of(),
                List.of(row), List.of(), List.of(), List.of(), null);

        try (JspRenderServer server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "_tickler").start()) {
            RenderedPage page = server.request(PAGE).render(request -> {
                request.getSession().setAttribute("userrole", "doctor");
                request.getSession().setAttribute("user", "999998");
                request.setAttribute("page", model);
            }).assertOk();

            assertThat(page.document().select("td").eachText()).contains("FAKE call <img src=x onerror=alert(1)> & ask",
                    "FAKE-<b>Writer,Ann", "FAKE-<i>Reader,Ann");
            assertThat(page.document().select("img, td b, td i")).isEmpty();
        }
    }
}
