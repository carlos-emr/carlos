/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.bind.annotation.RequestMapping;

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
    private static Tomcat tomcat;
    private static int port;

    @BeforeAll
    static void startTomcat() throws Exception {
        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectories(directory.resolve("tomcat")).toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        Path files = Files.createDirectories(directory.resolve("webapp"));
        Files.writeString(files.resolve("style.css"), "body {}");
        Context application = tomcat.addContext("/carlos", files.toString());
        application.setParentClassLoader(PageServletTomcatIntegrationTest.class.getClassLoader());
        application.addApplicationListener(Start.class.getName());
        addServlet(application, "pages", new PageDispatcherServlet(), "/");
        addServlet(application, "outer", new OuterPage(), "/outer.jsp");
        addServlet(application, "inner", new InnerPage(), "/WEB-INF/jsp/inner.jsp");
        addServlet(application, "form", new FormPage(), "/WEB-INF/jsp/form.jsp");
        addServlet(application, "error", new ErrorPage(), "/WEB-INF/jsp/error/errorpage.jsp");
        tomcat.start();
        port = tomcat.getConnector().getLocalPort();
    }

    private static void addServlet(Context application, String name, HttpServlet servlet, String address) {
        Tomcat.addServlet(application, name, servlet);
        application.addServletMappingDecoded(address, name);
    }

    @AfterAll
    static void stopTomcat() throws Exception {
        tomcat.stop();
        tomcat.destroy();
    }

    /** Does what {@link PageContextListener} does, with the controllers of this test. */
    public static class Start implements jakarta.servlet.ServletContextListener {
        @Override
        public void contextInitialized(jakarta.servlet.ServletContextEvent event) {
            ServletContext application = event.getServletContext();
            application.setAttribute(PageContextListener.CONTEXT_ATTRIBUTE,
                    PageApplication.create(application, null, Pages.class, Upload.class));
        }
    }

    /** The controllers behind the test's addresses. */
    @PageController
    public static class Pages {

        private String text = "outer value";

        @PageAttribute
        public String getText() {
            return text;
        }

        @RequestMapping("/around")
        @Outcome(view = "/outer.jsp")
        public String around() {
            return "success";
        }

        @RequestMapping("/panel")
        @Outcome(view = "/WEB-INF/jsp/inner.jsp")
        public String panel(HttpServletRequest request) {
            text = "inner value";
            request.setAttribute("address", PagePath.of(request));
            return "success";
        }

        @RequestMapping("/brokenPanel")
        public String brokenPanel(HttpServletResponse response) throws IOException {
            response.getWriter().write("[half a panel]");
            throw new IllegalStateException("FAKE detail");
        }

        @RequestMapping("/half")
        public String half(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType(request.getParameter("type"));
            response.getOutputStream().write("half".getBytes(StandardCharsets.UTF_8));
            if (request.getParameter("sent") != null) {
                response.flushBuffer();
            }
            throw new IllegalStateException("FAKE detail");
        }
    }

    /** Takes one file. */
    @PageController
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

        @RequestMapping("/upload")
        @Outcome(name = "input", view = "/WEB-INF/jsp/form.jsp")
        public String save(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/plain");
            response.getWriter().write(file == null ? "no file" : file.getInputName() + "|" + file.getOriginalName()
                    + "|" + file.getContentType() + "|" + Files.readString(file.getContent().toPath())
                    + "|" + description + "|" + request.getParameter("other"));
            return NONE;
        }
    }

    /** Stands for a page that includes the address in its parameter. */
    static class OuterPage extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write("before " + request.getAttribute("text") + " ");
            request.getRequestDispatcher(request.getParameter("include")).include(request, response);
            response.getWriter().write(" after " + request.getAttribute("text"));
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

    @Test
    @DisplayName("should put the outer page's values back after an include")
    void shouldRestoreValues_afterInclude() throws Exception {
        assertThat(get("/around?include=/panel"))
                .startsWith("HTTP/1.1 200").endsWith("before outer value [inner value /panel] after outer value");
    }

    @Test
    @DisplayName("should keep the page around a panel that fails")
    void shouldKeepOuterPage_whenIncludeFails() throws Exception {
        assertThat(get("/around?include=/brokenPanel")).startsWith("HTTP/1.1 200")
                .endsWith("before outer value [half a panel]{error page, incident true} after outer value")
                .doesNotContain("FAKE detail");
    }

    @Test
    @DisplayName("should keep the page around an address that does not exist")
    void shouldKeepOuterPage_whenIncludeIsUnknown() throws Exception {
        assertThat(get("/around?include=/nowhere")).startsWith("HTTP/1.1 200")
                .contains("before outer value ").doesNotContain("nowhere");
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

    private static String get(String address) throws IOException {
        return send("GET /carlos" + address + " HTTP/1.1\r\nHost: localhost\r\nAccept-Language: en\r\n"
                + "Connection: close\r\n\r\n");
    }

    private static String post(String address, String type, String body) throws IOException {
        return send("POST /carlos" + address + " HTTP/1.1\r\nHost: localhost\r\nAccept-Language: en\r\n"
                + "Connection: close\r\nContent-Type: " + type + "\r\nContent-Length: "
                + body.getBytes(StandardCharsets.UTF_8).length + "\r\n\r\n" + body);
    }

    /** The answer byte for byte, which no HTTP client shows. */
    private static String send(String request) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(20_000);
            socket.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
            ByteArrayOutputStream answer = new ByteArrayOutputStream();
            try (InputStream in = socket.getInputStream()) {
                in.transferTo(answer);
            }
            return answer.toString(StandardCharsets.UTF_8);
        }
    }
}
