/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.i18n;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * i18n regression coverage for the encounter chart header and its note-template search.
 *
 * <p>Background: phc007 reported that the chart header, the "Template Search" legend and both
 * template-search placeholders stayed in English on a translated chart. Two distinct causes:
 * literal English text that was never tagged for translation, and Java-rendered header labels
 * resolved against the <em>server's</em> locale rather than the browser's.</p>
 *
 * <p>The box was later renamed "Quick Open", because it lists forms and eForms as well as
 * templates. The keys kept their {@code encounter.templateSearch.*} names, so the literal guard
 * reads the current English text from the bundle rather than naming one wording.</p>
 *
 * <p>This test pins the first cause (every user-facing string on these pages goes through
 * {@code <fmt:message>}, and every key it names exists in every shipped bundle). The second is
 * pinned by {@code DemographicStandardIdentificationHtmlUnitTest} and
 * {@code LocaleUtilsResolveBundleLocaleUnitTest}.</p>
 *
 * @since 2026-09-20
 */
@DisplayName("Encounter chart header i18n coverage")
@Tag("unit")
@Tag("i18n")
class EncounterChartHeaderI18nUnitTest {

    private static final String[] LOCALES = {"en", "fr", "es", "pt_BR", "pl"};

    private static final Path MODULE_ROOT = Path.of(System.getProperty("basedir", "")).toAbsolutePath();

    private static final Path HEADER_JSP =
            MODULE_ROOT.resolve("src/main/webapp/WEB-INF/jsp/casemgmt/newEncounterHeader.jsp");
    private static final Path CHART_NOTES_JSP =
            MODULE_ROOT.resolve("src/main/webapp/WEB-INF/jsp/casemgmt/ChartNotes.jsp");
    private static final Path LAYOUT_JSP =
            MODULE_ROOT.resolve("src/main/webapp/WEB-INF/jsp/casemgmt/newEncounterLayout.jsp");
    private static final Path LAYOUT_JS =
            MODULE_ROOT.resolve("src/main/webapp/js/newEncounterLayout.js");
    private static final Path ENCOUNTER_LAYOUT_VM =
            MODULE_ROOT.resolve("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/EncounterLayoutViewModel.java");
    private static final Path CHART_NOTES_VM =
            MODULE_ROOT.resolve("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/ChartNotesViewModel.java");

    private static final Pattern HTML_COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
    private static final Pattern FMT_KEY = Pattern.compile(
            "<fmt:message\\b[^>]*\\bkey\\s*=\\s*(['\"])([^'\"${}]+)\\1", Pattern.DOTALL);

    /** Strings the report named explicitly; each must now reach the page through the bundle. */
    private static final String[] REPORTED_KEYS = {
            "encounter.templateSearch.legend",
            "encounter.templateSearch.namePlaceholder",
            "encounter.templateSearch.overlayPlaceholder",
            "global.copiedToClipboard",
            "global.viewAppointmentHistory"
    };

    // Only these newly introduced strings are pending verified translations.
    // Equality with English is not a general test for translation correctness.
    private static final Set<String> PENDING_TRANSLATION_KEYS = Set.of(
            "encounter.templateSearch.legend",
            "encounter.templateSearch.namePlaceholder",
            "encounter.templateSearch.overlayPlaceholder",
            "encounter.templateSearch.noMatches",
            "global.copiedToClipboard");

    @Test
    @DisplayName("should resolve every chart header and template search key in every shipped locale")
    void shouldResolveEveryChartHeaderKey_inEveryLocale() throws IOException {
        Set<String> keys = new LinkedHashSet<>();
        for (Path jsp : List.of(HEADER_JSP, CHART_NOTES_JSP, LAYOUT_JSP)) {
            keys.addAll(fmtMessageKeys(jsp));
        }
        keys.addAll(List.of(REPORTED_KEYS));
        assertThat(keys).as("the chart header JSPs should reference i18n keys").isNotEmpty();

        for (String locale : LOCALES) {
            Properties bundle = loadBundle(locale);
            List<String> missing = new ArrayList<>();
            for (String key : keys) {
                if (!bundle.containsKey(key)) {
                    missing.add(key);
                }
            }
            assertThat(missing)
                    .as("oscarResources_%s.properties is missing chart header keys; "
                            + "they render as ???key??? for a %s browser", locale, locale)
                    .isEmpty();
        }
    }

    @Test
    @DisplayName("should translate or explicitly mark every reported key in each non-English bundle")
    void shouldTranslateOrMarkReportedKeys_forEveryNonEnglishLocale() throws IOException {
        Properties english = loadBundle("en");
        Set<String> keys = new LinkedHashSet<>(List.of(REPORTED_KEYS));
        keys.addAll(PENDING_TRANSLATION_KEYS);
        for (String locale : new String[] {"fr", "es", "pt_BR", "pl"}) {
            Properties bundle = loadBundle(locale);
            for (String key : keys) {
                assertThat(bundle.getProperty(key))
                        .as("oscarResources_%s.properties should translate %s", locale, key)
                        .isNotBlank()
                        .doesNotStartWith("[EN] ");
                if (PENDING_TRANSLATION_KEYS.contains(key)) {
                    assertThat(bundle.getProperty(key)).isEqualTo(english.getProperty(key));
                    String source = Files.readString(MODULE_ROOT.resolve(
                            "src/main/resources/oscarResources_" + locale + ".properties"));
                    assertThat(Pattern.compile("(?m)^\\h*# TODO: translate\\h*\\R(?:\\h*\\R)*\\h*" + Pattern.quote(key) + "\\h*[=:]")
                            .matcher(source).find())
                            .as("English placeholder %s in %s needs a translation marker", key, locale)
                            .isTrue();
                }
            }
        }
    }

    @Test
    @DisplayName("should keep the reported literals out of the chart header markup")
    void shouldKeepReportedLiterals_outOfChartHeaderMarkup() throws IOException {
        Properties english = loadBundle("en");

        String chartNotes = stripComments(read(CHART_NOTES_JSP));
        assertThat(chartNotes)
                .as("the Quick Open legend and placeholder must come from the bundle")
                .contains("<legend><fmt:message key=\"encounter.templateSearch.legend\"/></legend>")
                .contains("placeholder=\"${carlos:forHtmlAttribute(templateNamePlaceholder)}\"")
                .doesNotContain("<legend>Template Search</legend>")
                .doesNotContain("placeholder=\"template name\"");
        assertNoEnglishLiteral(chartNotes, CHART_NOTES_JSP, english,
                "encounter.templateSearch.legend", "encounter.templateSearch.namePlaceholder");

        String layout = stripComments(read(LAYOUT_JSP));
        assertThat(layout)
                .as("newEncounterLayout.jsp must bind localized template search labels onto static newEncounterLayout.js")
                .contains("<fmt:message key=\"encounter.templateSearch.overlayPlaceholder\" var=\"templateSearchPlaceholder\"/>")
                .contains("<fmt:message key=\"encounter.templateSearch.noMatches\" var=\"templateSearchNoMatches\"/>")
                .contains("data-template-search-placeholder=\"${carlos:forHtmlAttribute(templateSearchPlaceholder)}\"")
                .contains("data-template-search-no-matches=\"${carlos:forHtmlAttribute(templateSearchNoMatches)}\"");

        String layoutJs = read(LAYOUT_JS);
        assertThat(layoutJs)
                .as("the shortcut overlay placeholder and empty state must come from the script's localized dataset")
                .contains("newEncounterLayoutScript.dataset.templateSearchPlaceholder")
                .contains("newEncounterLayoutScript.dataset.templateSearchNoMatches")
                .contains("searchInput.placeholder = templateSearchPlaceholder;")
                .contains("emptyEl.textContent = templateSearchNoMatches;")
                .doesNotContain("'Search templates")
                .doesNotContain("'No matching templates'");
        assertNoEnglishLiteral(layoutJs, LAYOUT_JS, english,
                "encounter.templateSearch.overlayPlaceholder", "encounter.templateSearch.noMatches");

        assertThat(stripComments(read(HEADER_JSP)))
                .as("the copy-to-clipboard confirmation must come from the bundle")
                .doesNotContain("'Copied!'");
    }

    @Test
    @DisplayName("should name the Quick Open input by its legend and size it to its placeholder")
    void shouldNameQuickOpenInput_byLegendRatherThanPlaceholder() throws IOException {
        String chartNotes = stripComments(read(CHART_NOTES_JSP));

        // The label image's alt is the input's accessible name. The placeholder is a hint list
        // ending in an ellipsis; announced as the name, it tells a screen-reader user nothing
        // about what the field is.
        assertThat(chartNotes)
                .contains("<fmt:message key=\"encounter.templateSearch.legend\" var=\"templateSearchLegend\"/>")
                .contains("<img alt=\"${carlos:forHtmlAttribute(templateSearchLegend)}\"")
                .doesNotContain("alt=\"${carlos:forHtmlAttribute(templateNamePlaceholder)}\"")
                // A fixed size clipped the English hint at 16 and would clip a longer translation;
                // the width follows whichever placeholder the browser's language resolves to.
                .contains("<%@ taglib uri=\"jakarta.tags.functions\" prefix=\"fn\" %>")
                .contains("size=\"${carlos:forHtmlAttribute(fn:length(templateNamePlaceholder) gt 14 ? "
                        + "fn:length(templateNamePlaceholder) + 2 : 16)}\"")
                .doesNotContain("size=\"24\" type=\"text\"");
    }

    @Test
    @DisplayName("should hand the browser locale to the Java-rendered identity block")
    void shouldHandBrowserLocale_toJavaRenderedIdentityBlock() throws IOException {
        String header = stripComments(read(HEADER_JSP));
        String layoutVm = read(ENCOUNTER_LAYOUT_VM);

        // The identity block's one locale-sensitive value is the age, formatted by
        // EchartHeaderViewModelAssembler. If that is not given the negotiated locale it silently
        // falls back to the server's, which is the "header is not i18n even though the page is"
        // symptom in the report.
        assertThat(layoutVm)
                .contains("LocaleUtils.resolveBundleLocale(request)")
                .contains("headerAssembler.assemble(viewerProviderNo, patient, prefs, bundleLocale)")
                .doesNotContain("request.getLocale()")
                .doesNotContain("LocaleContextHolder");
        assertThat(header)
                .contains("<fmt:setLocale value=\"${page.bundleLocale}\"/>")
                .doesNotContain("request.getLocale()")
                .doesNotContain("LocaleContextHolder");
        assertThat(read(MODULE_ROOT.resolve("src/main/java/io/github/carlos_emr/carlos/encounter/display/"
                + "EchartHeaderViewModelAssembler.java")))
                .contains("demographic.getAgeAsOf(new Date(), locale)");
        assertThat(read(MODULE_ROOT.resolve("src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/"
                + "MasterRecordReadViewModelAssembler.java")))
                .contains("demographic.getRosterStatusDisplay(locale)")
                .doesNotContain("request.getLocale()");
        assertThat(stripComments(read(MODULE_ROOT.resolve("src/main/webapp/WEB-INF/jsp/demographic/edit-view.jsp"))))
                .doesNotContain("getRosterStatusDisplay(request.getLocale())");
    }

    @Test
    @DisplayName("should state the negotiated language on the chart page and its header")
    void shouldStateNegotiatedLanguage_onChartPageAndHeader() throws IOException {
        // A field report of a chart "in English on first open" could not be diagnosed from a
        // screenshot: nothing on the page said which language the server had negotiated. The
        // chart page and the header container now carry it as their lang attribute, from the
        // same resolver every other chart fragment uses, so page and header can never disagree.
        String layoutVm = read(ENCOUNTER_LAYOUT_VM);
        assertThat(layoutVm)
                .contains("Locale bundleLocale = LocaleUtils.resolveBundleLocale(request);")
                .contains("String languageTag = bundleLocale.toLanguageTag();");

        String layout = stripComments(read(LAYOUT_JSP));
        assertThat(layout)
                .contains("<html lang=\"${carlos:forHtmlAttribute(page.languageTag)}\">")
                .doesNotContain("<html>");
        int locale = layout.indexOf("<fmt:setLocale value=\"${page.bundleLocale}\"/>");
        int bundle = layout.indexOf("<fmt:setBundle");
        assertThat(locale).as("the chart page negotiates its own JSTL locale").isGreaterThanOrEqualTo(0);
        assertThat(bundle).as("bundle must load after the locale in the chart page").isGreaterThan(locale);

        String header = stripComments(read(HEADER_JSP));
        assertThat(header)
                .contains("<div id=\"header-top-row\" lang=\"${carlos:forHtmlAttribute(page.header.languageTag)}\"");
    }

    @Test
    @DisplayName("should set the negotiated JSTL locale before loading each translated fragment's bundle")
    void shouldShareLocale_betweenJavaAndJstl() throws IOException {
        assertThat(read(ENCOUNTER_LAYOUT_VM)).contains("LocaleUtils.resolveBundleLocale(request)");
        assertThat(read(CHART_NOTES_VM)).contains("LocaleUtils.resolveBundleLocale(request)");
        for (Path jsp : List.of(HEADER_JSP, CHART_NOTES_JSP, LAYOUT_JSP)) {
            String source = stripComments(read(jsp));
            int locale = source.indexOf("<fmt:setLocale value=\"${page.bundleLocale}\"/>");
            int bundle = source.indexOf("<fmt:setBundle");
            assertThat(locale).as("negotiated locale in %s", jsp).isGreaterThanOrEqualTo(0);
            assertThat(bundle).as("bundle must load after the locale in %s", jsp).isGreaterThan(locale);
        }
        Path headerBar = MODULE_ROOT.resolve("src/main/webapp/WEB-INF/jsp/encounter/includes/encounter-header-bar.jspf");
        String barSource = stripComments(read(headerBar));
        int barLocale = barSource.indexOf("<fmt:setLocale value=\"<%= LocaleUtils.resolveBundleLocale(request) %>\"/>");
        int barBundle = barSource.indexOf("<fmt:setBundle");
        assertThat(barLocale).as("negotiated locale in %s", headerBar).isGreaterThanOrEqualTo(0);
        assertThat(barBundle).as("bundle must load after the locale in %s", headerBar).isGreaterThan(barLocale);
    }

    private static List<String> fmtMessageKeys(Path jsp) throws IOException {
        assertThat(Files.exists(jsp)).as("%s should exist; update this test if it was renamed", jsp).isTrue();
        List<String> keys = new ArrayList<>();
        Matcher m = FMT_KEY.matcher(stripComments(read(jsp)));
        while (m.find()) {
            keys.add(m.group(2));
        }
        return keys;
    }

    /**
     * Fails when a key's current English text is written into the markup instead of resolved
     * from the bundle. A trailing ellipsis is dropped first, so a hand-typed "..." or
     * {@code &hellip;} copy is caught too.
     */
    private static void assertNoEnglishLiteral(String markup, Path source, Properties english, String... keys) {
        for (String key : keys) {
            String value = english.getProperty(key);
            assertThat(value).as("oscarResources_en.properties must define %s", key).isNotBlank();
            String literal = value.endsWith("…") ? value.substring(0, value.length() - 1) : value;
            assertThat(markup)
                    .as("%s hardcodes the English text of %s; resolve it with <fmt:message>",
                            source.getFileName(), key)
                    .doesNotContain(literal);
        }
    }

    private static String read(Path path) throws IOException {
        assertThat(Files.isRegularFile(path)).as("JSP source %s must exist", path).isTrue();
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String stripComments(String content) {
        return JSP_COMMENT.matcher(HTML_COMMENT.matcher(content).replaceAll("")).replaceAll("");
    }

    private static Properties loadBundle(String locale) throws IOException {
        String resource = "/oscarResources_" + locale + ".properties";
        try (InputStream is = EncounterChartHeaderI18nUnitTest.class.getResourceAsStream(resource)) {
            assertThat(is).as("resource %s must exist on the classpath", resource).isNotNull();
            Properties p = new Properties();
            p.load(is);
            return p;
        }
    }
}
