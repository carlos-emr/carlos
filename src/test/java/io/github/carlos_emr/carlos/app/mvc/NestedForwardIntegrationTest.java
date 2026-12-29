/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.app.CsrfGuardFixture;
import io.github.carlos_emr.carlos.app.CsrfGuardScriptInjectionFilter;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * A page can hand its request over to another page, as {@code /form/select} does to {@code /form/setupSelect}, and
 * that one draws the JSP. Each step is a forward of the container, and {@link CsrfGuardScriptInjectionFilter} holds
 * the answer back on every forward. Such a chain used to answer with status 200 and no content (#3377, #3394).
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("security")
@DisplayName("A page that hands over to another page")
class NestedForwardIntegrationTest {

    private static final String JSP = "/WEB-INF/jsp/page.jsp";
    private static final String SCRIPT = "<script src=\"/carlos/csrfguard\"></script>\n";
    /** The most pages before the one that draws the JSP. */
    private static final int LONGEST_CHAIN = 3;
    /** Below and above the buffer of a JSP (8 KB) and above what the filter holds in memory (512 KB). */
    private static final int[] LINES = {1, 900, 45_000};

    @TempDir
    private static Path directory;
    private static CsrfGuardFixture csrfGuard;
    private static PageTomcat server;

    /** The number says how many pages follow. */
    @PageController
    public static class Pages {

        @RequestMapping("/chain0")
        @Outcome(view = JSP)
        public String chain0() {
            return PageSupport.SUCCESS;
        }

        @RequestMapping("/chain1")
        @Outcome(forward = "/chain0")
        public String chain1() {
            return PageSupport.SUCCESS;
        }

        @RequestMapping("/chain2")
        @Outcome(forward = "/chain1")
        public String chain2() {
            return PageSupport.SUCCESS;
        }

        @RequestMapping("/chain3")
        @Outcome(forward = "/chain2")
        public String chain3() {
            return PageSupport.SUCCESS;
        }

        @RequestMapping("/chainWithValue")
        @Outcome(forward = "/chain1?lines=2")
        public String chainWithValue() {
            return PageSupport.SUCCESS;
        }
    }

    /** Stands for the JSP and writes as one does, a buffer at a time. */
    private static final class Jsp extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/html;charset=UTF-8");
            String text = text(Integer.parseInt(request.getParameter("lines")), "true".equals(request.getParameter("part")));
            PrintWriter writer = response.getWriter();
            for (int at = 0; at < text.length(); at += 8192) {
                writer.write(text, at, Math.min(8192, text.length() - at));
            }
        }
    }

    @BeforeAll
    static void startServer() throws Exception {
        csrfGuard = CsrfGuardFixture.loadShippedConfiguration();
        server = pages("shipped").start();
    }

    private static PageTomcat.Builder pages(String name) throws IOException {
        return PageTomcat.in(directory.resolve(name))
                .filter(new CsrfGuardScriptInjectionFilter(), "/*", DispatcherType.FORWARD)
                .controllers(Pages.class)
                .servlet("page", new Jsp(), JSP);
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
        if (csrfGuard != null) {
            csrfGuard.close();
        }
    }

    /** A whole page, or the part of one that a script puts into the page that is open. */
    private static String text(int lines, boolean part) {
        StringBuilder text = new StringBuilder(part ? "<table>\n" : "<html><head><title>FAKE</title></head><body>\n");
        for (int line = 1; line <= lines; line++) {
            text.append("<p>Line ").append(line).append(" été</p>\n");
        }
        return text.append(part ? "</table>" : "</body></html>").toString();
    }

    static List<Arguments> requests() {
        List<Arguments> requests = new ArrayList<>();
        for (int pages = 0; pages <= LONGEST_CHAIN; pages++) {
            for (int lines : LINES) {
                for (boolean script : new boolean[] {false, true}) {
                    requests.add(Arguments.of(pages, lines, script, false));
                    requests.add(Arguments.of(pages, lines, script, true));
                }
            }
        }
        return requests;
    }

    @ParameterizedTest(name = "{0} more pages, {1} lines, sent by a script: {2}, part of a page: {3}")
    @MethodSource("requests")
    @DisplayName("should answer with everything that the last page draws")
    void shouldAnswerWithTheWholePage_afterEveryChain(int pages, int lines, boolean script, boolean part) throws Exception {
        HttpRequest.Builder request = server.request("/carlos/chain" + pages).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("lines=" + lines + "&part=" + part));
        if (script) {
            request.header("X-Requested-With", "XMLHttpRequest");
        }

        HttpResponse<String> response = server.send(request);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("text/html;charset=UTF-8");
        assertThat(response.body()).isEqualTo(text(lines, part).replace("</head>", SCRIPT + "</head>"));
        response.headers().firstValueAsLong("Content-Length").ifPresent(length ->
                assertThat(length).isEqualTo(response.body().getBytes(StandardCharsets.UTF_8).length));
    }

    /** Shows that the test above notices a lost answer, and what the setting in our two context files is for. */
    @Test
    @DisplayName("should lose the page with Tomcat's own setting as soon as one page hands over")
    void shouldLoseThePage_withTomcatsOwnSetting() throws Exception {
        try (PageTomcat other = pages("other").endingTheAnswerAfterAForward().start()) {
            assertThat(other.get("/carlos/chain0?lines=1&part=true").body()).isEqualTo(text(1, true));
            HttpResponse<String> response = other.get("/carlos/chain1?lines=1&part=true");
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isNotEqualTo(text(1, true));
        }
    }

    @Test
    @DisplayName("should have no longer chain in the application than the ones tested here")
    void shouldHaveNoLongerChain_inTheApplication() {
        Map<String, PageRoutes.Route> routes = PageRoutes.all().stream()
                .collect(Collectors.toMap(PageRoutes.Route::address, Function.identity()));

        assertThat(pagesAfter(routes.get("/form/select"), routes)).isEqualTo(1);
        assertThat(routes.values()).allSatisfy(route ->
                assertThat(pagesAfter(route, routes)).as(route.address()).isLessThanOrEqualTo(LONGEST_CHAIN));
    }

    /** The most pages that a request passes after this one; none after the servlet that prints forms, which has no route. */
    private static int pagesAfter(PageRoutes.Route route, Map<String, PageRoutes.Route> routes) {
        return route == null ? 0 : route.outcomes().values().stream().filter(target -> target.startsWith("forward:"))
                .map(target -> routes.get(target.substring("forward:".length()).split("\\?", 2)[0]))
                .mapToInt(next -> 1 + pagesAfter(next, routes)).max().orElse(0);
    }

    @Test
    @DisplayName("should prefer a value in the address of the next page to the one that was sent")
    void shouldPreferTheValueOfTheAddress_overTheOneSent() throws Exception {
        assertThat(server.get("/carlos/chainWithValue?lines=1&part=true").body()).isEqualTo(text(2, true));
        assertThat(server.get("/carlos/chain1?lines=1&part=true").body()).isEqualTo(text(1, true));
    }
}
