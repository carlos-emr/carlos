/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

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

/**
 * The attachment links of a patient's ticklers. The page itself needs the whole schedule to render,
 * so its attachment cell is cut out of the real file.
 */
@Tag("integration")
@Tag("tickler")
class TicklerDemoMainAttachmentLinksJspIntegrationTest {
    private static final String CELL = "/WEB-INF/jsp/tickler/attachmentCell.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/tickler/ticklerDemoMain.jsp"));
        int comment = page.indexOf("// Attachments come from the ticklerdocs store");
        assertThat(comment).isPositive();
        String cell = page.substring(page.lastIndexOf("<%", comment), page.indexOf("</TD>", comment));
        server = JspRenderServer.builder(directory).file(CELL, """
                <%@ page contentType="text/html; charset=UTF-8" import="java.util.*,
                    io.github.carlos_emr.carlos.commn.model.Tickler,
                    io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentData,
                    io.github.carlos_emr.carlos.lab.ca.on.LabResultData,
                    io.github.carlos_emr.carlos.utility.SafeEncode" %>
                <%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
                <%@ taglib uri="carlos" prefix="carlos" %>
                <fmt:setBundle basename="oscarResources"/>
                <%
                    Tickler t = (Tickler) request.getAttribute("tickler");
                    Map<Integer, List<TicklerAttachmentData>> attachmentsByTickler =
                            Map.of(t.getId(), (List<TicklerAttachmentData>) request.getAttribute("attachments"));
                    String userNoParam = "900001";
                %>
                """ + cell).start();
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
        return server.request(CELL).render(request -> {
            request.setAttribute("tickler", tickler);
            request.setAttribute("attachments", List.of(attachment));
        }).assertOk().document().selectFirst("a");
    }

    @Test
    void shouldLinkAForm_whoseNameNeedsEncoding() throws Exception {
        Element link = link(new TicklerAttachmentData(DocumentType.FORM, "11", null, "FAKE \"form\"", true,
                "FAKE Women's & 100% <form>"));

        assertThat(link.attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/form/forwardshortcutname?formname="
                + "FAKE%20Women%27s%20%26%20100%25%20%3Cform%3E&demographic_no=42&formId=11");
        assertThat(link.attr("onclick")).isEqualTo("reportWindow(this.href); return false;");
        assertThat(link.attr("title")).isEqualTo("FAKE \"form\"");
    }

    @Test
    void shouldLinkALab_toItsOwnViewer() throws Exception {
        Element link = link(new TicklerAttachmentData(DocumentType.LAB, "12", "HL7", "FAKE lab", true));

        assertThat(link.attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH
                + "/lab/CA/ALL/ViewLabDisplay?segmentID=12&providerNo=900001&searchProviderNo=900001&status=");
        assertThat(link.attr("onclick")).isEqualTo("reportWindow(this.href); return false;");
    }
}
