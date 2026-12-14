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
import jakarta.servlet.FilterConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Shows, by driving the real {@link HttpMethodGuardFilter}, what the request-method guard does to the
 * short follow-up measurement route ({@code oscarMeasurement/AddShortMeasurement}). The action behind
 * the route has no request-method rule of its own, so this filter is the only thing that stops a GET
 * or a HEAD from reaching it. The filter treats the route as a mutator because its action name starts
 * with {@code add}.
 *
 * <p>This class pins the filter's current rules for this one route; it does not test the action
 * ({@code EctAddShortMeasurement2ActionUnitTest} does, and does not depend on this class). If the
 * guard's rules change on purpose, update these cases with them.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("Method guard on the short follow-up measurement route")
class AddShortMeasurementRouteGuardUnitTest {

    private static final String ROUTE = "/carlos/oscarMeasurement/AddShortMeasurement";

    private HttpMethodGuardFilter filter;
    private HttpServletRequest request;
    private HttpServletResponse response;
    private FilterChain chain;

    private void request(String method, String methodParameter) throws Exception {
        filter = new HttpMethodGuardFilter();
        FilterConfig filterConfig = mock(FilterConfig.class);
        // The allow-list the application ships with (web.xml): one unrelated route.
        when(filterConfig.getInitParameter("allowList")).thenReturn("addeditservicecode");
        filter.init(filterConfig);
        request = mock(HttpServletRequest.class);
        response = mock(HttpServletResponse.class);
        chain = mock(FilterChain.class);
        when(request.getContextPath()).thenReturn("/carlos");
        when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        when(request.getMethod()).thenReturn(method);
        when(request.getRequestURI()).thenReturn(ROUTE);
        when(request.getParameter("method")).thenReturn(methodParameter);
    }

    static Stream<Arguments> safeMethods() {
        return Stream.of(
                Arguments.of("GET", null), Arguments.of("GET", "addMeasurements"),
                Arguments.of("HEAD", null), Arguments.of("HEAD", "addMeasurements"));
    }

    @ParameterizedTest(name = "a {0} with method={1} is answered 405 before the action runs")
    @MethodSource("safeMethods")
    @DisplayName("should refuse a GET or HEAD for the short measurement route, with either method value")
    void shouldRefuse_whenTheRouteIsGotOrHeaded(String method, String methodParameter) throws Exception {
        request(method, methodParameter);

        filter.doFilter(request, response, chain);

        verify(response).sendError(eq(HttpServletResponse.SC_METHOD_NOT_ALLOWED), anyString());
        verify(chain, never()).doFilter(request, response);
    }

    @ParameterizedTest(name = "a POST with method={0} reaches the action")
    @ValueSource(strings = {"addMeasurements", "none"})
    @DisplayName("should pass a POST for the short measurement route through to the action")
    void shouldPassThrough_whenTheRouteIsPosted(String methodParameter) throws Exception {
        request("POST", methodParameter.equals("none") ? null : methodParameter);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(response, never()).sendError(anyInt(), anyString());
    }
}
