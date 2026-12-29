/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two users work with two patients at exactly the same moment, and each of them must see nothing of the other.
 * One object of a controller answers both requests. Each handler waits until the other request has arrived in it as
 * well, so the requests are sure to overlap, and a test that did not overlap them would fail.
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("security")
@DisplayName("Two users at the same moment")
class TwoUsersAtOnceIntegrationTest {

    /** Both requests are inside the handler when it opens. */
    private static final CyclicBarrier BOTH = new CyclicBarrier(2);
    private static final User ANNA = new User("FAKE-Anna", "FAKE-1001", "de");
    private static final User BRUNO = new User("FAKE-Bruno", "FAKE-2002", "fr");

    @TempDir
    private static Path directory;
    private static PageTomcat server;

    private record User(String name, String patient, String language) {
    }

    private static void meet() {
        try {
            BOTH.await(10, TimeUnit.SECONDS);
        } catch (Exception alone) {
            throw new IllegalStateException("The two requests did not run at the same moment", alone);
        }
    }

    /** What a page about one patient sends. */
    public record NoteForm(String patient, String text, List<String> issues) {
    }

    /** Collects its content step by step, like the exports of CARLOS, and so can serve one request only. */
    public static class Export {

        private final StringBuilder content = new StringBuilder();

        void add(String line) {
            content.append(line).append('\n');
        }
    }

    @Controller
    @RequiresSignIn("a page of this test")
    public static class Pages {

        private final ObjectProvider<Export> exports;

        Pages(ObjectProvider<Export> exports) {
            this.exports = exports;
        }

        @PostMapping("/note")
        public String note(@ModelAttribute NoteForm form, LoggedInInfo user, Locale language, PageMessages messages, Model model) {
            messages.addErrorText("missing text for " + form.patient());
            meet();
            model.addAttribute("shown", String.join("|", user.getLoggedInProviderNo(), form.patient(), form.text(),
                    form.issues().toString(), language.getLanguage()));
            meet();
            return "note";
        }

        @PostMapping("/scan")
        public void scan(@RequestParam("patient") String patient, @RequestParam("file") MultipartFile file, LoggedInInfo user,
                         HttpServletResponse response) throws IOException {
            meet();
            byte[] content = file.getBytes();
            meet();
            response.getWriter().write(String.join("|", user.getLoggedInProviderNo(), patient, file.getOriginalFilename(),
                    new String(content, StandardCharsets.UTF_8)));
        }

        @GetMapping("/export")
        public void export(@RequestParam("patient") String patient, LoggedInInfo user, HttpServletResponse response) throws IOException {
            Export export = exports.getObject();
            export.add(user.getLoggedInProviderNo());
            meet();
            export.add(patient);
            meet();
            response.getWriter().write(export.content.toString());
        }

        /** Its page asks for {@link #part} in the middle. */
        @GetMapping("/chart")
        public String chart(@RequestParam("patient") String patient, Model model) {
            model.addAttribute("shown", patient);
            meet();
            return "chart";
        }

        @GetMapping("/part")
        public String part(@RequestParam("patient") String patient, LoggedInInfo user, Model model) {
            model.addAttribute("part", "part of " + patient + " for " + user.getLoggedInProviderNo());
            meet();
            return "part";
        }
    }

    /** Keeps the patient in a field. */
    @Controller
    @RequiresSignIn("a page of this test")
    public static class Careless {

        private String patient;

        @GetMapping("/careless")
        public void show(HttpServletRequest request, HttpServletResponse response) throws IOException {
            patient = request.getParameter("patient");
            meet();
            response.getWriter().write(patient);
        }
    }

    /** Stands for the JSPs. */
    private static final class Jsp extends HttpServlet {

        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
            if (request.getAttribute("part") != null) {
                response.getWriter().write(request.getAttribute("part").toString());
                return;
            }
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().write(request.getAttribute("shown") + " " + request.getAttribute("actionErrors") + " ");
            if (request.getServletPath().contains("chart")) {
                request.getRequestDispatcher("/part").include(request, response);
                response.getWriter().write(" " + request.getAttribute("shown"));
            }
        }
    }

    @BeforeAll
    static void startServer() throws Exception {
        var beans = new StaticApplicationContext();
        beans.registerPrototype("export", Export.class);
        Filter signIn = (request, response, chain) -> {
            var provider = new Provider();
            provider.setProviderNo(((HttpServletRequest) request).getHeader("X-User"));
            var user = new LoggedInInfo();
            user.setLoggedInProvider(provider);
            LoggedInInfo.setLoggedInInfoIntoSession(((HttpServletRequest) request).getSession(), user);
            chain.doFilter(request, response);
        };
        server = PageTomcat.in(directory).filter(signIn, "/*")
                .controller(Pages.class, () -> new Pages(beans.getBeanProvider(Export.class)))
                .controllers(Careless.class)
                .servlet("jsp", new Jsp(), "/WEB-INF/jsp/*").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldKeepFormMessagesAndLanguageApart_onOnePage() throws Exception {
        List<String> answers = both(user -> server.request("/carlos/note").header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("patient=" + user.patient + "&text=note+of+" + user.name + "&issues=" + user.name + "&issues=x")));

        assertThat(answers).containsExactly(
                "FAKE-Anna|FAKE-1001|note of FAKE-Anna|[FAKE-Anna, x]|de [missing text for FAKE-1001] ",
                "FAKE-Bruno|FAKE-2002|note of FAKE-Bruno|[FAKE-Bruno, x]|fr [missing text for FAKE-2002] ");
    }

    @Test
    void shouldKeepUploadedFilesApart_withTheSameName() throws Exception {
        List<String> answers = both(user -> server.request("/carlos/scan").header("Content-Type", "multipart/form-data; boundary=cut")
                .POST(HttpRequest.BodyPublishers.ofString("--cut\r\nContent-Disposition: form-data; name=\"patient\"\r\n\r\n" + user.patient
                        + "\r\n--cut\r\nContent-Disposition: form-data; name=\"file\"; filename=\"scan.txt\"\r\nContent-Type: text/plain\r\n\r\nscan of "
                        + user.patient + "\r\n--cut--\r\n")));

        assertThat(answers).containsExactly("FAKE-Anna|FAKE-1001|scan.txt|scan of FAKE-1001", "FAKE-Bruno|FAKE-2002|scan.txt|scan of FAKE-2002");
    }

    @Test
    void shouldKeepExportsApart_whenEachRequestTakesItsOwnHelper() throws Exception {
        List<String> answers = both(user -> server.request("/carlos/export?patient=" + user.patient));

        assertThat(answers).containsExactly("FAKE-Anna\nFAKE-1001\n", "FAKE-Bruno\nFAKE-2002\n");
    }

    @Test
    void shouldKeepIncludedPagesApart_insideTheOuterPage() throws Exception {
        List<String> answers = both(user -> server.request("/carlos/chart?patient=" + user.patient));

        assertThat(answers).containsExactly("FAKE-1001 null part of FAKE-1001 for FAKE-Anna FAKE-1001",
                "FAKE-2002 null part of FAKE-2002 for FAKE-Bruno FAKE-2002");
    }

    /** The test itself has to notice a mistake: with a field, one of the two always sees the patient of the other. */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void shouldNoticeAMixUp_whenAControllerKeepsThePatientInAField(int round) throws Exception {
        List<String> answers = both(user -> server.request("/carlos/careless?patient=" + user.patient));

        assertThat(answers).as("round %d", round).doesNotContainSequence(ANNA.patient, BRUNO.patient);
        assertThat(answers.getFirst()).isEqualTo(answers.getLast());
    }

    private interface Asked {

        HttpRequest.Builder by(User user);
    }

    /** What Anna and Bruno get for the same request at the same moment. */
    private static List<String> both(Asked asked) throws Exception {
        BOTH.reset();
        try (var users = Executors.newFixedThreadPool(2)) {
            Callable<String> anna = () -> answer(asked, ANNA);
            Callable<String> bruno = () -> answer(asked, BRUNO);
            List<Future<String>> answers = users.invokeAll(List.of(anna, bruno));
            return List.of(answers.getFirst().get(), answers.getLast().get());
        }
    }

    private static String answer(Asked asked, User user) throws Exception {
        HttpResponse<String> response = server.send(asked.by(user).header("X-User", user.name).header("Accept-Language", user.language));
        assertThat(response.statusCode()).isEqualTo(200);
        return response.body();
    }
}
