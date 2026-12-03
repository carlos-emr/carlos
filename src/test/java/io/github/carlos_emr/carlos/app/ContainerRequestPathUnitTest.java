/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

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

    private static MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setContextPath("/carlos");
        request.setServletPath("");
        return request;
    }
}
