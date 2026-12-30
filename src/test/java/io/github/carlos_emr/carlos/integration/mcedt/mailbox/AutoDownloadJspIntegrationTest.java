/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.dispatcher.Dispatcher;
import org.apache.struts2.inject.Container;
import org.apache.struts2.ognl.ThreadAllowlist;
import org.apache.struts2.util.ValueStackFactory;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockServletContext;

/**
 * Renders the automatic MCEDT download page with the real Struts tags. Download2Action reaches it
 * after a failure as well as after a success, so the page must tell "the ministry has nothing new"
 * from "the ministry could not be asked".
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
    private static Dispatcher struts;

    @BeforeAll
    static void startServer() throws Exception {
        struts = new Dispatcher(new MockServletContext(), Map.of("config", "struts-default.xml", "struts.devMode", "false"));
        struts.init();
        Dispatcher.clearInstance();
        try (InputStream tags = ActionSupport.class.getResourceAsStream("/META-INF/struts-tags.tld")) {
            server = JspRenderServer.builder(directory).jsp(PAGE)
                    .file("/WEB-INF/struts-tags.tld", new String(tags.readAllBytes(), StandardCharsets.UTF_8))
                    .start();
        }
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
        if (struts != null) {
            struts.cleanup();
        }
        Dispatcher.clearInstance();
    }

    /** Opens the page as Struts does after the action reported these errors and found these files. */
    private static Document page(List<DetailDataCustom> files, String... errors) throws Exception {
        return page(files, null, null, errors);
    }

    private static Document page(List<DetailDataCustom> files, Long saved, Long remaining, String... errors) throws Exception {
        return server.render(PAGE, request -> {
            request.setAttribute("mcedtSavedCount", saved);
            request.setAttribute("mcedtRemainingCount", remaining);
            ActionSupport action = new ActionSupport();
            for (String error : errors) {
                action.addActionError(error);
            }
            Container container = struts.getContainer();
            container.getInstance(ThreadAllowlist.class).allowClassHierarchy(ActionSupport.class);
            var stack = container.getInstance(ValueStackFactory.class).createValueStack();
            stack.push(action);
            stack.getActionContext().withContainer(container).withValueStack(stack).bind();
            request.setAttribute(ServletActionContext.STRUTS_VALUESTACK_KEY, stack);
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

    @ParameterizedTest
    @CsvSource({"1, 1 document saved.", "2, 2 documents saved."})
    void shouldShowTheSavedCountAndReturnButton_whenTheRunFinishes(long saved, String summary) throws Exception {
        Document page = page(null, saved, 0L);

        assertThat(page.select("h3").eachText()).containsExactly(summary);
        assertThat(page.text()).doesNotContain(NOTHING_NEW);
        assertThat(page.getElementById("backedthome")).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({"1, 1, 1 document saved. 1 document remaining.", "0, 2, 0 documents saved. 2 documents remaining."})
    void shouldShowProgressBesideTheError_whenTheRunStops(long saved, long remaining, String summary) throws Exception {
        Document page = page(null, saved, remaining, FAULT);

        assertThat(page.select(".alert-danger").eachText()).containsExactly(FAULT);
        assertThat(page.select("h3").eachText()).containsExactly(summary);
        assertThat(page.text()).doesNotContain(NOTHING_NEW);
        assertThat(page.getElementById("backedthome")).isNotNull();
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
