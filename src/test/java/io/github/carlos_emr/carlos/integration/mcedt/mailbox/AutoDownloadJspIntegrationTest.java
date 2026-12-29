/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.app.mvc.PageAttributes;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the automatic MCEDT download page. DownloadController reaches it after a failure as well as after a
 * success, so the page must tell "the ministry has nothing new" from "the ministry could not be asked".
 */
@Tag("integration")
@Tag("mcedt")
class AutoDownloadJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/mcedt/mailbox/autoDownload.jsp";
    private static final String NOTHING_NEW = "No new documents to download.";
    private static final String FAULT = "FAKE the ministry <b>refused</b> the sign-in";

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

    /** Opens the page as after a download that reported these errors and found these files. */
    private static Document page(List<DetailDataCustom> files, String... errors) throws Exception {
        return server.render(PAGE, request -> {
            PageSupport download = new PageSupport();
            for (String error : errors) {
                download.addActionError(error);
            }
            PageAttributes.publish(download, request);
            request.getSession().setAttribute("resourceID", BigInteger.ZERO);
            request.getSession().setAttribute("resourceList", files);
        }).assertOk().document();
    }

    private static List<DetailDataCustom> oneFile() {
        DetailDataCustom file = new DetailDataCustom();
        file.setResourceID(BigInteger.TEN);
        file.setDescription("FAKE-file.txt");
        file.setDownloadStatus("Waiting");
        return new ArrayList<>(List.of(file));
    }

    @Test
    void shouldShowTheErrorAndNotClaimAnEmptyMailbox_whenTheListCouldNotBeRead() throws Exception {
        Document page = page(null, FAULT);

        assertThat(page.select(".alert-danger").eachText()).containsExactly(FAULT);
        assertThat(page.text()).doesNotContain(NOTHING_NEW);
        assertThat(page.getElementById("backedthome")).isNotNull();
    }

    @Test
    void shouldSayThatNothingIsNew_whenTheMailboxIsEmpty() throws Exception {
        Document page = page(null);

        assertThat(page.select("h3").eachText()).containsExactly(NOTHING_NEW);
        assertThat(page.select(".alert-danger")).isEmpty();
    }

    @Test
    void shouldShowTheErrorBesideTheFiles_whenOnlyPartOfTheMailboxWasRead() throws Exception {
        Document page = page(oneFile(), FAULT);

        assertThat(page.select(".alert-danger").eachText()).containsExactly(FAULT);
        assertThat(page.select("table").text()).contains("FAKE-file.txt", "Waiting");
        assertThat(page.text()).doesNotContain(NOTHING_NEW);
    }

    @Test
    void shouldListTheFilesOnly_whenTheMailboxWasRead() throws Exception {
        Document page = page(oneFile());

        assertThat(page.select("table").text()).contains("FAKE-file.txt");
        assertThat(page.select(".alert-danger")).isEmpty();
        assertThat(page.text()).doesNotContain(NOTHING_NEW);
    }
}
