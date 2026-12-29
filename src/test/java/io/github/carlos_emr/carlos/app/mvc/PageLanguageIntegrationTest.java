/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.Demographic;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The language of the user and the language of the thread while a page is made. What the user reads or types has the
 * first one. The thread has the server's: code that the pages share with web services and jobs, such as
 * {@link Demographic#getAgeAsOf(Date)}, asks the thread, and its texts are written into forms and bills.
 *
 * @since 2026-12-29
 */
@Tag("integration")
@DisplayName("Language of the user and of the thread")
class PageLanguageIntegrationTest {

    private static final Path PAGE_SERVLET = Path.of("src/main/java/io/github/carlos_emr/carlos/app/mvc");
    private static final String REFUSED = "upload.refused.emptyFile";
    private static final String REFUSED_IN_FRENCH = "Le fichier \u00ab FAKE.txt \u00bb est vide.";
    private static final Demographic PATIENT = bornIn1950();
    private static final Date TODAY = new Date();

    /** The language of the thread, by the place that has asked for it, in the order of the request. */
    private static final Map<String, Locale> THREAD = Collections.synchronizedMap(new LinkedHashMap<>());

    @TempDir
    private static Path directory;
    private static PageTomcat server;

    /** What the user is shown, and the age as a form or a bill would get it. */
    private static void show(Model model, Locale language, Number single, Number field, String message) {
        model.addAttribute("shown", String.join("|", language.toString(), single.toString(), field.toString(), message));
        model.addAttribute("age", PATIENT.getAgeAsOf(TODAY));
    }

    private static Demographic bornIn1950() {
        Demographic patient = new Demographic();
        patient.setYearOfBirth("1950");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        return patient;
    }

    /** The older form. An interceptor fills in its field. */
    @PageController
    public static class OlderPage extends PageSupport {

        @FormField
        private BigDecimal field;

        public void setField(BigDecimal field) {
            THREAD.put("interceptor", LocaleContextHolder.getLocale());
            this.field = field;
        }

        @RequestMapping("/older")
        @Outcome(view = "/WEB-INF/jsp/page.jsp")
        public String show(@RequestParam BigDecimal single, Locale language, Model model, HttpServletRequest request) {
            THREAD.put("handler", LocaleContextHolder.getLocale());
            PageLanguageIntegrationTest.show(model, language, single, field, getText(REFUSED, List.of("FAKE.txt")));
            model.asMap().forEach(request::setAttribute);
            return SUCCESS;
        }
    }

    /** The standard form, and the address that its page includes. */
    @Controller
    @PublicPage
    public static class StandardPage {

        /** Its fields are set before the handler runs. */
        public static class AmountForm {
            private BigDecimal field;

            public void setField(BigDecimal field) {
                THREAD.put("form", LocaleContextHolder.getLocale());
                this.field = field;
            }
        }

        @PostMapping("/standard")
        public String show(@RequestParam BigDecimal single, @ModelAttribute AmountForm form, Locale language,
                           PageMessages messages, Model model) {
            THREAD.put("handler", LocaleContextHolder.getLocale());
            messages.addError(REFUSED, "FAKE.txt");
            PageLanguageIntegrationTest.show(model, language, single, form.field, messages.errors().getFirst());
            return "page";
        }

        @PostMapping("/upload")
        public String upload(@RequestParam MultipartFile document) {
            return "page";
        }

        @RequestMapping("/panel")
        public String panel() {
            THREAD.put("handler of the include", LocaleContextHolder.getLocale());
            return "panel";
        }
    }

    /** Stands for a page that includes an address. */
    static class PageWithPanel extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            THREAD.put("page", LocaleContextHolder.getLocale());
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write(request.getAttribute("shown") + "|" + request.getAttribute("age"));
            request.getRequestDispatcher("/panel").include(request, response);
            THREAD.put("page after the include", LocaleContextHolder.getLocale());
        }
    }

    /** Stands for the page of the include. */
    static class Panel extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            THREAD.put("page of the include", LocaleContextHolder.getLocale());
            response.getWriter().write("|panel");
        }
    }

    /** Stands for the page that tells why a form was refused. */
    static class RefusedForm extends HttpServlet {
        private static final long serialVersionUID = 1L;

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write(String.valueOf(request.getAttribute("actionErrors")));
        }
    }

    @BeforeAll
    static void startServer() throws Exception {
        assertThat(Locale.getDefault().getLanguage()).as("a server with another language than the user's").isNotEqualTo("fr");
        server = PageTomcat.in(directory).controllers(OlderPage.class, StandardPage.class)
                .servlet("page", new PageWithPanel(), "/WEB-INF/jsp/page.jsp")
                .servlet("panel", new Panel(), "/WEB-INF/jsp/panel.jsp")
                .servlet("refused", new RefusedForm(), "/WEB-INF/jsp/common/uploadRejected.jsp")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "/older, fr, -, interceptor", "/older, en, fr, interceptor",
            "/standard, fr, -, form", "/standard, en, fr, form"})
    void shouldLeaveThreadWithLanguageOfServer_whateverTheUserReads(String address, String browser, String chosen,
                                                                    String first) throws Exception {
        THREAD.clear();

        HttpResponse<String> answer = server.send(server.request("/carlos" + address)
                .header("Accept-Language", browser).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("single=3%2C5&field=1%2C5"
                        + (chosen == null ? "" : "&request_locale=" + chosen))));

        String age = PATIENT.getAgeAsOf(TODAY, Locale.getDefault());
        assertThat(age).isNotEqualTo(PATIENT.getAgeAsOf(TODAY, Locale.FRENCH));
        assertThat(answer.body()).isEqualTo("fr|3.5|1.5|" + REFUSED_IN_FRENCH + "|" + age + "|panel");
        assertThat(answer.headers().firstValue("Content-Language")).hasValue("fr");
        assertThat(THREAD).isEqualTo(Stream.of(first, "handler", "page", "handler of the include", "page of the include",
                "page after the include").collect(Collectors.toMap(place -> place, _ -> Locale.getDefault())));
    }

    @Test
    void shouldTellInLanguageOfTheUser_whyAFormWasRefused() throws Exception {
        String form = """
                --X\r
                Content-Disposition: form-data; name="document"; filename="FAKE.txt"\r
                \r
                \r
                --X--\r
                """;

        HttpResponse<String> answer = server.send(server.request("/carlos/upload").header("Accept-Language", "fr")
                .header("Content-Type", "multipart/form-data; boundary=X").POST(HttpRequest.BodyPublishers.ofString(form)));

        assertThat(answer.statusCode()).isEqualTo(400);
        assertThat(answer.body()).isEqualTo("[" + REFUSED_IN_FRENCH + "]");
    }

    /** The thread has another language than the request, so a class that asks the thread is wrong for some users only. */
    @Test
    void shouldAskRequestForTheLanguage_inEveryClassOfThePageServlet() throws IOException {
        try (Stream<Path> files = Files.walk(PAGE_SERVLET)) {
            List<Path> sources = files.filter(file -> file.toString().endsWith(".java")).toList();

            assertThat(sources).hasSizeGreaterThan(50);
            assertThat(sources).filteredOn(source -> read(source).contains("LocaleContextHolder.")).isEmpty();
        }
    }

    private static String read(Path source) {
        try {
            return Files.readString(source);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
