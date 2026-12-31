/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.app.CsrfGuardFixture;
import io.github.carlos_emr.carlos.app.CsrfGuardScriptInjectionFilter;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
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
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
    private static final String MESSAGES_JSP = "/WEB-INF/jsp/messages.jsp";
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
    @PublicPage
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

        @RequestMapping("/chainWithMessages")
        @Outcome(forward = "/messages")
        public String chainWithMessages(PageMessages messages) {
            messages.addErrorText("FAKE error");
            messages.addNoteText("FAKE note");
            messages.addFieldErrorText("name", "FAKE field error");
            return PageSupport.SUCCESS;
        }

        @RequestMapping("/messages")
        @Outcome(view = MESSAGES_JSP)
        public String messages(PageMessages messages) {
            messages.addNoteText("FAKE second note");
            return PageSupport.SUCCESS;
        }
    }

    /** Stands for a JSP that shows the messages. */
    private static final class MessagesJsp extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().print(request.getAttribute("actionErrors") + " "
                    + request.getAttribute("actionMessages") + " " + request.getAttribute("fieldErrors"));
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
                .servlet("page", new Jsp(), JSP)
                .servlet("messages", new MessagesJsp(), MESSAGES_JSP);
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

    @Test
    @DisplayName("should show the messages of the first address together with those of the second")
    void shouldKeepMessages_whenHandedOver() throws Exception {
        assertThat(server.get("/carlos/chainWithMessages").body())
                .isEqualTo("[FAKE error] [FAKE note, FAKE second note] {name=[FAKE field error]}");
        assertThat(server.get("/carlos/messages").body()).isEqualTo("[] [FAKE second note] {}");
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
        Map<String, Set<String>> next = PageRoutes.all().stream().collect(Collectors.toMap(PageRoutes.Route::address,
                NestedForwardIntegrationTest::forwards, (get, post) -> Stream.of(get, post).flatMap(Set::stream).collect(Collectors.toSet())));

        assertThat(pagesAfter(List.of("/form/select"), next)).isEqualTo(1);
        assertThat(next.keySet()).allSatisfy(address ->
                assertThat(pagesAfter(List.of(address), next)).as(address).isLessThanOrEqualTo(LONGEST_CHAIN));
    }

    @Test
    @DisplayName("should notice pages that hand over to each other")
    void shouldNoticeCircle_betweenPages() {
        Map<String, Set<String>> circle = Map.of("/a", Set.of("/b", "/servlet"), "/b", Set.of("/a"));

        assertThatThrownBy(() -> pagesAfter(List.of("/a"), circle)).isInstanceOf(AssertionError.class)
                .hasMessageContaining("/a, /b, /a");
    }

    private static Set<String> forwards(PageRoutes.Route route) {
        return route.targets().stream().filter(target -> target.startsWith("forward:"))
                .map(target -> target.substring("forward:".length()).split("\\?", 2)[0]).collect(Collectors.toSet());
    }

    /**
     * The most pages that a request can pass after the last one of {@code way}. An address that is no page, such as
     * that of the servlet that prints forms, hands over to none.
     */
    private static int pagesAfter(List<String> way, Map<String, Set<String>> next) {
        String here = way.getLast();
        if (way.indexOf(here) < way.size() - 1) {
            throw new AssertionError("Pages that hand over to each other for ever: " + way);
        }
        return next.getOrDefault(here, Set.of()).stream()
                .mapToInt(there -> 1 + pagesAfter(Stream.concat(way.stream(), Stream.of(there)).toList(), next))
                .max().orElse(0);
    }

    @Test
    @DisplayName("should prefer a value in the address of the next page to the one that was sent")
    void shouldPreferTheValueOfTheAddress_overTheOneSent() throws Exception {
        assertThat(server.get("/carlos/chainWithValue?lines=1&part=true").body()).isEqualTo(text(2, true));
        assertThat(server.get("/carlos/chain1?lines=1&part=true").body()).isEqualTo(text(1, true));
    }

    @Test
    @DisplayName("should prefer it to the field of a form with files as well")
    void shouldPreferTheValueOfTheAddress_overTheFieldOfAFormWithFiles() throws Exception {
        byte[] form = PostedForm.body(PostedForm.text("lines", "1"), PostedForm.text("part", "true"));

        assertThat(send("/carlos/chainWithValue", form)).isEqualTo(text(2, true));
        assertThat(send("/carlos/chain1", form)).isEqualTo(text(1, true));
        // Without a forward that says otherwise, the form still comes before the address it was sent to.
        assertThat(send("/carlos/chain1?lines=2", form)).isEqualTo(text(1, true));
    }

    private static String send(String address, byte[] form) throws Exception {
        return server.send(server.request(address).header("Content-Type", PostedForm.TYPE)
                .POST(HttpRequest.BodyPublishers.ofByteArray(form))).body();
    }
}
