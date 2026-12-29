/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Pins {@link ContainerRequestPath}: the in-context path the servlet container mapped, which is
 * the path Struts 7.5 dispatches (S2-086), not the raw request URI.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@Tag("security")
@DisplayName("ContainerRequestPath")
class ContainerRequestPathUnitTest {

    @Test
    @DisplayName("should return the decoded container path rather than the raw URI")
    void shouldReturnDecodedContainerPath_forDefaultServletRequest() {
        MockHttpServletRequest request = request("/carlos/tickler/%61ddTickler");
        request.setServletPath("/tickler/addTickler");

        assertThat(ContainerRequestPath.of(request)).isEqualTo("/tickler/addTickler");
    }

    @Test
    @DisplayName("should join servlet path and path info for a prefix-mapped servlet")
    void shouldJoinServletPathAndPathInfo_forPrefixMappedServlet() {
        MockHttpServletRequest request = request("/carlos/ws/rs/status");
        request.setServletPath("/ws");
        request.setPathInfo("/rs/status");

        assertThat(ContainerRequestPath.of(request)).isEqualTo("/ws/rs/status");
    }

    @Test
    @DisplayName("should fall back to the raw path without context when the container gave none")
    void shouldFallBackToRawPathWithoutContext_whenContainerPathMissing() {
        MockHttpServletRequest request = request("/carlos/login");

        assertThat(ContainerRequestPath.of(request)).isEqualTo("/login");
    }

    @Test
    @DisplayName("should return path info alone when a /* mapping leaves the servlet path empty")
    void shouldReturnPathInfo_whenServletPathIsEmpty() {
        MockHttpServletRequest request = request("/carlos/rs/status");
        request.setPathInfo("/rs/status");

        assertThat(ContainerRequestPath.of(request)).isEqualTo("/rs/status");
    }

    @Test
    @DisplayName("should return path info alone when a request double reports no servlet path")
    void shouldReturnPathInfo_whenServletPathIsNull() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getPathInfo()).thenReturn("/rs/status");

        assertThat(ContainerRequestPath.of(request)).isEqualTo("/rs/status");
    }

    @Test
    @DisplayName("should fall back to the raw URI when a request double reports no container path")
    void shouldFallBackToRawUri_whenServletPathAndContextAreNull() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/login");

        assertThat(ContainerRequestPath.of(request)).isEqualTo("/login");
    }

    @Test
    @DisplayName("should return an empty path when neither a container path nor a URI exists")
    void shouldReturnEmptyPath_whenRequestUriIsNull() {
        HttpServletRequest request = mock(HttpServletRequest.class);

        assertThat(ContainerRequestPath.of(request)).isEmpty();
    }

    @Test
    @DisplayName("should keep the whole raw URI when it does not start with the context path")
    void shouldKeepRawUri_whenUriIsOutsideContextPath() {
        MockHttpServletRequest request = request("/other/login");

        assertThat(ContainerRequestPath.of(request)).isEqualTo("/other/login");
    }

    private static MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setContextPath("/carlos");
        request.setServletPath("");
        return request;
    }
}
