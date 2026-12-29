/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import org.springframework.web.filter.DelegatingFilterProxy;

import io.github.carlos_emr.carlos.test.support.ApplicationBeans;

import jakarta.servlet.Filter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the security settings the production {@code web.xml} owns: JavaMelody's exposure,
 * the session cookie, the CSRFGuard script gate, and descriptor hygiene.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("security")
@DisplayName("web.xml security configuration")
class WebXmlSecurityConfigUnitTest {

    private static Document webXml;
    private static String webXmlText;

    @BeforeAll
    static void parseWebXml() throws Exception {
        webXmlText = Files.readString(WebXmlFilterMappings.PRODUCTION_WEB_XML, StandardCharsets.UTF_8);
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setExpandEntityReferences(false);
        try (InputStream in = Files.newInputStream(WebXmlFilterMappings.PRODUCTION_WEB_XML)) {
            webXml = factory.newDocumentBuilder().parse(in);
        }
    }

    @Test
    @DisplayName("should disable JavaMelody system actions, use hardened monitoring filter, and serve to loopback only")
    void shouldRestrictJavaMelody_toReadOnlyLoopback() {
        Element monitoring = filterNamed("monitoring");

        assertThat(text(only(monitoring, "filter-class")))
                .isEqualTo("io.github.carlos_emr.carlos.app.CarlosMonitoringFilter");
        assertThat(initParam(monitoring, "system-actions-enabled")).isEqualTo("false");
        Pattern allowed = Pattern.compile(initParam(monitoring, "allowed-addr-pattern"));
        assertThat(Stream.of("127.0.0.1", "0:0:0:0:0:0:0:1", "::1"))
                .allMatch(address -> allowed.matcher(address).matches());
        assertThat(Stream.of("10.0.0.5", "192.168.1.20", "127.0.0.10", "8.8.8.8", "::2"))
                .noneMatch(address -> allowed.matcher(address).matches());
    }

    @Test
    @DisplayName("should map ResponseDefaultsFilter ahead of XforwardHeader, RateLimitFilter, CanonicalRequestPath, and monitoring")
    void shouldMapEdgeGuards_beforeMonitoringFilter() {
        List<WebXmlFilterMappings.Mapping> mappings = WebXmlFilterMappings.production();
        int monitoringIndex = WebXmlFilterMappings.indexOf(mappings, "monitoring");
        int responseDefaultsIndex = WebXmlFilterMappings.indexOf(mappings, "ResponseDefaultsFilter");

        assertThat(monitoringIndex).isGreaterThan(-1);
        assertThat(responseDefaultsIndex)
                .isGreaterThan(-1)
                .isLessThan(WebXmlFilterMappings.indexOf(mappings, "XforwardHeader"))
                .isLessThan(WebXmlFilterMappings.indexOf(mappings, "RateLimitFilter"))
                .isLessThan(WebXmlFilterMappings.indexOf(mappings, "CanonicalRequestPath"))
                .isLessThan(monitoringIndex);
        assertThat(WebXmlFilterMappings.indexOf(mappings, "XforwardHeader"))
                .isGreaterThan(-1)
                .isLessThan(WebXmlFilterMappings.indexOf(mappings, "RateLimitFilter"))
                .isLessThan(monitoringIndex);
        assertThat(WebXmlFilterMappings.indexOf(mappings, "RateLimitFilter"))
                .isLessThan(WebXmlFilterMappings.indexOf(mappings, "CanonicalRequestPath"))
                .isLessThan(monitoringIndex);
        assertThat(WebXmlFilterMappings.indexOf(mappings, "CanonicalRequestPath"))
                .isLessThan(monitoringIndex);
    }

    @Test
    @DisplayName("should declare the session cookie HttpOnly and SameSite=Lax in the descriptor")
    void shouldHardenSessionCookie_inDescriptor() {
        Element cookieConfig = only(webXml.getDocumentElement(), "cookie-config");

        assertThat(text(only(cookieConfig, "http-only"))).isEqualTo("true");
        Element attribute = only(cookieConfig, "attribute");
        assertThat(text(only(attribute, "attribute-name"))).isEqualTo("SameSite");
        assertThat(text(only(attribute, "attribute-value"))).isEqualTo("Lax");
    }

    @Test
    @DisplayName("should put the CSRFGuard script gate in front of the script servlet")
    void shouldGateCsrfGuardScript_beforeServlet() {
        List<WebXmlFilterMappings.Mapping> mappings = WebXmlFilterMappings.production();
        List<WebXmlFilterMappings.Mapping> gate =
                WebXmlFilterMappings.mappingsFor(mappings, "CsrfGuardScriptSessionGate");

        assertThat(gate).singleElement().satisfies(mapping -> {
            assertThat(mapping.urlPatterns()).containsExactly("/csrfguard");
            assertThat(mapping.effectiveDispatchers()).containsExactly("REQUEST");
        });
        assertThat(text(only(filterNamed("CsrfGuardScriptSessionGate"), "filter-class")))
                .isEqualTo("io.github.carlos_emr.carlos.app.CsrfGuardScriptSessionGateFilter");
    }

    @Test
    @DisplayName("should refuse non-canonical request paths before any filter decides by path")
    void shouldRefuseNonCanonicalPaths_beforePathDecisions() {
        List<WebXmlFilterMappings.Mapping> mappings = WebXmlFilterMappings.production();
        List<WebXmlFilterMappings.Mapping> canonical =
                WebXmlFilterMappings.mappingsFor(mappings, "CanonicalRequestPath");

        assertThat(canonical).singleElement().satisfies(mapping -> {
            assertThat(mapping.urlPatterns()).containsExactly("/*");
            assertThat(mapping.effectiveDispatchers()).containsExactly("REQUEST");
        });
        assertThat(text(only(filterNamed("CanonicalRequestPath"), "filter-class")))
                .isEqualTo("io.github.carlos_emr.carlos.app.CanonicalRequestPathFilter");
        int index = WebXmlFilterMappings.indexOf(mappings, "CanonicalRequestPath");
        assertThat(index)
                .isGreaterThan(WebXmlFilterMappings.indexOf(mappings, "RateLimitFilter"))
                .isLessThan(WebXmlFilterMappings.indexOf(mappings, "RootEntryRedirectFilter"))
                .isLessThan(WebXmlFilterMappings.indexOf(mappings, "CSRFGuard"))
                .isLessThan(WebXmlFilterMappings.indexOf(mappings, "HttpMethodGuardFilter"))
                .isLessThan(WebXmlFilterMappings.indexOf(mappings, "LoginFilter"));
    }

    @Test
    @DisplayName("should take a filter from Spring only when there is a bean of its name that Spring can build")
    void shouldFindTheBean_ofEveryDelegatedFilter() throws Exception {
        ApplicationBeans application = ApplicationBeans.read(WebXmlSecurityConfigUnitTest.class);
        List<String> delegated = delegatedFilters();

        assertThat(delegated).contains("LoginFilter", "CdsImportMaintenanceFilter", "OneIdGrantEnforcementFilter");
        assertThat(delegated).allSatisfy(name -> {
            Class<?> type = application.definitions().getType(name);
            assertThat(type).isNotNull().isAssignableTo(Filter.class);
            assertThat(application.problems(type)).isEmpty();
        });
        assertThat(initParam(filterNamed("LoginFilter"), "targetFilterLifecycle")).isEqualTo("true");
    }

    @Test
    @DisplayName("should mark the descriptor metadata-complete so no annotated component is scanned in")
    void shouldMarkDescriptorMetadataComplete_forWebApp() {
        assertThat(webXml.getDocumentElement().getAttribute("metadata-complete")).isEqualTo("true");
    }

    @Test
    @DisplayName("should document only WAF properties the application actually reads")
    void shouldDocumentOnlyRealWafProperties_inDescriptor() throws IOException {
        Set<String> documented = new TreeSet<>();
        Matcher matcher = Pattern.compile("\\bWAF_[A-Z_]*[A-Z]\\b").matcher(webXmlText);
        while (matcher.find()) {
            documented.add(matcher.group());
        }
        Set<String> read = propertiesReadBySources(documented);

        assertThat(documented).isNotEmpty();
        assertThat(read).as("WAF properties some source file reads").containsExactlyElementsOf(documented);
    }

    /** Which of the names appear quoted in some main source file, read one file at a time. */
    private static Set<String> propertiesReadBySources(Set<String> names) throws IOException {
        Set<String> found = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                for (String name : names) {
                    if (source.contains("\"" + name + "\"")) {
                        found.add(name);
                    }
                }
            }
        }
        return found;
    }

    private static List<String> delegatedFilters() {
        NodeList filters = webXml.getElementsByTagNameNS("*", "filter");
        List<String> names = new ArrayList<>();
        for (int i = 0; i < filters.getLength(); i++) {
            Element filter = (Element) filters.item(i);
            if (DelegatingFilterProxy.class.getName().equals(text(only(filter, "filter-class")))) {
                names.add(text(only(filter, "filter-name")));
            }
        }
        return names;
    }

    private static Element filterNamed(String name) {
        NodeList filters = webXml.getElementsByTagNameNS("*", "filter");
        List<Element> matches = new ArrayList<>();
        for (int i = 0; i < filters.getLength(); i++) {
            Element filter = (Element) filters.item(i);
            if (name.equals(text(only(filter, "filter-name")))) {
                matches.add(filter);
            }
        }
        assertThat(matches).as("filter %s", name).hasSize(1);
        return matches.get(0);
    }

    private static String initParam(Element filter, String name) {
        NodeList params = filter.getElementsByTagNameNS("*", "init-param");
        for (int i = 0; i < params.getLength(); i++) {
            Element param = (Element) params.item(i);
            if (name.equals(text(only(param, "param-name")))) {
                return text(only(param, "param-value"));
            }
        }
        throw new AssertionError("no init-param " + name);
    }

    private static Element only(Element parent, String localName) {
        NodeList nodes = parent.getElementsByTagNameNS("*", localName);
        assertThat(nodes.getLength()).as("<%s> under <%s>", localName, parent.getLocalName()).isEqualTo(1);
        return (Element) nodes.item(0);
    }

    private static String text(Element element) {
        return element.getTextContent().trim();
    }
}
