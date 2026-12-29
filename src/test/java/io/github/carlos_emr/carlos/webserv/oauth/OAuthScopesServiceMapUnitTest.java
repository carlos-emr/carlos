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
package io.github.carlos_emr.carlos.webserv.oauth;

import io.github.carlos_emr.carlos.webserv.rest.RestServlet;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import io.github.carlos_emr.carlos.webserv.rest.RestConfiguration;
import io.github.carlos_emr.carlos.webserv.rest.RestApplication;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every service published on {@code /ws/services} has a scope decision (#4419).
 *
 * <p>Reads the {@code restServices} server's service beans from {@code applicationContextREST.xml}, the file
 * that actually publishes them, takes each class's {@link RequestMapping} root, and asks {@link OAuthScopes} what a
 * call under that root requires. {@link OAuthScopes#UNMAPPED_ENDPOINT} for any of them fails the build: under
 * enforcement such a service would answer 403 to every token, so whoever adds one must map it or exempt it.
 */
@DisplayName("OAuthScopes covers every published /ws/services root")
@Tag("unit")
@Tag("security")
class OAuthScopesServiceMapUnitTest {


    @Test
    @DisplayName("should map or explicitly exempt the root of every published service")
    void shouldHaveScopeDecision_forEveryPublishedService() throws Exception {
        List<String> classes = RestConfiguration.classes("restServices", "resources");
        assertThat(classes).as("restServices service beans").hasSizeGreaterThan(30);

        List<String> undecided = new ArrayList<>();
        for (String className : classes) {
            // Do not initialise: a few services have static state that expects a running context.
            Class<?> type = Class.forName(className, false, getClass().getClassLoader());
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class);
            assertThat(mapping).as("@RequestMapping on %s", className).isNotNull();
            assertThat(mapping.path()).as("@RequestMapping path on %s", className).isNotEmpty();
            String rootPath = mapping.path()[0];
            String servicePath = "/services/" + rootPath.replaceAll("^/+", "") + "/probe";
            for (String method : List.of("GET", "POST")) {
                if (OAuthScopes.UNMAPPED_ENDPOINT.equals(OAuthScopes.requiredScope(method, servicePath))) {
                    undecided.add(className + " (" + rootPath + ")");
                }
            }
        }
        assertThat(undecided).as("services with no scope decision in OAuthScopes").isEmpty();
    }

    @Test
    @DisplayName("should strip exactly the extension mappings the /services server declares")
    void shouldMatchExtensionMappings_ofServicesServer() throws Exception {
        var declared = RestApplication.MEDIA_TYPES.keySet().stream().map(extension -> "." + extension).toList();
        assertThat(declared).containsExactlyInAnyOrderElementsOf(OAuthScopes.EXTENSION_MAPPING_SUFFIXES);
    }

    @RequestMapping("/route")
    public static final class Probe {
        @GetMapping(value = "/{value}", produces = {"text/plain", "application/json", "application/xml"})
        public String read(@PathVariable("value") String value,
                           @RequestParam(value = "key", required = false) String key) {
            return value + ":" + key;
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "/route/item.json, item, application/json",
            "/route/item.xml, item, application/xml",
            "/route/item.JSON, item.JSON, text/plain",
            "/route/item.xml.other, item.xml.other, text/plain",
            "/route/item.json.xml, item.json, application/xml",
            "/route/item.xml;v=1, item.xml, text/plain",
            "/route;v=1/item.json, item.json, text/plain",
            "/route/.json, .json, text/plain"
    })
    void shouldRouteExactlyOnePublishedSuffix_andKeepTheQuery(String path, String value, String media) throws Exception {
        var servlet = new RestServlet(new RestApplication(List.of(new Probe()), List.of(), List.of()));
        servlet.init(new MockServletConfig("restServices"));
        try {
            var request = new MockHttpServletRequest("GET", "/ws/services" + path);
            request.setServletPath("/ws/services");
            request.setPathInfo(path);
            request.setQueryString("key=abc");
            request.addHeader("Accept", "text/plain");
            var response = new MockHttpServletResponse();
            servlet.service(request, response);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).startsWith(media);
            assertThat(response.getContentAsString()).isEqualTo(value + ":abc");
        } finally {
            servlet.destroy();
        }
    }
}
