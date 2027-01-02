/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.core.exc.StreamReadException;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.rest.util.RestExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestResponseFilter;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

/** Dispatch contracts for REST surfaces with different sets of providers. */
@Tag("unit")
@Tag("rest")
class RestSurfaceDispatchUnitTest {
    private RestServlet servlet;

    private void start(Object... providers) throws ServletException {
        servlet = new RestServlet(new RestApplication(List.of(new Resource()), List.of(providers), List.of()));
        servlet.init(new MockServletConfig());
    }

    @AfterEach
    void close() {
        if (servlet != null) {
            servlet.destroy();
        }
    }

    @Test
    void shouldRefuseWrappedMalformedParametersWithoutEchoingThem() throws Exception {
        RestRequestFilter before = (request, response) -> {
            throw new IllegalStateException(new org.apache.tomcat.util.http.InvalidParameterException("FAKE%ZZ"));
        };
        start(before);
        try (var log = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            var response = dispatch("GET", "/metadata", null, null);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("invalid_request").doesNotContain("FAKE");
        }
    }

    @Test
    void shouldHandleInvalidParametersBeforeSpringCatchAllMapper() throws Exception {
        start(new JsonErrorMapper());
        try (var log = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            var response = dispatch("GET", "/bad-query", null, null);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("invalid_request").doesNotContain("FAKE");
            log.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogSynchronous(
                    org.mockito.ArgumentMatchers.any(io.github.carlos_emr.carlos.commn.model.OscarLog.class)));
        }
    }

    @Test
    void shouldRejectAnEmptyResourceRegistryAtStartup() {
        assertThatThrownBy(() -> new RestApplication(List.of(), List.of(), List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Missing REST resources");
    }

    @Test
    void shouldKeepOnlyPositiveMediaTypesInSourceOrder_whenMethodInheritsClassDefaults() throws Exception {
        var method = ReportDefaults.class.getMethod("report");
        assertThat(RestApplication.declaredProducesFor(method, ReportDefaults.class))
                .containsExactly(MediaType.APPLICATION_XML, MediaType.APPLICATION_JSON);
        assertThat(RestApplication.declaredProducesFor(method, null)).isEmpty();
    }

    @Test
    void shouldUseOnlyTheEntityHandler_whenAResourceReturnsResponseEntity() throws Exception {
        var resource = new Resource();
        var returnType = new MethodParameter(Resource.class.getMethod("importJson"), -1);
        var application = new RestApplication(List.of(resource), List.of(), List.of());
        try (var context = application.createSurface().context()) {
            var adapter = context.getBean(RequestMappingHandlerAdapter.class);
            // The generic body writer must never serialize the status and headers as a response body.
            assertThat(adapter.getReturnValueHandlers())
                    .filteredOn(handler -> handler.supportsReturnType(returnType))
                    .hasSize(1);
        }
    }

    @Test
    void shouldKeepHandlerHeadersAndRunFiltersOnce_whenGetReturnsHttpHeaders() throws Exception {
        RestRequestFilter before = (request, response) -> {
            request.setAttribute("trace", "accepted");
            return request;
        };
        RestResponseFilter after = (request, response) ->
                response.addHeader("X-Trace", (String) request.getAttribute("trace"));
        start(before, after);

        MockHttpServletResponse response = dispatch("GET", "/metadata", null, null);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader(HttpHeaders.ETAG)).isEqualTo("\"revision-2\"");
        assertThat(response.getHeaders("X-Trace")).containsExactly("accepted");
        assertThat(response.getHeader(HttpHeaders.ALLOW)).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldPreserveExplicitOrCommittedStatus_whenHandlerReturnsVoid() throws Exception {
        start();
        assertThat(dispatch("POST", "/queued", null, null).getStatus()).isEqualTo(202);
        MockHttpServletResponse written = dispatch("GET", "/committed", null, null);
        assertThat(written.getStatus()).isEqualTo(200);
        assertThat(written.getContentAsString()).isEqualTo("complete");
    }

    @Test
    void shouldDefaultOnlyEmptyFormBodiesToEmptyMaps_withoutSessionReader() throws Exception {
        start(new MappingJackson2HttpMessageConverter());
        MockHttpServletResponse form = dispatch("POST", "/fields", null, MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        assertThat(form.getStatus()).isEqualTo(200);
        assertThat(form.getContentAsString()).isEqualTo("empty");
        assertThat(dispatch("POST", "/fields", null, null).getContentAsString()).isEqualTo("empty");
        assertThat(dispatch("POST", "/fields", null, MediaType.APPLICATION_JSON_VALUE).getContentAsString())
                .isEqualTo("none");
    }

    @Test
    void shouldBoundAndReplayForms_whenLengthIsUnknown() throws Exception {
        start(new MappingJackson2HttpMessageConverter());
        for (String body : List.of("name=value", "key=" + "a".repeat(65536), "name=value&".repeat(257))) {
            var request = new MockHttpServletRequest("POST", "/ws/rs/fields") {
                @Override public long getContentLengthLong() { return -1; }
                @Override public int getContentLength() { return -1; }
            };
            request.setServletPath("/ws/rs");
            request.setPathInfo("/fields");
            request.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
            request.setContent(body.getBytes(StandardCharsets.UTF_8));
            var response = dispatch(request);
            if (body.equals("name=value")) {
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getContentAsString()).isEqualTo("present");
            } else {
                assertThat(response.getStatus()).isEqualTo(413);
            }
        }
    }

    @Test
    void shouldRespectReaderRefusalsBeforeMappingMalformedJson() throws Exception {
        start(new MappingJackson2HttpMessageConverter(), new JsonBodyLimit(), new JsonErrorMapper());
        MockHttpServletRequest oversized = request("POST", "/data");
        oversized.setContentType(MediaType.APPLICATION_JSON_VALUE);
        oversized.setContent("{\"field\":\"too long\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse refused = dispatch(oversized);
        assertThat(refused.getStatus()).isEqualTo(413);
        assertThat(refused.getContentAsByteArray()).isEmpty();

        MockHttpServletRequest malformed = request("POST", "/data");
        malformed.setContentType(MediaType.APPLICATION_JSON_VALUE);
        malformed.setContent("{bad".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse mapped = dispatch(malformed);
        assertThat(mapped.getStatus()).isEqualTo(400);
        assertThat(mapped.getContentAsString()).isEqualTo("invalid JSON");
    }

    @Test
    void shouldPreferTheRequestedRepresentation_whenTwoMethodsShareOnePath() throws Exception {
        start();
        MockHttpServletResponse xml = dispatch("GET", "/report", "application/json;q=.1, application/xml", null);
        assertThat(xml.getContentType()).isEqualTo(MediaType.APPLICATION_XML_VALUE);
        assertThat(xml.getContentAsString()).isEqualTo("<report/>");
        assertThat(dispatch("GET", "/report.json", MediaType.APPLICATION_XML_VALUE, null).getContentAsString())
                .isEqualTo("{}");
        assertThat(dispatch("POST", "/report", null, null).getStatus()).isEqualTo(405);
    }

    @Test
    void shouldKeepDeclaredOrderAmongEligibleTypes_whenWildcardMatchesASubset() throws Exception {
        start();
        MockHttpServletResponse response = dispatch("GET", "/variants", "application/*", null);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_XML_VALUE);
        assertThat(response.getContentAsString()).isEqualTo("<report/>");
    }

    @Test
    void shouldBreakEquivalentWildcardMatchesByMediaType_whenSpringRanksBothEqually() throws Exception {
        start();
        MockHttpServletResponse response = dispatch("GET", "/fallback", MediaType.APPLICATION_JSON_VALUE, null);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
        assertThat(response.getContentAsString()).isEqualTo("any");
    }

    @Test
    void shouldRefuseAmbiguousWrites_whenContentTypeCannotDisambiguateThem() throws Exception {
        start();
        assertThat(dispatch("POST", "/import", null, MediaType.APPLICATION_XML_VALUE).getStatus()).isEqualTo(202);
        assertThat(dispatch("POST", "/import", null, MediaType.TEXT_PLAIN_VALUE).getStatus()).isEqualTo(415);
        assertThat(dispatch("POST", "/unknown", null, MediaType.APPLICATION_JSON_VALUE).getStatus()).isEqualTo(404);
        assertThatThrownBy(() -> dispatch("POST", "/import", null, null))
                .isInstanceOf(ServletException.class).hasRootCauseInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Ambiguous handler methods");
    }

    @Test
    void shouldClassifySpringConversionFailuresByParameterSource() throws Exception {
        start();
        assertThat(dispatch("GET", "/key/invalid", null, null).getStatus()).isEqualTo(404);
        assertThat(dispatch("GET", "/header", null, null).getStatus()).isEqualTo(400);

        for (String query : new String[] {null, "", "other=1", "key=invalid"}) {
            MockHttpServletRequest request = request("POST", "/key");
            request.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
            request.setQueryString(query);
            request.addParameter("key", "invalid");
            assertThat(dispatch(request).getStatus()).as("query %s", query)
                    .isEqualTo("key=invalid".equals(query) ? 404 : 400);
        }
        MockHttpServletRequest request = request("POST", "/key");
        request.addParameter("key", "invalid");
        assertThat(dispatch(request).getStatus()).isEqualTo(404);
    }

    @Test
    void shouldUseTheClosestMapperThenNegotiateAWritableRepresentation() throws Exception {
        start(new InvalidNumberMapper(), new InvalidArgumentMapper(), new MappingJackson2HttpMessageConverter());
        MockHttpServletResponse response = dispatch("GET", "/invalid", "application/xml,application/json;q=0.5", null);
        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
        assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"invalid number\"}");
        assertThat(dispatch("GET", "/invalid", null, null).getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
        assertThatThrownBy(() -> dispatch("GET", "/unmapped", null, null))
                .isInstanceOf(ServletException.class).hasRootCauseInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldPreserveFilterRefusalsWithoutDispatchingToTheResource() throws Exception {
        RestRequestFilter refusal = (request, response) -> {
            if (request.getHeader(HttpHeaders.AUTHORIZATION) == null) {
                throw new OAuth1Exception(401, "Missing authorization");
            }
            throw new RestHttpException(ResponseEntity.status(429).header(HttpHeaders.RETRY_AFTER, "30")
                    .contentType(MediaType.APPLICATION_JSON).build());
        };
        start(refusal);
        MockHttpServletResponse absent = dispatch("GET", "/metadata", null, null);
        assertThat(absent.getStatus()).isEqualTo(401);
        assertThat(absent.getContentAsString()).isEqualTo("Missing authorization");
        MockHttpServletRequest request = request("GET", "/metadata");
        request.addHeader(HttpHeaders.AUTHORIZATION, "test");
        MockHttpServletResponse limited = dispatch(request);
        assertThat(limited.getStatus()).isEqualTo(429);
        assertThat(limited.getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("30");
        assertThat(limited.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
        assertThat(limited.getHeader(HttpHeaders.ETAG)).isNull();
        assertThat(limited.getContentAsByteArray()).isEmpty();
    }

    private static MockHttpServletRequest request(String method, String path) {
        var request = new MockHttpServletRequest(method, "/ws/rs" + path);
        request.setServletPath("/ws/rs");
        request.setPathInfo(path);
        return request;
    }

    private MockHttpServletResponse dispatch(String method, String path, String accept, String type) throws Exception {
        MockHttpServletRequest request = request(method, path);
        if (accept != null) {
            request.addHeader(HttpHeaders.ACCEPT, accept);
        }
        if (type != null) {
            request.setContentType(type);
        }
        return dispatch(request);
    }

    private MockHttpServletResponse dispatch(MockHttpServletRequest request) throws Exception {
        var response = new MockHttpServletResponse();
        servlet.service(request, response);
        return response;
    }

    @RequestMapping(produces = {"", "!text/plain", MediaType.APPLICATION_XML_VALUE, MediaType.APPLICATION_JSON_VALUE})
    private interface ReportDefaults {
        String report();
    }

    private static class JsonBodyLimit extends RequestBodyAdviceAdapter {
        @Override
        public boolean supports(MethodParameter parameter, Type type, Class<? extends HttpMessageConverter<?>> converter) {
            return parameter.getParameterType() == Map.class;
        }

        @Override
        public HttpInputMessage beforeBodyRead(HttpInputMessage message, MethodParameter parameter, Type type,
                                               Class<? extends HttpMessageConverter<?>> converter) {
            if (message.getHeaders().getContentLength() > 16) {
                throw new HttpMessageNotReadableException("Body limit", new RestHttpException(413), message);
            }
            return message;
        }
    }

    private static class JsonErrorMapper implements RestExceptionMapper<Exception> {
        @Override
        public ResponseEntity<?> toResponse(Exception failure) {
            return failure instanceof StreamReadException
                    ? ResponseEntity.badRequest().body("invalid JSON") : ResponseEntity.internalServerError().build();
        }
    }

    private static class InvalidNumberMapper implements RestExceptionMapper<NumberFormatException> {
        @Override
        public ResponseEntity<?> toResponse(NumberFormatException failure) {
            return ResponseEntity.status(422).body(Map.of("error", "invalid number"));
        }
    }

    private static class InvalidArgumentMapper implements RestExceptionMapper<IllegalArgumentException> {
        @Override
        public ResponseEntity<?> toResponse(IllegalArgumentException failure) {
            return ResponseEntity.badRequest().build();
        }
    }

    public static class Resource {
        @GetMapping("/bad-query")
        public void badQuery() { throw new org.apache.tomcat.util.http.InvalidParameterException("FAKE%FF"); }

        @GetMapping("/metadata")
        public HttpHeaders metadata() {
            HttpHeaders headers = new HttpHeaders();
            headers.setETag("\"revision-2\"");
            return headers;
        }

        @PostMapping("/queued")
        public void queue() {
            RestRequestContext.response().setStatus(202);
        }

        @GetMapping("/committed")
        public void write() throws IOException {
            RestRequestContext.response().getWriter().write("complete");
            RestRequestContext.response().flushBuffer();
        }

        @PostMapping(value = "/fields", produces = MediaType.TEXT_PLAIN_VALUE)
        public String fields(@RequestBody(required = false) MultiValueMap<String, String> form) {
            return form == null ? "none" : form.isEmpty() ? "empty" : "present";
        }

        @PostMapping(value = "/data", consumes = MediaType.APPLICATION_JSON_VALUE)
        public void importData(@RequestBody Map<String, String> data) { }

        @GetMapping(value = "/variants",
                produces = {MediaType.TEXT_PLAIN_VALUE, MediaType.APPLICATION_XML_VALUE, MediaType.APPLICATION_JSON_VALUE})
        public String variants() { return "<report/>"; }

        @GetMapping(value = "/report", produces = MediaType.APPLICATION_JSON_VALUE)
        public String jsonReport() { return "{}"; }

        @GetMapping(value = "/report", produces = MediaType.APPLICATION_XML_VALUE)
        public String xmlReport() { return "<report/>"; }

        @GetMapping(value = "/fallback", produces = "application/*")
        public String application() { return "application"; }

        @GetMapping(value = "/fallback", produces = MediaType.ALL_VALUE)
        public String any() { return "any"; }

        @PostMapping(value = "/import", consumes = MediaType.APPLICATION_JSON_VALUE)
        public ResponseEntity<Void> importJson() { return ResponseEntity.ok().build(); }

        @PostMapping(value = "/import", consumes = MediaType.APPLICATION_XML_VALUE)
        public ResponseEntity<Void> importXml() { return ResponseEntity.accepted().build(); }

        @GetMapping("/key/{key}")
        public void path(@PathVariable("key") UUID key) { }

        @GetMapping("/header")
        public void header(@RequestHeader(value = "X-Key", defaultValue = "invalid") UUID key) { }

        @PostMapping("/key")
        public void key(@RequestParam("key") UUID key) { }

        @GetMapping("/invalid")
        public void invalid() { throw new NumberFormatException("invalid"); }

        @GetMapping("/unmapped")
        public void unmapped() { throw new UnsupportedOperationException(); }
    }
}
