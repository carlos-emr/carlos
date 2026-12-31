/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.Part;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.DocumentBean;
import io.github.carlos_emr.DocumentUploadServlet;
import io.github.carlos_emr.carlos.app.mvc.PageTomcat;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.DocumentTeleplanReportUploadServlet;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.file;
import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Sends forms with files through the real {@link CarlosCsrfGuardFilter} to servlets of a real Tomcat: the two
 * upload servlets, which stand beside the page servlet and declare files as in {@code web.xml}, and small ones
 * that show what such a servlet gets to see.
 *
 * @since 2026-12-31
 */
@Tag("integration")
@Tag("security")
@Tag("filter")
@DisplayName("A form with files on its way to a servlet, on a real Tomcat")
class PostedFormTomcatIntegrationTest {

    private static final String REMITTANCE = "/servlet/io.github.carlos_emr.DocumentUploadServlet";
    private static final String TELEPLAN = "/servlet/oscar.DocumentTeleplanReportUploadServlet";
    private static final String TOKEN = "CSRF-TOKEN";
    private static final String NONE_LEFT = "temporary: []\n";

    @TempDir
    private static Path directory;
    private static Path documents;
    private static CsrfGuardFixture guard;
    private static PageTomcat server;
    private static Object beansBefore;
    private static final Map<String, String> SETTINGS_BEFORE = new HashMap<>();

    private String cookie;
    private String token;

    @BeforeAll
    static void startServer() throws Exception {
        documents = Files.createDirectory(directory.resolve("documents"));
        set("RA_FORWORD", "/stored");
        set("TA_FORWARD", "/stored");
        set("DOCUMENT_DIR", documents.toString());
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(true);
        beansBefore = SpringUtils.getBeanFactory();
        ReflectionTestUtils.setField(SpringUtils.class, "beanFactory",
                new StaticListableBeanFactory(Map.of("securityInfoManager", rights)));
        guard = CsrfGuardFixture.loadShippedConfiguration();
        server = PageTomcat.in(directory, "").filter(new CarlosCsrfGuardFilter(), "/*")
                .servlet("signIn", new SignIn(), "/signIn")
                .uploadServlet("remittance", new DocumentUploadServlet(), REMITTANCE)
                .uploadServlet("teleplan", new DocumentTeleplanReportUploadServlet(), TELEPLAN)
                .servlet("stored", new Stored(), "/stored")
                .uploadServlet("parts", new Parts(), "/parts")
                .servlet("handsOver", new HandsOver(), "/handsOver").servlet("shown", new Shown(), "/shown").start();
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
            ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", beansBefore);
            SETTINGS_BEFORE.forEach((name, value) -> {
                if (value == null) {
                    CarlosProperties.getInstance().remove(name);
                } else {
                    CarlosProperties.getInstance().setProperty(name, value);
                }
            });
        }
    }

    private static void set(String name, String value) {
        SETTINGS_BEFORE.put(name, CarlosProperties.getInstance().getProperty(name));
        CarlosProperties.getInstance().setProperty(name, value);
    }

    @BeforeEach
    void signIn() throws Exception {
        HttpResponse<String> answer = server.get("/signIn");
        cookie = answer.headers().firstValue("Set-Cookie").orElseThrow().replaceFirst(";.*", "");
        token = answer.body();
        assertThat(token).isNotBlank();
    }

    @ParameterizedTest
    @ValueSource(strings = {REMITTANCE, TELEPLAN})
    @DisplayName("should store the file of both upload servlets and leave no copy behind")
    void shouldStoreFile_ofUploadServlet(String address) throws Exception {
        String name = "FAKE-" + address.length() + ".txt";
        String content = "FAKE line\n".repeat(200_000);

        HttpResponse<String> answer = post(address, text(TOKEN, token), text("filename2", "x"),
                file("empty", "", "application/octet-stream", ""), file("file1", name, "text/plain", content));

        assertThat(answer.body()).isEqualTo(name + " null");
        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(documents.resolve(name)).hasContent(content);
        assertThat(temporaryFiles()).isEqualTo(NONE_LEFT);
    }

    /** The pages accept 256 fields and 256 files with names in any script, and this is the same form. */
    @Test
    @DisplayName("should show a servlet the same parts that the filters and the pages see")
    void shouldGiveParts_asThePagesSeeThem() throws Exception {
        List<byte[]> parts = new ArrayList<>(List.of(text(TOKEN, token)));
        for (int i = 0; i < 200; i++) {
            parts.add(text("t" + i, "1"));
        }
        for (int i = 0; i < 100; i++) {
            parts.add(file("f", "r\u00e9sum\u00e9 \u6f22 " + i + ".pdf", "application/pdf", "%PDF"));
        }

        HttpResponse<String> answer = post("/parts", parts.toArray(byte[][]::new));

        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.body()).contains("parts: 301\n")
                .contains("\nf|r\u00e9sum\u00e9 \u6f22 0.pdf|application/pdf|4|%PDF\n")
                .contains("\nf|r\u00e9sum\u00e9 \u6f22 99.pdf|application/pdf|4|%PDF\n");
    }

    /** The firewall judges them as two, and lifts a rule for one of them by its name and value. */
    @Test
    @DisplayName("should not take a field with a blank in front of its name for the field without it")
    void shouldTellFieldsApart_whenNamesDifferByBlank() throws Exception {
        byte[][] form = {text(TOKEN, token), text(" method", "delete"), text("method", "create")};

        assertThat(post("/parts", form).body())
                .contains("\n method|null|null|6|delete\nmethod|null|null|6|create\n");
        assertThat(post("/shown", form).body()).isEqualTo("[create] null");
    }

    @Test
    @DisplayName("should keep the files of a servlet private in the directory of the application until the request ends")
    void shouldKeepFilesPrivate_untilRequestEnds() throws Exception {
        String big = "x".repeat(1 << 21);

        HttpResponse<String> answer = post("/parts", text(TOKEN, token), file("a", "a.txt", null, big), file("b", "b.txt", null, "b"));

        assertThat(answer.body()).endsWith("temporary: [rw-------, rw-------]\n");
        assertThat(temporaryFiles()).isEqualTo(NONE_LEFT);
    }

    /** A forward says what the next page has to do. With the token in a header nobody has asked for a parameter before. */
    @Test
    @DisplayName("should let what a forward says come before a field of the form")
    void shouldPreferValueOfForward_whenFormHasTheSameField() throws Exception {
        assertThat(postWithTokenInHeader("/handsOver?method=address&id=7", BodyPublishers.ofByteArray(
                PostedForm.body(text("method", "delete")))).body()).isEqualTo("[show, delete] 7");
    }

    @Test
    @DisplayName("should keep what a forward says when the form was refused, and nothing else")
    void shouldKeepValueOfForward_whenFormIsRefused() throws Exception {
        byte[] whole = PostedForm.body(text("method", "delete"));

        assertThat(postWithTokenInHeader("/handsOver?method=address&id=7", BodyPublishers.ofByteArray(
                Arrays.copyOf(whole, whole.length - 8))).body()).isEqualTo("[show] null");
    }

    @Test
    @DisplayName("should answer a wrong token in the header before the form has arrived")
    void shouldAnswerAtOnce_whenTokenInHeaderIsWrong() throws Exception {
        try (Socket socket = new Socket("127.0.0.1", server.port())) {
            socket.setSoTimeout(10_000);
            socket.getOutputStream().write(("POST /parts HTTP/1.1\r\nHost: localhost\r\nCookie: " + cookie
                    + "\r\nX-Requested-With: XMLHttpRequest\r\n" + TOKEN + ": FAKE-wrong\r\nContent-Type: " + PostedForm.TYPE
                    + "\r\nTransfer-Encoding: chunked\r\n\r\n8\r\n--" + "----FA\r\n").getBytes(StandardCharsets.US_ASCII));

            assertThat(new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII)).readLine())
                    .startsWith("HTTP/1.1 403");
        }
    }

    @Test
    @DisplayName("should accept a form that is sent in chunks, with the token in the header or in the form")
    void shouldAcceptForm_sentInChunks() throws Exception {
        byte[] form = PostedForm.body(text(TOKEN, token), file("a", "a.txt", null, "a"));

        assertThat(postWithTokenInHeader("/parts", BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(form))).body())
                .contains("parts: 2\n");
        assertThat(server.send(request("/parts").POST(BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(form)))).body())
                .contains("parts: 2\n");
    }

    /** Tomcat goes by the first of them, a program in front of it perhaps by the last. */
    @ParameterizedTest
    @ValueSource(strings = {"text/plain", PostedForm.TYPE, "multipart/form-data; boundary=other"})
    @DisplayName("should refuse a request that states its content type twice")
    void shouldRefuseRequest_withTwoContentTypes(String second) throws Exception {
        String form = new String(PostedForm.body(text(TOKEN, token)), StandardCharsets.UTF_8);
        String head = "POST /parts HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\nCookie: " + cookie
                + "\r\nContent-Length: " + form.length() + "\r\nContent-Type: " + PostedForm.TYPE + "\r\n";

        assertThat(server.sendRaw(head + "\r\n" + form)).startsWith("HTTP/1.1 200");
        assertThat(server.sendRaw(head + "content-type: " + second + "\r\n\r\n" + form)).startsWith("HTTP/1.1 400");
    }

    private HttpRequest.Builder request(String address) {
        return server.request(address).header("Cookie", cookie).header("Content-Type", PostedForm.TYPE);
    }

    private HttpResponse<String> post(String address, byte[]... parts) throws Exception {
        return server.send(request(address).POST(BodyPublishers.ofByteArray(PostedForm.body(parts))));
    }

    private HttpResponse<String> postWithTokenInHeader(String address, BodyPublisher form) throws Exception {
        return server.send(request(address).header("X-Requested-With", "XMLHttpRequest").header(TOKEN, token).POST(form));
    }

    /** What is left of the uploads. A forward ends the answer before the filters have tidied up, so this waits for them. */
    private static String temporaryFiles() throws Exception {
        String answer = server.get("/parts").body();
        for (int i = 0; i < 100 && !NONE_LEFT.equals(answer); i++) {
            Thread.sleep(50);
            answer = server.get("/parts").body();
        }
        return answer;
    }

    /** Stands for the login page: a session with a user and a token. */
    private static final class SignIn extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
            HttpSession session = request.getSession();
            session.setAttribute("user", "999998");
            LoggedInInfo.setLoggedInInfoIntoSession(session, new LoggedInInfo());
            var tokens = guard.guard().getTokenService();
            String key = guard.guard().getLogicalSessionExtractor().extract(request).getKey();
            tokens.generateTokensIfAbsent(key, "GET", request.getRequestURI());
            response.getWriter().print(tokens.getTokenValue(key, request.getRequestURI()));
        }
    }

    /** Stands for the page behind an upload servlet. */
    private static final class Stored extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.getWriter().print(((DocumentBean) request.getAttribute("documentBean")).getFilename() + " "
                    + request.getAttribute("raImportFailed"));
        }
    }

    /** Shows the parts of a form, and what lies in the temporary directory meanwhile. */
    private static final class Parts extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
            response.setContentType("text/plain;charset=UTF-8");
            PrintWriter answer = response.getWriter();
            if ("POST".equals(request.getMethod())) {
                answer.print("parts: " + request.getParts().size() + "\n");
                for (Part part : request.getParts()) {
                    String content = new String(part.getInputStream().readNBytes(9), StandardCharsets.UTF_8);
                    answer.print(part.getName() + "|" + part.getSubmittedFileName() + "|" + part.getContentType() + "|"
                            + part.getSize() + "|" + content + "\n");
                }
            }
            Path temporary = ((File) getServletContext().getAttribute(ServletContext.TEMPDIR)).toPath();
            try (Stream<Path> files = Files.list(temporary)) {
                List<String> permissions = new ArrayList<>();
                for (Path file : files.toList()) {
                    permissions.add(PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
                }
                answer.print("temporary: " + permissions + "\n");
            }
        }
    }

    /** Hands the request over without having looked at its parameters. */
    private static final class HandsOver extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
            request.getRequestDispatcher("/shown?method=show").forward(request, response);
        }
    }

    private static final class Shown extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.getWriter().print(Arrays.toString(request.getParameterValues("method")) + " " + request.getParameter("id"));
        }
    }
}
