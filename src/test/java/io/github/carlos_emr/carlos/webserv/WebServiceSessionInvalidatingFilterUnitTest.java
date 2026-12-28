/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link WebServiceSessionInvalidatingFilter} verifying cross-site GET logout CSRF
 * protection and ContainerRequestPath-based REST/OAuth preservation.
 */
@Tag("unit")
@Tag("security")
class WebServiceSessionInvalidatingFilterUnitTest {

    @Test
    @DisplayName("should preserve pre-existing browser session when SOAP endpoint is requested")
    void shouldPreservePreExistingSession_whenSoapEndpointRequested() throws Exception {
        WebServiceSessionInvalidatingFilter filter = new WebServiceSessionInvalidatingFilter();
        filter.init(new MockFilterConfig());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/ws/LoginService");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/LoginService");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        request.setSession(session);

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> { });

        assertThat(session.isInvalid()).isFalse();
        assertThat(request.getSession(false)).isSameAs(session);
        filter.destroy();
    }

    @Test
    @DisplayName("should invalidate newly minted session when stateless SOAP call creates one")
    void shouldInvalidateNewlyCreatedSession_whenStatelessSoapCallCreatesOne() throws Exception {
        WebServiceSessionInvalidatingFilter filter = new WebServiceSessionInvalidatingFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/ScheduleService");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/ScheduleService");
        MockHttpSession[] created = new MockHttpSession[1];

        FilterChain chain = (ServletRequest req, ServletResponse res) -> {
            HttpSession s = ((HttpServletRequest) req).getSession(true);
            created[0] = (MockHttpSession) s;
        };

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(created[0]).isNotNull();
        assertThat(created[0].isInvalid()).isTrue();
    }

    @Test
    @DisplayName("should complete cleanly when stateless SOAP call never creates a session")
    void shouldCompleteCleanly_whenStatelessSoapCallLeavesNoSession() throws Exception {
        WebServiceSessionInvalidatingFilter filter = new WebServiceSessionInvalidatingFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/ScheduleService");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/ScheduleService");

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> { });

        assertThat(request.getSession(false)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/ws/rs",
            "/ws/rs/status/checkIfAuthed",
            "/ws/oauth",
            "/ws/oauth/authorize",
            "/ws/services",
            "/ws/services/patients"
    })
    @DisplayName("should preserve newly created session on REST, OAuth and services paths")
    void shouldPreserveSession_forRestOAuthAndServicesPaths(String containerPath) throws Exception {
        WebServiceSessionInvalidatingFilter filter = new WebServiceSessionInvalidatingFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos" + containerPath);
        request.setContextPath("/carlos");
        request.setServletPath(containerPath);
        MockHttpSession[] created = new MockHttpSession[1];

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            created[0] = (MockHttpSession) ((HttpServletRequest) req).getSession(true);
        });

        assertThat(created[0]).isNotNull();
        assertThat(created[0].isInvalid()).isFalse();
    }

    @Test
    @DisplayName("should not confuse sibling prefix like /ws/rsExtra with /ws/rs")
    void shouldInvalidateSession_forSiblingPrefixNotUnderRest() throws Exception {
        WebServiceSessionInvalidatingFilter filter = new WebServiceSessionInvalidatingFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/rsExtra");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/rsExtra");
        MockHttpSession[] created = new MockHttpSession[1];

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            created[0] = (MockHttpSession) ((HttpServletRequest) req).getSession(true);
        });

        assertThat(created[0]).isNotNull();
        assertThat(created[0].isInvalid()).isTrue();
    }
}
