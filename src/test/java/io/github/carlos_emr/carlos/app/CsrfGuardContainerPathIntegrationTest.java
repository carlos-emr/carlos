/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The CSRF filter must judge a request by the path the container will run, not the raw URI.
 *
 * <p>CSRFGuard decides whether a page is unprotected from {@code getRequestURI()}, which Tomcat
 * keeps exactly as sent. Since Struts 7.5 a request such as {@code /tickler/addTickler;.ico} runs
 * the {@code addTickler} action (Tomcat strips the path parameter), while its raw URI matches the
 * shipped {@code *.ico} exemption; {@code /ws/..;/tickler/addTickler} runs {@code addTickler}
 * while its raw URI matches the {@code /ws/*} exemption, under Struts 7.4 as well. Each request here
 * carries the servlet path Tomcat 11 produces for it, runs the real {@link CarlosCsrfGuardFilter}
 * against the shipped {@code Owasp.CsrfGuard.properties}, and has no token.
 *
 * <p>The context path is empty because the shipped patterns' {@code %servletContext%} resolves to
 * the empty string without a servlet context listener.
 *
 * @since 2026-12-03
 */
@Tag("integration")
@Tag("security")
@Tag("filter")
class CsrfGuardContainerPathIntegrationTest {

    @Test
    @DisplayName("should refuse a tokenless POST whose raw URI ends in .ico but runs an action")
    void shouldRejectTokenlessPost_whenIconPathParameterHidesAction() throws Exception {
        assertThat(runTokenlessPost("/tickler/addTickler;.ico", "/tickler/addTickler", null)).isFalse();
    }

    @Test
    @DisplayName("should refuse a tokenless POST whose raw URI starts with /ws/ but runs an action")
    void shouldRejectTokenlessPost_whenWsDotSegmentLeavesExemptPrefix() throws Exception {
        assertThat(runTokenlessPost("/ws/..;/tickler/addTickler", "/tickler/addTickler", null)).isFalse();
    }

    @Test
    @DisplayName("should still pass a tokenless POST to the web-service servlet")
    void shouldPassTokenlessPost_forWebServicePath() throws Exception {
        assertThat(runTokenlessPost("/ws/rs/consults", "/ws", "/rs/consults")).isTrue();
    }

    /**
     * Sends a POST without a CSRF token through the filter on an established session.
     *
     * @return whether the request reached the rest of the chain
     */
    private static boolean runTokenlessPost(String rawUri, String servletPath, String pathInfo)
            throws Exception {
        try (CsrfGuardFixture ignored = CsrfGuardFixture.loadShippedConfiguration()) {
            CarlosCsrfGuardFilter filter = new CarlosCsrfGuardFilter();
            MockHttpServletRequest request = new MockHttpServletRequest("POST", rawUri);
            request.setContextPath("");
            request.setServletPath(servletPath);
            request.setPathInfo(pathInfo);
            request.getSession();
            AtomicBoolean reached = new AtomicBoolean();
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> reached.set(true));
            if (!reached.get()) {
                assertThat(response.getStatus()).isEqualTo(403);
            }
            return reached.get();
        }
    }
}
