/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import jakarta.servlet.jsp.jstl.core.Config;
import org.apache.tomcat.util.descriptor.web.WebXml;
import org.apache.tomcat.util.descriptor.web.WebXmlParser;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.JspRenderServer.RenderedPage;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A page has one language. JSTL looks up the texts of the page, Spring those of the controller and the numbers that the
 * user types, and other classes theirs. The server speaks Polish, so a Polish text shows who has asked the server.
 *
 * @since 2026-12-29
 */
@Isolated("changes the language of the server")
@Tag("integration")
@Tag("i18n")
@DisplayName("One language for everything on a page")
class PageLanguageJspIntegrationTest {

    private static final String PANEL = """
            <%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
            <%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
            <fmt:setBundle basename="oscarResources"/>
            <p><fmt:message key="global.btnSave"/></p>
            """;
    private static final String PAGE = PANEL + """
            <p>${actionErrors[0]}</p>
            <p><%= io.github.carlos_emr.carlos.utility.LocaleUtils.getMessage(request, "global.btnCancel") %></p>
            <jsp:include page="/panel"/>
            <p>${amount}</p>
            """;

    private static final Locale LANGUAGE_BEFORE = Locale.getDefault();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static String fallback;

    /** Its messages and its number are Spring's part of the page. */
    @Controller
    @PublicPage
    public static class Pages {

        @GetMapping("/page")
        public String show(@RequestParam BigDecimal amount, PageMessages messages, Model model) {
            messages.addError("upload.refused.emptyFile", "FAKE.txt");
            model.addAttribute("amount", amount);
            return "page";
        }

        @GetMapping("/panel")
        public String panel() {
            return "panel";
        }
    }

    @BeforeAll
    static void start() throws Exception {
        Locale.setDefault(Locale.forLanguageTag("pl"));
        WebXml shipped = new WebXml();
        assertThat(new WebXmlParser(false, false, true)
                .parseWebXml(Path.of("src/main/webapp/WEB-INF/web.xml").toUri().toURL(), shipped, false)).isTrue();
        fallback = shipped.getContextParams().get(Config.FMT_FALLBACK_LOCALE);
        server = JspRenderServer.builder(directory).controller(Pages.class, Pages::new)
                .file("/WEB-INF/jsp/page.jsp", PAGE).file("/WEB-INF/jsp/panel.jsp", PANEL).start();
    }

    @AfterAll
    static void stop() throws Exception {
        Locale.setDefault(LANGUAGE_BEFORE);
        ResourceBundle.clearCache();
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest(name = "browser {0}, chosen {1}")
    @CsvSource(delimiter = '|', nullValues = "-", value = {
            "fr-CA, en;q=0.5     | -     | 1,5 | fr-CA",
            "de-DE, fr-CA;q=0.9  | -     | 1,5 | fr-CA",
            "en-CA               | fr_CA | 1,5 | fr-CA",
            "fr-CA               | en    | 1.5 | en",
            "en-CA               | de    | 1.5 | en-CA",
            "zh-CN               | -     | 1.5 | en"})
    @DisplayName("should use one language for the page, its messages and its numbers")
    void shouldUseOneLanguage_forPageMessagesAndNumbers(String browser, String chosen, String amount, String expected)
            throws Exception {
        JspRenderServer.Request request = server.open("/page").header("Accept-Language", browser)
                .parameter("amount", amount);
        if (chosen != null) {
            request.parameter("request_locale", chosen);
        }

        assertPage(send(request), expected);
    }

    @Test
    @DisplayName("should keep the language a signed-in user has chosen")
    void shouldKeepChosenLanguage_onTheNextPage() throws Exception {
        RenderedPage first = send(server.open("/page").parameter("amount", "1,5").parameter("request_locale", "fr"));
        String session = first.header("Set-Cookie").orElseThrow().split(";")[0];

        RenderedPage next = send(server.open("/page").parameter("amount", "1,5").header("Cookie", session));

        assertPage(next, "fr");
    }

    private static RenderedPage send(JspRenderServer.Request request) throws Exception {
        return request.render(incoming -> {
            incoming.getSession().setAttribute("user", "999998");
            Config.set(incoming.getServletContext(), Config.FMT_FALLBACK_LOCALE, fallback);
        }).assertOk();
    }

    private static void assertPage(RenderedPage page, String language) {
        ResourceBundle texts = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language));
        String save = texts.getString("global.btnSave");
        assertThat(page.document().select("p").eachText()).isEqualTo(List.of(save,
                MessageFormat.format(texts.getString("upload.refused.emptyFile"), "FAKE.txt"),
                texts.getString("global.btnCancel"), save, "1.5"));
        assertThat(page.header("Content-Language")).hasValue(language);
    }
}
