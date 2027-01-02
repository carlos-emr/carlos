/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import java.io.IOException;
import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.integration.oneid.filter.SessionCreationForbiddenRequestWrapper;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService.LogoutReturnState;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Draws the page after a ONE ID logout with the request that its address gets, which refuses to make a session: a page
 * that needed one would fail.
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("oneid")
@DisplayName("Page after a ONE ID logout")
class OneIdLogoutReturnJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/login/oneIdLogoutReturn.jsp";

    @TempDir
    static Path directory;

    @Test
    @DisplayName("should show how each logout ended without a session")
    void shouldShowEachLogout_withoutSession() throws Exception {
        try (JspRenderServer server = JspRenderServer.builder(directory).jsp(PAGE)
                .servlet("/oneId/logoutReturn", new WithoutSession()).start()) {
            Document page = server.open("/oneId/logoutReturn")
                    .render(request -> request.setAttribute("oneIdLogoutState",
                            new LogoutReturnState(true, "FAKE-REVOKED", "FAKE-<b>ENDED</b>", true)))
                    .assertOk().document();

            assertThat(page.select("li .badge").eachText())
                    .containsExactly("Complete", "FAKE-REVOKED", "FAKE-<b>ENDED</b>");
        }
    }

    /** Hands the request on as the boundary filter of the ONE ID addresses does. */
    private static final class WithoutSession extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
            request.getRequestDispatcher(PAGE).forward(new SessionCreationForbiddenRequestWrapper(request), response);
        }
    }
}
