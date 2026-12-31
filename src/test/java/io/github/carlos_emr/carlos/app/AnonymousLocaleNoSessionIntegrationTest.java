/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.PageTomcat;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.login.gate.ViewPublicPageController;
import io.github.carlos_emr.carlos.status.action.SessionHeartbeatController;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Embedded Tomcat 11 with the page servlet and the real controllers, verifying that anonymous
 * {@code ?request_locale=en} requests to {@code /status/SessionHeartbeat}, {@code /logoutPage},
 * and {@code /loginfailed} create zero HTTP sessions and emit no {@code Set-Cookie} header
 * (issues #6587 / #6854).
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("security")
@DisplayName("Anonymous language requests create no HTTP session on real Tomcat 11")
class AnonymousLocaleNoSessionIntegrationTest {

    private static final AtomicInteger sessionsCreated = new AtomicInteger();

    @TempDir
    private static Path directory;
    private static PageTomcat server;

    /**
     * Servlet session listener that increments the test-wide counter whenever Tomcat creates an
     * {@link jakarta.servlet.http.HttpSession}.
     */
    public static final class SessionCounterListener implements HttpSessionListener {
        /**
         * Records each newly created container session.
         *
         * @param se HttpSessionEvent the session creation event fired by Tomcat
         */
        @Override
        public void sessionCreated(HttpSessionEvent se) {
            sessionsCreated.incrementAndGet();
        }
    }

    @BeforeAll
    static void startServer() throws Exception {
        server = PageTomcat.in(directory).listener(SessionCounterListener.class)
                .controllers(SessionHeartbeatController.class, ViewPublicPageController.class)
                .servlet("logout", new PlainPage("logout-ok"), PageRoutes.of("/logoutPage").page("success"))
                .servlet("loginfailed", new PlainPage("loginfailed-ok"), PageRoutes.of("/loginfailed").page("success"))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** Stands for a page that does not ask for a session itself. */
    static final class PlainPage extends HttpServlet {
        private static final long serialVersionUID = 1L;
        private final String text;

        PlainPage(String text) {
            this.text = text;
        }

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.getWriter().write(text);
        }
    }

    @BeforeEach
    void resetCounter() {
        sessionsCreated.set(0);
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "/carlos/status/SessionHeartbeat?request_locale=en; {\"valid\":false}",
            "/carlos/status/SessionHeartbeat?request_locale=fr; {\"valid\":false}",
            "/carlos/logoutPage?request_locale=en; logout-ok",
            "/carlos/loginfailed?request_locale=en; loginfailed-ok"
    })
    @DisplayName("should answer pre-auth route with ?request_locale= without creating a session or Set-Cookie")
    void shouldNotCreateSession_forAnonymousLocaleRequest(String path, String body) throws Exception {
        HttpResponse<String> response = server.get(path);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(body);
        assertThat(response.headers().allValues("Set-Cookie")).as("no session cookie may be issued on %s", path).isEmpty();
        assertThat(sessionsCreated.get()).as("no HttpSession may be created on %s", path).isZero();
    }

    @Test
    @DisplayName("should count a session that a page does create")
    void shouldCountSession_whenPageCreatesOne() throws Exception {
        try (PageTomcat other = PageTomcat.in(directory.resolve("other")).listener(SessionCounterListener.class)
                .controllers(PageWithSession.class).start()) {
            assertThat(other.get("/carlos/session").headers().allValues("Set-Cookie")).hasSize(1);
        }
        assertThat(sessionsCreated.get()).isEqualTo(1);
    }

    /** Shows that the counter and the cookie check of this test would notice a session. */
    @PageController
    @PublicPage
    public static class PageWithSession {

        @GetOrPostMapping("/session")
        public String create(HttpServletRequest request) {
            request.getSession();
            return PageSupport.NONE;
        }
    }
}
