/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import java.io.IOException;
import java.net.http.HttpRequest;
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
import org.springframework.web.bind.annotation.RequestMapping;


import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs a real Tomcat with the real {@link HttpMethodGuardFilter} ahead of the page servlet. The servlet
 * selects the page from the path that the container decoded, so a percent-encoded name reaches the page.
 * When the guard judged the raw address, {@code GET /tickler/%61ddTickler} ran a mutator (found with
 * Struts, which decoded the path as well). The guard must judge the decoded path.
 *
 * @since 2026-12-03
 */
@Tag("integration")
@Tag("security")
@Tag("filter")
@DisplayName("HttpMethodGuardFilter and the page servlet on a real Tomcat")
class EncodedPathGuardIntegrationTest {

    private static final AtomicInteger RUNS = new AtomicInteger();

    @TempDir
    private static Path directory;
    private static PageTomcat server;

    @BeforeAll
    static void startServer() throws Exception {
        server = PageTomcat.in(directory).filter(new HttpMethodGuardFilter(), "/*").controllers(RecordingPage.class)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void resetRuns() {
        RUNS.set(0);
    }

    @Test
    @DisplayName("should run the page of the decoded name for a percent-encoded POST")
    void shouldRunPageOfDecodedName_forPercentEncodedPost() throws Exception {
        assertThat(server.post("/carlos/tickler/%61ddTickler").statusCode()).isEqualTo(200);

        assertThat(RUNS.get()).as("%61ddTickler is addTickler").isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse GET when the name of the mutator is percent-encoded")
    void shouldRefuseGet_whenMutatorNameIsPercentEncoded() throws Exception {
        assertThat(server.get("/carlos/tickler/%61ddTickler").statusCode()).isEqualTo(405);

        assertThat(RUNS.get()).as("the mutator must not run on GET").isZero();
    }

    @Test
    @DisplayName("should refuse GET to the plain name of the mutator")
    void shouldRefuseGet_forPlainMutatorName() throws Exception {
        assertThat(server.get("/carlos/tickler/addTickler").statusCode()).isEqualTo(405);

        assertThat(RUNS.get()).isZero();
    }

    /** The page servlet, not the guard, refuses a request that another site makes the browser send. */
    @Test
    @DisplayName("should answer a cross-site POST navigation with 403")
    void shouldRefuseWithForbidden_forCrossSitePostNavigation() throws Exception {
        assertThat(navigate("cross-site")).isEqualTo(403);

        assertThat(RUNS.get()).isZero();
    }

    @Test
    @DisplayName("should run the page for a same-origin POST navigation")
    void shouldRunPage_forSameOriginPostNavigation() throws Exception {
        assertThat(navigate("same-origin")).isEqualTo(200);

        assertThat(RUNS.get()).isEqualTo(1);
    }

    /** Submits a form as a browser does that names the site of the page with the form; returns the status. */
    private static int navigate(String site) throws Exception {
        return server.send(server.request("/carlos/tickler/addTickler").POST(HttpRequest.BodyPublishers.noBody())
                .header("Sec-Fetch-Site", site).header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Dest", "document")).statusCode();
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
