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
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.jakarta.rs.json.JacksonJsonProvider;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.EFormInstanceTo1;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Guards the CARLOS REST API surface registration against drift between the two
 * Jersey servers that publish the {@code io.github.carlos_emr.carlos.webserv.rest}
 * data services:
 *
 * <ul>
 *   <li>the session surface {@code /ws/rs} (the {@code jaxrServer} server in
 *       {@code applicationContextREST.xml}), and</li>
 *   <li>the OAuth surface {@code /ws/services} (the {@code restServices} server in
 *       {@code applicationContextREST.xml}).</li>
 * </ul>
 *
 * <p>Issue #2961: {@code DocumentService} was registered only on the OAuth surface,
 * so the same document operation 404'd on the session surface. These tests assert
 * the document service is reachable on both surfaces and, more generally, that the
 * two surfaces stay consistent (aside from the OAuth-only status endpoint).
 *
 * @since 2026-06-25
 */
@DisplayName("REST service surface registration Tests")
@Tag("unit")
@Tag("rest")
class RestServiceSurfaceRegistrationUnitTest {

    private static final String SESSION = "jaxrServer";
    private static final String OAUTH = "restServices";

    private static final String REST_PACKAGE_PREFIX = "io.github.carlos_emr.carlos.webserv.rest.";
    private static final String DOCUMENT_SERVICE = REST_PACKAGE_PREFIX + "DocumentService";

    /** OAuth-status endpoint is intentionally OAuth-surface only. */
    private static final String OAUTH_ONLY_SERVICE =
            "io.github.carlos_emr.carlos.webserv.oauth.OAuthStatusService";

    /** Build each complete route table, including the method-only OAuth resources. */
    @ParameterizedTest
    @CsvSource({
            "jaxrServer,     /ws/rs,       /status/checkIfAuthed.json, GET OPTIONS",
            "restServices,   /ws/services, /status/checkIfAuthed.json, GET OPTIONS",
            "oauthEndpoints, /ws/oauth,    /authorize,                 GET OPTIONS POST"
    })
    void shouldPreserveAllowedMethods_whenJerseyRejectsAnUnsupportedVerb(
            String application, String mount, String path, String allowed) throws Exception {
        var resources = new ArrayList<>();
        for (String name : RestConfiguration.classes(application, "resources")) {
            resources.add(mock(Class.forName(name)));
        }
        var servlet = new RestServlet(new RestApplication(resources, List.of(), List.of()));
        servlet.init(new MockServletConfig(application));
        try {
            var request = new MockHttpServletRequest("DELETE", mount + path);
            request.setServletPath(mount);
            request.setPathInfo(path);
            var response = new MockHttpServletResponse();
            servlet.service(request, response);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(String.join(",", response.getHeaders("Allow")).split(",\\s*"))
                    .containsExactlyInAnyOrder(allowed.split(" "));
        } finally {
            servlet.destroy();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "/ws/rs,       GET,  application/json, application/json, 200",
            "/ws/services, GET,  application/json, application/json, 200",
            "/ws/services, GET,  application/json, application/xml,  406",
            "/ws/rs,       HEAD, application/json, application/json, 415",
            "/ws/rs,       PUT,  application/xml,  application/json, 415"
    })
    void shouldIgnoreContentTypeOnlyForGet_whenReadingJsonEFormInstances(
            String mount, String method, String contentType, String accept, int status) throws Exception {
        var service = mock(EFormService.class);
        var instance = new EFormInstanceTo1();
        instance.setFdid(17);
        when(service.getEFormInstance(17)).thenReturn(RestResponse.successResponse(instance));
        var servlet = new RestServlet(new RestApplication(List.of(service), List.of(new JacksonJsonProvider()), List.of()));
        servlet.init(new MockServletConfig());
        try {
            String path = "/eform/instance/17";
            var request = new MockHttpServletRequest(method, mount + path);
            request.setServletPath(mount);
            request.setPathInfo(path);
            request.setContentType(contentType);
            request.addHeader("Accept", accept);
            var response = new MockHttpServletResponse();
            servlet.service(request, response);
            assertThat(response.getStatus()).isEqualTo(status);
            if (status == 200) {
                assertThat(response.getContentType()).startsWith("application/json");
                assertThat(response.getContentAsString()).contains("\"fdid\":17");
            }
        } finally {
            servlet.destroy();
        }
    }

    /** The session {@code /ws/rs} surface must publish DocumentService (the gap fixed by #2961). */
    @Test
    @DisplayName("should register DocumentService on the session surface (/ws/rs)")
    void shouldRegisterDocumentService_onSessionSurface() throws Exception {
        assertThat(serviceBeanClasses(SESSION))
                .as("DocumentService must be reachable on the session /ws/rs surface, "
                        + "consistent with the OAuth /ws/services surface (issue #2961)")
                .contains(DOCUMENT_SERVICE);
    }

    /** The OAuth {@code /ws/services} surface must keep publishing DocumentService. */
    @Test
    @DisplayName("should register DocumentService on the OAuth surface (/ws/services)")
    void shouldRegisterDocumentService_onOAuthSurface() throws Exception {
        assertThat(serviceBeanClasses(OAUTH))
                .as("DocumentService must remain reachable on the OAuth /ws/services surface")
                .contains(DOCUMENT_SERVICE);
    }

    /** The session and OAuth surfaces must expose the identical set of rest-package data services. */
    @Test
    @DisplayName("should expose the same rest-package data services on both surfaces")
    void shouldExposeSameRestServices_onBothSurfaces() throws Exception {
        Set<String> session = restPackageServices(
                serviceBeanClasses(SESSION));
        Set<String> oauth = restPackageServices(
                serviceBeanClasses(OAUTH));

        assertThat(session)
                .as("every rest-package data service on the OAuth surface must also be "
                        + "registered on the session surface")
                .containsAll(oauth);
        assertThat(oauth)
                .as("every rest-package data service on the session surface must also be "
                        + "registered on the OAuth surface")
                .containsAll(session);
    }

    /**
     * Every rest-package resource is published as a singleton behind a Spring CGLIB proxy:
     * {@code WebServiceLoggingAdvice} advises all of them, and some are {@code @Transactional}.
     * Jersey injects a {@code @Context} field or setter into the object it is given, which is the
     * proxy, while the resource method runs on the proxy's target and reads {@code null}. The
     * appointment write-mode header was ignored on every deployed request that way. A resource
     * takes per-request values from {@code AbstractServiceImpl} or a {@code @Context} parameter.
     */
    @Test
    @DisplayName("should not inject @Context into a field or setter of a proxied REST resource")
    void shouldNotInjectContextIntoMembers_ofProxiedRestResources() throws Exception {
        Set<String> services = new LinkedHashSet<>(
                restPackageServices(serviceBeanClasses(SESSION)));
        services.addAll(restPackageServices(serviceBeanClasses(OAUTH)));
        assertThat(services).contains(REST_PACKAGE_PREFIX + "ScheduleService");

        Set<String> injectedMembers = new LinkedHashSet<>();
        for (String service : services) {
            for (Class<?> type = Class.forName(service); type != null && type != Object.class;
                    type = type.getSuperclass()) {
                for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                    if (field.isAnnotationPresent(jakarta.ws.rs.core.Context.class)) {
                        injectedMembers.add(type.getSimpleName() + "." + field.getName());
                    }
                }
                for (java.lang.reflect.Method method : type.getDeclaredMethods()) {
                    if (method.isAnnotationPresent(jakarta.ws.rs.core.Context.class)) {
                        injectedMembers.add(type.getSimpleName() + "." + method.getName() + "()");
                    }
                }
            }
        }

        assertThat(injectedMembers)
                .as("@Context fields and setters of resources in %s", REST_PACKAGE_PREFIX)
                .isEmpty();
    }

    @Test
    @DisplayName("should exclude Jersey payload logging from credential-bearing Ocean surfaces")
    void shouldNotLogOceanPayloads_onEitherSurface() throws Exception {
        Document doc = RestConfiguration.load();
        for (String id : new String[] {SESSION, OAUTH}) {
            assertNoLogging(RestConfiguration.application(doc, id), beanClassesById(doc));
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("should detect referenced logging features in providers and filters")
    void shouldDetectLoggingReferences_whenReintroduced(boolean filter) throws Exception {
        Document doc = RestConfiguration.load();
        Element owner = RestConfiguration.application(doc, SESSION);
        Element interceptors = RestConfiguration.entries(owner, filter ? "filters" : "providers");
        Element reference = doc.createElement("ref");
        // Use an innocuous alias: the check must follow the reference to its class.
        reference.setAttribute("bean", "transportDiagnostics");
        interceptors.appendChild(reference);
        Map<String, String> classes = beanClassesById(doc);
        classes.put("transportDiagnostics", "org.glassfish.jersey.logging.LoggingFeature");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> assertNoLogging(owner, classes))
                .isInstanceOf(AssertionError.class).hasMessageContaining("logging");
    }

    private static void assertNoLogging(Element element, Map<String, String> beanClasses) {
        assertThat(element.getTagName().toLowerCase(java.util.Locale.ROOT)).doesNotContain("logging");
        var attributes = element.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            String value = attributes.item(i).getNodeValue();
            assertThat(value.toLowerCase(java.util.Locale.ROOT)).doesNotContain("logging");
            String referencedClass = beanClasses.get(value);
            if (referencedClass != null) {
                assertThat(referencedClass.toLowerCase(java.util.Locale.ROOT)).doesNotContain("logging");
            }
        }
        // Element traversal excludes inactive XML comments but includes attributes.
        for (var child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element childElement) assertNoLogging(childElement, beanClasses);
        }
    }

    /** Keep only beans in the rest data-service package (drops the OAuth-only status endpoint). */
    private static Set<String> restPackageServices(Set<String> all) {
        Set<String> out = new LinkedHashSet<>(all);
        out.removeIf(c -> !c.startsWith(REST_PACKAGE_PREFIX));
        out.remove(OAUTH_ONLY_SERVICE);
        return out;
    }

    private static Set<String> serviceBeanClasses(String id) throws Exception {
        return new LinkedHashSet<>(RestConfiguration.classes(id, "resources"));
    }

    /** Maps every top-level {@code <bean id="..." class="...">} id to its class for ref resolution. */
    private static Map<String, String> beanClassesById(Document doc) {
        Map<String, String> byId = new HashMap<>();
        NodeList beans = doc.getElementsByTagName("bean");
        for (int i = 0; i < beans.getLength(); i++) {
            Element bean = (Element) beans.item(i);
            String id = bean.getAttribute("id");
            String clazz = bean.getAttribute("class");
            if (id != null && !id.isBlank() && clazz != null && !clazz.isBlank()) {
                byId.put(id.trim(), clazz.trim());
            }
        }
        return byId;
    }

}
