/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Where the ONE ID status page leads a user, who may still be signed in to CARLOS or not.
 */
@Tag("integration")
@Tag("oneid")
@DisplayName("ONE ID status page: the way on")
class OneIdStatusJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/login/oneIdStatus.jsp";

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
    @DisplayName("should say that the session is still open and lead back to work, not to the sign-in form")
    void shouldLeadBackToWork_whenTheSessionIsStillOpen() throws Exception {
        for (String language : List.of("en", "fr", "es", "pl", "pt-BR")) {
            Document html = render(language, true, true);

            assertThat(html.select("a").eachAttr("href")).as(language)
                    .containsExactly("/carlos/provider/oneIdAccount", "/carlos/provider/providercontrol");
            assertThat(html.select("a.btn-primary").eachAttr("href")).containsExactly("/carlos/provider/oneIdAccount");
            assertThat(html.select("a").eachText()).as(language).doesNotContain("").doesNotHaveDuplicates();
            assertThat(html.selectFirst("#oneIdSessionOpen").text()).as(language).contains("CARLOS EMR");
            assertThat(html.text()).as(language).doesNotContain("???");
        }
    }

    @Test
    @DisplayName("should lead to the schedule alone when the user may not open the ONE ID account page")
    void shouldLeadToTheScheduleAlone_withoutTheOneIdRight() throws Exception {
        assertThat(render("en", true, false).select("a.btn-primary").eachAttr("href"))
                .containsExactly("/carlos/provider/providercontrol");
        assertThat(render("en", true, false).select("a")).hasSize(1);
    }

    @Test
    @DisplayName("should lead to the sign-in form when nobody is signed in")
    void shouldLeadToTheSignInForm_whenNobodyIsSignedIn() throws Exception {
        Document html = render("en", false, false);

        assertThat(html.select("a").eachAttr("href")).containsExactly("/carlos/index");
        assertThat(html.select("#oneIdSessionOpen")).isEmpty();
    }

    private static Document render(String language, boolean sessionOpen, boolean accountPageAllowed) throws Exception {
        return server.request(PAGE).header("Accept-Language", language).render(request -> {
            request.setAttribute("oneIdStatusMessageKey", "oneid.status.reauthRequired");
            request.setAttribute("oneIdSessionOpen", sessionOpen);
            request.setAttribute("oneIdAccountPageAllowed", accountPageAllowed);
        }).assertOk().document();
    }
}
