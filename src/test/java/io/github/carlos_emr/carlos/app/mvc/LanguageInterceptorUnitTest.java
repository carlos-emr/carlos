/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.List;
import java.util.Locale;

import jakarta.servlet.jsp.jstl.core.Config;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;

import static org.assertj.core.api.Assertions.assertThat;

/** Who can choose another language, and for how long. */
@Tag("unit")
@DisplayName("Chosen language")
class LanguageInterceptorUnitTest {

    private static Locale seen;

    private PageServletFixture pages;

    /** Records the language it is called with. */
    @PageController
    @PublicPage
    public static class Page {
        @RequestMapping("/page")
        public String show(Locale language) {
            seen = language;
            return null;
        }

        @BarePage
        @GetMapping("/bare")
        public void bare(Locale language) {
            seen = language;
        }
    }

    @BeforeEach
    void start() {
        pages = new PageServletFixture(Page.class);
    }

    @AfterEach
    void stop() {
        pages.close();
    }

    private Locale language(MockHttpServletRequest request) throws Exception {
        request.addPreferredLocale(Locale.CANADA);
        pages.send(request);
        return seen;
    }

    @Test
    @DisplayName("should use the browser's language when nothing is chosen")
    void shouldUseBrowserLanguage_byDefault() throws Exception {
        assertThat(language(pages.signedIn("GET", "/page"))).isEqualTo(Locale.CANADA);
    }

    @Test
    @DisplayName("should keep the choice of a signed-in user for the session")
    void shouldKeepChoice_forSignedInUser() throws Exception {
        MockHttpServletRequest first = pages.signedIn("GET", "/page");
        first.addParameter("request_locale", "fr_CA");
        MockHttpServletRequest later = pages.request("GET", "/page");
        later.setSession(first.getSession());

        assertThat(language(first)).isEqualTo(Locale.CANADA_FRENCH);
        assertThat(language(later)).isEqualTo(Locale.CANADA_FRENCH);
    }

    @Test
    @DisplayName("should name the chosen language in the answer")
    void shouldNameLanguage_inAnswer() throws Exception {
        MockHttpServletRequest first = pages.signedIn("GET", "/page");
        first.addParameter("request_locale", "fr_CA");
        MockHttpServletRequest later = pages.request("GET", "/page");
        later.setSession(first.getSession());
        later.addPreferredLocale(Locale.CANADA);

        assertThat(pages.send(first).getHeader("Content-Language")).isEqualTo("fr-CA");
        assertThat(pages.send(later).getHeader("Content-Language")).isEqualTo("fr-CA");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"GET, /bare, -, 200", "GET, /unknown, -, 404", "POST, /bare, -, 405",
            "OPTIONS, /page, -, 200", "POST, /page, cross-site, 403"})
    @DisplayName("should name the chosen language where the request is not read, and for an early refusal")
    void shouldNameLanguage_beforeRequestIsRead(String method, String address, String site, int status) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        Config.set(request.getSession(), Config.FMT_LOCALE, Locale.CANADA_FRENCH);
        request.addPreferredLocale(Locale.CANADA);
        if (site != null) {
            request.addHeader("Sec-Fetch-Site", site);
        }

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("Content-Language")).isEqualTo("fr-CA");
    }

    @Test
    @DisplayName("should use a choice for one request only once")
    void shouldForgetChoice_forOneRequest() throws Exception {
        MockHttpServletRequest first = pages.signedIn("GET", "/page");
        first.addParameter("request_only_locale", "fr");
        MockHttpServletRequest later = pages.request("GET", "/page");
        later.setSession(first.getSession());

        assertThat(language(first)).isEqualTo(Locale.FRENCH);
        assertThat(language(later)).isEqualTo(Locale.CANADA);
    }

    @Test
    @DisplayName("should neither create nor change a session of somebody who is not signed in")
    void shouldStoreNothing_withoutSignedInUser() throws Exception {
        MockHttpServletRequest noSession = pages.request("GET", "/page");
        noSession.addParameter("request_locale", "fr");
        MockHttpServletRequest onlyOnce = pages.request("GET", "/page");
        onlyOnce.addParameter("request_only_locale", "es");
        MockHttpServletRequest signedOut = pages.request("GET", "/page");
        signedOut.addParameter("request_locale", "fr");
        signedOut.getSession().setAttribute("user", " ");

        assertThat(language(noSession)).isEqualTo(Locale.FRENCH);
        assertThat(noSession.getSession(false)).isNull();
        assertThat(language(onlyOnce)).isEqualTo(Locale.forLanguageTag("es"));
        assertThat(onlyOnce.getSession(false)).isNull();
        assertThat(language(signedOut)).isEqualTo(Locale.FRENCH);
        assertThat(java.util.Collections.list(signedOut.getSession().getAttributeNames())).isEqualTo(List.of("user"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "de", "xx", "not a language", "${1+1}", "../../fr"})
    @DisplayName("should ignore a language that CARLOS has no texts in")
    void shouldIgnoreChoice_withoutTexts(String name) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/page");
        request.addParameter("request_locale", name);

        assertThat(language(request)).isEqualTo(Locale.CANADA);
        assertThat(Config.get(request.getSession(), Config.FMT_LOCALE)).isNull();
    }
}
