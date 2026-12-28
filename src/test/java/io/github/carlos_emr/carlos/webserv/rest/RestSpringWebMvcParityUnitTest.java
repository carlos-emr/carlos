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

import io.github.carlos_emr.carlos.utility.xml.CompatibilityJaxbProvider;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.GeneralExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.util.ProductionRestObjectMappers;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestJsonHttpMessageConverter;
import io.github.carlos_emr.carlos.webserv.rest.util.RestStreamingOutput;
import io.github.carlos_emr.carlos.webserv.rest.util.SessionFormMapReader;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.xml.bind.annotation.XmlRootElement;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Verifies Spring WebMVC wire-contract parity through {@link RestServlet} and
 * {@link RestApplication} for protocol status codes, content negotiation, parameter binding,
 * trailing slashes, suffix stripping, {@code OPTIONS}/{@code HEAD}, {@code 204 No Content},
 * streaming output, pre-drained form bodies, and error sanitization.
 *
 * @since 2026-12-27
 */
@DisplayName("Spring WebMVC REST wire parity")
@Tag("unit")
@Tag("rest")
class RestSpringWebMvcParityUnitTest {

    private final ParityResource resource = new ParityResource();
    private RestServlet servlet;

    @BeforeEach
    void setUp() throws Exception {
        var jsonConverter = new RestJsonHttpMessageConverter(ProductionRestObjectMappers.sessionSurface().copy());
        var jaxbConverter = new CompatibilityJaxbProvider();
        var app = new RestApplication(
                List.of(resource),
                List.of(jaxbConverter, jsonConverter, new SessionFormMapReader(), new GeneralExceptionMapper()),
                List.of());
        servlet = new RestServlet(app);
        servlet.init(new MockServletConfig());
    }

    @AfterEach
    void tearDown() {
        if (servlet != null) {
            servlet.destroy();
        }
    }

    @Test
    void shouldReturn404WithoutErrorPage_whenPathIsUnmapped() throws Exception {
        MockHttpServletResponse res = dispatch("GET", "/parity/does-not-exist", null, null, null, null);
        assertThat(res.getStatus()).isEqualTo(404);
        assertThat(res.getErrorMessage()).isNull();
        assertThat(res.getContentAsString()).isEmpty();
    }

    @Test
    void shouldReturn405WithAllowHeader_whenHttpMethodNotAllowed() throws Exception {
        MockHttpServletResponse res = dispatch("DELETE", "/parity/ping", null, null, null, null);
        assertThat(res.getStatus()).isEqualTo(405);
        assertThat(res.getErrorMessage()).isNull();
        assertThat(res.getHeader(HttpHeaders.ALLOW)).isEqualTo("GET,OPTIONS");
        assertThat(res.getContentAsString()).isEmpty();

        MockHttpServletResponse postOnly = dispatch("GET", "/parity/echo", null, null, null, null);
        assertThat(postOnly.getStatus()).isEqualTo(405);
        assertThat(postOnly.getHeader(HttpHeaders.ALLOW)).isEqualTo("POST,OPTIONS");
    }

    @Test
    void shouldReturn406_whenAcceptHeaderIsNotProducible() throws Exception {
        for (String accept : List.of("text/csv", "text/json", "application/x-json", "application/vnd.carlos.rx+json")) {
            var response = dispatch("GET", "/parity/rawJson", null, accept, null, null);
            assertThat(response.getStatus()).as(accept).isEqualTo(406);
            assertThat(response.getErrorMessage()).isNull();
        }
    }

    @Test
    void shouldReturn415_whenPostContentTypeIsUnsupported() throws Exception {
        MockHttpServletResponse res = dispatch("POST", "/parity/echo", null, MediaType.APPLICATION_JSON_VALUE,
                MediaType.TEXT_PLAIN_VALUE, "hello".getBytes(StandardCharsets.UTF_8));
        assertThat(res.getStatus()).isEqualTo(415);
        assertThat(res.getErrorMessage()).isNull();
    }

    @Test
    void shouldHandleOptionsWith200OnMatchedPath_and404OnUnmatchedPath() throws Exception {
        MockHttpServletResponse matched = dispatch("OPTIONS", "/parity/ping", null, null, null, null);
        assertThat(matched.getStatus()).isEqualTo(200);
        assertThat(matched.getHeader(HttpHeaders.ALLOW)).isEqualTo("HEAD,GET,OPTIONS");
        assertThat(matched.getContentType()).isEqualTo(MediaType.TEXT_PLAIN_VALUE);
        assertThat(matched.getContentAsString()).isEqualTo("HEAD, GET, OPTIONS");
        assertThat(matched.getContentLength()).isEqualTo(matched.getContentAsByteArray().length);

        MockHttpServletResponse postOnly = dispatch("OPTIONS", "/parity/echo", null, "*/*", null, null);
        assertThat(postOnly.getHeader(HttpHeaders.ALLOW)).isEqualTo("POST,OPTIONS");
        assertThat(postOnly.getContentAsString()).isEqualTo("POST, OPTIONS");

        MockHttpServletResponse unmatched = dispatch("OPTIONS", "/parity/missing", null, null, null, null);
        assertThat(unmatched.getStatus()).isEqualTo(404);
        assertThat(unmatched.getErrorMessage()).isNull();
        assertThat(unmatched.getHeader(HttpHeaders.ALLOW)).isNull();
    }

    @Test
    void shouldRejectMalformedAcceptOnlyAfterMatchingPathAndMethod_whenQualityIsInvalid() throws Exception {
        String malformed = "application/json;q=oops";
        for (String method : List.of("GET", "OPTIONS")) {
            MockHttpServletResponse res = dispatch(method, "/parity/ping", null, malformed, null, null);
            assertThat(res.getStatus()).isEqualTo(400);
            assertThat(res.getContentAsByteArray()).isEmpty();
            assertThat(res.getHeader(HttpHeaders.ALLOW)).isNull();
        }
        assertThat(dispatch("GET", "/parity/missing", null, malformed, null, null).getStatus()).isEqualTo(404);
        assertThat(dispatch("DELETE", "/parity/ping", null, malformed, null, null).getStatus()).isEqualTo(405);
        assertThat(dispatch("GET", "/parity/ping.json", null, malformed, null, null).getStatus()).isEqualTo(200);
    }

    @Test
    void shouldRejectMalformedOrIncompatibleAccept_beforeInvokingDelete() throws Exception {
        String path = "/parity/delete/42";
        for (String quality : List.of("0.1234", "1.0000", "+1", "1e-3", "01", ".12345", " .5")) {
            String accept = "application/json;q=" + quality;
            MockHttpServletResponse res = dispatch("DELETE", path, null, accept, MediaType.APPLICATION_JSON_VALUE, null);
            assertThat(res.getStatus()).as(accept).isEqualTo(400);
            assertThat(res.getContentAsByteArray()).isEmpty();
        }
        assertThat(dispatch("DELETE", path, null, "application/json;q", null, null).getStatus()).isEqualTo(400);
        assertThat(dispatch("DELETE", path, null, "application/*+json", null, null).getStatus()).isEqualTo(406);
        assertThat(dispatch("DELETE", path, null, "application/json;q=+1", MediaType.TEXT_PLAIN_VALUE, null)
                .getStatus()).isEqualTo(415);
        assertThat(dispatch("DELETE", "/parity/untyped", null, "application/json;q=01", null, null)
                .getStatus()).isEqualTo(400);
        assertThat(resource.deleteCalls).isZero();
    }

    @Test
    void shouldUseSameAcceptedTypesForDispatchAndResponse_whenDeleting() throws Exception {
        List<String> accepted = List.of("application", "application;q=0.5", "application/json;q=.5",
                "application/json;q=0", "application/json;q=0.666", "application/json;q=.1234",
                "application/*+xml, application/json;q=0.5");
        for (String accept : accepted) {
            MockHttpServletResponse res = dispatch("DELETE", "/parity/delete/42", null, accept,
                    MediaType.APPLICATION_JSON_VALUE, null);
            assertThat(res.getStatus()).as(accept).isEqualTo(200);
            assertThat(res.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
            assertThat(res.getContentAsString()).contains("\"value\":\"42\"");
        }
        assertThat(resource.deleteCalls).isEqualTo(accepted.size());
    }

    @Test
    void shouldPreservePreferredQualityTokenOnlyForGenericOptions() throws Exception {
        MockHttpServletResponse options = dispatch("OPTIONS", "/parity/ping", null,
                "application/json;version=2;Q=\".1234\", application/xml;q=.1239", null, null);
        assertThat(options.getStatus()).isEqualTo(200);
        assertThat(options.getContentType()).isEqualTo("application/json;q=.1234;version=2");
        assertThat(options.getContentAsByteArray()).isEmpty();
        assertThat(dispatch("OPTIONS", "/parity/ping", null, "application/json;q=0.1234", null, null)
                .getStatus()).isEqualTo(400);
    }

    @Test
    void shouldReturnEmptyOptionsResponse_whenClientPrefersJson() throws Exception {
        for (String path : List.of("/parity/ping", "/parity/ping.json")) {
            String accept = path.endsWith(".json") ? "text/plain" : "application/json, text/plain, */*";
            MockHttpServletResponse res = dispatch("OPTIONS", path, null, accept, null, null);
            assertThat(res.getStatus()).isEqualTo(200);
            assertThat(res.getHeader(HttpHeaders.ALLOW)).isEqualTo("HEAD,GET,OPTIONS");
            assertThat(res.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
            assertThat(res.getContentAsByteArray()).isEmpty();
            assertThat(res.getHeader(HttpHeaders.CONTENT_LENGTH)).isEqualTo("0");
        }
    }

    @Test
    void shouldAllowGetWithContentType_whileEnforcingConsumesOnHead() throws Exception {
        MockHttpServletResponse getRes = dispatch("GET", "/parity/ping", null, MediaType.APPLICATION_JSON_VALUE,
                MediaType.TEXT_PLAIN_VALUE, null);
        assertThat(getRes.getStatus()).isEqualTo(200);
        assertThat(getRes.getContentAsString()).contains("pong");

        MockHttpServletResponse headRes = dispatch("HEAD", "/parity/ping", null, MediaType.APPLICATION_JSON_VALUE,
                MediaType.TEXT_PLAIN_VALUE, null);
        assertThat(headRes.getStatus()).isEqualTo(415);
    }

    @Test
    void shouldReturn204OnVoidAndNull_andPreserveStatusWhenMarkedWritten() throws Exception {
        assertThat(dispatch("GET", "/parity/voidOp", null, null, null, null).getStatus()).isEqualTo(204);
        assertThat(dispatch("GET", "/parity/nullPojo", null, null, null, null).getStatus()).isEqualTo(204);
        assertThat(dispatch("GET", "/parity/nullEntity", null, null, null, null).getStatus()).isEqualTo(204);

        MockHttpServletResponse forwarded = dispatch("GET", "/parity/forwarded", null, null, null, null);
        assertThat(forwarded.getStatus()).isEqualTo(200);
        assertThat(forwarded.getContentAsString()).isEqualTo("forwarded-html");
    }

    @Test
    void shouldMatchJaxRsStatusCodesForInvalidPathQueryAndFormParameters() throws Exception {
        assertThat(dispatch("GET", "/parity/items/not-an-int", null, null, null, null).getStatus())
                .isEqualTo(404);
        assertThat(dispatch("GET", "/parity/queryInt", "n=not-an-int", null, null, null).getStatus())
                .isEqualTo(404);
        assertThat(dispatch("POST", "/parity/formInt", null, null, MediaType.APPLICATION_FORM_URLENCODED_VALUE,
                "n=not-an-int".getBytes(StandardCharsets.UTF_8)).getStatus())
                .isEqualTo(400);
    }

    @Test
    void shouldResolveListQueryParam_withoutSplittingOnCommaOrReturningNull() throws Exception {
        MockHttpServletResponse omitted = dispatch("GET", "/parity/includes", null, MediaType.APPLICATION_JSON_VALUE,
                null, null);
        assertThat(omitted.getStatus()).isEqualTo(200);
        assertThat(omitted.getContentAsString()).isEqualTo("0:");

        MockHttpServletResponse repeated = dispatch("GET", "/parity/includes", "includes%5B%5D=alpha&includes%5B%5D=beta",
                MediaType.APPLICATION_JSON_VALUE, null, null);
        assertThat(repeated.getStatus()).isEqualTo(200);
        assertThat(repeated.getContentAsString()).isEqualTo("2:alpha|beta");

        MockHttpServletResponse commaValue = dispatch("GET", "/parity/includes", "includes%5B%5D=a%2Cb",
                MediaType.APPLICATION_JSON_VALUE, null, null);
        assertThat(commaValue.getStatus()).isEqualTo(200);
        assertThat(commaValue.getContentAsString()).isEqualTo("1:a,b");
    }

    @Test
    void shouldApplyDefaultValuesForOmittedPrimitiveQueryParams() throws Exception {
        MockHttpServletResponse res = dispatch("GET", "/parity/primitives", null, MediaType.TEXT_PLAIN_VALUE,
                null, null);
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentAsString()).isEqualTo("0:false");
    }

    @Test
    void shouldTreatTrailingSlashAsEquivalentToBarePath() throws Exception {
        MockHttpServletResponse bare = dispatch("GET", "/parity/ping", null, MediaType.APPLICATION_JSON_VALUE,
                null, null);
        MockHttpServletResponse slashed = dispatch("GET", "/parity/ping/", null, MediaType.APPLICATION_JSON_VALUE,
                null, null);
        assertThat(bare.getStatus()).isEqualTo(200);
        assertThat(slashed.getStatus()).isEqualTo(200);
        assertThat(slashed.getContentAsString()).isEqualTo(bare.getContentAsString());
    }

    @Test
    void shouldKeepXmlStringContentTypeAndUtf8Bytes() throws Exception {
        var response = dispatch("GET", "/parity/rawXml", null, "*/*", null, null);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_XML_VALUE);
        assertThat(response.getContentAsByteArray()).isEqualTo("<note>café</note>".getBytes(StandardCharsets.UTF_8));

        var version = dispatch("GET", "/parity/rawXml", null, "application/xml;v=2", null, null);
        assertThat(version.getContentType()).isEqualTo("application/xml;v=2");
        assertThat(version.getContentAsByteArray()).isEqualTo(response.getContentAsByteArray());
    }

    @Test
    void shouldHonorDeclaredProducesOrder_whenAcceptIsWildcardOrOmitted() throws Exception {
        MockHttpServletResponse xmlFirst = dispatch("GET", "/parity/xmlFirst", null, "*/*", null, null);
        assertThat(xmlFirst.getStatus()).isEqualTo(200);
        assertThat(xmlFirst.getContentType()).contains("xml");
        assertThat(xmlFirst.getContentAsString()).contains("<sampleItem>");

        MockHttpServletResponse jsonFirst = dispatch("GET", "/parity/jsonFirst", null, "*/*", null, null);
        assertThat(jsonFirst.getStatus()).isEqualTo(200);
        assertThat(jsonFirst.getContentType()).contains("json");
        assertThat(jsonFirst.getContentAsString()).contains("\"value\":\"ok\"");
    }

    @Test
    void shouldNegotiateLowercaseJsonAndXmlSuffixes_andIgnoreUppercaseMatrixOrDotPrefix() throws Exception {
        MockHttpServletResponse asJson = dispatch("GET", "/parity/xmlFirst.json", null, MediaType.APPLICATION_XML_VALUE,
                null, null);
        assertThat(asJson.getStatus()).isEqualTo(200);
        assertThat(asJson.getContentType()).contains("json");

        MockHttpServletResponse asXml = dispatch("GET", "/parity/jsonFirst.xml", null, MediaType.APPLICATION_JSON_VALUE,
                null, null);
        assertThat(asXml.getStatus()).isEqualTo(200);
        assertThat(asXml.getContentType()).contains("xml");

        assertThat(dispatch("GET", "/parity/xmlFirst.JSON", null, null, null, null).getStatus()).isEqualTo(404);
        assertThat(dispatch("GET", "/parity/xmlFirst.json;v=1", null, null, null, null).getStatus()).isEqualTo(404);
        assertThat(dispatch("GET", "/parity/.json", null, null, null, null).getStatus()).isEqualTo(404);
    }

    @Test
    void shouldRejectTrailingJson_beforeInvokingWrite() throws Exception {
        byte[] body = "{\"value\":\"one\"} {\"value\":\"two\"}".getBytes(StandardCharsets.UTF_8);
        var response = dispatch("POST", "/parity/echo", null,
                MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_JSON_VALUE, body);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(resource.echoCalls).isZero();
    }

    @Test
    void shouldReturnUtf8JsonAfterWrite_whenAcceptNamesAnotherCharset() throws Exception {
        byte[] json = "{\"value\":\"café π\"}".getBytes(StandardCharsets.UTF_8);
        for (String charset : List.of("ISO-8859-1", "UTF-16", "UTF-16LE", "UTF-8")) {
            var response = dispatch("POST", "/parity/echo", null,
                    "application/json;charset=" + charset, MediaType.APPLICATION_JSON_VALUE, json);
            assertThat(response.getStatus()).as(charset).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).as(charset).isEqualTo(json);
            assertThat(MediaType.parseMediaType(response.getContentType()).getCharset())
                    .as(charset).isIn(null, StandardCharsets.UTF_8);
        }
    }

    @Test
    void shouldRejectUnsupportedMediaOnLiteralRoute_beforeBindingTemplate() throws Exception {
        for (String verb : List.of("GET", "HEAD")) {
            assertThat(dispatch(verb, "/parity/name/me.xml", null, null, null, null).getStatus()).isEqualTo(406);
        }
        assertThat(dispatch("GET", "/parity/name/me", null, MediaType.APPLICATION_XML_VALUE, null, null)
                .getStatus()).isEqualTo(406);
        assertThat(dispatch("GET", "/parity/name/me", null, null, null, null)
                .getContentAsString()).contains("current");
    }

    @Test
    void shouldTryOtherVerbsOnTemplate_butAdvertiseOnlyLiteralMethods() throws Exception {
        String path = "/parity/name/create";
        assertThat(dispatch("GET", path, null, MediaType.APPLICATION_JSON_VALUE, null, null)
                .getContentAsString()).contains("create");
        for (String verb : List.of("OPTIONS", "DELETE")) {
            var response = dispatch(verb, path, null, null, null, null);
            assertThat(response.getStatus()).isEqualTo(verb.equals("OPTIONS") ? 200 : 405);
            assertThat(response.getHeader(HttpHeaders.ALLOW).split(",")).containsExactlyInAnyOrder("POST", "OPTIONS");
        }
    }

    @Test
    void shouldMatchLiteralSegmentsBeforeDecodingPathVariables() throws Exception {
        var request = new MockHttpServletRequest("GET", "/ws/rs/parity/name/%6De");
        request.setServletPath("/ws/rs");
        request.setPathInfo("/parity/name/me");
        request.addHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
        var response = new MockHttpServletResponse();
        servlet.service(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("{\"value\":\"me\"}");

        assertThat(dispatch("GET", "/parity/name/me;v=1", null, null, null, null)
                .getContentAsString()).contains("current");
        for (String verb : List.of("GET", "DELETE", "OPTIONS")) {
            assertThat(dispatch(verb, "/parity/n%61me/me", null, null, null, null).getStatus()).isEqualTo(404);
        }
        var methods = dispatch("OPTIONS", "/parity/name/%63reate", null, null, null, null);
        assertThat(methods.getHeader(HttpHeaders.ALLOW)).doesNotContain("POST");
    }

    @Test
    void shouldKeepEncodedExtensionAsData_whenServletPathInfoIsDecoded() throws Exception {
        var request = new MockHttpServletRequest("GET", "/ws/rs/parity/name/June.%78ml");
        request.setServletPath("/ws/rs");
        request.setPathInfo("/parity/name/June.xml");
        request.addHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE);
        var response = new MockHttpServletResponse();
        servlet.service(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
        assertThat(response.getContentAsString()).contains("June.xml");
    }

    @Test
    void shouldHonorQuotedCharset_whenReadingXml() throws Exception {
        String quoted = "application/xml; charset=\"UTF-8\"";
        byte[] xml = "<sampleItem><value>café</value></sampleItem>".getBytes(StandardCharsets.UTF_8);
        var read = dispatch("POST", "/parity/xml", null, MediaType.APPLICATION_JSON_VALUE, quoted, xml);
        assertThat(read.getStatus()).isEqualTo(200);
        assertThat(read.getContentAsString(StandardCharsets.UTF_8)).contains("café");
    }

    @Test
    void shouldHonorQuotedCharset_whenWritingXml() throws Exception {
        var written = dispatch("GET", "/parity/xmlFirst", null, "application/xml; charset=\"UTF-8\"", null, null);
        assertThat(written.getStatus()).isEqualTo(200);
        assertThat(written.getContentAsString()).contains("<value>ok</value>");
    }

    @Test
    void shouldDetectDeclaredXmlEncoding_whenServletDefaultsToUtf8() throws Exception {
        // Model ResponseDefaultsFilter without changing the client's Content-Type header.
        var request = new MockHttpServletRequest("POST", "/ws/rs/parity/xml") {
            @Override public String getCharacterEncoding() { return StandardCharsets.UTF_8.name(); }
        };
        request.setServletPath("/ws/rs");
        request.setPathInfo("/parity/xml");
        request.setContentType(MediaType.APPLICATION_XML_VALUE);
        request.setContent(("<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>"
                + "<sampleItem><value>café</value></sampleItem>").getBytes(StandardCharsets.ISO_8859_1));
        var response = new MockHttpServletResponse();
        servlet.service(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).contains("café");
    }

    @Test
    void shouldWriteRawJsonStringWithoutDoubleQuoting_andSupportRestStreamingOutput() throws Exception {
        MockHttpServletResponse raw = dispatch("GET", "/parity/rawJson", null, MediaType.APPLICATION_JSON_VALUE,
                null, null);
        assertThat(raw.getStatus()).isEqualTo(200);
        assertThat(raw.getContentAsString()).isEqualTo("{\"ok\":true}");

        MockHttpServletResponse streamed = dispatch("GET", "/parity/stream", null, MediaType.APPLICATION_PDF_VALUE,
                null, null);
        assertThat(streamed.getStatus()).isEqualTo(200);
        assertThat(streamed.getContentType()).contains(MediaType.APPLICATION_PDF_VALUE);
        assertThat(streamed.getHeader("X-Stream-Check")).isEqualTo("yes");
        assertThat(streamed.getContentAsByteArray()).isEqualTo("PDF-BYTES".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void shouldRecoverPreDrainedFormBodyViaSessionFormMapReader_excludingQueryParams() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/ws/rs/parity/formMap");
        req.setServletPath("/ws/rs");
        req.setPathInfo("/parity/formMap");
        req.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        req.setQueryString("q=1&dup=fromQuery");
        // Simulate Tomcat parameter map populated by an upstream filter after draining the body stream.
        req.addParameter("q", "1");
        req.addParameter("dup", "fromQuery", "fromBody");
        req.addParameter("job", "nightly");
        req.setContent(new byte[0]);

        MockHttpServletResponse res = new MockHttpServletResponse();
        servlet.service(req, res);
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentAsString()).isEqualTo("dup=fromBody;job=nightly");
    }

    @Test
    void shouldRedactInternalDiagnosticsInRestHttpException_whilePreservingSafeErrors() throws Exception {
        MockHttpServletResponse leaked = dispatch("GET", "/parity/leakedDiagnostic", null,
                MediaType.APPLICATION_JSON_VALUE, null, null);
        assertThat(leaked.getStatus()).isEqualTo(400);
        assertThat(leaked.getContentType()).contains("json");
        assertThat(leaked.getContentAsString())
                .contains("VALIDATION_ERROR")
                .doesNotContain("org.hibernate.");

        MockHttpServletResponse safe = dispatch("GET", "/parity/safeError", null,
                MediaType.TEXT_PLAIN_VALUE, null, null);
        assertThat(safe.getStatus()).isEqualTo(400);
        assertThat(safe.getContentAsString()).isEqualTo("Missing clinic code");
    }

    @Test
    void shouldNegotiateErrorEntityMediaTypeFromAccept_whenRestHttpExceptionOmitsContentType() throws Exception {
        MockHttpServletResponse asXml = dispatch("GET", "/parity/negotiatedError", null,
                MediaType.APPLICATION_XML_VALUE, null, null);
        assertThat(asXml.getStatus()).isEqualTo(400);
        assertThat(asXml.getContentType()).contains("xml");
        assertThat(asXml.getContentAsString()).contains("<sampleItem>").contains("bad-input");

        MockHttpServletResponse asJson = dispatch("GET", "/parity/negotiatedError", null,
                MediaType.APPLICATION_JSON_VALUE, null, null);
        assertThat(asJson.getStatus()).isEqualTo(400);
        assertThat(asJson.getContentType()).contains("json");
        assertThat(asJson.getContentAsString()).contains("\"value\":\"bad-input\"");
    }

    @Test
    void shouldUseDeclaredTypesForUntypedErrors_whenAcceptIsAbsentOrWildcard() throws Exception {
        for (String accept : new String[] {null, "*/*", "application/*"}) {
            MockHttpServletResponse json = dispatch("GET", "/parity/jsonError", null, accept, null, null);
            assertThat(json.getStatus()).isEqualTo(404);
            assertThat(json.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
            assertThat(json.getContentAsString()).isEqualTo("missing");

            MockHttpServletResponse xml = dispatch("GET", "/parity/xmlFirstError", null, accept, null, null);
            assertThat(xml.getStatus()).isEqualTo(400);
            assertThat(xml.getContentType()).isEqualTo(MediaType.APPLICATION_XML_VALUE);
            assertThat(xml.getContentAsString()).isEqualTo("bad-input");
        }
    }

    @Test
    void shouldUseBestCompatibleTypeWithoutQualityParameter_whenErrorAcceptIsWeighted() throws Exception {
        MockHttpServletResponse json = dispatch("GET", "/parity/xmlFirstError", null,
                "text/plain, application/xml;q=0.2, application/json;q=0.9", null, null);
        assertThat(json.getStatus()).isEqualTo(400);
        assertThat(json.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);

        MockHttpServletResponse xml = dispatch("GET", "/parity/xmlFirstError", null,
                "application/json;q=0.1, application/xml;q=0.8", null, null);
        assertThat(xml.getContentType()).isEqualTo(MediaType.APPLICATION_XML_VALUE);
    }

    private MockHttpServletResponse dispatch(String method, String pathInfo, String rawQuery,
                                             String accept, String contentType, byte[] body) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest(method, "/ws/rs" + pathInfo);
        req.setServletPath("/ws/rs");
        req.setPathInfo(pathInfo);
        if (rawQuery != null) {
            req.setQueryString(rawQuery);
            io.github.carlos_emr.carlos.webserv.rest.util.RestDispatchRequestWrapper.decodeQuery(rawQuery)
                    .forEach((k, v) -> req.setParameter(k, v.toArray(String[]::new)));
        }
        if (accept != null) {
            req.addHeader(HttpHeaders.ACCEPT, accept);
        }
        if (contentType != null) {
            req.setContentType(contentType);
            req.addHeader(HttpHeaders.CONTENT_TYPE, contentType);
        }
        if (body != null) {
            req.setContent(body);
        }
        MockHttpServletResponse res = new MockHttpServletResponse();
        servlet.service(req, res);
        return res;
    }

    @XmlRootElement(name = "sampleItem")
    public static class SampleItem {
        private String value;

        public SampleItem() { }

        public SampleItem(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }

        public void setValue(String value) {
            this.value = value;
        }
    }

    @RequestMapping(value = "/parity", consumes = MediaType.APPLICATION_JSON_VALUE)
    public static class ParityResource {
        private int deleteCalls;
        private int echoCalls;

        @DeleteMapping(value = "/delete/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
        public SampleItem delete(@PathVariable("id") int id) {
            deleteCalls++;
            return new SampleItem(Integer.toString(id));
        }

        @DeleteMapping("/untyped")
        public void deleteWithoutDeclaredType() {
            deleteCalls++;
        }

        @GetMapping(value = "/ping", produces = MediaType.APPLICATION_JSON_VALUE)
        public SampleItem ping() {
            return new SampleItem("pong");
        }

        @PostMapping(value = "/echo", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
        public SampleItem echo(@RequestBody SampleItem body) {
            echoCalls++;
            return body;
        }

        @GetMapping(value = "/name/me", produces = MediaType.APPLICATION_JSON_VALUE)
        public SampleItem current() {
            return new SampleItem("current");
        }

        @PostMapping(value = "/name/create", produces = MediaType.APPLICATION_JSON_VALUE)
        public SampleItem create() {
            return new SampleItem("created");
        }

        @GetMapping(value = "/name/{name}", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
        public SampleItem named(@PathVariable("name") String name) {
            return new SampleItem(name);
        }

        @PostMapping(value = "/xml", consumes = MediaType.APPLICATION_XML_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
        public SampleItem echoXml(@RequestBody SampleItem body) {
            return body;
        }

        @GetMapping(value = "/voidOp")
        public void voidOp() {
        }

        @GetMapping(value = "/nullPojo", produces = MediaType.APPLICATION_JSON_VALUE)
        public SampleItem nullPojo() {
            return null;
        }

        @GetMapping(value = "/nullEntity", produces = MediaType.APPLICATION_JSON_VALUE)
        public ResponseEntity<SampleItem> nullEntity() {
            return null;
        }

        @GetMapping(value = "/forwarded")
        public void forwarded() throws IOException {
            HttpServletResponse res = RestRequestContext.response();
            res.setContentType(MediaType.TEXT_HTML_VALUE);
            res.getWriter().write("forwarded-html");
            RestServlet.markResponseWritten();
        }

        @GetMapping(value = "/items/{id}", produces = MediaType.TEXT_PLAIN_VALUE)
        public String pathInt(@PathVariable("id") int id) {
            return Integer.toString(id);
        }

        @GetMapping(value = "/queryInt", produces = MediaType.TEXT_PLAIN_VALUE)
        public String queryInt(@RequestParam(value = "n", required = false, defaultValue = "0") int n) {
            return Integer.toString(n);
        }

        @PostMapping(value = "/formInt", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
                produces = MediaType.TEXT_PLAIN_VALUE)
        public String formInt(@RequestParam(value = "n", required = false, defaultValue = "0") int n) {
            return Integer.toString(n);
        }

        @GetMapping(value = "/includes", produces = MediaType.APPLICATION_JSON_VALUE)
        public String includes(@RequestParam(value = "includes[]", required = false) List<String> includes) {
            return includes.size() + ":" + String.join("|", includes);
        }

        @GetMapping(value = "/primitives", produces = MediaType.TEXT_PLAIN_VALUE)
        public String primitives(@RequestParam(value = "count", required = false, defaultValue = "0") int count,
                                 @RequestParam(value = "flag", required = false, defaultValue = "false") boolean flag) {
            return count + ":" + flag;
        }

        @GetMapping(value = "/xmlFirst", produces = {MediaType.APPLICATION_XML_VALUE, MediaType.APPLICATION_JSON_VALUE})
        public SampleItem xmlFirst() {
            return new SampleItem("ok");
        }

        @GetMapping(value = "/jsonFirst", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
        public SampleItem jsonFirst() {
            return new SampleItem("ok");
        }

        @GetMapping(value = "/rawXml", produces = MediaType.APPLICATION_XML_VALUE)
        public String rawXml() {
            return "<note>café</note>";
        }

        @GetMapping(value = "/rawJson", produces = MediaType.APPLICATION_JSON_VALUE)
        public String rawJson() {
            return "{\"ok\":true}";
        }

        @GetMapping(value = "/stream", produces = MediaType.APPLICATION_PDF_VALUE)
        public ResponseEntity<RestStreamingOutput> stream() {
            RestStreamingOutput out = os -> os.write("PDF-BYTES".getBytes(StandardCharsets.UTF_8));
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_PDF)
                    .header("X-Stream-Check", "yes")
                    .body(out);
        }

        @PostMapping(value = "/formMap", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
                produces = MediaType.TEXT_PLAIN_VALUE)
        public String formMap(@RequestBody MultiValueMap<String, String> form) {
            return "dup=" + form.getFirst("dup") + ";job=" + form.getFirst("job");
        }

        @GetMapping(value = "/leakedDiagnostic", produces = MediaType.APPLICATION_JSON_VALUE)
        public String leakedDiagnostic() {
            throw RestHttpException.text(HttpStatus.BAD_REQUEST.value(), "org.hibernate.AssertionFailure: internal");
        }

        @GetMapping(value = "/safeError", produces = MediaType.TEXT_PLAIN_VALUE)
        public String safeError() {
            throw RestHttpException.text(HttpStatus.BAD_REQUEST.value(), "Missing clinic code");
        }

        @GetMapping(value = "/jsonError", produces = MediaType.APPLICATION_JSON_VALUE)
        public String jsonError() {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.NOT_FOUND).body("missing"));
        }

        @GetMapping(value = "/xmlFirstError",
                produces = {MediaType.APPLICATION_XML_VALUE, MediaType.APPLICATION_JSON_VALUE})
        public String xmlFirstError() {
            throw new RestHttpException(ResponseEntity.badRequest().body("bad-input"));
        }

        @GetMapping(value = "/negotiatedError",
                produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
        public SampleItem negotiatedError() {
            throw new io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException(
                    ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new SampleItem("bad-input")));
        }
    }
}
