/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
package io.github.carlos_emr.carlos.test.base;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.util.ProductionRestObjectMappers;

import io.github.carlos_emr.carlos.utility.xml.CompatibilityJaxbProvider;
import io.github.carlos_emr.carlos.webserv.rest.RestApplication;
import io.github.carlos_emr.carlos.webserv.rest.RestServlet;
import java.util.ArrayList;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockServletConfig;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;

import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

/** Real Spring WebMVC REST servlet dispatch on the caller thread, with authenticated fixtures and production mappers. */
@Tag("endpoint")
@Tag("rest")
public abstract class CarlosRestTestBase extends CarlosUnitTestBase {

    private RestServlet servlet;
    private final String serviceAddress = "http://localhost/ws/" + UUID.randomUUID();
    private AutoCloseable mockitoCloseable;
    protected RestTestClient client;

    @Mock
    protected LoggedInInfo mockLoggedInInfo;

    /**
     * The MockHttpServletRequest used by the servlet. Tests can
     * configure additional headers, parameters, or attributes on this
     * object before making requests.
     */
    protected MockHttpServletRequest mockServletRequest;

    /**
     * Returns the Spring MVC REST service bean to be published on the test server.
     * Subclasses must create the service instance, inject mock dependencies,
     * and return it.
     *
     * @return the REST service instance
     */
    protected abstract Object getServiceBean();

    /**
     * Extra REST providers for the test server only, such as the exception mappers production
     * registers in {@code applicationContextREST.xml}. Empty by default, so an unmapped exception still escapes
     * the client call the way it escapes Spring WebMVC in production without a mapper.
     *
     * @return providers appended after the JSON/XML converters
     */
    protected List<Object> additionalServerProviders() {
        return List.of();
    }

    /**
     * Returns the local transport address for the test server. Override to
     * customize (e.g., to avoid address conflicts in parallel tests).
     *
     * @return a local transport address unique to this test instance
     */
    protected String getServiceAddress() {
        return serviceAddress;
    }

    @BeforeEach
    void setUpRestEndpoint() throws Exception {
        mockitoCloseable = MockitoAnnotations.openMocks(this);

        mockServletRequest = new MockHttpServletRequest();
        MockHttpSession mockSession = new MockHttpSession();
        mockServletRequest.setSession(mockSession);

        // Set LoggedInInfo in both session and request attributes, as either surface
        // could carry it. AbstractServiceImpl.getLoggedInInfo() reads the request first
        // (where OAuthInterceptor puts the /ws/services principal) and then the session
        // (/ws/rs); AbstractServiceImplLoggedInInfoEndpointTest covers each shape alone.
        LoggedInInfo.setLoggedInInfoIntoRequest(mockServletRequest, mockLoggedInInfo);
        LoggedInInfo.setLoggedInInfoIntoSession(mockSession, mockLoggedInInfo);

        List<Object> providers = createProviders();
        providers.addAll(additionalServerProviders());
        servlet = new RestServlet(new RestApplication(List.of(getServiceBean()), providers, List.of()));
        servlet.init(new MockServletConfig(mockServletRequest.getServletContext()));
        client = RestTestClient.local(getServiceAddress(), servlet, mockServletRequest, createProviders())
                .accept(MediaType.APPLICATION_JSON_VALUE).type(MediaType.APPLICATION_JSON_VALUE);
    }

    @AfterEach
    void tearDownRestEndpoint() throws Exception {
        try {
            if (client != null) client.close();
        } finally {
            try {
                if (servlet != null) servlet.destroy();
            } finally {
                if (mockitoCloseable != null) mockitoCloseable.close();
            }
        }
    }

    /** Each request starts at the base URI with independent headers. */
    protected RestTestClient request() {
        return client.fresh();
    }

    /** Reads the wire JSON, failing on malformed output instead of accepting a status alone. */
    protected com.fasterxml.jackson.databind.JsonNode responseJson(RestTestResponse response) {
        try (response) {
            return createTestObjectMapper().readTree(response.readEntity(String.class));
        } catch (java.io.IOException e) {
            throw new AssertionError("Endpoint returned invalid JSON", e);
        }
    }

    /**
     * Returns the Jackson ObjectMapper the OAuth {@code /ws/services} surface uses, built from
     * applicationContextREST.xml itself: combined Jackson + JAXB annotation introspector and
     * SmartDateModule. Loading it rather than copying it means a change to that file's mapper is
     * a change to every endpoint test, so a wire-shape assertion here holds for the deployed
     * mapper (issue #3877).
     *
     * <p>The session {@code /ws/rs} mapper in applicationContextREST.xml does not register SmartDateModule, so
     * it writes unannotated {@code java.util.Date} values as epoch milliseconds (issue #3446).
     *
     * <p>Each call returns a copy, so a test that reconfigures its mapper cannot change another's.
     *
     * @return ObjectMapper configured for CARLOS REST API
     */
    protected ObjectMapper createTestObjectMapper() {
        return ProductionRestObjectMappers.oauthSurface().copy();
    }

    private List<Object> createProviders() {
        List<Object> providers = new ArrayList<>(List.of(
                new MappingJackson2HttpMessageConverter(createTestObjectMapper()), new CompatibilityJaxbProvider()));
        providers.addAll(additionalProviders());
        return providers;
    }

    /** Production providers needed by a particular service, such as its exception mappers. */
    protected List<Object> additionalProviders() {
        return List.of();
    }
}
