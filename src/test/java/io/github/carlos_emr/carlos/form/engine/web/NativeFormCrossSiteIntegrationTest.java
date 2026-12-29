/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.app.CarlosCsrfGuardFilter;
import io.github.carlos_emr.carlos.app.CsrfGuardFixture;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Another site can make the browser of a signed-in clinician send a request, with the session but without the token. The
 * addresses are read from the configuration of the actions, so a route that is added later is checked as well.
 */
@Tag("integration")
@DisplayName("Requests to an open form from another site")
class NativeFormCrossSiteIntegrationTest {
    private static final Pattern ROUTE = Pattern.compile("<action name=\"(form/native[A-Za-z]*)\"");
    private static final String BODY = "{\"token\":\"FAKE\"}";

    static List<String> routes() throws Exception {
        String actions = Files.readString(Path.of("src/main/webapp/WEB-INF/classes/struts-form.xml"));
        List<String> routes = ROUTE.matcher(actions).results().map(found -> "/" + found.group(1)).toList();
        assertThat(routes).contains("/form/nativeSave", "/form/nativeDraft", "/form/nativeInvoke", "/form/nativeReport");
        return routes;
    }

    @ParameterizedTest
    @MethodSource("routes")
    void shouldRefuseAPost_withoutTheTokenOfTheSession(String route) throws Exception {
        try (var fixture = CsrfGuardFixture.loadShippedConfiguration()) {
            var guard = fixture.guard();
            var session = new MockHttpSession();
            var page = new MockHttpServletRequest("GET", "/form/native");
            page.setServletPath("/form/native");
            page.setSession(session);
            assertThat(send(page)).isEqualTo("reached");
            String token = guard.getTokenService().getMasterToken(guard.getLogicalSessionExtractor().extract(page).getKey());
            assertThat(token).isNotBlank();

            // An image or a form of another site cannot set a header. A script there cannot read the token.
            assertThat(send(post(route, session, null, null))).isEqualTo("403");
            assertThat(send(post(route, session, null, "XMLHttpRequest"))).isEqualTo("403");
            assertThat(send(post(route, session, "FAKE-of-another-session", "XMLHttpRequest"))).isEqualTo("403");
            assertThat(send(post(route, session, token, "XMLHttpRequest"))).isEqualTo("reached with " + BODY);
        }
    }

    private static MockHttpServletRequest post(String route, MockHttpSession session, String token, String requestedWith) {
        var request = new MockHttpServletRequest("POST", route);
        request.setServletPath(route);
        request.setSession(session);
        request.setContentType(requestedWith == null ? "text/plain" : "application/json");
        request.setContent(BODY.getBytes(StandardCharsets.UTF_8));
        if (requestedWith != null) request.addHeader("X-Requested-With", requestedWith);
        if (token != null) request.addHeader("CSRF-TOKEN", token);
        return request;
    }

    /** What the filter does with the request. The routes read the body themselves, so it has to be whole behind the filter. */
    private static String send(MockHttpServletRequest request) throws Exception {
        var reached = new AtomicReference<String>();
        var response = new MockHttpServletResponse();
        new CarlosCsrfGuardFilter().doFilter(request, response, (behind, _) -> {
            String body = new String(((HttpServletRequest) behind).getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            reached.set(body.isEmpty() ? "reached" : "reached with " + body);
        });
        return reached.get() == null ? Integer.toString(response.getStatus()) : reached.get();
    }
}
