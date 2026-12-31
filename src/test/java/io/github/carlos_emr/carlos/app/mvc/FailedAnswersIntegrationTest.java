/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.List;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Level;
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
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.ResponseSanitizationFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What a browser receives when a controller fails after it has begun to answer, behind the filter
 * that holds text back for inspection.
 */
@Tag("integration")
@DisplayName("Answers of controllers that fail half-way")
class FailedAnswersIntegrationTest {

    private static final String LINE = "FAKE,line,of,a,long,answer\n";
    /** More text than the filter holds back, so that a part has left when the controller fails. */
    private static final int LINES = 700_000 / LINE.length();

    @TempDir
    private static Path directory;
    private static PageTomcat server;

    @BeforeAll
    static void startServer() throws Exception {
        server = PageTomcat.in(directory).controllers(Downloads.class, SendsOn.class)
                .filter(new ResponseSanitizationFilter(), "/*")
                .servlet("error", new Page("the error page"), "/WEB-INF/jsp/error/errorpage.jsp")
                .servlet("refusal", new Page("the refusal page"), "/WEB-INF/jsp/error/securityError.jsp")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** Controllers that write their answer themselves. */
    @PageController
    @PublicPage
    public static class Downloads {

        @GetMapping("/announced")
        public String announced(HttpServletResponse response) {
            response.setContentType("application/pdf");
            response.setHeader("Accept-Ranges", "bytes");
            response.setHeader("Content-Disposition", "attachment; filename=FAKE.pdf");
            response.setHeader("Content-Encoding", "gzip");
            response.setHeader("Content-Range", "bytes 0-99/100000");
            response.setHeader("ETag", "\"FAKE\"");
            response.setDateHeader("Last-Modified", 0);
            response.setContentLength(100_000);
            throw new IllegalStateException("FAKE detail");
        }

        @GetMapping("/opened")
        public String opened(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("application/pdf");
            response.getOutputStream().write(37);
            if (request.getParameter("refused") != null) {
                throw new SecurityException("missing required sec object (_fake)");
            }
            throw new IllegalStateException("FAKE detail");
        }

        @GetMapping("/long")
        public String longText(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType(request.getParameter("type") + ";charset=UTF-8");
            PrintWriter out = response.getWriter();
            for (int line = 0; line < LINES; line++) {
                out.write(LINE);
            }
            throw new IllegalStateException("FAKE detail");
        }

        @GetMapping("/forwardsToLong")
        @Outcome(forward = "/long?type=text/csv")
        public String forwardsToLong() {
            return PageSupport.SUCCESS;
        }

        @GetMapping("/reads")
        public String reads(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.getWriter().write("read " + request.getParameter("text"));
            return PageSupport.NONE;
        }
    }

    /** Sends the user to another address when something fails. */
    @Controller
    @PublicPage
    public static class SendsOn {

        @GetMapping("/sendsOn")
        public void open(HttpServletResponse response) throws IOException {
            response.getOutputStream();
            throw new IllegalStateException("FAKE detail");
        }

        @ExceptionHandler
        public String failed(IllegalStateException failure) {
            return "redirect:/reads?text=1";
        }
    }

    /** Stands for a page. */
    static class Page extends HttpServlet {
        private static final long serialVersionUID = 1L;
        private final String text;

        Page(String text) {
            this.text = text;
        }

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write("[" + text + "]");
        }
    }

    private static List<String> warnings(LogCapture log) {
        return log.events().stream().filter(event -> event.getLevel().isMoreSpecificThan(Level.WARN))
                .map(event -> event.getMessage().getFormattedMessage()).toList();
    }

    @Test
    @DisplayName("should send the error page without what was announced about the file")
    void shouldDropFileHeaders_fromErrorPage() throws Exception {
        HttpResponse<String> answer = server.get("/carlos/announced");

        assertThat(answer.statusCode()).isEqualTo(500);
        assertThat(answer.body()).isEqualTo("[the error page]");
        assertThat(answer.headers().firstValue("Content-Type")).hasValue("text/html;charset=UTF-8");
        assertThat(answer.headers().map()).doesNotContainKeys("accept-ranges", "content-disposition",
                "content-encoding", "content-range", "etag", "last-modified");
    }

    @ParameterizedTest
    @CsvSource({"/opened, 500", "/opened?refused=1, 403"})
    @DisplayName("should leave the error page to the container when the stream of a file is open")
    void shouldAnswerWithStatus_whenStreamIsOpen(String address, int status) throws Exception {
        try (LogCapture incidents = LogCapture.forLogger(IncidentLog.class);
                LogCapture more = LogCapture.forLogger(PageDispatcherServlet.class)) {
            HttpResponse<String> answer = server.get("/carlos" + address);

            assertThat(answer.statusCode()).isEqualTo(status);
            assertThat(answer.headers().firstValue("Content-Type").orElse("")).startsWith("text/html");
            assertThat(answer.body()).doesNotContain("%", "FAKE detail");
            assertThat(incidents.messages()).hasSize(1);
            assertThat(warnings(more)).isEmpty();
        }
    }

    @Test
    @DisplayName("should send the user on although the stream of a file is open")
    void shouldRedirect_whenStreamIsOpen() throws Exception {
        assertThat(server.sendRaw("GET /carlos/sendsOn HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n"))
                .startsWith("HTTP/1.1 302").containsPattern("(?m)^Location: \\S*/carlos/reads\\?text=1\\r?$");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/long?type=text/csv", "/forwardsToLong"})
    @DisplayName("should cut the connection when a part of a long text has left, and log it once")
    void shouldCutConnection_whenLongTextIsHalfSent(String address) {
        try (LogCapture incidents = LogCapture.forLogger(IncidentLog.class);
                LogCapture more = LogCapture.forLogger(PageDispatcherServlet.class)) {
            assertThatThrownBy(() -> server.get("/carlos" + address)).isInstanceOf(IOException.class);

            assertThat(incidents.messages()).hasSize(1);
            assertThat(warnings(more)).isEmpty();
        }
    }

    @Test
    @DisplayName("should add the error page to a long page of which a part has left")
    void shouldAddErrorPage_whenLongPageIsHalfSent() throws Exception {
        try (LogCapture incidents = LogCapture.forLogger(IncidentLog.class);
                LogCapture more = LogCapture.forLogger(PageDispatcherServlet.class)) {
            HttpResponse<String> answer = server.get("/carlos/long?type=text/html");

            assertThat(answer.statusCode()).isEqualTo(200);
            assertThat(answer.body()).startsWith(LINE).endsWith(LINE + "[the error page]");
            assertThat(incidents.messages()).hasSize(1);
            assertThat(warnings(more)).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/reads?text=%25zz&other=%zz", "/reads?text=1%"})
    @DisplayName("should refuse a request whose text cannot be decoded")
    void shouldAnswerBadRequest_whenTextIsMalformed(String address) throws Exception {
        try (LogCapture incidents = LogCapture.forLogger(IncidentLog.class)) {
            String answer = server.sendRaw("GET /carlos" + address + " HTTP/1.1\r\nHost: localhost\r\n"
                    + "Connection: close\r\n\r\n");

            assertThat(answer).startsWith("HTTP/1.1 400").doesNotContain("read ");
            assertThat(incidents.messages()).isEmpty();
        }
    }
}
