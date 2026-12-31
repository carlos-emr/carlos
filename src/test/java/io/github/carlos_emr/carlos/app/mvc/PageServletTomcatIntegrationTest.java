/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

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
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;

import static org.assertj.core.api.Assertions.assertThat;

/** What only a real container shows: includes, forwards, paths, half-sent answers, posted files. */
@Tag("integration")
@DisplayName("Page servlet in Tomcat")
class PageServletTomcatIntegrationTest {

    @TempDir
    private static Path directory;
    private static PageTomcat server;

    @BeforeAll
    static void startServer() throws Exception {
        server = PageTomcat.in(directory).controllers(Pages.class, StandardPages.class, Upload.class)
                .servlet("outer", new OuterPage(), "/WEB-INF/jsp/outer.jsp")
                .servlet("inner", new InnerPage(), "/WEB-INF/jsp/inner.jsp")
                .servlet("refusing", new RefusingPage(), "/WEB-INF/jsp/refusing.jsp")
                .servlet("form", new FormPage(), "/WEB-INF/jsp/form.jsp")
                .servlet("error", new ErrorPage(), "/WEB-INF/jsp/error/errorpage.jsp")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** The controllers behind the test's addresses. */
    @PageController
    @PublicPage
    public static class Pages {

        private String text = "outer value";

        @PageAttribute
        public String getText() {
            return text;
        }

        @GetOrPostMapping("/around")
        @Outcome(view = "/WEB-INF/jsp/outer.jsp")
        public String around() {
            return "success";
        }

        @GetOrPostMapping("/panel")
        @Outcome(view = "/WEB-INF/jsp/inner.jsp")
        public String panel(HttpServletRequest request) {
            text = "inner value";
            request.setAttribute("address", PagePath.of(request));
            return "success";
        }

        @GetOrPostMapping("/brokenPanel")
        public String brokenPanel(HttpServletResponse response) throws IOException {
            response.getWriter().write("[half a panel]");
            throw new IllegalStateException("FAKE detail");
        }

        @GetOrPostMapping("/moved")
        @Outcome(redirect = "/panel")
        public String moved(HttpServletRequest request) {
            request.getSession();
            return "success";
        }

        @GetOrPostMapping("/half")
        public String half(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType(request.getParameter("type"));
            response.getOutputStream().write("half".getBytes(StandardCharsets.UTF_8));
            if (request.getParameter("sent") != null) {
                response.flushBuffer();
            }
            throw new IllegalStateException("FAKE detail");
        }
    }

    /** The same in the standard form, which hands the values over in a model. */
    @Controller
    @PublicPage
    public static class StandardPages {

        @GetMapping("/standard/around")
        public String around(Model model) {
            model.addAttribute("text", "outer value");
            return "outer";
        }

        @GetMapping("/standard/sentOn")
        public String sentOn(Model model) {
            model.addAttribute("text", "outer value");
            return "forward:/panel";
        }

        @GetMapping("/standard/panel")
        public String panel(HttpServletRequest request, Model model) {
            model.addAttribute("text", "inner value");
            model.addAttribute("address", PagePath.of(request));
            request.setAttribute("sharedByPanel", "for the page around it");
            return "inner";
        }

        @GetMapping("/standard/signedOut")
        public void signedOut(HttpServletRequest request, HttpServletResponse response) {
            HttpSession session = request.getSession();
            session.invalidate();
            session.getAttribute("user");
        }

        /** Shows its page itself, as the pages of the forms do. */
        @GetMapping("/standard/showsItself")
        public void showItself(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            request.getRequestDispatcher("/WEB-INF/jsp/inner.jsp").forward(request, response);
        }

        @GetMapping("/standard/refused")
        public void refused(HttpServletResponse response) throws IOException {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        }

        @GetMapping("/standard/refusedByPage")
        public String refusedByPage() {
            return "refusing";
        }
    }

    /** Takes one file. */
    @PageController
    @PublicPage
    public static class Upload extends PageSupport implements UploadReceiver {

        @FormField
        private String description;
        private UploadedFile file;

        public void setDescription(String description) {
            this.description = description;
        }

        @Override
        public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
            description = "set before the text";
            file = uploadedFiles.get(0);
        }

        @GetOrPostMapping("/upload")
        @PublicPage
        @Outcome(name = "input", view = "/WEB-INF/jsp/form.jsp")
        public String save(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/plain");
            response.getWriter().write(file == null ? "no file" : file.getInputName() + "|" + file.getOriginalName()
                    + "|" + file.getContentType() + "|" + Files.readString(file.getContent().toPath())
                    + "|" + description + "|" + request.getParameter("other"));
            return NONE;
        }
    }

    /** Stands for a page that includes the address in its parameter, which can be the whole answer. */
    static class OuterPage extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write("before " + request.getAttribute("text") + " ");
            for (String included : request.getParameterValues("include")) {
                request.getRequestDispatcher(included).include(request, response);
            }
            response.getWriter().write(" after " + request.getAttribute("text"));
            if (request.getAttribute("sharedByPanel") != null) {
                response.getWriter().write(" " + request.getAttribute("address") + " " + request.getAttribute("sharedByPanel"));
            }
            if (request.getParameter("whole") != null) {
                IncludedResponse.repeatRefusal(request, response);
            }
        }
    }

    /** Stands for the page of the included address. */
    static class InnerPage extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write("[" + request.getAttribute("text") + " " + request.getAttribute("address") + "]");
        }
    }

    /** Stands for a page that refuses by itself. */
    static class RefusingPage extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.sendError(HttpServletResponse.SC_CONFLICT);
        }
    }

    /** Stands for the page that shows a form again. */
    static class FormPage extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.getWriter().write("form " + request.getAttribute("actionErrors"));
        }
    }

    /** Stands for the error page. */
    static class ErrorPage extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/html;charset=UTF-8");
            boolean incident = request.getAttribute("carlosIncidentId") != null;
            response.getWriter().write("{error page, incident " + incident + "}");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/around", "/standard/around"})
    @DisplayName("should put the outer page's values back after an include")
    void shouldRestoreValues_afterInclude(String around) throws Exception {
        assertThat(get(around + "?include=/panel"))
                .startsWith("HTTP/1.1 200").endsWith("before outer value [inner value /panel] after outer value");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/around", "/standard/around"})
    @DisplayName("should give each of several included pages its own values")
    void shouldGiveOwnValues_toEachIncludedPage(String around) throws Exception {
        assertThat(get(around + "?include=/standard/panel&include=/panel&include=/standard/panel"))
                .contains("before outer value [inner value /standard/panel][inner value /panel]"
                        + "[inner value /standard/panel] after outer value");
    }

    @Test
    @DisplayName("should show the values of the controller to which a standard one passes the request on")
    void shouldShowOwnValues_afterStandardForward() throws Exception {
        assertThat(get("/standard/sentOn")).startsWith("HTTP/1.1 200").endsWith("[inner value /panel]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/around", "/standard/around"})
    @DisplayName("should put the outer page's values back after an include in the standard form as well")
    void shouldRestoreValues_afterStandardInclude(String around) throws Exception {
        assertThat(get(around + "?include=/standard/panel")).startsWith("HTTP/1.1 200")
                .endsWith("before outer value [inner value /standard/panel] after outer value null for the page around it");
    }

    @Test
    @DisplayName("should keep the page around a panel that fails")
    void shouldKeepOuterPage_whenIncludeFails() throws Exception {
        assertThat(get("/around?include=/brokenPanel")).startsWith("HTTP/1.1 200")
                .endsWith("before outer value [half a panel]{error page, incident true} after outer value")
                .doesNotContain("FAKE detail");
    }

    @ParameterizedTest
    @CsvSource({"GET, /nowhere, 404", "POST, /standard/panel, 405", "GET, /standard/refused, 403",
            "GET, /standard/refusedByPage, 409"})
    @DisplayName("should keep the page around a refused address, or refuse as well when there is nothing else")
    void shouldRefuse_whenIncludeIsWholeAnswer(String method, String included, int status) throws Exception {
        assertThat(send(method, "/around?include=" + included))
                .startsWith("HTTP/1.1 200").endsWith("before outer value  after outer value");
        assertThat(send(method, "/around?whole=1&include=" + included))
                .startsWith("HTTP/1.1 " + status).doesNotContain("outer value");
    }

    @ParameterizedTest
    @CsvSource({"/moved, /panel", "/standard/signedOut, /index"})
    @DisplayName("should send the user where an included address does, when there is nothing else")
    void shouldRedirect_whenIncludeIsWholeAnswer(String included, String target) throws Exception {
        assertThat(get("/around?include=" + included, "JSESSIONID=FAKE"))
                .startsWith("HTTP/1.1 200").endsWith("before outer value  after outer value");
        assertThat(get("/around?whole=1&include=" + included, "JSESSIONID=FAKE"))
                .startsWith("HTTP/1.1 302").containsPattern("(?m)^Location: \\S*/carlos" + target + "\\r?$")
                .doesNotContain("outer value");
    }

    @Test
    @DisplayName("should send the report-only headers also with a page that its handler shows itself")
    void shouldSendReportOnlyHeaders_whenHandlerForwards() throws Exception {
        String session = get("/moved").replaceAll("(?s).*Set-Cookie: ([^;]+);.*", "$1");

        assertThat(get("/standard/showsItself", session)).startsWith("HTTP/1.1 200")
                .contains("Cross-Origin-Embedder-Policy-Report-Only: require-corp")
                .containsOnlyOnce("Content-Security-Policy-Report-Only: ");
        assertThat(get("/standard/showsItself")).contains("Cross-Origin-Embedder-Policy-Report-Only: require-corp")
                .doesNotContain("Content-Security-Policy-Report-Only");
    }

    @Test
    @DisplayName("should keep the error page of an included address and its status")
    void shouldKeepErrorPage_whenIncludeIsWholeAnswer() throws Exception {
        assertThat(get("/around?whole=1&include=/brokenPanel")).startsWith("HTTP/1.1 500")
                .endsWith("[half a panel]{error page, incident true} after outer value");
    }

    /** This server would put the session id into the address, because the browser has not sent the cookie back yet. */
    @Test
    @DisplayName("should keep the session id out of a redirect")
    void shouldKeepSessionIdOut_ofARedirect() throws Exception {
        assertThat(get("/moved")).startsWith("HTTP/1.1 302").contains("Set-Cookie: JSESSIONID=")
                .containsPattern("(?m)^Location: \\S*/carlos/panel\\r?$");
    }

    @ParameterizedTest
    @CsvSource({"/panel, 200", "//panel, 200", "/panel;jsessionid=FAKE, 200", "/p%61nel, 200", "/p%2561nel, 404",
            "/panel/, 404", "/panel%20, 404", "/PANEL, 404", "/panel;a=b, 200", "/a/../panel, 200"})
    @DisplayName("should match the path the container decoded once")
    void shouldMatchAddress_byDecodedPath(String path, int status) throws Exception {
        assertThat(get(path)).startsWith("HTTP/1.1 " + status);
    }

    @Test
    @DisplayName("should send the error page alone when nothing has been sent")
    void shouldSendErrorPage_whenNothingIsSent() throws Exception {
        assertThat(get("/half?type=application/pdf")).startsWith("HTTP/1.1 500").contains("Content-Type: text/html")
                .doesNotContain("half", "FAKE detail");
    }

    @Test
    @DisplayName("should cut the connection when half a file has been sent")
    void shouldCutConnection_whenFileIsHalfSent() throws Exception {
        String answer = get("/half?type=application/pdf&sent=1");

        assertThat(answer).startsWith("HTTP/1.1 200").contains("Transfer-Encoding: chunked", "half")
                .doesNotContain("error page", "FAKE detail");
        assertThat(answer).as("the end mark of a complete answer").doesNotEndWith("0\r\n\r\n");
    }

    @Test
    @DisplayName("should hand over the file first, then the text, and delete the file")
    void shouldReceiveFile_beforeText() throws Exception {
        String body = """
                --X\r
                Content-Disposition: form-data; name="description"\r
                \r
                r\u00e9sum\u00e9\r
                --X\r
                Content-Disposition: form-data; name="document"; filename="FAKE r\u00e9sum\u00e9.txt"\r
                Content-Type: text/plain\r
                \r
                content\r
                --X--\r
                """;

        assertThat(post("/upload?other=address&description=address", "multipart/form-data; boundary=X", body))
                .startsWith("HTTP/1.1 200")
                .endsWith("document|FAKE r\u00e9sum\u00e9.txt|text/plain|content|r\u00e9sum\u00e9|address");
        assertThat(leftOverFiles()).isEmpty();
    }

    @Test
    @DisplayName("should show the form again with the reason when a file is refused")
    void shouldAnswerWithInput_whenFileIsEmpty() throws Exception {
        String body = """
                --X\r
                Content-Disposition: form-data; name="document"; filename="FAKE.txt"\r
                \r
                \r
                --X--\r
                """;

        assertThat(post("/upload", "multipart/form-data; boundary=X", body))
                .startsWith("HTTP/1.1 200").endsWith("form [The file \"FAKE.txt\" is empty.]");
        assertThat(leftOverFiles()).isEmpty();
    }

    private static List<File> leftOverFiles() throws IOException {
        try (Stream<Path> files = Files.walk(directory.resolve("tomcat"))) {
            return files.map(Path::toFile).filter(file -> file.getName().startsWith("upload_")).toList();
        }
    }

    private static String send(String method, String address) throws IOException {
        return "POST".equals(method) ? post(address, "application/x-www-form-urlencoded", "") : get(address);
    }

    private static String get(String address) throws IOException {
        return get(address, "FAKE=none");
    }

    private static String get(String address, String cookie) throws IOException {
        return server.sendRaw("GET /carlos" + address + " HTTP/1.1\r\nHost: localhost\r\nAccept-Language: en\r\n"
                + "Cookie: " + cookie + "\r\nConnection: close\r\n\r\n");
    }

    private static String post(String address, String type, String body) throws IOException {
        return server.sendRaw("POST /carlos" + address + " HTTP/1.1\r\nHost: localhost\r\nAccept-Language: en\r\n"
                + "Connection: close\r\nContent-Type: " + type + "\r\nContent-Length: "
                + body.getBytes(StandardCharsets.UTF_8).length + "\r\n\r\n" + body);
    }
}
