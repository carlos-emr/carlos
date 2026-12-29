/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs a real Tomcat with the real {@link HttpMethodGuardFilter} ahead of the real Struts
 * prepare/execute filters. Struts selects the action from the container's decoded servlet path, so
 * a percent-encoded action name reaches the action; this was already so under Struts 7.4 (the
 * same request ran the action there too), so the guard, which judged the raw URI, let
 * {@code GET /tickler/%61ddTickler} run a mutator. The guard must judge the decoded path.
 *
 * <p>Requests are written on a raw socket so the percent-encoding reaches Tomcat exactly as an
 * attacker's page would send it.
 *
 * @since 2026-12-03
 */
@Tag("integration")
@Tag("security")
@Tag("filter")
@DisplayName("HttpMethodGuardFilter with Struts 7.5 on a real Tomcat")
class EncodedPathGuardStrutsIntegrationTest {

    private static final String CONTEXT = "/carlos";
    private static final AtomicInteger ACTION_RUNS = new AtomicInteger();

    private static Path baseDir;
    private static Tomcat tomcat;
    private static int port;

    @BeforeAll
    static void startTomcat() throws Exception {
        baseDir = Files.createTempDirectory("carlos-encoded-path");
        Path docBase = Files.createDirectories(baseDir.resolve("webapp"));
        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectories(baseDir.resolve("tomcat")).toString());
        tomcat.setPort(0);
        tomcat.getConnector();
        tomcat.getHost().setAutoDeploy(false);
        Context context = tomcat.addContext(CONTEXT, docBase.toString());
        context.setParentClassLoader(EncodedPathGuardStrutsIntegrationTest.class.getClassLoader());
        Tomcat.initWebappDefaults(context);
        addFilter(context, "HttpMethodGuardFilter", new HttpMethodGuardFilter(), null);
        addFilter(context, "struts2-prepare", new StrutsPrepareFilter(),
                "struts-default.xml,struts-encoded-path-test.xml");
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
    @DisplayName("should dispatch the decoded action name for a percent-encoded POST")
    void shouldDispatchDecodedActionName_forPercentEncodedPost() throws Exception {
        String status = send("POST", CONTEXT + "/tickler/%61ddTickler");

        assertThat(status).startsWith("HTTP/1.1 200");
        assertThat(ACTION_RUNS.get()).as("Struts 7.5 runs addTickler for %61ddTickler").isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse GET when the mutator action name is percent-encoded")
    void shouldRefuseGet_whenMutatorActionNameIsPercentEncoded() throws Exception {
        String status = send("GET", CONTEXT + "/tickler/%61ddTickler");

        assertThat(status).startsWith("HTTP/1.1 405");
        assertThat(ACTION_RUNS.get()).as("the mutator must not run on GET").isZero();
    }

    @Test
    @DisplayName("should refuse GET to the plain mutator action name")
    void shouldRefuseGet_forPlainMutatorActionName() throws Exception {
        String status = send("GET", CONTEXT + "/tickler/addTickler");

        assertThat(status).startsWith("HTTP/1.1 405");
        assertThat(ACTION_RUNS.get()).isZero();
    }

    /**
     * Struts 7.5 refuses a cross-site POST navigation in its fetchMetadata interceptor by
     * returning the result name {@code "403"}. The test package carries the same global result as
     * production's carlos-default, so the refusal must arrive as a real 403, not as an
     * unresolvable-result error, and the action must not run.
     */
    @Test
    @DisplayName("should answer a cross-site POST navigation with 403")
    void shouldRefuseWithForbidden_forCrossSitePostNavigation() throws Exception {
        String status = send("POST", CONTEXT + "/tickler/addTickler",
                "Sec-Fetch-Site: cross-site\r\nSec-Fetch-Mode: navigate\r\nSec-Fetch-Dest: document\r\n");

        assertThat(status).startsWith("HTTP/1.1 403");
        assertThat(ACTION_RUNS.get()).isZero();
    }

    @Test
    @DisplayName("should run the action for a same-origin POST navigation")
    void shouldRunAction_forSameOriginPostNavigation() throws Exception {
        String status = send("POST", CONTEXT + "/tickler/addTickler",
                "Sec-Fetch-Site: same-origin\r\nSec-Fetch-Mode: navigate\r\nSec-Fetch-Dest: document\r\n");

        assertThat(status).startsWith("HTTP/1.1 200");
        assertThat(ACTION_RUNS.get()).isEqualTo(1);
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

    /** Sends one request verbatim and returns its status line. */
    private static String send(String method, String rawPath) throws IOException {
        return send(method, rawPath, "");
    }

    /** Sends one request verbatim, with extra CRLF-terminated header lines, and returns its status line. */
    private static String send(String method, String rawPath, String extraHeaders) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(10_000);
            String request = method + " " + rawPath + " HTTP/1.1\r\nHost: localhost\r\n" + extraHeaders
                    + "Content-Length: 0\r\nConnection: close\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            String response = new String(socket.getInputStream().readAllBytes(), StandardCharsets.ISO_8859_1);
            return response.lines().findFirst().orElse("");
        }
    }

    /** Stands in for the mutator: records that it ran and answers 200 directly. */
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
