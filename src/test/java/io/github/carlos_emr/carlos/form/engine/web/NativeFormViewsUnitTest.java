/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Element;

/** The pages, their pinned files, the routes and the texts of the engine as they are delivered. */
@Tag("unit")
class NativeFormViewsUnitTest {
    private static final Path WEBAPP = webapp();
    private static final Path VIEWS = WEBAPP.resolve("WEB-INF/jsp/form/engine");
    private static final String CONTEXT = "${carlos:forHtmlAttribute(pageContext.request.contextPath)}";
    private static final Pattern IMPORT = Pattern.compile("(?m)^\\s*(?:import|export)\\s+(?:[^;'\"()=]*?\\sfrom\\s+)?['\"]([^'\"]+)['\"]");
    private static final Pattern PINNED = Pattern.compile("(?:href|src)=\"" + Pattern.quote(CONTEXT) + "(/[^\"?]+)(?:\\?[^\"]*)?\"(?: integrity=\"([^\"]*)\")?");

    private static Path webapp() {
        try {
            Path place = Path.of(NativeFormViewsUnitTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            while (place != null && !Files.isRegularFile(place.resolve("pom.xml"))) place = place.getParent();
            return (place == null ? Path.of("") : place).resolve("src/main/webapp");
        } catch (java.net.URISyntaxException wrong) {
            throw new IllegalStateException(wrong);
        }
    }

    private static String digest(String file) throws Exception {
        return "sha384-" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-384").digest(Files.readAllBytes(WEBAPP.resolve(file.substring(1)))));
    }

    /** All modules that the entry needs, except the entry itself. Anything but a file beside it would not be pinned. */
    private static Set<String> modules() throws Exception {
        var found = new TreeSet<String>();
        var open = new ArrayDeque<>(List.of("runtime.js"));
        while (!open.isEmpty()) {
            String text = Files.readString(WEBAPP.resolve("js/native-form").resolve(open.pop()));
            assertThat(text).as("a module that is loaded later is not pinned").doesNotContainPattern("\\bimport\\s*\\(");
            for (String name : IMPORT.matcher(text).results().map(match -> match.group(1)).toList()) {
                assertThat(name).matches("[.]/[\\w-]+[.]js");
                if (!name.equals("./runtime.js") && found.add(name.substring(2))) open.push(name.substring(2));
            }
        }
        return found;
    }

    /** The page with the current digests and one link for each module. */
    private static String pinned(String page) throws Exception {
        var links = new StringBuilder();
        for (String module : modules()) {
            links.append("    <link rel=\"modulepreload\" href=\"").append(CONTEXT).append("/js/native-form/").append(module).append("\">\n");
        }
        String text = page.replaceAll("(?m)^ *<link rel=\"modulepreload\".*\\n", "").replaceFirst("(?m)^ *<script type=\"module\"", java.util.regex.Matcher.quoteReplacement(links.toString()) + "$0");
        var result = new StringBuilder();
        var files = PINNED.matcher(text);
        while (files.find()) {
            String file = files.group(1);
            String link = files.group();
            if (file.matches("/(?:js|css|form)/.*[.](?:js|css)")) link = link.replaceFirst(" integrity=\"[^\"]*\"", "") + " integrity=\"" + digest(file) + '"';
            files.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(link));
        }
        return files.appendTail(result).toString();
    }

    @Test
    void shouldPinEveryScriptAndStyle_toItsDeliveredContent() throws Exception {
        Path file = VIEWS.resolve("form.jsp");
        String page = Files.readString(file);
        String expected = pinned(page);
        if (Boolean.getBoolean("carlos.nativeForm.writeIntegrity")) Files.writeString(file, expected);

        assertThat(modules()).contains("model.js", "expression.js");
        assertThat(Files.readString(file)).as("Run this test with -Dcarlos.nativeForm.writeIntegrity=true after a change of js/native-form or css/native-form").isEqualTo(expected);
        assertThat(expected.split("modulepreload\" href", -1)).hasSize(modules().size() + 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"form.jsp", "unavailable.jsp", "history.jsp", "handlers.jsp"})
    void shouldHaveNoInlineScriptOrStyle_inAnyView(String name) throws Exception {
        String page = Files.readString(VIEWS.resolve(name));

        assertThat(page).doesNotContainPattern("(?i)\\son[a-z]+\\s*=").doesNotContainPattern("(?i)\\sstyle\\s*=").doesNotContainPattern("(?i)javascript:")
                .doesNotContain("<style", "<%=", "<%!").doesNotContainPattern("<%[^-@]");
        assertThat(Pattern.compile("<script(?![^>]*\\ssrc=)[^>]*>").matcher(page).results().map(java.util.regex.MatchResult::group).toList())
                .isEqualTo(name.equals("form.jsp") ? List.of("<script type=\"application/json\" id=\"native-form-data\">") : List.of());
    }

    @Test
    void shouldGiveTheScriptAToken_andTellAReaderWithoutScript() throws Exception {
        assertThat(Files.readString(VIEWS.resolve("form.jsp"))).contains("<%@ include file=\"/WEB-INF/jspf/csrf-token.jspf\" %>", "<noscript>", "<main id=\"native-form\"></main>");
    }

    @Test
    void shouldRouteEveryAddress_toItsOwnAction() throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        var actions = factory.newDocumentBuilder().parse(WEBAPP.resolve("WEB-INF/classes/struts-form.xml").toFile()).getElementsByTagName("action");
        var found = new TreeSet<String>();
        for (int i = 0; i < actions.getLength(); i++) {
            Element action = (Element) actions.item(i);
            if (action.getAttribute("class").startsWith("io.github.carlos_emr.carlos.form.engine.web.")) {
                Class<?> type = Class.forName(action.getAttribute("class"));
                assertThat(type.getConstructors()).as(type.getName()).hasSize(1);
                found.add(action.getAttribute("name") + ' ' + type.getSimpleName());
            }
        }

        assertThat(found).containsExactly("form/native NativeForm2Action", "form/nativeAsset NativeFormAsset2Action", "form/nativeDraft NativeFormDraft2Action",
                "form/nativeExport NativeFormExport2Action", "form/nativeHandlers NativeHandlers2Action", "form/nativeHistory NativeHistory2Action",
                "form/nativeInvoke NativeFormInvoke2Action", "form/nativeReport NativeFormReport2Action",
                "form/nativeSave NativeFormSave2Action");
    }

    /** The router must run for a signed-in user only, and before Struts picks an old page. */
    @Test
    void shouldAskTheRouter_behindTheLoginAndBeforeStruts() throws Exception {
        String web = Files.readString(WEBAPP.resolve("WEB-INF/web.xml"));
        String mappings = web.substring(web.indexOf("<filter-mapping>"));

        List<String> order = Pattern.compile("<filter-mapping>\\s*<filter-name>([^<]+)</filter-name>").matcher(mappings).results().map(match -> match.group(1)).toList();

        assertThat(order.indexOf("nativeFormAddresses")).isGreaterThan(order.indexOf("LoginFilter")).isLessThan(order.indexOf("struts2-prepare"));
        assertThat(order.indexOf("LoginFilter")).isNotNegative();
        assertThat(order).filteredOn("nativeFormAddresses"::equals).hasSize(1);
    }

    @Test
    void shouldKeepTheRoutes_insideTheTokenCheck() throws Exception {
        var guard = new Properties();
        try (var file = Files.newInputStream(WEBAPP.resolve("WEB-INF/Owasp.CsrfGuard.properties"))) {
            guard.load(file);
        }

        assertThat(guard.stringPropertyNames().stream().filter(name -> name.startsWith("org.owasp.csrfguard.unprotected.")).map(guard::getProperty))
                .noneMatch(page -> page.contains("/form/") || page.endsWith("%servletContext%/*"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt_BR"})
    void shouldHaveEveryTextOfThePages_inEveryLanguage(String language) throws Exception {
        var texts = new Properties();
        try (var file = getClass().getResourceAsStream("/oscarResources_" + language + ".properties")) {
            texts.load(file);
        }
        var names = new TreeSet<>(Set.of("noscript", "history", "forms", "reopen"));
        for (String reason : List.of("unavailable", "notFound", "invalid", "outdated", "failed")) names.addAll(List.of(reason + ".title", reason + ".text"));

        assertThat(texts.stringPropertyNames().stream().filter(name -> name.startsWith("form.engine.page.")).map(name -> name.substring("form.engine.page.".length())))
                .containsExactlyInAnyOrderElementsOf(names);
        assertThat(names).allSatisfy(name -> assertThat(texts.getProperty("form.engine.page." + name)).isNotBlank());
    }
}
