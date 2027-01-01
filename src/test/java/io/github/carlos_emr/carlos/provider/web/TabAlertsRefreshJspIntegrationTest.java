/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Renders the {@code tabAlertsRefresh.jsp} fragment for every tab state. */
@Tag("integration")
@Tag("provider")
@DisplayName("Schedule tab alerts refresh fragment")
class TabAlertsRefreshJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/provider/tabAlertsRefresh.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document render(TabAlertsRefreshViewModel model) throws Exception {
        return server.request(PAGE).render(request -> request.setAttribute("page", model)).assertOk().document();
    }

    @ParameterizedTest
    @CsvSource({"oscar_new_lab, 4", "oscar_new_tickler, 2", "oscar_aged_consults, 3"})
    void shouldRenderTabAlertBadge_whenCountIsPositive(String tab, int count) throws Exception {
        Document fragment = render(new TabAlertsRefreshViewModel(tab, count, 0, false));

        assertThat(fragment.select("span.tabalert sup").text()).isEqualTo(String.valueOf(count));
    }

    @ParameterizedTest
    @CsvSource({"oscar_new_lab", "oscar_new_msg", "oscar_new_tickler", "oscar_aged_consults"})
    void shouldOmitAlertClassAndSuperscript_whenCountIsZero(String tab) throws Exception {
        Document fragment = render(new TabAlertsRefreshViewModel(tab, 0, 0, false));

        assertThat(fragment.select("span.tabalert")).isEmpty();
        assertThat(fragment.select("sup")).isEmpty();
        assertThat(fragment.select("span")).hasSize(1);
    }

    @Test
    void shouldRenderDemographicAndTotalCounts_forNewMessages() throws Exception {
        Document fragment = render(new TabAlertsRefreshViewModel("oscar_new_msg", 5, 2, false));

        assertThat(fragment.select("span.tabalert")).hasSize(1);
        assertThat(fragment.getElementById("demographicMessageCount").text()).isEqualTo("2");
        assertThat(fragment.getElementById("totalMessageCount").text()).isEqualTo("5");
    }

    @ParameterizedTest
    @CsvSource({"true, ../images/notepad.gif", "false, ../images/notepad_blank.gif"})
    void shouldRenderMatchingScratchIcon_forScratchPadState(boolean filled, String expectedSrc) throws Exception {
        Document fragment = render(new TabAlertsRefreshViewModel("oscar_scratch", 0, 0, filled));

        assertThat(fragment.expectFirst("img").attr("src")).isEqualTo(expectedSrc);
        assertThat(fragment.expectFirst("img").attr("alt")).isNotBlank();
    }
}
