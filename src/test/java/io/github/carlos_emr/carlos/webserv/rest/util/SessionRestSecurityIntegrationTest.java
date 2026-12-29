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
package io.github.carlos_emr.carlos.webserv.rest.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.xml.bind.annotation.XmlRootElement;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.catalina.valves.RemoteIpValve;
import io.github.carlos_emr.carlos.webserv.rest.RestApplication;
import io.github.carlos_emr.carlos.webserv.rest.RestServlet;
import io.github.carlos_emr.carlos.test.base.RestTestClient;
import io.github.carlos_emr.carlos.test.base.RestTestEntity;
import io.github.carlos_emr.carlos.test.base.RestTestForm;
import io.github.carlos_emr.carlos.test.base.RestTestResponse;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.xml.CompatibilityJaxbProvider;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.AccessDeniedExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.GeneralExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper;

/**
 * End-to-end Spring WebMVC REST servlet integration tests verifying the full {@code /ws/rs}
 * security pipeline:
 * <ul>
 *   <li>{@link AuthenticationInInterceptor} blocks unauthenticated requests
 *       before route dispatch, {@code OPTIONS}, media-type negotiation, or JSON/XML unmarshalling.</li>
 *   <li>{@link RestCsrfRequestFilter} blocks cross-origin and unverified simple/form-encoded
 *       session REST mutations while allowing verified same-origin AJAX and JSON writes.</li>
 *   <li>{@link CompatibilityJaxbProvider} and {@link GeneralExceptionMapper} return safe structured
 *       JSON error bodies for malformed XML (400) and StAX-limit violations (413) without exposing
 *       JAXB/StAX diagnostics.</li>
 * </ul>
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("security")
@Tag("rest")
@DisplayName("Session REST (/ws/rs) security pipeline integration")
class SessionRestSecurityIntegrationTest extends CarlosUnitTestBase {

    private static final String BASE_ADDRESS = "http://localhost/session-rest-security-it";
    private static final AtomicReference<HttpServletRequest> CURRENT_REQUEST = new AtomicReference<>();
    private static final AtomicInteger JSON_CREATOR_CALLS = new AtomicInteger();
    private static final AtomicInteger RESOURCE_CALLS = new AtomicInteger();

    private static RestServlet server;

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

    /** Probe REST resource exercising JSON, XML, form-encoded, and GET-only routes. */
    @RequestMapping("/probe")
    public static final class ProbeResource {

        @GetMapping(value = "/read", produces = MediaType.APPLICATION_JSON_VALUE)
        public String readOnly() {
            RESOURCE_CALLS.incrementAndGet();
            return "{\"ok\":true}";
        }

        @PostMapping(value = "/json",
                consumes = MediaType.APPLICATION_JSON_VALUE,
                produces = MediaType.APPLICATION_JSON_VALUE)
        public String postJson(@RequestBody ProbeJsonDto dto) {
            RESOURCE_CALLS.incrementAndGet();
            return "{\"received\":\"" + (dto == null ? "" : dto.getValue()) + "\"}";
        }

        @PostMapping(value = "/xml",
                consumes = MediaType.APPLICATION_XML_VALUE,
                produces = MediaType.APPLICATION_JSON_VALUE)
        public String postXml(@RequestBody ProbeXmlDto dto) {
            RESOURCE_CALLS.incrementAndGet();
            return "{\"received\":\"" + (dto == null ? "" : dto.getField()) + "\"}";
        }

        @PostMapping(value = "/form",
                consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
                produces = MediaType.APPLICATION_JSON_VALUE)
        public String postForm(@RequestParam(value = "jobId", required = false) String jobId) {
            RESOURCE_CALLS.incrementAndGet();
            return "{\"jobId\":\"" + jobId + "\"}";
        }

        /** Same entity binding as OscarJobService's job and schedule forms. */
        @PostMapping(value = "/form-map",
                consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
                produces = MediaType.APPLICATION_JSON_VALUE)
        public MultiValueMap<String, String> postFormMap(
                @RequestBody(required = false) MultiValueMap<String, String> fields) {
            return fields;
        }
    }

    @BeforeAll
    static void startServer() throws Exception {
        MappingJackson2HttpMessageConverter jsonProvider =
                new MappingJackson2HttpMessageConverter(new ObjectMapper());
        server = new RestServlet(new RestApplication(List.of(new ProbeResource()), List.of(
                new CompatibilityJaxbProvider(),
                jsonProvider,
                new RestCsrfRequestFilter(),
                new SessionFormMapReader(),
                new SecurityExceptionMapper(),
                new AccessDeniedExceptionMapper(),
                new GeneralExceptionMapper()), List.of(new AuthenticationInInterceptor())));
        server.init(new MockServletConfig());
    }

    @AfterAll
    static void stopServer() {
        if (server != null) server.destroy();
    }

    @BeforeEach
    void resetCounters() {
        JSON_CREATOR_CALLS.set(0);
        RESOURCE_CALLS.set(0);
        CURRENT_REQUEST.set(null);
    }

    private static RestTestClient client() {
        return RestTestClient.local(BASE_ADDRESS, server, CURRENT_REQUEST::get, List.of());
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
        RestTestClient client = client();
        try (RestTestResponse response = client.path("/probe/json")
                .type(MediaType.APPLICATION_JSON_VALUE)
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
        RestTestClient client = client();
        try (RestTestResponse response = client.path("/probe/json")
                .type(MediaType.APPLICATION_JSON_VALUE)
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
        RestTestClient client = client();
        try {
            CURRENT_REQUEST.set(anonymousRequest("GET", "/nonexistent"));
            try (RestTestResponse r = client.replacePath("/nonexistent").get()) {
                assertThat(r.getStatus()).isEqualTo(401);
            }

            CURRENT_REQUEST.set(anonymousRequest("DELETE", "/probe/read"));
            try (RestTestResponse r = client.replacePath("/probe/read").delete()) {
                assertThat(r.getStatus()).isEqualTo(401);
            }

            CURRENT_REQUEST.set(anonymousRequest("OPTIONS", "/probe/read"));
            try (RestTestResponse r = client.replacePath("/probe/read").options()) {
                assertThat(r.getStatus()).isEqualTo(401);
            }

            CURRENT_REQUEST.set(anonymousRequest("POST", "/probe/json"));
            try (RestTestResponse r = client.replacePath("/probe/json").type(MediaType.TEXT_PLAIN_VALUE).post("plain")) {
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
        RestTestClient crossSiteClient = client();
        try {
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/json"));
            try (RestTestResponse r = crossSiteClient.replacePath("/probe/json")
                    .type(MediaType.APPLICATION_JSON_VALUE)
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
        RestTestClient formClient = client();
        try {
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/form"));
            try (RestTestResponse r = formClient.replacePath("/probe/form")
                    .type(MediaType.APPLICATION_FORM_URLENCODED_VALUE)
                    .post(RestTestEntity.form(new RestTestForm("jobId", "7")))) {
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
        RestTestClient formClient = client();
        try {
            MockHttpServletRequest formReq = authenticatedRequest("POST", "/probe/form");
            formReq.addHeader("X-Requested-With", "XMLHttpRequest");
            CURRENT_REQUEST.set(formReq);
            try (RestTestResponse r = formClient.replacePath("/probe/form")
                    .type(MediaType.APPLICATION_FORM_URLENCODED_VALUE)
                    .header("Origin", "https://emr.clinic.example")
                    .header("Sec-Fetch-Site", "same-origin")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .post(RestTestEntity.form(new RestTestForm("jobId", "42")))) {
                assertThat(r.getStatus()).isEqualTo(200);
                assertThat(r.readEntity(String.class)).contains("\"jobId\":\"42\"");
            }
        } finally {
            formClient.close();
        }

        RestTestClient jsonClient = client();
        try {
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/json"));
            try (RestTestResponse r = jsonClient.replacePath("/probe/json")
                    .type(MediaType.APPLICATION_JSON_VALUE)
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

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepRepeatedJobFormFields_withAndWithoutPriorServletParsing(boolean parsed) throws Exception {
        var request = authenticatedRequest("POST", "/probe/form-map");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/rs");
        request.setPathInfo("/probe/form-map");
        request.addHeader("X-Requested-With", "XMLHttpRequest");
        request.setQueryString("minute=59");
        request.setParameter("minute", "59");
        request.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        request.setContent("minute=15&minute=45&job.name=A%2BB+report".getBytes(StandardCharsets.UTF_8));
        if (parsed) {
            // A configured token manager makes LoginFilter read parameters, consuming Tomcat's form stream.
            request.getInputStream().readAllBytes();
            request.addParameter("minute", "15", "45");
            request.setParameter("job.name", "A+B report");
        }
        var response = new MockHttpServletResponse();
        server.service(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        var mapper = new ObjectMapper();
        assertThat(mapper.readTree(response.getContentAsByteArray()))
                .isEqualTo(mapper.readTree("{\"minute\":[\"15\",\"45\"],\"job.name\":[\"A+B report\"]}"));
    }

    @Test
    @DisplayName("should redact JAXB/StAX diagnostics on malformed XML while preserving 413 for StAX depth limits")
    void shouldReturnSafeJsonError_forMalformedAndOverlyNestedXml() {
        RestTestClient client = client();
        try {
            // Unexpected root element -> 400 safe JSON without schema/JAXB leakage
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/xml"));
            try (RestTestResponse r = client.replacePath("/probe/xml")
                    .type(MediaType.APPLICATION_XML_VALUE)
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
                        .doesNotContain("com.ctc.wstx", "com.fasterxml.aalto")
                        .doesNotContain("jakarta.xml.bind");
            }

            // Broken XML syntax -> 400 safe JSON without StAX diagnostics
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/xml"));
            try (RestTestResponse r = client.replacePath("/probe/xml")
                    .type(MediaType.APPLICATION_XML_VALUE)
                    .header("Origin", "https://emr.clinic.example")
                    .header("Sec-Fetch-Site", "same-origin")
                    .post("<probeXml><unclosed>")) {
                assertThat(r.getStatus()).isEqualTo(400);
                String body = r.readEntity(String.class);
                assertThat(body)
                        .contains("\"code\":\"VALIDATION_ERROR\"")
                        .doesNotContain("Wstx", "com.fasterxml.aalto", "ParseError at [row,col]")
                        .doesNotContain("XMLStreamException")
                        .doesNotContain("JAXBException");
            }

            // Deeply nested XML exceeding configured StAX depth (100) -> 413 PAYLOAD_TOO_LARGE
            String deepXml = "<probeXml>" + "<a>".repeat(101) + "</a>".repeat(101) + "</probeXml>";
            CURRENT_REQUEST.set(authenticatedRequest("POST", "/probe/xml"));
            try (RestTestResponse r = client.replacePath("/probe/xml")
                    .type(MediaType.APPLICATION_XML_VALUE)
                    .header("Origin", "https://emr.clinic.example")
                    .header("Sec-Fetch-Site", "same-origin")
                    .post(deepXml)) {
                assertThat(r.getStatus()).isEqualTo(413);
                String body = r.readEntity(String.class);
                assertThat(body)
                        .contains("\"code\":\"PAYLOAD_TOO_LARGE\"")
                        .doesNotContain("DepthExceededStaxException", "XmlLimitException", "JAXP0001")
                        .doesNotContain("org.apache.cxf");
            }
        } finally {
            client.close();
        }
    }

    @Test
    @DisplayName("should carry non-default HTTPS port through packaged RemoteIpValve for same-origin REST writes")
    void shouldAllowSameOriginWrite_whenPackagedRemoteIpValveCarriesNonDefaultHttpsPort(
            @TempDir java.nio.file.Path tempDir) throws Exception {
        RemoteIpValve valve = loadPackagedRemoteIpValve();
        assertThat(valve.getPortHeader()).isEqualTo("X-Forwarded-Port");

        AtomicReference<String> seenOrigin = new AtomicReference<>();
        Tomcat tomcat = new Tomcat();
        tomcat.setBaseDir(tempDir.resolve("tomcat").toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        tomcat.getHost().setAutoDeploy(false);
        tomcat.getHost().getPipeline().addValve(valve);

        java.nio.file.Path docBase = Files.createDirectories(tempDir.resolve("webapp"));
        Context ctx = tomcat.addContext("/carlos", docBase.toString());
        Tomcat.addServlet(ctx, "restProbe", new HttpServlet() {
            @Override
            protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws java.io.IOException {
                seenOrigin.set(req.getScheme() + "://" + req.getServerName() + ":" + req.getServerPort());
                HttpSession session = req.getSession(true);
                Provider provider = new Provider();
                provider.setProviderNo("999998");
                LoggedInInfo info = new LoggedInInfo();
                info.setLoggedInProvider(provider);
                LoggedInInfo.setLoggedInInfoIntoSession(session, info);

                CURRENT_REQUEST.set(req);
                RestTestClient restClient = client();
                try (RestTestResponse restResponse = restClient.replacePath("/probe/json")
                        .type(MediaType.APPLICATION_JSON_VALUE)
                        .header("Origin", req.getHeader("Origin"))
                        .header("Sec-Fetch-Site", req.getHeader("Sec-Fetch-Site"))
                        .post("{\"value\":\"proxied-8443\"}")) {
                    resp.setStatus(restResponse.getStatus());
                    resp.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    resp.getWriter().write(restResponse.readEntity(String.class));
                } finally {
                    CURRENT_REQUEST.set(null);
                    restClient.close();
                }
            }
        });
        ctx.addServletMappingDecoded("/ws/rs/probe/json", "restProbe");

        tomcat.start();
        try {
            int port = tomcat.getConnector().getLocalPort();

            // nginx sends Host without port and X-Forwarded-Port $server_port (8443).
            String allowedResponse = sendRawLoopbackPost(
                    port, "clinic.example", "https", "8443", "https://clinic.example:8443");
            assertThat(allowedResponse)
                    .startsWith("HTTP/1.1 200")
                    .contains("\"received\":\"proxied-8443\"");
            assertThat(seenOrigin.get()).isEqualTo("https://clinic.example:8443");
            assertThat(RESOURCE_CALLS.get()).isEqualTo(1);

            // Strict same-origin check still refuses an Origin on default port 443 when public port is 8443.
            String wrongPortResponse = sendRawLoopbackPost(
                    port, "clinic.example", "https", "8443", "https://clinic.example");
            assertThat(wrongPortResponse)
                    .startsWith("HTTP/1.1 403")
                    .contains("\"code\":\"CSRF_FORBIDDEN\"");
            assertThat(seenOrigin.get()).isEqualTo("https://clinic.example:8443");
            assertThat(RESOURCE_CALLS.get()).isEqualTo(1);
        } finally {
            try {
                tomcat.stop();
            } finally {
                tomcat.destroy();
            }
        }
    }

    private static RemoteIpValve loadPackagedRemoteIpValve() throws Exception {
        java.nio.file.Path serverXml = java.nio.file.Path.of("debian", "assets", "tomcat", "server.xml");
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document doc = factory.newDocumentBuilder().parse(serverXml.toFile());
        NodeList valves = doc.getElementsByTagName("Valve");
        for (int i = 0; i < valves.getLength(); i++) {
            Element el = (Element) valves.item(i);
            if ("org.apache.catalina.valves.RemoteIpValve".equals(el.getAttribute("className"))) {
                RemoteIpValve valve = new RemoteIpValve();
                valve.setRemoteIpHeader(el.getAttribute("remoteIpHeader"));
                valve.setProtocolHeader(el.getAttribute("protocolHeader"));
                valve.setProtocolHeaderHttpsValue(el.getAttribute("protocolHeaderHttpsValue"));
                if (el.hasAttribute("portHeader")) {
                    valve.setPortHeader(el.getAttribute("portHeader"));
                }
                valve.setInternalProxies(el.getAttribute("internalProxies"));
                return valve;
            }
        }
        throw new IllegalStateException("Packaged server.xml does not declare RemoteIpValve");
    }

    private static String sendRawLoopbackPost(int localPort, String host, String forwardedProto,
                                              String forwardedPort, String origin) throws Exception {
        String body = "{\"value\":\"proxied-8443\"}";
        byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);
        String rawRequest = "POST /carlos/ws/rs/probe/json HTTP/1.1\r\n"
                + "Host: " + host + "\r\n"
                + "X-Forwarded-For: 198.51.100.42\r\n"
                + "X-Forwarded-Proto: " + forwardedProto + "\r\n"
                + "X-Forwarded-Port: " + forwardedPort + "\r\n"
                + "Origin: " + origin + "\r\n"
                + "Sec-Fetch-Site: same-origin\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + bodyBytes.length + "\r\n"
                + "Connection: close\r\n\r\n"
                + body;
        try (Socket socket = new Socket("127.0.0.1", localPort)) {
            socket.setSoTimeout(10_000);
            OutputStream out = socket.getOutputStream();
            out.write(rawRequest.getBytes(StandardCharsets.UTF_8));
            out.flush();
            try (BufferedReader in = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder response = new StringBuilder();
                String line;
                while ((line = in.readLine()) != null) {
                    response.append(line).append('\n');
                }
                return response.toString();
            }
        }
    }
}
