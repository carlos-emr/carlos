/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.login;

import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;

/** The page for a missing right, which must not be a dead end for somebody who got the right after login. */
@Tag("integration")
@Tag("security")
@DisplayName("The page for a missing right")
class SecurityErrorJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/error/securityError.jsp";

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

    /** The sheet of the day asks the roles that the session got at login and leads here. */
    @Test
    void shouldOfferToLogOut_whenAPageLedHere() throws Exception {
        var answer = server.request(PAGE).parameter("type", "_appointment").render(request -> { });

        assertThat(answer.status()).isEqualTo(403);
        Document page = answer.document();
        assertThat(page.select("#carlos-permission-denied")).hasSize(1);
        assertThat(page.select("#changed-rights").text()).contains("log out and log in again");
        assertThat(page.select("#changed-rights a").attr("href")).isEqualTo("/carlos/logoutPage");
    }

    /** Here the live rights were asked, so a new login changes nothing. The parameter belongs to the refused request. */
    @Test
    void shouldOnlyNameTheReference_whenARequestWasRefused() throws Exception {
        Document page = server.request(PAGE).parameter("type", "HL7")
                .render(request -> request.setAttribute("carlosIncidentId", "FAKE-1")).document();

        assertThat(page.select("#incident-reference").text()).contains("FAKE-1");
        assertThat(page.select("#changed-rights")).isEmpty();
    }
}
