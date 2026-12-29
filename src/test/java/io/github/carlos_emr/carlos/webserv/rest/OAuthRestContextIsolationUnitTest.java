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
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.webserv.rest.util.RestJsonHttpMessageConverter;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Checks both mapper graphs in the same root context used by the production servlets. */
@DisplayName("OAuth REST context isolation Tests")
@Tag("unit")
@Tag("rest")
class OAuthRestContextIsolationUnitTest {

    /** The core context OscarSpringContextLoader reads first; it imports spring_ws.xml. */
    private static final String ROOT_CONFIG = "applicationContext.xml";
    private static final String OAUTH_CONFIG = "applicationContextREST.xml";

    /** The session surface's JSON provider bean, referenced by {@code jaxrServer} at {@code /rs}. */
    private static final String SESSION_JSON_PROVIDER = "jsonProvider";

    /** Bean classes that make up a surface's JSON provider graph (mapper, provider, date module). */
    private static final Set<String> JSON_GRAPH_CLASSES = Set.of(
            "com.fasterxml.jackson.databind.ObjectMapper",
            RestJsonHttpMessageConverter.class.getName(),
            "io.github.carlos_emr.carlos.webserv.rest.util.SmartDateModule",
            "org.springframework.beans.factory.config.MethodInvokingFactoryBean");

    @Test
    @DisplayName("should register the OAuth context after the root context without overriding any bean")
    void shouldNotOverrideRootBeans_whenOAuthContextLoadsAfterRootContext() {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        XmlBeanDefinitionReader reader = new XmlBeanDefinitionReader(factory);
        // Same order as the deployed root context: OscarSpringContextLoader reads
        // applicationContext.xml (which imports spring_jpa.xml, spring_managers.xml and
        // spring_ws.xml, with their component scans) and then applicationContextREST.xml.
        // Only definitions are registered; nothing is instantiated, so no database or
        // servlet container is needed. The root file itself keeps production's rule.
        reader.loadBeanDefinitions(new ClassPathResource(ROOT_CONFIG));
        assertThat(factory.containsBeanDefinition("oscarOAuthDataProvider"))
                .as("%s must bring in spring_ws.xml's beans for this check to mean anything", ROOT_CONFIG)
                .isTrue();

        factory.setAllowBeanDefinitionOverriding(false);
        assertThatCode(() -> reader.loadBeanDefinitions(new ClassPathResource(OAUTH_CONFIG)))
                .as("%s must not redefine a bean the root context already defines: the later "
                        + "definition would silently replace it, as it once replaced the session "
                        + "/ws/rs JSON mapper", OAUTH_CONFIG)
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("should keep epoch-millisecond dates on /ws/rs and smart dates on /ws/services")
    void shouldKeepEachSurfaceDateFormat_whenBothContextsShareOneFactory() throws Exception {
        Document oauth = parse(OAUTH_CONFIG);
        assertThat(jsonProviderOf(oauth, "jaxrServer")).isEqualTo(SESSION_JSON_PROVIDER);
        String oauthJsonProvider = jsonProviderOf(oauth, "restServices");
        assertThat(oauthJsonProvider).isNotEqualTo(SESSION_JSON_PROVIDER);

        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        XmlBeanDefinitionReader reader = new XmlBeanDefinitionReader(factory);
        try {
            // Production order and production overriding rules (overriding allowed).
            reader.registerBeanDefinitions(keepJsonGraph(oauth), new ClassPathResource(OAUTH_CONFIG));
            // Runs the MethodInvokingFactoryBean that registers SmartDateModule, as the root context does.
            factory.preInstantiateSingletons();

            Date midnight = new GregorianCalendar(2023, Calendar.JULY, 25).getTime();

            JsonNode sessionDate = serialize(factory, SESSION_JSON_PROVIDER, midnight);
            assertThat(sessionDate.isNumber())
                    .as("/ws/rs must keep serializing dates as epoch milliseconds, got %s", sessionDate)
                    .isTrue();
            assertThat(sessionDate.longValue()).isEqualTo(midnight.getTime());

            JsonNode oauthDate = serialize(factory, oauthJsonProvider, midnight);
            assertThat(oauthDate.isTextual())
                    .as("/ws/services must keep SmartDateModule's date-only strings, got %s", oauthDate)
                    .isTrue();
            assertThat(oauthDate.textValue()).isEqualTo("2023-07-25");
        } finally {
            factory.destroySingletons();
        }
    }

    @Test
    void shouldDecodeJsonBytesOnBothSurfaces_whenContentTypeSpecifiesLegacyCharset() throws Exception {
        var factory = new DefaultListableBeanFactory();
        try {
            new XmlBeanDefinitionReader(factory).loadBeanDefinitions(new ClassPathResource(OAUTH_CONFIG));
            for (String name : new String[] {SESSION_JSON_PROVIDER, "oauthJsonProvider"}) {
                var provider = factory.getBean(name, RestJsonHttpMessageConverter.class);
                String json = "{\"message\":\"café\"}";
                MediaType type = MediaType.parseMediaType("application/json;charset=ISO-8859-1");
                var input = new MockHttpInputMessage(json.getBytes(StandardCharsets.UTF_8));
                input.getHeaders().setContentType(type);
                JsonNode payload = (JsonNode) provider.read(JsonNode.class, input);
                assertThat(payload.get("message").textValue()).as(name).isEqualTo("café");

                var invalid = new MockHttpInputMessage(json.getBytes(StandardCharsets.ISO_8859_1));
                invalid.getHeaders().setContentType(type);
                assertThatThrownBy(() -> provider.read(JsonNode.class, invalid))
                        .as(name).isInstanceOf(HttpMessageNotReadableException.class);
            }
        } finally {
            factory.destroySingletons();
        }
    }

    @Test
    void shouldReportAnUnconstructableTargetAsAServerBindingError() {
        var converter = new RestJsonHttpMessageConverter(new ObjectMapper());
        var input = new MockHttpInputMessage("{}".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> converter.read(Runnable.class, input))
                .isExactlyInstanceOf(HttpMessageConversionException.class);
    }

    private static JsonNode serialize(DefaultListableBeanFactory factory, String providerId, Date date)
            throws Exception {
        RestJsonHttpMessageConverter provider =
                factory.getBean(providerId, RestJsonHttpMessageConverter.class);
        ObjectMapper mapper = provider.getObjectMapper();
        Map<String, Object> payload = new HashMap<>();
        payload.put("dateJoined", date);
        return mapper.readTree(mapper.writeValueAsString(payload)).get("dateJoined");
    }

    /**
     * Returns the id of the {@code RestJsonHttpMessageConverter} bean the application with
     * the given address references, resolved through the file's top-level bean classes.
     */
    private static String jsonProviderOf(Document doc, String serverAddress) {
        Map<String, String> classById = new HashMap<>();
        NodeList beans = doc.getElementsByTagNameNS("*", "bean");
        for (int i = 0; i < beans.getLength(); i++) {
            Element bean = (Element) beans.item(i);
            if (bean.getParentNode() == doc.getDocumentElement() && !bean.getAttribute("id").isEmpty()) {
                classById.put(bean.getAttribute("id"), bean.getAttribute("class"));
            }
        }
        var providers = RestConfiguration.entries(RestConfiguration.application(doc, serverAddress), "providers");
        NodeList refs = providers.getElementsByTagName("ref");
        for (int j = 0; j < refs.getLength(); j++) {
            String id = ((Element) refs.item(j)).getAttribute("bean");
            if (RestJsonHttpMessageConverter.class.getName().equals(classById.get(id))) return id;
        }
        throw new AssertionError("no RestJsonHttpMessageConverter is referenced by the server at " + serverAddress);
    }

    /** Removes every top-level element except the beans of the JSON provider graph. */
    private static Document keepJsonGraph(Document doc) {
        Element root = doc.getDocumentElement();
        for (Node child = root.getFirstChild(); child != null; ) {
            Node next = child.getNextSibling();
            boolean keep = child instanceof Element element
                    && "bean".equals(element.getLocalName())
                    && JSON_GRAPH_CLASSES.contains(element.getAttribute("class"));
            if (!keep) {
                root.removeChild(child);
            }
            child = next;
        }
        return doc;
    }

    private static Document parse(String resourceName) throws Exception {
        var parser = XmlUtils.createSecureDocumentBuilderFactory();
        parser.setNamespaceAware(true);
        try (InputStream stream = new ClassPathResource(resourceName).getInputStream()) {
            return parser.newDocumentBuilder().parse(stream);
        }
    }
}
