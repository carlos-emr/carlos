/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.dispatcher.filter.StrutsExecuteFilter;
import org.apache.struts2.dispatcher.filter.StrutsPrepareFilter;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import jakarta.servlet.Filter;

/**
 * Runs the real {@link CarlosCsrfGuardFilter}, with the shipped {@code Owasp.CsrfGuard.properties},
 * ahead of real Struts on a real Tomcat, so Tomcat itself decodes, strips path parameters from and
 * normalises each request path. Requests go out on a raw socket exactly as written.
 *
 * <p>CSRFGuard matches its unprotected-page patterns against the raw URI. Before the filter
 * validated the container path, {@code POST /tickler/addTickler;.ico} matched the {@code *.ico}
 * exemption and {@code POST /ws/..;/tickler/addTickler} matched {@code /ws/*}, and both ran the
 * action without a token. The webapp is deployed at the root context because the shipped patterns'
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

    private static final AtomicInteger ACTION_RUNS = new AtomicInteger();

    private static CsrfGuardFixture guard;
    private static Path baseDir;
    private static Tomcat tomcat;
    private static int port;

    @BeforeAll
    static void startTomcat() throws Exception {
        guard = CsrfGuardFixture.loadShippedConfiguration();
        baseDir = Files.createTempDirectory("carlos-csrf-container-path");
        Path docBase = Files.createDirectories(baseDir.resolve("webapp"));
        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectories(baseDir.resolve("tomcat")).toString());
        tomcat.setPort(0);
        tomcat.getConnector();
        tomcat.getHost().setAutoDeploy(false);
        Context context = tomcat.addContext("", docBase.toString());
        context.setParentClassLoader(CsrfGuardContainerPathTomcatIntegrationTest.class.getClassLoader());
        Tomcat.initWebappDefaults(context);
        addFilter(context, "CarlosCsrfGuardFilter", new CarlosCsrfGuardFilter(), null);
        addFilter(context, "struts2-prepare", new StrutsPrepareFilter(),
                "struts-default.xml,struts-csrf-container-path-test.xml");
        addFilter(context, "struts2-execute", new StrutsExecuteFilter(), null);
        tomcat.start();
        port = tomcat.getConnector().getLocalPort();
    }

    @AfterAll
    static void stopTomcat() throws Exception {
        try {
            if (tomcat != null) {
                tomcat.stop();
                tomcat.destroy();
            }
        } finally {
            if (guard != null) {
                guard.close();
            }
            if (baseDir != null) {
                try (Stream<Path> paths = Files.walk(baseDir)) {
                    paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
                }
            }
        }
    }

    @BeforeEach
    void resetRuns() {
        ACTION_RUNS.set(0);
    }

    @Test
    @DisplayName("should refuse a tokenless POST whose raw URI ends in .ico but runs an action")
    void shouldRejectTokenlessPost_whenIconPathParameterHidesAction() throws Exception {
        String status = post("/tickler/addTickler;.ico");

        assertThat(status).startsWith("HTTP/1.1 403");
        assertThat(ACTION_RUNS.get()).isZero();
    }

    @Test
    @DisplayName("should refuse a tokenless POST whose raw URI starts with /ws/ but runs an action")
    void shouldRejectTokenlessPost_whenWsDotSegmentLeavesExemptPrefix() throws Exception {
        String status = post("/ws/..;/tickler/addTickler");

        assertThat(status).startsWith("HTTP/1.1 403");
        assertThat(ACTION_RUNS.get()).isZero();
    }

    @Test
    @DisplayName("should still let a tokenless POST through to the web-service path")
    void shouldPassTokenlessPost_forWebServicePath() throws Exception {
        String status = post("/ws/rs/consults");

        assertThat(status).as("the /ws/* exemption still applies to what it names").doesNotStartWith("HTTP/1.1 403");
    }

    private static void addFilter(Context context, String name, Filter filter, String strutsConfig) {
        FilterDef def = new FilterDef();
        def.setFilterName(name);
        def.setFilter(filter);
        if (strutsConfig != null) {
            def.addInitParameter("config", strutsConfig);
        }
        context.addFilterDef(def);
        FilterMap map = new FilterMap();
        map.setFilterName(name);
        map.addURLPatternDecoded("/*");
        context.addFilterMap(map);
    }

    /** Sends a POST without a CSRF token, verbatim, and returns its status line. */
    private static String post(String rawPath) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(10_000);
            String request = "POST " + rawPath + " HTTP/1.1\r\nHost: localhost\r\n"
                    + "Content-Length: 0\r\nConnection: close\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            String response = new String(socket.getInputStream().readAllBytes(), StandardCharsets.ISO_8859_1);
            return response.lines().findFirst().orElse("");
        }
    }

    /** Stands in for a mutator: records that it ran and answers 200 directly. */
    public static class RecordingAction extends ActionSupport {
        /**
         * Counts the run and writes {@code ran} as the whole response.
         *
         * @return {@link #NONE}, because the response is already written
         * @throws IOException if the response cannot be written
         */
        @Override
        public String execute() throws IOException {
            ACTION_RUNS.incrementAndGet();
            ServletActionContext.getResponse().setContentType("text/plain");
            ServletActionContext.getResponse().getWriter().write("ran");
            return NONE;
        }
    }
}
