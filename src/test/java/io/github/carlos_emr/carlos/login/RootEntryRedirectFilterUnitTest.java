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
package io.github.carlos_emr.carlos.login;

import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests the public login-view forwarding filter.
 *
 * <p>The filter is intentionally narrow: it renders the public login GET/HEAD view and rejects
 * mutating methods for that route. The forced-reset view also gets a pre-CSRF method guard here,
 * but GET/HEAD still pass to its controller, which checks the token. Provider pages should not be
 * added here, because their controllers check who may use them.</p>
 */
@Tag("unit")
@DisplayName("RootEntryRedirectFilter")
class RootEntryRedirectFilterUnitTest {

    private RootEntryRedirectFilter filter;
    private HttpServletRequest request;
    private HttpServletResponse response;
    private FilterChain chain;
    private RequestDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        filter = new RootEntryRedirectFilter();
        request = mock(HttpServletRequest.class);
        response = mock(HttpServletResponse.class);
        chain = mock(FilterChain.class);
        dispatcher = mock(RequestDispatcher.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/carlos", "/carlos/"})
    @DisplayName("should forward both context root forms to the login JSP without caching")
    void shouldForwardContextRoot_toLoginJspWithoutCaching(String requestUri) throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn(requestUri);
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestDispatcher("/WEB-INF/jsp/login/index.jsp")).thenReturn(dispatcher);

        filter.doFilter(request, response, chain);

        verify(response).setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        verify(dispatcher).forward(request, response);
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    @DisplayName("should forward canonical index path to login JSP")
    void shouldForwardCanonicalIndexPath_toLoginJsp() throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos/index");
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestDispatcher("/WEB-INF/jsp/login/index.jsp")).thenReturn(dispatcher);

        filter.doFilter(request, response, chain);

        verify(response).setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        verify(dispatcher).forward(request, response);
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    @DisplayName("should forward HEAD index path to login JSP")
    void shouldForwardHeadIndexPath_toLoginJsp() throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos/index");
        when(request.getMethod()).thenReturn("HEAD");
        when(request.getRequestDispatcher("/WEB-INF/jsp/login/index.jsp")).thenReturn(dispatcher);

        filter.doFilter(request, response, chain);

        verify(response).setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        verify(dispatcher).forward(request, response);
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    @DisplayName("should reject non view methods for login entry paths")
    void shouldRejectNonViewMethods_forLoginEntryPaths() throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos/index");
        when(request.getMethod()).thenReturn("POST");

        filter.doFilter(request, response, chain);

        verify(response).setHeader("Allow", "GET, HEAD");
        verify(response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(chain, never()).doFilter(request, response);
        verify(dispatcher, never()).forward(request, response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should pass force password reset view methods through to the page")
    void shouldPassForcePasswordResetViewMethods_throughToThePage(String method) throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos/forcepasswordreset");
        when(request.getMethod()).thenReturn(method);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(response, never()).sendRedirect(anyString());
        verify(response, never()).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(dispatcher, never()).forward(request, response);
    }

    @Test
    @DisplayName("should reject force password reset non view methods before CSRF")
    void shouldRejectForcePasswordResetNonViewMethods_beforeCsrf() throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos/forcepasswordreset");
        when(request.getMethod()).thenReturn("POST");

        filter.doFilter(request, response, chain);

        verify(response).setHeader("Allow", "GET, HEAD");
        verify(response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(chain, never()).doFilter(request, response);
        verify(dispatcher, never()).forward(request, response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/closenreload", "/errorpage", "/failure", "/loginfailed", "/logoutPage", "/securityError"})
    @DisplayName("should pass public utility pages through to their controllers")
    void shouldPassPublicUtilityPages_throughToTheirControllers(String publicPath) throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos" + publicPath);
        when(request.getMethod()).thenReturn("GET");

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(dispatcher, never()).forward(request, response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/closenreload", "/errorpage", "/failure", "/loginfailed", "/securityError"})
    @DisplayName("should leave the HTTP method of public utility pages to their controllers")
    void shouldNotEnforceMethodGuard_forPublicUtilityPages(String publicPath) throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos" + publicPath);
        when(request.getMethod()).thenReturn("POST");

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(response, never()).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(dispatcher, never()).forward(request, response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should pass logout page view methods through to the page")
    void shouldPassLogoutPageViewMethods_throughToThePage(String method) throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos/logoutPage");
        when(request.getMethod()).thenReturn(method);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(response, never()).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(dispatcher, never()).forward(request, response);
    }

    @Test
    @DisplayName("should reject logout page non view methods before CSRF")
    void shouldRejectLogoutPageNonViewMethods_beforeCsrf() throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos/logoutPage");
        when(request.getMethod()).thenReturn("POST");

        filter.doFilter(request, response, chain);

        verify(response).setHeader("Allow", "GET, HEAD");
        verify(response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(chain, never()).doFilter(request, response);
        verify(dispatcher, never()).forward(request, response);
    }

    @Test
    @DisplayName("should forward server root when app is deployed at root")
    void shouldForwardServerRoot_whenAppIsDeployedAtRoot() throws Exception {
        when(request.getContextPath()).thenReturn("");
        when(request.getRequestURI()).thenReturn("/");
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestDispatcher("/WEB-INF/jsp/login/index.jsp")).thenReturn(dispatcher);

        filter.doFilter(request, response, chain);

        verify(response).setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        verify(dispatcher).forward(request, response);
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    @DisplayName("should pass through non root request")
    void shouldPassThroughNonRoot_request() throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos/provider/providercontrol");

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(response, never()).sendRedirect(anyString());
    }
    @Test
    @DisplayName("should forward an encoded alias of the index path to the login JSP")
    void shouldForwardEncodedIndexAlias_toLoginJsp() throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos/%69ndex");
        when(request.getServletPath()).thenReturn("/index");
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestDispatcher("/WEB-INF/jsp/login/index.jsp")).thenReturn(dispatcher);

        filter.doFilter(request, response, chain);

        verify(response).setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        verify(dispatcher).forward(request, response);
        verify(chain, never()).doFilter(request, response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/carlos/forcepasswordreset;x", "/carlos/forc%65passwordreset"})
    @DisplayName("should refuse a POST to an alias of the force password reset view")
    void shouldRejectForcePasswordResetAlias_whenMethodIsPost(String requestUri) throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn(requestUri);
        when(request.getServletPath()).thenReturn("/forcepasswordreset");
        when(request.getMethod()).thenReturn("POST");

        filter.doFilter(request, response, chain);

        verify(response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    @DisplayName("should pass a request whose raw URI only looks like the index path")
    void shouldPassThrough_whenContainerPathIsNotIndex() throws Exception {
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRequestURI()).thenReturn("/carlos/index");
        when(request.getServletPath()).thenReturn("/provider");
        when(request.getPathInfo()).thenReturn("/providercontrol");

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(dispatcher, never()).forward(request, response);
    }
}
