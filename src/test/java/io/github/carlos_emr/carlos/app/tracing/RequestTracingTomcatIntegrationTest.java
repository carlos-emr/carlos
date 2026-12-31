/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequestEvent;
import jakarta.servlet.ServletRequestListener;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.PageTomcat;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.ErrorPageLogger;
import io.github.carlos_emr.carlos.utility.ResponseSanitizationFilter;

import static org.assertj.core.api.Assertions.assertThat;

/** One request, one number: in every line it logs, on its error page and in its headers, and nowhere afterwards. */
@Tag("integration")
@DisplayName("Requests in Tomcat")
class RequestTracingTomcatIntegrationTest {

    private static final String ERROR_PAGE = "/WEB-INF/jsp/error/errorpage.jsp";
    private static final String REFUSAL_PAGE = "/WEB-INF/jsp/error/securityError.jsp";
    private static final RequestTimings TIMINGS = new RequestTimings();

    /** The number that the thread of each request has when everything about the request is over. */
    private static final BlockingQueue<String> LEFT_BEHIND = new LinkedBlockingQueue<>();

    @TempDir
    private static Path directory;
    private static PageTomcat server;

    @BeforeAll
    static void startServer() throws Exception {
        server = PageTomcat.in(directory).controllers(Pages.class)
                .listener(LastOfAll.class).listener(RequestNumberListener.class)
                .filter(new ResponseSanitizationFilter(), "/*")
                .filter(new RequestTimingFilter(TIMINGS), "/*")
                .filter(failingFilter(), "/guard/*")
                .servlet("script", new Answer("script"), "*.js")
                .servlet("broken", new BrokenServlet(), "/broken/*")
                .servlet("error", new ErrorPage(), ERROR_PAGE)
                .servlet("refusal", new ErrorPage(), REFUSAL_PAGE)
                .errorPage(ERROR_PAGE)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** Runs after every other listener, because it is the first one that was registered. */
    public static final class LastOfAll implements ServletRequestListener {
        @Override
        public void requestDestroyed(ServletRequestEvent event) {
            LEFT_BEHIND.add(String.valueOf(ThreadContext.get(RequestNumber.KEY)));
        }
    }

    /** Pages that write to the log before they answer. */
    @Controller
    @PublicPage
    public static class Pages {

        private static final Logger LOGGER = LogManager.getLogger(Pages.class.getName());

        @GetMapping("/fine")
        public void fine(HttpServletResponse response) throws IOException {
            LOGGER.warn("FAKE line of a page");
            response.getWriter().write("fine");
        }

        @GetMapping("/fails")
        public String fails() {
            LOGGER.warn("FAKE line of a page");
            throw new IllegalStateException("FAKE detail");
        }

        @GetMapping("/refuses")
        public String refuses() {
            LOGGER.warn("FAKE line of a page");
            throw new SecurityException("missing required sec object (_fake)");
        }

        @GetMapping("/forwards")
        public String forwards() {
            return "forward:/fine";
        }

        @GetMapping("/leaks")
        public void leaks(HttpServletResponse response) throws IOException {
            response.setStatus(500);
            response.getWriter().write("java.lang.IllegalStateException: FAKE\n\tat a.B.c(B.java:1)\n\tat a.B.d(B.java:2)\n");
        }

        @GetMapping("/any/*")
        public void any(HttpServletResponse response) throws IOException {
            response.getWriter().write("any");
        }
    }

    /** Stands for the pages that show the number of a failure, and logs like the error page of CARLOS. */
    static final class ErrorPage extends HttpServlet {
        private static final long serialVersionUID = 1L;
        private static final Logger LOGGER = LogManager.getLogger(ErrorPage.class.getName());

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            LOGGER.warn("FAKE line of the error page");
            ErrorPageLogger.logIfPresent(null, request);
            response.getWriter().write("reference " + request.getAttribute(IncidentLog.ATTRIBUTE));
        }
    }

    static final class Answer extends HttpServlet {
        private static final long serialVersionUID = 1L;
        private final String text;

        Answer(String text) {
            this.text = text;
        }

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.getWriter().write(text);
        }
    }

    /** A servlet that is no page: its exception leaves through all filters. */
    static final class BrokenServlet extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws ServletException {
            throw new ServletException("FAKE detail");
        }
    }

    /** Refuses a request before any page is asked, so that the container has to show the error page. */
    private static Filter failingFilter() {
        return (request, response, _) -> ((HttpServletResponse) response).sendError(418);
    }

    private static List<String> numbers(LogCapture log) {
        return log.events().stream().map(event -> (String) event.getContextData().getValue(RequestNumber.KEY)).toList();
    }

    @ParameterizedTest
    @CsvSource({"/fails, 500", "/refuses, 403"})
    @DisplayName("should have the number of the error page in every line")
    void shouldShowTheNumberOfTheLines_onTheErrorPage(String address, int status) throws Exception {
        try (LogCapture page = LogCapture.forLogger(Pages.class);
             LogCapture incident = LogCapture.forLogger(IncidentLog.class);
             LogCapture errorPage = LogCapture.forLogger(ErrorPage.class)) {
            HttpResponse<String> answer = server.get("/carlos" + address);

            assertThat(answer.statusCode()).isEqualTo(status);
            String number = answer.body().replace("reference ", "");
            assertThat(UUID.fromString(number)).hasToString(number);
            assertThat(numbers(page)).containsExactly(number);
            assertThat(numbers(incident)).containsExactly(number);
            assertThat(incident.messages()).singleElement().asString().contains("[incident " + number + "]");
            assertThat(numbers(errorPage)).containsExactly(number);
        }
    }

    @Test
    @DisplayName("should have the number of its lines on the error page that the container shows")
    void shouldShowTheNumberOfTheLines_whenTheContainerShowsTheErrorPage() throws Exception {
        try (LogCapture errorPage = LogCapture.forLogger(ErrorPage.class);
             LogCapture failure = LogCapture.forLogger(ErrorPageLogger.class)) {
            HttpResponse<String> answer = server.get("/carlos/guard/anything");

            assertThat(answer.statusCode()).isEqualTo(418);
            String number = answer.body().replace("reference ", "");
            assertThat(UUID.fromString(number)).hasToString(number);
            assertThat(numbers(errorPage)).containsExactly(number);
            assertThat(numbers(failure)).containsExactly(number);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/leaks", "/broken/FAKE4711"})
    @DisplayName("should show the same number where an answer is replaced because of a stack trace or an exception")
    void shouldShowTheNumber_whenAnAnswerIsReplaced(String address) throws Exception {
        try (LogCapture log = LogCapture.forLogger(ResponseSanitizationFilter.class)) {
            String answer = server.get("/carlos" + address).body();

            assertThat(numbers(log)).isNotEmpty().doesNotContainNull().allSatisfy(number ->
                    assertThat(answer).contains("Reference ID: " + number));
        }
    }

    @Test
    @DisplayName("should give each request a number of its own and believe none that a client sends")
    void shouldMakeUpTheNumber_whateverTheClientSends() throws Exception {
        String sent = UUID.randomUUID().toString();
        try (LogCapture log = LogCapture.forLogger(Pages.class)) {
            for (int request = 0; request < 3; request++) {
                assertThat(server.send(server.request("/carlos/fine").header("X-Request-ID", sent)
                        .header("X-Correlation-ID", sent).header("traceparent", "00-" + sent.replace("-", "") + "-00f067aa0ba902b7-01"))
                        .body()).isEqualTo("fine");
            }

            assertThat(numbers(log)).hasSize(3).doesNotContainNull().doesNotHaveDuplicates().doesNotContain(sent);
        }
    }

    @Test
    @DisplayName("should tell two requests apart that run at the same time")
    void shouldTellRequestsApart_whenTheyOverlap() {
        try (LogCapture incident = LogCapture.forLogger(IncidentLog.class)) {
            List<CompletableFuture<String>> answers = java.util.stream.IntStream.range(0, 20).mapToObj(_ ->
                    CompletableFuture.supplyAsync(() -> {
                        try {
                            return server.get("/carlos/fails").body().replace("reference ", "");
                        } catch (IOException | InterruptedException failure) {
                            throw new IllegalStateException(failure);
                        }
                    })).toList();
            List<String> shown = answers.stream().map(CompletableFuture::join).toList();

            assertThat(shown).doesNotHaveDuplicates();
            assertThat(numbers(incident)).containsExactlyInAnyOrderElementsOf(shown);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/fine", "/fails", "/refuses", "/guard/anything", "/leaks", "/broken/x", "/nothing"})
    @DisplayName("should leave no number in the thread, however the request ended")
    void shouldLeaveNoNumber_whenTheRequestIsOver(String address) throws Exception {
        LEFT_BEHIND.clear();

        server.get("/carlos" + address);

        assertThat(LEFT_BEHIND.poll(20, TimeUnit.SECONDS)).isEqualTo("null");
    }

    @ParameterizedTest
    @CsvSource({
            "/fine?demographic_no=FAKE4711, GET /fine 2xx",
            "/forwards, GET /forwards 2xx",
            "/any/FAKE4711, GET /any/* 2xx",
            "/refuses, GET /refuses 4xx",
            "/fails, GET /fails 5xx",
            "/guard/FAKE4711, GET / 4xx",
            "/broken/FAKE4711, GET /broken/* 5xx",
            "/nothing/FAKE4711, GET / 4xx",
            "/files/FAKE4711.js, GET *.js 2xx"})
    @DisplayName("should be counted under the address that a page declares")
    void shouldBeCounted_underTheDeclaredAddress(String address, String counted) throws Exception {
        TIMINGS.publish();

        server.get("/carlos" + address);

        try (LogCapture log = LogCapture.forLogger(RequestTimings.class)) {
            TIMINGS.publish();
            assertThat(log.messages()).singleElement().asString().matches(java.util.regex.Pattern.quote(counted)
                    + " count=1 mean=\\d+ms max=\\d+ms");
        }
    }
}
