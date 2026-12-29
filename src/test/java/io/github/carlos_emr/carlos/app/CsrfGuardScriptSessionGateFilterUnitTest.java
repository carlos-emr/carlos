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

import java.util.stream.Stream;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.login.LoginCredentialCache;
import io.github.carlos_emr.carlos.login.PendingMfaChallenges;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins {@link CsrfGuardScriptSessionGateFilter}: CSRFGuard's script servlet mints a session
 * and a master token for whoever asks, so an anonymous caller could create sessions at will. The
 * gate passes the request on only for a session that is logged in or part-way through login, and
 * answers everyone else with an inert script, without creating a session.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("security")
@DisplayName("CsrfGuardScriptSessionGateFilter")
class CsrfGuardScriptSessionGateFilterUnitTest {

    private CsrfGuardScriptSessionGateFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        filter = new CsrfGuardScriptSessionGateFilter();
        request = new MockHttpServletRequest("GET", "/carlos/csrfguard");
        request.setContextPath("/carlos");
        request.setServletPath("/csrfguard");
        response = new MockHttpServletResponse();
        chain = mock(FilterChain.class);
    }

    @Test
    @DisplayName("should answer an inert script without creating a session when the caller has none")
    void shouldAnswerInertScript_whenCallerHasNoSession() throws Exception {
        filter.doFilter(request, response, chain);

        verifyNoInteractions(chain);
        assertThat(request.getSession(false)).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("text/javascript");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentAsString())
                .isEqualTo(CsrfGuardScriptSessionGateFilter.NO_SESSION_SCRIPT)
                .doesNotContain("masterTokenValue");
    }

    @Test
    @DisplayName("should answer an inert script when the session holds no login state")
    void shouldAnswerInertScript_whenSessionHoldsNoLoginState() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("unrelated", "value");
        request.setSession(session);

        filter.doFilter(request, response, chain);

        verifyNoInteractions(chain);
        assertThat(response.getContentAsString()).isEqualTo(CsrfGuardScriptSessionGateFilter.NO_SESSION_SCRIPT);
    }

    @Test
    @DisplayName("should answer an inert script when the session was invalidated before the gate looked")
    void shouldAnswerInertScript_whenSessionWasInvalidated() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        request.setSession(session);
        session.invalidate();

        filter.doFilter(request, response, chain);

        verifyNoInteractions(chain);
        assertThat(response.getContentAsString()).isEqualTo(CsrfGuardScriptSessionGateFilter.NO_SESSION_SCRIPT);
    }

    @Test
    @DisplayName("should answer an inert script when a concurrent logout invalidates the session mid-check")
    void shouldAnswerInertScript_whenSessionIsInvalidatedDuringCheck() throws Exception {
        // getSession(false) still hands back the session, but a logout on another thread has
        // invalidated it by the time the gate reads it, so every attribute read throws.
        HttpSession invalidated = mock(HttpSession.class);
        when(invalidated.getAttribute(anyString())).thenThrow(new IllegalStateException("invalidated"));
        HttpServletRequest racing = new HttpServletRequestWrapper(request) {
            @Override
            public HttpSession getSession(boolean create) {
                return invalidated;
            }
        };

        filter.doFilter(racing, response, chain);

        verifyNoInteractions(chain);
        verify(invalidated).getAttribute(anyString());
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo(CsrfGuardScriptSessionGateFilter.NO_SESSION_SCRIPT);
    }

    @Test
    @DisplayName("should send headers but no body for a HEAD request without a session")
    void shouldSendNoBody_forHeadWithoutSession() throws Exception {
        request.setMethod("HEAD");

        filter.doFilter(request, response, chain);

        verifyNoInteractions(chain);
        assertThat(response.getContentType()).startsWith("text/javascript");
        assertThat(response.getContentAsString()).isEmpty();
    }

    static Stream<String> loginStateAttributes() {
        return Stream.of(
                "user",
                LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR,
                PendingMfaChallenges.AUTH_ATTR,
                PendingMfaChallenges.TOKEN_ATTR,
                PendingMfaChallenges.PROVIDER_NO_ATTR,
                PendingMfaChallenges.LEGACY_REGISTRATION_SECRET_ATTR);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("loginStateAttributes")
    @DisplayName("should pass the request to CSRFGuard when the session holds login state")
    void shouldPassToCsrfGuard_whenSessionHoldsLoginState(String attribute) throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(attribute, "value");
        request.setSession(session);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(response.getHeader("Cross-Origin-Resource-Policy")).isEqualTo("same-origin");
        assertThat(response.getContentAsString()).isEmpty();
    }

    @Test
    @DisplayName("should pass to CSRFGuard when Sec-Fetch-Site is same-origin")
    void shouldPassToCsrfGuard_whenSecFetchSiteIsSameOrigin() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        request.setSession(session);
        request.addHeader("Sec-Fetch-Site", "same-origin");

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(response.getHeader("Cross-Origin-Resource-Policy")).isEqualTo("same-origin");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"same-site", "cross-site", "none", ""})
    @DisplayName("should return inert script when Sec-Fetch-Site is not same-origin even with authenticated session")
    void shouldAnswerInertScript_whenSecFetchSiteIsNotSameOrigin(String fetchSite) throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", "999998");
        request.setSession(session);
        request.addHeader("Sec-Fetch-Site", fetchSite);

        filter.doFilter(request, response, chain);

        verifyNoInteractions(chain);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Cross-Origin-Resource-Policy")).isEqualTo("same-origin");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getContentAsString()).isEqualTo(CsrfGuardScriptSessionGateFilter.NO_SESSION_SCRIPT);
    }
}
