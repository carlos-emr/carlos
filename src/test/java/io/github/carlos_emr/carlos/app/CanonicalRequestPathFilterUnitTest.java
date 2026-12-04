/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Pins {@link CanonicalRequestPathFilter}: a raw request path whose meaning changes when the
 * container decodes or normalises it is refused before any filter or action sees it, so no check
 * that still reads the raw URI can be steered past by an alias of a protected route.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("security")
@DisplayName("CanonicalRequestPathFilter")
class CanonicalRequestPathFilterUnitTest {

    private CanonicalRequestPathFilter filter;
    private MockHttpServletResponse response;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        filter = new CanonicalRequestPathFilter();
        response = new MockHttpServletResponse();
        chain = mock(FilterChain.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/tickler/addTickler;.ico",
            "/tickler;x/addTickler",
            "/ws/..;/tickler/addTickler",
            "/tickler/%2e%2e/admin/x",
            "/tickler/%2E/addTickler",
            "/tickler%2faddTickler",
            "/tickler%2FaddTickler",
            "/tickler%5caddTickler",
            "/tickler\\addTickler",
            "/tickler/%252e%252e/x",
            "/tickler/%3baddTickler",
            "/login%00",
            "/a/./login",
            "/a/../login",
            "/a/..",
            "/a/.",
            "/login;JSESSIONID=abc/x",
            "/login\u0007",
            "/login%zz",
            "/login%2",
            "/login%7f"
    })
    @DisplayName("should refuse a raw path the container would rewrite")
    void shouldRefuseRawPath_whenContainerWouldRewriteIt(String path) throws Exception {
        MockHttpServletRequest request = request(path);

        filter.doFilter(request, response, chain);

        verifyNoInteractions(chain);
        assertThat(response.getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/",
            "/index",
            "/tickler/addTickler",
            "/ws/rs/demographics/search/Smith%20John",
            "/library/bootstrap/5.3.8/css/bootstrap.min.css",
            "/provider//providercontrol",
            "/login;jsessionid=0123456789ABCDEF",
            "/eform/a.b.c/x"
    })
    @DisplayName("should pass a raw path that names exactly what the container will run")
    void shouldPassRawPath_whenItIsCanonical(String path) throws Exception {
        MockHttpServletRequest request = request(path);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    /**
     * The rules judge only what follows the context path. Asserting the judged path itself, rather than
     * a canonical URI that passes whether or not the context is stripped, makes a regression in the
     * stripping fail here.
     */
    @Test
    @DisplayName("should judge the path below the context path only")
    void shouldJudgePathBelowContext_whenContextPathHasNoAlias() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/tickler/addTickler");
        request.setContextPath("/carlos");

        assertThat(CanonicalRequestPathFilter.pathBelowContext(request)).isEqualTo("/tickler/addTickler");
        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("should judge the context's own root as an empty path")
    void shouldJudgeEmptyPath_whenRequestIsTheContextRoot() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos");
        request.setContextPath("/carlos");

        assertThat(CanonicalRequestPathFilter.pathBelowContext(request)).isEmpty();
    }

    @Test
    @DisplayName("should judge the whole raw URI when it does not start with the context path")
    void shouldJudgeWholeUri_whenUriIsOutsideContextPath() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/other/tickler/addTickler");
        request.setContextPath("/carlos");

        assertThat(CanonicalRequestPathFilter.pathBelowContext(request)).isEqualTo("/other/tickler/addTickler");
    }

    @Test
    @DisplayName("should judge the whole raw URI when the application is the root context")
    void shouldJudgeWholeUri_whenContextPathIsEmpty() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/tickler/%2e%2e/admin");
        request.setContextPath("");

        filter.doFilter(request, response, chain);

        verifyNoInteractions(chain);
        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should pass a request that carries no request URI")
    void shouldPass_whenRequestUriIsMissing() throws Exception {
        jakarta.servlet.http.HttpServletRequest request = mock(jakarta.servlet.http.HttpServletRequest.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    /**
     * A reporting patient-set name is free text and may hold a literal "%". In the lookup's path
     * form its escape ({@code %25}) is refused; the query form carries the same name, because this
     * filter judges the path and never the query string.
     */
    @Test
    @DisplayName("should pass a percent sign in the query string while refusing it in the path")
    void shouldPassAPercentSignInTheQueryString_whenThePathFormIsRefused() throws Exception {
        filter.doFilter(request("/ws/rs/reporting/demographicSets/demographicSet/A1c%20over%208%25"), response, chain);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(chain);

        MockHttpServletRequest inQuery = request("/ws/rs/reporting/demographicSets/demographicSet");
        inQuery.setQueryString("name=A1c%20over%208%25");
        MockHttpServletResponse queryResponse = new MockHttpServletResponse();
        filter.doFilter(inQuery, queryResponse, chain);
        verify(chain).doFilter(inQuery, queryResponse);
        assertThat(queryResponse.getStatus()).isEqualTo(200);
    }

    private static MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos" + path);
        request.setContextPath("/carlos");
        return request;
    }
}
