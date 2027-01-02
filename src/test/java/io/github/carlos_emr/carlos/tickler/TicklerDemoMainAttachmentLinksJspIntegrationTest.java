/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentData;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.tickler.pageUtil.StaleTicklerSelectionViewModel;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerDemoMainViewModel;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerDemoMainViewModel.Attachment;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerDemoMainViewModel.Row;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerDemoMainViewModel.Settings;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerDemoMainViewModelAssembler;

/**
 * The attachment links of a patient's ticklers, verified through {@link TicklerDemoMainViewModelAssembler}
 * and the real {@code ticklerDemoMain.jsp} view.
 */
@Tag("integration")
@Tag("tickler")
class TicklerDemoMainAttachmentLinksJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/tickler/ticklerDemoMain.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Element link(TicklerAttachmentData attachment) throws Exception {
        Tickler tickler = new Tickler();
        tickler.setId(7);
        tickler.setDemographicNo(42);
        List<Attachment> attachments = TicklerDemoMainViewModelAssembler.buildAttachments(
                tickler, List.of(attachment), JspRenderServer.CONTEXT_PATH, "900001");
        Row row = new Row(7, 42, "white", "A", "Active", "Normal", "FAKE, Patient",
                "Doctor", "2026-01-01", "2026-01-01", "Assignee", "Message",
                null, JspRenderServer.CONTEXT_PATH + "/demographic/DemographicEdit?demographic_no=42",
                attachments, List.of());
        TicklerDemoMainViewModel model = new TicklerDemoMainViewModel(
                "42", "", "false", "A", "", "8888-12-31", true,
                "", "", null, null, "", "", "",
                new StaleTicklerSelectionViewModel("ticklerRendered", List.of()),
                List.of(row),
                new Settings(JspRenderServer.CONTEXT_PATH, "", "false", "", "", "", "",
                        "CompletePatientTicklers", "DeletePatientTicklers"));
        return server.request(PAGE).render(request -> request.setAttribute("page", model))
                .assertOk().document().selectFirst("td a[data-window=\"labreport\"]");
    }

    @Test
    void shouldLinkAForm_whoseNameNeedsEncoding() throws Exception {
        Element link = link(new TicklerAttachmentData(DocumentType.FORM, "11", null, "FAKE \"form\"", true,
                "FAKE Women's & 100% <form>"));

        assertThat(link.attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/form/forwardshortcutname?formname="
                + "FAKE%20Women%27s%20%26%20100%25%20%3Cform%3E&demographic_no=42&formId=11");
        assertThat(link.attr("data-on-click")).isEqualTo("open-window");
        assertThat(link.attr("title")).isEqualTo("FAKE \"form\"");
    }

    @Test
    void shouldLinkALab_toItsOwnViewer() throws Exception {
        Element link = link(new TicklerAttachmentData(DocumentType.LAB, "12", "HL7", "FAKE lab", true));

        assertThat(link.attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH
                + "/lab/CA/ALL/ViewLabDisplay?segmentID=12&providerNo=900001&searchProviderNo=900001&status=");
        assertThat(link.attr("data-on-click")).isEqualTo("open-window");
    }
}
