/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import java.nio.file.Path;
import java.util.Locale;
import java.util.ResourceBundle;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the {@link EFormNotice} page as Tomcat's Jasper compiles it: the page a clinician reads
 * when an eForm asked for a follow-up form that is not installed, a chart file that was never
 * uploaded, or a growth chart for a record with no date of birth.
 *
 * @since 2026-12-09
 */
@DisplayName("eForm notice page")
@Tag("integration")
@Tag("eform")
@ExtendWith(MockInvocationReleaseExtension.class)
class EFormNoticeJspIntegrationTest {

    private static final char NO_BREAK_SPACE = (char) 0xA0;

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(EFormNotice.VIEW).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr-CA", "es", "pl", "pt-BR"})
    @DisplayName("should say what was not done, about what, and what to do, in the reader's language")
    void shouldExplainRefusal_inThePageLanguage(String language) throws Exception {
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language));

        Document html = server.request(EFormNotice.VIEW)
                .header("Accept-Language", language)
                .render(request -> {
                    request.setAttribute(EFormNotice.TITLE_KEY, "eform.openByName.title");
                    request.setAttribute(EFormNotice.MESSAGE_KEY, "eform.openByName.notInstalled");
                    request.setAttribute(EFormNotice.DETAIL, "Summary Report: Well Baby Visit");
                    request.setAttribute(EFormNotice.ADVICE_KEY, "eform.openByName.alreadySaved");
                    request.setAttribute("noticeLocale", LocaleUtils.resolveBundleLocale(request));
                })
                .assertOk()
                .document();

        assertThat(html.title()).isEqualTo(asElementText(bundle.getString("eform.openByName.title")));
        assertThat(html.selectFirst("html").attr("lang")).isEqualTo(language);
        assertThat(html.selectFirst("#eformNotice .alert-heading").text())
                .isEqualTo(asElementText(bundle.getString("eform.openByName.title")));
        assertThat(html.selectFirst("#eformNoticeMessage").text())
                .isEqualTo(asElementText(bundle.getString("eform.openByName.notInstalled")));
        assertThat(html.selectFirst("#eformNoticeDetail").text()).isEqualTo("Summary Report: Well Baby Visit");
        assertThat(html.selectFirst("#eformNoticeAdvice").text())
                .isEqualTo(asElementText(bundle.getString("eform.openByName.alreadySaved")));
        assertThat(html.selectFirst("#eformNoticeClose").text())
                .isEqualTo(asElementText(bundle.getString("global.btnClose")));
        // The no-break space French puts before a colon reaches the browser as one.
        if (bundle.getString("eform.openByName.notInstalled").indexOf(NO_BREAK_SPACE) >= 0) {
            assertThat(html.selectFirst("#eformNoticeMessage").wholeText()).contains(String.valueOf(NO_BREAK_SPACE));
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"de-DE, fr-CA;q=0.8", "zz, es;q=0.5"})
    @DisplayName("should declare the language the text is in when the browser's first choice has no wording")
    void shouldDeclareTextLanguage_whenFirstBrowserLanguageIsUnsupported(String acceptLanguage) throws Exception {
        // The page used to take lang from the browser's first language while JSTL picked the text
        // from the first one with wording: French text under lang="de".
        String served = acceptLanguage.startsWith("de") ? "fr-CA" : "es";
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(served));

        Document html = server.request(EFormNotice.VIEW)
                .header("Accept-Language", acceptLanguage)
                .render(request -> {
                    request.setAttribute(EFormNotice.TITLE_KEY, "eform.openByName.title");
                    request.setAttribute(EFormNotice.MESSAGE_KEY, "eform.openByName.notInstalled");
                    request.setAttribute("noticeLocale", LocaleUtils.resolveBundleLocale(request));
                })
                .assertOk()
                .document();

        assertThat(html.selectFirst("html").attr("lang")).isEqualTo(served);
        assertThat(html.selectFirst("#eformNoticeMessage").text())
                .isEqualTo(asElementText(bundle.getString("eform.openByName.notInstalled")));
    }

    @Test
    @DisplayName("should declare English and show English text when the browser names no language")
    void shouldUseEnglish_whenBrowserNamesNoLanguage() throws Exception {
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);

        Document html = server.render(EFormNotice.VIEW, request -> {
            request.setAttribute(EFormNotice.TITLE_KEY, "eform.openByName.title");
            request.setAttribute(EFormNotice.MESSAGE_KEY, "eform.openByName.notInstalled");
            request.setAttribute("noticeLocale", LocaleUtils.resolveBundleLocale(request));
        }).assertOk().document();

        assertThat(html.selectFirst("html").attr("lang")).isEqualTo("en");
        assertThat(html.selectFirst("#eformNoticeMessage").text())
                .isEqualTo(asElementText(bundle.getString("eform.openByName.notInstalled")));
    }

    /**
     * A message as jsoup's {@code text()} reports it once rendered: {@code text()} folds every run
     * of white space, a no-break space included, into one plain space and trims the ends.
     */
    private static String asElementText(String message) {
        return message.replace(NO_BREAK_SPACE, ' ').strip();
    }

    @Test
    @DisplayName("should show a requested form name as text, never as markup")
    void shouldEncodeDetail_whenFormNameCarriesMarkup() throws Exception {
        // The name comes from the request (eform_name) and is echoed on the page.
        String hostile = "<img src=x onerror=alert(1)>\"'&";

        JspRenderServer.RenderedPage page = server.render(EFormNotice.VIEW, request -> {
            request.setAttribute(EFormNotice.TITLE_KEY, "eform.openByName.title");
            request.setAttribute(EFormNotice.MESSAGE_KEY, "eform.openByName.notInstalled");
            request.setAttribute(EFormNotice.DETAIL, hostile);
            request.setAttribute("noticeLocale", LocaleUtils.resolveBundleLocale(request));
        }).assertOk();

        assertThat(page.document().selectFirst("#eformNoticeDetail").text()).isEqualTo(hostile);
        assertThat(page.document().select("#eformNotice img")).isEmpty();
        assertThat(page.body()).doesNotContain("<img src=x");
    }

    @Test
    @DisplayName("should leave out the detail and advice lines a notice does not have")
    void shouldOmitOptionalLines_whenNoticeHasNoDetailOrAdvice() throws Exception {
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);

        Document html = server.render(EFormNotice.VIEW, request -> {
            request.setAttribute(EFormNotice.TITLE_KEY, "eform.growthChart.title");
            request.setAttribute(EFormNotice.MESSAGE_KEY, "eform.growthChart.unknownType");
            request.setAttribute("noticeLocale", LocaleUtils.resolveBundleLocale(request));
        }).assertOk().document();

        assertThat(html.selectFirst("#eformNoticeMessage").text())
                .isEqualTo(bundle.getString("eform.growthChart.unknownType"));
        assertThat(html.select("#eformNoticeDetail")).isEmpty();
        assertThat(html.select("#eformNoticeAdvice")).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "eform.pdf.title", "eform.pdf.templateMissing", "eform.pdf.layoutMissing", "eform.pdf.uploadAdvice",
            "eform.growthChart.title", "eform.growthChart.unknownType", "eform.growthChart.noPatient",
            "eform.growthChart.noBirthDate", "eform.growthChart.noBirthDateAdvice",
            "eform.growthChart.noChartForSex", "eform.growthChart.nothingChanged",
            "eform.openByName.title", "eform.openByName.notInstalled", "eform.openByName.noFormName",
            "eform.openByName.noPatient", "eform.openByName.alreadySaved"})
    @DisplayName("should have wording for every message a caller can show")
    void shouldResolveMessage_forEveryNoticeKey(String key) throws Exception {
        // fmt:message prints "???key???" for a key the bundle lacks, and the page would show that.
        Document html = server.render(EFormNotice.VIEW, request -> {
            request.setAttribute(EFormNotice.TITLE_KEY, key);
            request.setAttribute(EFormNotice.MESSAGE_KEY, key);
            request.setAttribute(EFormNotice.ADVICE_KEY, key);
            request.setAttribute("noticeLocale", LocaleUtils.resolveBundleLocale(request));
        }).assertOk().document();

        assertThat(html.selectFirst("#eformNoticeMessage").text()).isNotBlank().doesNotContain("???");
    }
}
