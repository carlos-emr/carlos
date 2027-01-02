/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.List;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.Level;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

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
        server = PageTomcat.in(directory).controllers(Downloads.class, SendsOn.class, Refused.class)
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
            announceFile(response);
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

    /** Announces a file and then cannot deliver it. */
    @Controller
    @PublicPage
    public static class Refused {

        @GetMapping("/refused")
        public void open(@RequestParam String why, HttpServletRequest request, HttpServletResponse response)
                throws IOException {
            HttpSession session = request.getSession();
            announceFile(response);
            response.setContentLength(100_000);
            response.getWriter().write(LINE);
            fail(why, session);
        }

        @GetMapping("/refusedStream")
        public void stream(@RequestParam String why, HttpServletRequest request, HttpServletResponse response)
                throws IOException {
            HttpSession session = request.getSession();
            announceFile(response);
            response.setContentLength(100_000);
            response.getOutputStream().write(37);
            fail(why, session);
        }

        /** A part of the file has left, which the filter in front does not say. */
        @GetMapping("/refusedHalfWay")
        public void halfWay(@RequestParam String why, @RequestParam String type,
                            @RequestParam(defaultValue = "200") int status, HttpServletRequest request,
                            HttpServletResponse response) throws IOException {
            HttpSession session = request.getSession();
            response.setStatus(status);
            response.setContentType(type);
            PrintWriter out = response.getWriter();
            for (int line = 0; line < LINES; line++) {
                out.write(LINE);
            }
            fail(why, session);
        }

        @GetMapping("/refusedStreamHalfWay")
        public void streamHalfWay(@RequestParam String why, @RequestParam(defaultValue = "200") int status,
                                  HttpServletRequest request, HttpServletResponse response) throws IOException {
            HttpSession session = request.getSession();
            response.setStatus(status);
            announceFile(response);
            response.getOutputStream().write(37);
            response.flushBuffer();
            fail(why, session);
        }

        @GetMapping("/sentOnAndSignedOut")
        public void sentOn(HttpServletRequest request, HttpServletResponse response) throws IOException {
            HttpSession session = request.getSession();
            response.setContentType("text/html;charset=UTF-8");
            response.sendRedirect("/carlos/reads?text=1");
            fail("signedOut", session);
        }

        @GetMapping("/answeredAndSignedOut")
        public void answered(HttpServletRequest request, HttpServletResponse response) throws IOException {
            HttpSession session = request.getSession();
            response.sendError(HttpServletResponse.SC_CONFLICT);
            fail("signedOut", session);
        }

        private static void fail(String why, HttpSession session) {
            switch (why) {
                case "signedOut" -> {
                    session.invalidate();
                    session.getAttribute("user");
                }
                case "undecodable" -> throw new InvalidParameterException("FAKE detail");
                case "unknown" -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
                default -> throw new IllegalArgumentException(why);
            }
        }
    }

    private static void announceFile(HttpServletResponse response) {
        response.setContentType("application/pdf");
        response.setHeader("Accept-Ranges", "bytes");
        response.setHeader("Content-Disposition", "attachment; filename=FAKE.pdf");
        response.setHeader("Content-Encoding", "gzip");
        response.setHeader("Content-Range", "bytes 0-99/100000");
        response.setHeader("ETag", "\"FAKE\"");
        response.setDateHeader("Last-Modified", 0);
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
        assertNothingAnnounced(answer);
    }

    private static void assertNothingAnnounced(HttpResponse<String> answer) {
        assertThat(answer.headers().map()).doesNotContainKeys("accept-ranges", "content-disposition",
                "content-encoding", "content-range", "etag", "last-modified");
    }

    /** A signed-out user with the session of before. */
    private static HttpRequest.Builder signedOut(String address, String accept) {
        return server.request(address).header("Cookie", "JSESSIONID=FAKE").header("Accept", accept);
    }

    @ParameterizedTest
    @CsvSource({
            "/refused,       unknown,     text/html,        404",
            "/refused,       undecodable, text/html,        400",
            "/refused,       signedOut,   text/html,        302",
            "/refused,       signedOut,   application/json, 401",
            "/refusedStream, unknown,     text/html,        404",
            "/refusedStream, undecodable, text/html,        400",
            "/refusedStream, signedOut,   text/html,        302",
            "/refusedStream, signedOut,   application/json, 401"})
    @DisplayName("should answer a refusal without the file that was announced and begun")
    void shouldDropFile_fromRefusal(String address, String why, String accept, int status) throws Exception {
        HttpResponse<String> answer = server.send(signedOut("/carlos" + address + "?why=" + why, accept));

        assertThat(answer.statusCode()).isEqualTo(status);
        assertThat(answer.body()).doesNotContain("%", LINE.strip());
        assertNothingAnnounced(answer);
    }

    @ParameterizedTest
    @CsvSource({
            "/refusedHalfWay?type=text/csv&why=unknown",
            "/refusedHalfWay?type=text/csv&why=undecodable",
            "/refusedHalfWay?type=text/csv&why=signedOut",
            "/refusedHalfWay?type=text/html&why=signedOut",
            "/refusedStreamHalfWay?why=unknown",
            "/refusedStreamHalfWay?why=undecodable",
            "/refusedStreamHalfWay?why=signedOut"})
    @DisplayName("should cut the connection when a refusal without a page comes after a part of the answer")
    void shouldCutConnection_whenRefusedHalfWay(String address) {
        try (LogCapture log = LogCapture.forLogger(PageDispatcherServlet.class)) {
            assertThatThrownBy(() -> server.send(signedOut("/carlos" + address, "text/html")))
                    .isInstanceOf(IOException.class);

            assertThat(warnings(log)).isEmpty();
        }
    }

    /** No part of such an answer leaves: the browser gets the login page, or for a long one the page of the filter. */
    @ParameterizedTest
    @CsvSource({
            "/refusedHalfWay?type=text/csv&why=signedOut&status=409,  409",
            "/refusedHalfWay?type=text/html&why=signedOut&status=409, 409",
            "/refusedStreamHalfWay?why=signedOut&status=409,          302"})
    @DisplayName("should send a whole answer when the one that was begun had the status of an error")
    void shouldAnswerWhole_whenBegunAnswerIsError(String address, int status) throws Exception {
        HttpResponse<String> answer = server.send(signedOut("/carlos" + address, "text/html"));

        assertThat(answer.statusCode()).isEqualTo(status);
        assertThat(answer.body()).doesNotContain("%", LINE.strip());
        assertThat(answer.body().strip()).satisfiesAnyOf(
                body -> assertThat(body).isEmpty(), body -> assertThat(body).endsWith("</html>"));
        assertNothingAnnounced(answer);
    }

    @Test
    @DisplayName("should keep a redirect that was sent before the session ended")
    void shouldKeepRedirect_whenSessionEndsAfterIt() throws Exception {
        HttpResponse<String> answer = server.send(signedOut("/carlos/sentOnAndSignedOut", "text/html"));

        assertThat(answer.statusCode()).isEqualTo(302);
        assertThat(answer.headers().firstValue("Location").orElse("")).endsWith("/carlos/reads?text=1");
    }

    @Test
    @DisplayName("should keep an error that was sent before the session ended")
    void shouldKeepError_whenSessionEndsAfterIt() throws Exception {
        HttpResponse<String> answer = server.send(signedOut("/carlos/answeredAndSignedOut", "text/html"));

        assertThat(answer.statusCode()).isEqualTo(409);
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
