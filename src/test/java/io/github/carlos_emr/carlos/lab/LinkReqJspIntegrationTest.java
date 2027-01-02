/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.lab.pageUtil.LinkReqViewModel;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("lab")
@DisplayName("The window that links a report with its requisition")
class LinkReqJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/lab/LinkReq.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldChooseTheRequisition_thatTheReportIsLinkedWith() throws Exception {
        var model = new LinkReqViewModel(
                "hl7TextMessage",
                "42",
                "2026-03-04 00:00:00",
                false,
                List.of(
                        new LinkReqViewModel.Option("formLabReq10:13", "Lab Req 2010 : 2026-01-02 : FAKE, Patient", false),
                        new LinkReqViewModel.Option("eform_data:13", "FAKE <blood> tests : 2026-03-04 : FAKE, Patient", true)));

        Document page = server.request(PAGE).parameter("table", "hl7TextMessage").parameter("rptid", "42")
                .render(request -> request.setAttribute("page", model)).assertOk().document();

        assertThat(page.select("option[selected]")).singleElement().satisfies(option -> {
            assertThat(option.val()).isEqualTo("eform_data:13");
            assertThat(option.text()).isEqualTo("FAKE <blood> tests : 2026-03-04 : FAKE, Patient");
        });
        assertThat(page.select("option")).hasSize(3);
        assertThat(page.body().text()).contains("Requisition Date: 2026-03-04 00:00:00");
        assertThat(page.select("form").attr("action")).isEqualTo("/carlos/lab/SaveRequisitionLink");
        assertThat(page.select("input[name=table]").val()).isEqualTo("hl7TextMessage");
        assertThat(page.select("input[name=rptid]").val()).isEqualTo("42");
    }

    @Test
    void shouldOfferNothingToSave_afterTheRequisitionIsGone() throws Exception {
        var model = new LinkReqViewModel("hl7TextMessage", "42", "", true, List.of());
        Document page = server.render(PAGE, request -> request.setAttribute("page", model)).assertOk()
                .document();

        assertThat(page.select("[role=alert]").text()).contains("No changes were saved");
        assertThat(page.select("form")).isEmpty();
    }
}
