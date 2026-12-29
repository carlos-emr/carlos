/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.sec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.CarlosCsrfGuardFilter;
import io.github.carlos_emr.carlos.app.CsrfGuardFixture;
import io.github.carlos_emr.carlos.app.HttpMethodGuardFilter;
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.owasp.csrfguard.CsrfGuard;

/**
 * Sends requests with a stray {@code %} in their parameters through the real
 * {@link CarlosCsrfGuardFilter}, {@link HttpMethodGuardFilter} and {@link LoginFilter}, in the order
 * {@code web.xml} gives them, on a real Tomcat (issue #6991).
 *
 * <p>Tomcat 11 refuses to decode such a request: the first parameter read throws. The login filter
 * reads a parameter inside its inactivity check, whose handler treated every failure as a broken
 * session and signed the user out, so typing {@code 1% hydrocortisone} into a search box that sent
 * its text unencoded ended the session and lost the unsaved work behind it. These tests pin that the
 * request is answered with 400 and the session stays signed in. Requests go out on a raw socket,
 * exactly as a page that forgot to encode would send them. All values are synthetic.
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("security")
@Tag("filter")
@DisplayName("A stray % in a request's parameters, on a real Tomcat")
class MalformedRequestParametersTomcatIntegrationTest {

    private static final Integer SECURITY_CODE = 42;
    private static final Pattern SESSION_COOKIE = Pattern.compile("Set-Cookie: (JSESSIONID=[^;\\r\\n]+)");

    private static CsrfGuardFixture guard;
    private static Path baseDir;
    private static Tomcat tomcat;
    private static int port;

    /** The signed-in browser of one test: its session cookie and its CSRF token. */
    private String cookie;
    private String token;

    @BeforeAll
    static void startTomcat() throws Exception {
        guard = CsrfGuardFixture.loadShippedConfiguration();
        baseDir = Files.createTempDirectory("carlos-malformed-parameters");
        Path docBase = Files.createDirectories(baseDir.resolve("webapp"));
        tomcat = new Tomcat();
        tomcat.setBaseDir(Files.createDirectories(baseDir.resolve("tomcat")).toString());
        tomcat.setPort(0);
        tomcat.getConnector();
        tomcat.getHost().setAutoDeploy(false);
        Context context = tomcat.addContext("", docBase.toString());
        context.setParentClassLoader(MalformedRequestParametersTomcatIntegrationTest.class.getClassLoader());
        Tomcat.initWebappDefaults(context);

        AccountLivenessResolver liveness = mock(AccountLivenessResolver.class);
        when(liveness.isLoginLive(SECURITY_CODE)).thenReturn(true);
        LoginFilter loginFilter = new LoginFilter();
        loginFilter.setAccountLivenessResolver(liveness);

        // The order of web.xml: CSRF validation, then the method guard, then the login filter.
        addFilter(context, "CSRFGuard", new CarlosCsrfGuardFilter());
        addFilter(context, "HttpMethodGuardFilter", new HttpMethodGuardFilter());
        addFilter(context, "LoginFilter", loginFilter);

        addServlet(context, "signIn", "/login", new SignInServlet());
        addServlet(context, "whoAmI", "/provider/whoAmI", new WhoAmIServlet());
        addServlet(context, "search", "/rx/searchAllergy", new EchoServlet("searchString"));
        addServlet(context, "labValues", "/lab/CA/ON/ViewLabValues", new EchoServlet("testName"));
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
    void signIn() throws Exception {
        String response = send("GET /login HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n");
        assertThat(statusOf(response)).isEqualTo(200);
        Matcher setCookie = SESSION_COOKIE.matcher(response);
        assertThat(setCookie.find()).as("the sign-in answered with a session cookie").isTrue();
        cookie = setCookie.group(1);
        token = bodyOf(response);
        assertThat(token).isNotBlank();
        assertThat(whoAmI()).as("signed in before the request under test").isEqualTo("200 999998");
    }

    @Test
    @DisplayName("should answer 400 and keep the session when a script posts typed text with a bare %")
    void shouldAnswerBadRequestAndKeepSession_whenScriptPostsUnencodedPercent() throws Exception {
        // What jQuery sends for '&searchString=' + value when the user typed "1% hydrocortisone":
        // the token travels in a header, so the login filter is the first to read a parameter.
        String response = post("/rx/searchAllergy", "searchString=1% hydrocortisone",
                "X-Requested-With: XMLHttpRequest\r\nCSRF-TOKEN: " + token + "\r\n");

        assertThat(statusOf(response)).isEqualTo(400);
        assertThat(response).doesNotContain("Location:").doesNotContain("hydrocortisone");
        assertThat(whoAmI()).as("the user is still signed in").isEqualTo("200 999998");
    }

    @Test
    @DisplayName("should answer 400, not a forgery refusal, when a form posts typed text with a bare %")
    void shouldAnswerBadRequestAndKeepSession_whenFormPostsUnencodedPercent() throws Exception {
        // A form post carries its token in the body, so the CSRF validator reads a parameter first.
        String response = post("/rx/searchAllergy", "CSRF-TOKEN=" + token + "&searchString=100%", "");

        assertThat(statusOf(response)).isEqualTo(400);
        assertThat(whoAmI()).as("the user is still signed in").isEqualTo("200 999998");
    }

    @Test
    @DisplayName("should answer 400 and keep the session when a link carries a bare % in its query")
    void shouldAnswerBadRequestAndKeepSession_whenLinkCarriesUnencodedPercent() throws Exception {
        // The link a lab page wrote for a test named "Lymphocytes %".
        String response = get("/lab/CA/ON/ViewLabValues?testName=Lymphocytes%20%&demo=1");

        assertThat(statusOf(response)).isEqualTo(400);
        assertThat(response).doesNotContain("Lymphocytes");
        assertThat(whoAmI()).as("the user is still signed in").isEqualTo("200 999998");
    }

    @Test
    @DisplayName("should run the request when the % is encoded")
    void shouldRunRequest_whenPercentIsEncoded() throws Exception {
        String posted = post("/rx/searchAllergy", "searchString=1%25%20hydrocortisone",
                "X-Requested-With: XMLHttpRequest\r\nCSRF-TOKEN: " + token + "\r\n");
        String linked = get("/lab/CA/ON/ViewLabValues?testName=Lymphocytes%20%25&demo=1");

        assertThat(statusOf(posted)).isEqualTo(200);
        assertThat(bodyOf(posted)).isEqualTo("1% hydrocortisone");
        assertThat(statusOf(linked)).isEqualTo(200);
        assertThat(bodyOf(linked)).isEqualTo("Lymphocytes %");
    }

    @Test
    @DisplayName("should still refuse a post without a token when its parameters are well formed")
    void shouldRefuseAsForgery_whenWellFormedPostHasNoToken() throws Exception {
        String response = post("/rx/searchAllergy", "searchString=1%25%20hydrocortisone", "");

        assertThat(statusOf(response)).isEqualTo(403);
        assertThat(whoAmI()).isEqualTo("200 999998");
    }

    /** The status and body of the signed-in probe: {@code "200 <provider>"} while the session lives. */
    private String whoAmI() throws IOException {
        String response = get("/provider/whoAmI");
        return statusOf(response) + " " + bodyOf(response);
    }

    private String get(String rawPathAndQuery) throws IOException {
        return send("GET " + rawPathAndQuery + " HTTP/1.1\r\nHost: localhost\r\nCookie: " + cookie
                + "\r\nConnection: close\r\n\r\n");
    }

    private String post(String path, String rawBody, String extraHeaders) throws IOException {
        byte[] body = rawBody.getBytes(StandardCharsets.US_ASCII);
        return send("POST " + path + " HTTP/1.1\r\nHost: localhost\r\nCookie: " + cookie + "\r\n"
                + "Content-Type: application/x-www-form-urlencoded\r\n" + extraHeaders
                + "Content-Length: " + body.length + "\r\nConnection: close\r\n\r\n" + rawBody);
    }

    /** Sends the request verbatim and returns the whole response. */
    private static String send(String request) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(10_000);
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    private static int statusOf(String response) {
        return Integer.parseInt(response.substring(9, 12));
    }

    /** The body of a response the test servlets wrote with an explicit length. */
    private static String bodyOf(String response) {
        int blankLine = response.indexOf("\r\n\r\n");
        return blankLine < 0 ? "" : response.substring(blankLine + 4);
    }

    private static void addFilter(Context context, String name, Filter filter) {
        FilterDef def = new FilterDef();
        def.setFilterName(name);
        def.setFilter(filter);
        context.addFilterDef(def);
        FilterMap map = new FilterMap();
        map.setFilterName(name);
        map.addURLPatternDecoded("/*");
        context.addFilterMap(map);
    }

    private static void addServlet(Context context, String name, String path, HttpServlet servlet) {
        Tomcat.addServlet(context, name, servlet);
        context.addServletMappingDecoded(path, name);
    }

    private static void write(HttpServletResponse response, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        response.setContentType("text/plain;charset=UTF-8");
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
    }

    /** Stands in for the login action: starts a provider session and answers with its CSRF token. */
    private static final class SignInServlet extends HttpServlet {
        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
            HttpSession session = request.getSession(true);
            session.setAttribute("user", "999998");
            session.setAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE, SECURITY_CODE);
            // A session that has already made a request: the inactivity check reads a parameter.
            session.setAttribute("last_request_time", new Date());
            CsrfGuard csrfGuard = CsrfGuard.getInstance();
            String key = csrfGuard.getLogicalSessionExtractor().extract(request).getKey();
            csrfGuard.getTokenService().generateTokensIfAbsent(key, "GET", "/rx/searchAllergy");
            write(response, csrfGuard.getTokenService().getTokenValue(key, "/rx/searchAllergy"));
        }
    }

    /** Answers with the provider the session belongs to. */
    private static final class WhoAmIServlet extends HttpServlet {
        @Override
        protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
            HttpSession session = request.getSession(false);
            write(response, session == null ? "no session" : String.valueOf(session.getAttribute("user")));
        }
    }

    /** Stands in for an action: reads one parameter, as an action would, and answers with it. */
    private static final class EchoServlet extends HttpServlet {
        private final String parameter;

        private EchoServlet(String parameter) {
            this.parameter = parameter;
        }

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            write(response, String.valueOf(request.getParameter(parameter)));
        }
    }
}
