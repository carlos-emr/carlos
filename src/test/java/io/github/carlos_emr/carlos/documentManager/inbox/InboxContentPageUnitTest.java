/**
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.inbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.carlos.documentManager.inbox.InboxPageRowViewModel.ItemKind;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders {@code oscarMDS/Page.jsp}, the page of results the classic inbox script asks for, and checks
 * what that script relies on.
 *
 * @since 2026-12-24
 */
@DisplayName("Classic inbox result page")
@Tag("unit")
@Tag("lab")
class InboxContentPageUnitTest {

    private static final String PAGE_JSP = "/WEB-INF/jsp/oscarMDS/Page.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE_JSP).grantRole("doctor", "x").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static InboxPageRowViewModel item(ItemKind kind, String labType, String segmentId) {
        return new InboxPageRowViewModel(segmentId, labType, "N", "FAKE-Pat, FAKE-Sample", "F", false, true, "",
                "2026-08-01", "2026-08-01", "", "", "", "F", 0, -1, false, "HL7lab", "NormalRes", "", kind, "");
    }

    private static Document render(boolean listView, int page, boolean filtered, List<InboxPageRowViewModel> items)
            throws Exception {
        InboxPageViewModel viewModel = new InboxPageViewModel(listView, page, 20, "999998", "999998", "N", false,
                filtered, "serviceObservation", items.isEmpty() && !filtered, items);
        return server.render(PAGE_JSP, request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("inboxPageViewModel", viewModel);
        }).assertOk().document();
    }

    @Test
    @DisplayName("should mark every answer as an inbox page, an empty one included")
    void shouldMarkEveryAnswer_asAnInboxPage() throws Exception {
        List<InboxPageRowViewModel> one = List.of(item(ItemKind.DOCUMENT, "DOC", "202"));

        assertThat(render(true, 0, false, one).select("[data-carlos-inbox-page=1]")).hasSize(1);
        assertThat(render(true, 2, false, one).select("[data-carlos-inbox-page=3]")).hasSize(1);
        assertThat(render(true, 1, true, List.of()).select("[data-carlos-inbox-page=2]")).hasSize(1);
        assertThat(render(false, 1, true, List.of()).select("[data-carlos-inbox-page=2]")).hasSize(1);
        assertThat(render(false, 0, false, List.of()).select("[data-carlos-inbox-page=1]")).hasSize(1);
    }

    @Test
    @DisplayName("should show the end of the inbox in the element the script takes as the end")
    void shouldShowTheEndText_onThePageBeyondTheLastItem() throws Exception {
        for (boolean listView : new boolean[]{true, false}) {
            Elements last = render(listView, 1, false, List.of()).select("[data-carlos-inbox-end=true]");
            assertThat(last).hasSize(1);
            assertThat(last.hasAttr("hidden")).isFalse();
            assertThat(last.text()).isEqualTo("--- no more reports found matching the selected criteria ---");
            assertThat(render(listView, 0, false, List.of()).select("[data-carlos-inbox-end=true]").text())
                    .isEqualTo("--- no reports found matching the selected criteria ---");
            assertThat(render(listView, 0, true, List.of()).select("[data-carlos-inbox-end]")).isEmpty();
        }
    }
}
