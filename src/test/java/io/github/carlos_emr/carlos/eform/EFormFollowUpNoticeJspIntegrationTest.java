/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.Map;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The pages that stand between a saved eForm and its fax, email or PDF when the save has a warning. */
@Tag("integration")
@Tag("eform")
class EFormFollowUpNoticeJspIntegrationTest {
    private static final String NOTICE = "/WEB-INF/jsp/eform/EFormFollowUpNotice.jsp";
    private static final String CAPACITY = "/WEB-INF/jsp/eform/EFormRenderCapacity.jsp";
    private static final String WARNING = "FAKE no tickler <b>created</b>";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(NOTICE).jsp(CAPACITY).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document notice(String target, String address) throws Exception {
        return server.render(NOTICE, request -> {
            request.setAttribute("warningMessage", WARNING);
            request.setAttribute(target, address);
        }).assertOk().document();
    }

    @Test
    void shouldWaitForTheReader_beforeTheFax() throws Exception {
        String address = "/carlos/fax/faxAction?method=prepareFax&transactionId=42&recipient=%22FAKE%22";

        Document page = notice("preparedFaxTarget", address);

        assertThat(page.select("[role=alert]").text()).isEqualTo(WARNING);
        Element form = page.selectFirst("form");
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).isEqualTo(address);
        assertThat(form.select("input[type=hidden]")).hasSize(1);
        assertThat(form.select("button[type=submit]").text()).isEqualTo("Continue");
        assertThat(page.html()).doesNotContain("requestSubmit");
        assertThat(page.select("a[href]")).isEmpty();
    }

    @Test
    void shouldWaitForTheReader_beforeTheEmail() throws Exception {
        String address = "/carlos/email/emailComposeAction?method=prepareComposeEFormMailer&fid=1&draft=FAKE";

        Document page = notice("preparedEmailTarget", address);

        assertThat(page.select("[role=alert]").text()).isEqualTo(WARNING);
        assertThat(page.selectFirst("a[href]").attr("href")).isEqualTo(address);
        assertThat(page.selectFirst("a[href]").text()).isEqualTo("Continue");
        assertThat(page.select("form")).isEmpty();
    }

    @Test
    void shouldShowTheWarning_whileWaitingForAFreeRenderer() throws Exception {
        Map<String, String> fields = Map.of("fdid", "42");

        Document warned = server.render(CAPACITY, request -> {
            request.setAttribute("renderCapacityAction", "/carlos/eform/downloadEFormPdf");
            request.setAttribute("renderCapacityFields", fields);
            request.setAttribute("warningMessage", WARNING);
        }).assertOk().document();
        Document plain = server.render(CAPACITY, request -> {
            request.setAttribute("renderCapacityAction", "/carlos/eform/downloadEFormPdf");
            request.setAttribute("renderCapacityFields", fields);
        }).assertOk().document();

        assertThat(warned.select("#eform-render-capacity-notice[role=alert]").text()).isEqualTo(WARNING);
        assertThat(plain.select("#eform-render-capacity-notice")).isEmpty();
    }
}
