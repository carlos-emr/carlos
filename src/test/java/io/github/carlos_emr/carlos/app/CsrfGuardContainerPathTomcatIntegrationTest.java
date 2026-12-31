/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.PageTomcat;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.bind.annotation.RequestMapping;


/**
 * Runs the real {@link CarlosCsrfGuardFilter}, with the shipped {@code Owasp.CsrfGuard.properties},
 * ahead of the page servlet on a real Tomcat, so Tomcat itself decodes, strips path parameters from and
 * normalises each request path. Requests go out exactly as written.
 *
 * <p>CSRFGuard matches its unprotected-page patterns against the raw URI. Before the filter
 * validated the container path, {@code POST /tickler/addTickler;.ico} matched the {@code *.ico}
 * exemption and {@code POST /ws/..;/tickler/addTickler} matched {@code /ws/*}, and both ran the
 * page without a token. A second server without the guard shows that both spellings do reach it.
 * The webapp is deployed at the root context because the shipped patterns'
 * {@code %servletContext%} resolves to the empty string without CSRFGuard's context listener; at
 * {@code /carlos} the raw URIs would not match the exemptions and the test would prove nothing.
 *
 * @since 2026-12-04
 */
@Tag("integration")
@Tag("security")
@Tag("filter")
@DisplayName("CSRF exemptions judged on the container path, on a real Tomcat")
class CsrfGuardContainerPathTomcatIntegrationTest {

    private static final AtomicInteger RUNS = new AtomicInteger();

    @TempDir
    private static Path directory;
    private static CsrfGuardFixture guard;
    private static PageTomcat server;

    @BeforeAll
    static void startServer() throws Exception {
        guard = CsrfGuardFixture.loadShippedConfiguration();
        server = PageTomcat.in(directory.resolve("guarded"), "").filter(new CarlosCsrfGuardFilter(), "/*")
                .controllers(RecordingPage.class).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        try {
            if (server != null) {
                server.close();
            }
        } finally {
            if (guard != null) {
                guard.close();
            }
        }
    }

    @BeforeEach
    void resetRuns() {
        RUNS.set(0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/tickler/addTickler;.ico", "/ws/..;/tickler/addTickler"})
    @DisplayName("should reach the page with both spellings when nothing guards it")
    void shouldRunPage_withoutTheGuard(String address) throws Exception {
        try (PageTomcat unguarded = PageTomcat.in(directory.resolve("unguarded" + address.length()), "")
                .controllers(RecordingPage.class).start()) {
            assertThat(unguarded.post(address).statusCode()).isEqualTo(200);
        }
        assertThat(RUNS.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse a tokenless POST whose raw URI ends in .ico but names a page")
    void shouldRejectTokenlessPost_whenIconPathParameterHidesPage() throws Exception {
        assertThat(server.post("/tickler/addTickler;.ico").statusCode()).isEqualTo(403);

        assertThat(RUNS.get()).isZero();
    }

    @Test
    @DisplayName("should refuse a tokenless POST whose raw URI starts with /ws/ but names a page")
    void shouldRejectTokenlessPost_whenWsDotSegmentLeavesExemptPrefix() throws Exception {
        assertThat(server.post("/ws/..;/tickler/addTickler").statusCode()).isEqualTo(403);

        assertThat(RUNS.get()).isZero();
    }

    @Test
    @DisplayName("should still let a tokenless POST through to the web-service path")
    void shouldPassTokenlessPost_forWebServicePath() throws Exception {
        assertThat(server.post("/ws/rs/consults").statusCode()).as("the /ws/* exemption still applies to what it names").isEqualTo(404);
    }

    /** Stands in for the mutator: records that it ran and answers 200 directly. */
    @PageController
    @PublicPage
    public static class RecordingPage {

        @RequestMapping("/tickler/addTickler")
        public String add(HttpServletResponse response) throws IOException {
            RUNS.incrementAndGet();
            response.setContentType("text/plain");
            response.getWriter().write("ran");
            return PageSupport.NONE;
        }
    }
}
