/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.test.base;

import java.sql.Date;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.AbstractServiceImpl;
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** Exercises the harness itself, including failures that must not become false passes. */
class CarlosRestTestBaseTest extends CarlosRestTestBase {
    @Mock private ProbeDependency dependency;
    private final String identity = UUID.randomUUID().toString();

    @Override protected Object getServiceBean() {
        registerMock(ProbeDependency.class, dependency);
        return new ProbeService(identity);
    }

    @Test
    void shouldInvokeStaticMockOnCallerThread_throughSpringMvc() {
        Thread caller = Thread.currentThread();
        when(dependency.value()).thenAnswer(invocation -> {
            assertThat(Thread.currentThread()).isSameAs(caller);
            return "wire-marker";
        });
        try (RestTestResponse response = request().path("/probe/dependency").get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.readEntity(String.class)).contains("wire-marker");
        }
    }

    @Test
    void shouldInjectAuthenticatedRequest_throughSpringMvc() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        try (RestTestResponse response = request().path("/probe/auth").get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.readEntity(String.class)).contains("999998");
        }
    }

    @Test
    void shouldRoundTripJson_withProductionDateAndAnnotationRules() throws Exception {
        Payload payload = new Payload();
        payload.label = "synthetic-label";
        payload.date = new java.util.Date(Date.valueOf("2000-01-02").getTime());
        try (RestTestResponse response = request().path("/probe/echo").post(payload)) {
            assertThat(response.getStatus()).isEqualTo(200);
            JsonNode json = createTestObjectMapper().readTree(response.readEntity(String.class));
            assertThat(json.path("displayName").asText()).isEqualTo("synthetic-label");
            assertThat(json.path("date").asText()).isEqualTo("2000-01-02");
            assertThat(json.has("display_name")).isFalse();
        }
    }

    @Test
    void shouldRoundTripXml_withJaxbProvider() {
        Payload payload = new Payload();
        payload.label = "xml-marker";
        try (RestTestResponse response = request().path("/probe/echo")
                .type(MediaType.APPLICATION_XML_VALUE)
                .replaceHeader("Accept", MediaType.APPLICATION_XML_VALUE)
                .post(payload)) {
            assertThat(response.getStatus()).isEqualTo(200);
            String xml = response.readEntity(String.class);
            assertThat(xml).contains("<display_name>xml-marker</display_name>");
        }
    }

    @Test
    void shouldPreserveFailures_forRoutingAndApplicationErrors() {
        try (RestTestResponse missing = request().path("/absent").get();
             RestTestResponse method = request().path("/probe/echo").get();
             RestTestResponse rejected = request().path("/probe/rejected").get()) {
            assertThat(missing.getStatus()).isEqualTo(404);
            assertThat(method.getStatus()).isEqualTo(405);
            assertThat(rejected.getStatus()).isEqualTo(400);
        }
    }

    @Test
    void shouldKeepTwoInstancesIsolated_andReleaseOnlyTheirOwnResources() throws Exception {
        CarlosRestTestBaseTest other = new CarlosRestTestBaseTest();
        try {
            other.setUpRestEndpoint();
            assertThat(other.getServiceAddress()).isNotEqualTo(getServiceAddress());
            try (RestTestResponse first = request().path("/probe/instance").get();
                 RestTestResponse second = other.request().path("/probe/instance").get()) {
                assertThat(first.readEntity(String.class)).contains(identity);
                assertThat(second.readEntity(String.class)).contains(other.identity);
            }
        } finally {
            other.tearDownRestEndpoint();
        }
        // The other servlet is gone. This servlet and a fresh request still work.
        try (RestTestResponse response = request().path("/probe/instance").get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.readEntity(String.class)).contains(identity);
        }
    }

    public interface ProbeDependency { String value(); }

    @XmlRootElement(name = "payload")
    public static class Payload {
        @XmlElement(name = "display_name") @JsonProperty("displayName") public String label;
        public java.util.Date date;
    }

    @RequestMapping(value = "/probe", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    public static class ProbeService extends AbstractServiceImpl {
        private final String identity;
        public ProbeService(String identity) { this.identity = identity; }
        @GetMapping("/dependency") public String dependency() { return SpringUtils.getBean(ProbeDependency.class).value(); }
        @GetMapping("/auth") public String auth() { return getLoggedInInfo().getLoggedInProviderNo(); }
        @GetMapping("/instance") public String instance() { return identity; }
        @GetMapping("/rejected") public String rejected() { throw new RestBadRequestException("rejected fixture"); }
        @PostMapping(value = "/echo", consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
        public Payload echo(@RequestBody Payload payload) { return payload; }
    }
}
