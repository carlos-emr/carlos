/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.webserv.rest.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.Form;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.xml.bind.annotation.XmlRootElement;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.jakarta.rs.json.JacksonJsonProvider;

import org.apache.cxf.Bus;
import org.apache.cxf.BusFactory;
import org.apache.cxf.endpoint.Server;
import org.apache.cxf.jaxrs.JAXRSServerFactoryBean;
import org.apache.cxf.jaxrs.client.JAXRSClientFactoryBean;
import org.apache.cxf.jaxrs.client.WebClient;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.staxutils.StaxUtils;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.xml.CompatibilityJaxbProvider;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.AccessDeniedExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.GeneralExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper;

/**
 * End-to-end CXF local-transport integration tests verifying the full {@code /ws/rs} security
 * pipeline:
 * <ul>
 *   <li>{@link AuthenticationInInterceptor} in {@link Phase#READ} blocks unauthenticated requests
 *       before route dispatch, {@code OPTIONS}, media-type negotiation, or JSON/XML unmarshalling.</li>
 *   <li>{@link RestCsrfRequestFilter} blocks cross-origin and unverified simple/form-encoded
 *       session REST mutations while allowing verified same-origin AJAX and JSON writes.</li>
 *   <li>{@link CompatibilityJaxbProvider} and {@link GeneralExceptionMapper} return safe structured
 *       JSON error bodies for malformed XML (400) and StAX-limit violations (413) without exposing
 *       JAXB/Woodstox diagnostics.</li>
 * </ul>
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("security")
@Tag("rest")
@DisplayName("Session REST (/ws/rs) security pipeline integration")
class SessionRestSecurityIntegrationTest extends CarlosUnitTestBase {

    private static final String BASE_ADDRESS = "local://session-rest-security-it";
    private static final AtomicReference<HttpServletRequest> CURRENT_REQUEST = new AtomicReference<>();
    private static final AtomicInteger JSON_CREATOR_CALLS = new AtomicInteger();
    private static final AtomicInteger RESOURCE_CALLS = new AtomicInteger();

    private static Bus bus;
    private static Server server;

    /** Injects the test servlet request before AuthenticationInInterceptor runs in Phase.READ. */
    private static final class ServletRequestInjector extends AbstractPhaseInterceptor<Message> {
        ServletRequestInjector() {
            super(Phase.RECEIVE);
        }

        @Override
        public void handleMessage(Message message) {
            HttpServletRequest req = CURRENT_REQUEST.get();
            if (req != null) {
                message.put(AbstractHTTPDestination.HTTP_REQUEST, req);
            }
        }
    }

    /** Probe DTO with a side-effect-detecting @JsonCreator to prove pre-auth unmarshalling never runs. */
    public static final class ProbeJsonDto {
        private final String value;

        @JsonCreator
        public ProbeJsonDto(@JsonProperty("value") String value) {
            JSON_CREATOR_CALLS.incrementAndGet();
            this.value = value;
        }

        public String getValue() {
            return value;
        }
    }

    /** Probe JAXB DTO for XML error redaction and StAX depth limit testing. */
    @XmlRootElement(name = "probeXml")
    public static final class ProbeXmlDto {
        private String field;

        public String getField() {
            return field;
        }

        public void setField(String field) {
            this.field = field;
        }
    }

    /** Probe JAX-RS resource exercising JSON, XML, form-encoded, and GET-only routes. */
    @Path("/probe")
    public static final class ProbeResource {

        @GET
        @Path("/read")
        @Produces(MediaType.APPLICATION_JSON)
        public String readOnly() {
            RESOURCE_CALLS.incrementAndGet();
            return "{\"ok\":true}";
        }

        @POST
        @Path("/json")
        @Consumes(MediaType.APPLICATION_JSON)
        @Produces(MediaType.APPLICATION_JSON)
        public String postJson(ProbeJsonDto dto) {
            RESOURCE_CALLS.incrementAndGet();
            return "{\"received\":\"" + (dto == null ? "" : dto.getValue()) + "\"}";
        }

        @POST
        @Path("/xml")
        @Consumes(MediaType.APPLICATION_XML)
        @Produces(MediaType.APPLICATION_JSON)
        public String postXml(ProbeXmlDto dto) {
            RESOURCE_CALLS.incrementAndGet();
            return "{\"received\":\"" + (dto == null ? "" : dto.getField()) + "\"}";
        }

        @POST
        @Path("/form")
        @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
        @Produces(MediaType.APPLICATION_JSON)
        public String postForm(@FormParam("jobId") String jobId) {
            RESOURCE_CALLS.incrementAndGet();
            return "{\"jobId\":\"" + jobId + "\"}";
        }
    }

    @BeforeAll
    static void startServer() {
        bus = BusFactory.newInstance().createBus();
        bus.setProperty(StaxUtils.MAX_ELEMENT_DEPTH, "15");
        JAXRSServerFactoryBean factory = new JAXRSServerFactoryBean();
        factory.setBus(bus);
        factory.setAddress(BASE_ADDRESS);
        factory.setServiceBean(new ProbeResource());
        factory.setInInterceptors(List.of(new ServletRequestInjector(), new AuthenticationInInterceptor()));
        JacksonJsonProvider jsonProvider = new JacksonJsonProvider();
        jsonProvider.setMapper(new ObjectMapper());
        factory.setProviders(List.of(
                new CompatibilityJaxbProvider(),
                jsonProvider,
                new RestCsrfRequestFilter(),
                new SecurityExceptionMapper(),
                new AccessDeniedExceptionMapper(),
                new GeneralExceptionMapper()));
        server = factory.create();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.destroy();
        }
        if (bus != null) {
            bus.shutdown(true);
        }
    }

    @BeforeEach
    void resetCounters() {
        JSON_CREATOR_CALLS.set(0);
        RESOURCE_CALLS.set(0);
        CURRENT_REQUEST.set(null);
    }

    private static WebClient client() {
        JAXRSClientFactoryBean factory = new JAXRSClientFactoryBean();
        factory.setBus(bus);
        factory.setAddress(BASE_ADDRESS);
        return factory.createWebClient();
    }

    private static MockHttpServletRequest anonymousRequest(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos/ws/rs" + path);
        request.setScheme("https");
        request.setServerName("emr.clinic.example");
        request.setServerPort(443);
        request.setRemoteAddr("198.51.100.42");
        return request;
    }

    private static MockHttpServletRequest authenticatedRequest(String method, String path) {
        MockHttpServletRequest request = anonymousRequest(method, path);
        MockHttpSession session = new MockHttpSession();
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(session, info);
        request.setSession(session);
        return request;
    }

    @Test
    @DisplayName("should refuse unauthenticated POST with malformed JSON with 401 before Jackson runs")
    void shouldReturn401BeforeUnmarshalling_whenUnauthenticatedPostsMalformedJson() {
        CURRENT_REQUEST.set(anonymousRequest("POST", "/probe/json"));
        WebClient client = client();
        try (Response response = client.path("/probe/json")
                .type(MediaType.APPLICATION_JSON)
                .post("{not-valid-json")) {
            assertThat(response.getStatus()).isEqualTo(401);
        } finally {
            client.close();
        }
        assertThat(JSON_CREATOR_CALLS.get()).isZero();
        assertThat(RESOURCE_CALLS.get()).isZero();
    }

    @Test
    @DisplayName("should refuse unauthenticated POST with valid JSON before @JsonCreator executes")
    void shouldReturn401BeforeJsonCreator_whenUnauthenticatedPostsValidJson() {
        CURRENT_REQUEST.set(anonymousRequest("POST", "/probe/json"));
        WebClient client = client();
        try (Response response = client.path("/probe/json")
                .type(MediaType.APPLICATION_JSON)
                .post("{\"value\":\"probe\"}")) {
            assertThat(response.getStatus()).isEqualTo(401);
        } finally {
            client.close();
        }
        assertThat(JSON_CREATOR_CALLS.get()).isZero();
        assertThat(RESOURCE_CALLS.get()).isZero();
    }

    @Test
    @DisplayName("should refuse unauthenticated nonexistent route, wrong method, OPTIONS, and unsupported content type with uniform 401")
    void shouldReturnUniform401_forUnauthenticatedProbes() {
        WebClient client = client();
        try {
            CURRENT_REQUEST.set(anonymousRequest("GET", "/nonexistent"));
            try (Response r = client.replacePath("/nonexistent").get()) {
                assertThat(r.getStatus()).isEqualTo(401);
            }

            CURRENT_REQUEST.set(anonymousRequest("DELETE", "/probe/read"));
            try (Response r = client.replacePath("/probe/read").delete()) {
                assertThat(r.getStatus()).isEqualTo(401);
            }

            CURRENT_REQUEST.set(anonymousRequest("OPTIONS", "/probe/read"));
            try (Response r = client.replacePath("/probe/read").options()) {
                assertThat(r.getStatus()).isEqualTo(401);
            }

            CURRENT_REQUEST.set(anonymousRequest("POST", "/probe/json"));
            try (Response r = client.replacePath("/probe/json").type(MediaType.TEXT_PLAIN).post("plain")) {
                assertThat(r.getStatus()).isEqualTo(401);
            }
        } finally {
            client.close();
        }
        assertThat(RESOURCE_CALLS.get()).isZero();
    }

    @Test
    @DisplayName("should refuse authenticated cross-site JSON POST and headerless form POST with 403 CSRF_FORBIDDEN")
    void shouldReturn403_whenSessionWriteViolatesCsrfPolicy() {
        // Cross-site JSON POST (sibling subdomain: Sec-Fetch-Site: same-site)
        WebClient crossSiteClient = client();
        try {
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/json"));
            try (Response r = crossSiteClient.replacePath("/probe/json")
                    .type(MediaType.APPLICATION_JSON)
                    .header("Sec-Fetch-Site", "same-site")
                    .header("Origin", "https://sibling.clinic.example")
                    .post("{\"value\":\"csrf\"}")) {
                assertThat(r.getStatus()).isEqualTo(403);
                assertThat(r.readEntity(String.class)).contains("\"code\":\"CSRF_FORBIDDEN\"");
            }
        } finally {
            crossSiteClient.close();
        }

        // Form-encoded POST without X-Requested-With or CSRF-TOKEN (fresh client with no inherited headers)
        WebClient formClient = client();
        try {
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/form"));
            try (Response r = formClient.replacePath("/probe/form")
                    .type(MediaType.APPLICATION_FORM_URLENCODED)
                    .post(Entity.form(new Form("jobId", "7")))) {
                assertThat(r.getStatus()).isEqualTo(403);
                assertThat(r.readEntity(String.class)).contains("\"code\":\"CSRF_FORBIDDEN\"");
            }
        } finally {
            formClient.close();
        }
        assertThat(JSON_CREATOR_CALLS.get()).isZero();
        assertThat(RESOURCE_CALLS.get()).isZero();
    }

    @Test
    @DisplayName("should admit authenticated same-origin AJAX form POST and JSON POST")
    void shouldReturn200_whenAuthenticatedSessionWriteIsCsrfValid() {
        WebClient formClient = client();
        try {
            MockHttpServletRequest formReq = authenticatedRequest("POST", "/probe/form");
            formReq.addHeader("X-Requested-With", "XMLHttpRequest");
            CURRENT_REQUEST.set(formReq);
            try (Response r = formClient.replacePath("/probe/form")
                    .type(MediaType.APPLICATION_FORM_URLENCODED)
                    .header("Origin", "https://emr.clinic.example")
                    .header("Sec-Fetch-Site", "same-origin")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .post(Entity.form(new Form("jobId", "42")))) {
                assertThat(r.getStatus()).isEqualTo(200);
                assertThat(r.readEntity(String.class)).contains("\"jobId\":\"42\"");
            }
        } finally {
            formClient.close();
        }

        WebClient jsonClient = client();
        try {
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/json"));
            try (Response r = jsonClient.replacePath("/probe/json")
                    .type(MediaType.APPLICATION_JSON)
                    .header("Origin", "https://emr.clinic.example")
                    .header("Sec-Fetch-Site", "same-origin")
                    .post("{\"value\":\"ok\"}")) {
                assertThat(r.getStatus()).isEqualTo(200);
                assertThat(r.readEntity(String.class)).contains("\"received\":\"ok\"");
            }
        } finally {
            jsonClient.close();
        }
        assertThat(JSON_CREATOR_CALLS.get()).isEqualTo(1);
        assertThat(RESOURCE_CALLS.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("should redact JAXB/Woodstox diagnostics on malformed XML while preserving 413 for StAX depth limits")
    void shouldReturnSafeJsonError_forMalformedAndOverlyNestedXml() {
        WebClient client = client();
        try {
            // Unexpected root element -> 400 safe JSON without schema/JAXB leakage
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/xml"));
            try (Response r = client.replacePath("/probe/xml")
                    .type(MediaType.APPLICATION_XML)
                    .header("Origin", "https://emr.clinic.example")
                    .header("Sec-Fetch-Site", "same-origin")
                    .post("<wrongRoot><field>x</field></wrongRoot>")) {
                assertThat(r.getStatus()).isEqualTo(400);
                String body = r.readEntity(String.class);
                assertThat(body)
                        .contains("\"code\":\"VALIDATION_ERROR\"")
                        .doesNotContain("JAXBException")
                        .doesNotContain("Expected elements")
                        .doesNotContain("probeXml")
                        .doesNotContain("com.ctc.wstx")
                        .doesNotContain("jakarta.xml.bind");
            }

            // Broken XML syntax -> 400 safe JSON without Woodstox diagnostics
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/xml"));
            try (Response r = client.replacePath("/probe/xml")
                    .type(MediaType.APPLICATION_XML)
                    .header("Origin", "https://emr.clinic.example")
                    .header("Sec-Fetch-Site", "same-origin")
                    .post("<probeXml><unclosed>")) {
                assertThat(r.getStatus()).isEqualTo(400);
                String body = r.readEntity(String.class);
                assertThat(body)
                        .contains("\"code\":\"VALIDATION_ERROR\"")
                        .doesNotContain("Wstx")
                        .doesNotContain("XMLStreamException")
                        .doesNotContain("JAXBException");
            }

            // Deeply nested XML exceeding configured StAX depth (15) -> 413 PAYLOAD_TOO_LARGE
            String deepXml = "<probeXml>" + "<a>".repeat(20) + "</a>".repeat(20) + "</probeXml>";
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/xml"));
            try (Response r = client.replacePath("/probe/xml")
                    .type(MediaType.APPLICATION_XML)
                    .header("Origin", "https://emr.clinic.example")
                    .header("Sec-Fetch-Site", "same-origin")
                    .post(deepXml)) {
                assertThat(r.getStatus()).isEqualTo(413);
                String body = r.readEntity(String.class);
                assertThat(body)
                        .contains("\"code\":\"PAYLOAD_TOO_LARGE\"")
                        .doesNotContain("DepthExceededStaxException")
                        .doesNotContain("org.apache.cxf");
            }
        } finally {
            client.close();
        }
    }
}
