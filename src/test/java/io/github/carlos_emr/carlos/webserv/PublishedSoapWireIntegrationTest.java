/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.NotAuthorisedException;
import io.github.carlos_emr.carlos.utility.ResponseSanitizationFilter;
import io.github.carlos_emr.carlos.utility.xml.BoundedXmlInputFactory;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import jakarta.activation.MimeType;
import jakarta.xml.soap.MessageFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import javax.xml.namespace.QName;
import javax.xml.stream.XMLStreamConstants;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Deploy the production servlets. The WAR gate additionally compares every HTTP body to the release. */
@Tag("integration")
@Tag("xml")
class PublishedSoapWireIntegrationTest {
    @Test
    void shouldServeAllContracts(@TempDir Path work) throws Exception {
        long started = System.nanoTime();
        try (var server = new SoapServer();
             var probe = new WireProbe(server.start(work), server.calls, work.resolve("responses"))) {
            probe.run(started, server.operations, server.samples);
            server.samples.checkInvalidInputs();
        }
    }

    @Test
    void shouldPublishWsdlWithContainerResolvedOrigin() throws Exception {
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var servlet = new SoapServlet(beans, new FixtureTokenValidator());
        servlet.init(new MockServletConfig());
        try {
            assertWsdlOrigin(servlet, "wsdl", "https", "clinic.example", 8443, "https://clinic.example:8443");
            // A container-resolved origin also takes precedence over unrelated forwarded values.
            assertWsdlOrigin(servlet, "lang=en&Wsdl=", "https", "clinic.example", 443, "https://clinic.example");
            assertWsdlOrigin(servlet, "wsdl", "http", "localhost", 80, "http://localhost");
            assertWsdlOrigin(servlet, "wsdl", "http", "::1", 8080, "http://[::1]:8080");
            assertWsdlOrigin(servlet, "wsdl", "https", "[::1]", 443, "https://[::1]");
            var unmapped = new MockHttpServletRequest("GET", "/carlos/ws/UnknownService");
            unmapped.setContextPath("/carlos");
            unmapped.setServletPath("/ws/UnknownService");
            var missing = new MockHttpServletResponse();
            servlet.doGet(unmapped, missing);
            assertThat(missing.getStatus()).isEqualTo(404);

            // Tomcat strips trailing ;jsessionid= and decodes benign %xx escapes into servletPath.
            var staleSession = new MockHttpServletRequest("GET", "/carlos/ws/LoginService;jsessionid=old");
            staleSession.setContextPath("/carlos");
            staleSession.setServletPath("/ws/LoginService");
            staleSession.setQueryString("wsdl");
            staleSession.setScheme("https");
            staleSession.setServerName("clinic.example");
            staleSession.setServerPort(443);
            var staleResponse = new MockHttpServletResponse();
            servlet.doGet(staleSession, staleResponse);
            assertThat(staleResponse.getStatus()).isEqualTo(200);
            assertThat(staleResponse.getContentAsString())
                    .contains("location=\"https://clinic.example/carlos/ws/LoginService\"");

            var escapedPath = new MockHttpServletRequest("GET", "/carlos/ws/%4CoginService");
            escapedPath.setContextPath("/carlos");
            escapedPath.setServletPath("/ws/LoginService");
            escapedPath.setQueryString("wsdl");
            escapedPath.setScheme("https");
            escapedPath.setServerName("clinic.example");
            escapedPath.setServerPort(443);
            var escapedResponse = new MockHttpServletResponse();
            servlet.doGet(escapedPath, escapedResponse);
            assertThat(escapedResponse.getStatus()).isEqualTo(200);
            assertThat(escapedResponse.getContentAsString())
                    .contains("location=\"https://clinic.example/carlos/ws/LoginService\"");
        } finally {
            servlet.destroy();
            servlet.destroy();
        }
    }

    private static void assertWsdlOrigin(SoapServlet servlet, String query, String scheme,
                                         String host, int port, String expected) throws Exception {
        var request = new MockHttpServletRequest("GET", "/carlos/ws/LoginService");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/LoginService");
        request.setQueryString(query);
        // Packaged nginx passes the public port separately. RemoteIpValve resolves it.
        if ("clinic.example".equals(host)) request.addHeader("Host", host);
        request.addHeader("X-Forwarded-Host", "clinic.example");
        request.addHeader("X-Forwarded-Proto", "https");
        request.addHeader("X-Forwarded-Port", "8443");
        request.setScheme(scheme);
        request.setSecure("https".equals(scheme));
        request.setServerName(host);
        request.setServerPort(port);
        var response = new MockHttpServletResponse();
        servlet.doGet(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("location=\"" + expected + "/carlos/ws/LoginService\"");
    }

    @Test
    void shouldFailStartupWhenSpringServiceIsMissing() {
        var servlet = new SoapServlet(new DefaultListableBeanFactory(), new FixtureTokenValidator());
        assertThatThrownBy(() -> servlet.init(new MockServletConfig()))
                .isInstanceOf(jakarta.servlet.ServletException.class)
                .hasRootCauseInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
    }

    @Test
    void shouldRejectInvalidRequestsBeforeDispatch() throws Exception {
        new SoapIngressChecks().verify();
    }

    @Test
    void shouldCanonicalizeOnlyTheSoapCharsetWhenItIsAnAlias() throws Exception {
        var mime = new MimeType(SoapServlet.parseContentType(
                "Text/Xml; action=\"\"; CHARSET=\"ISO_8859-1:1987\"; note=\"urn:test;charset=819\"; version=1").canonical());
        assertThat(mime.getBaseType()).isEqualTo("text/xml");
        assertThat(mime.getParameter("charset")).isEqualToIgnoringCase("ISO-8859-1");
        assertThat(mime.getParameter("action")).isEmpty();
        assertThat(mime.getParameter("note")).isEqualTo("urn:test;charset=819");
        assertThat(mime.getParameter("version")).isEqualTo("1");
        assertThat(new MimeType(SoapServlet.parseContentType("text/xml; charset=latin1").canonical()).getParameter("charset"))
                .isEqualToIgnoringCase("ISO-8859-1");
        for (String value : List.of("text/xml", "text/xml; charset=\"UTF-8\"")) {
            assertThat(SoapServlet.parseContentType(value).canonical()).isEqualTo(value);
        }
        for (String value : List.of("text/xml; charset=999999", "text/xml; charset=\"unterminated", "text/xml; charset=819; charset=UTF-8",
                "application/xml; charset=819")) {
            assertThat(SoapServlet.parseContentType(value)).isNull();
        }
        assertThat(SoapServlet.parseContentType(null)).isNull();
    }

    @Test
    void shouldIgnoreEmptySoapParametersOutsideQuotedValues() {
        assertThat(SoapServlet.parseContentType("Text/XML; ;\t; charset=UTF-8;; note=\"a\\\";;b\";").canonical())
                .isEqualTo("text/xml; charset=UTF-8; note=\"a\\\";;b\"");
        assertThat(SoapServlet.parseContentType("text/xml;;").canonical()).isEqualTo("text/xml");
        assertThat(SoapServlet.parseContentType("text/xml; charset=UTF-8 ;").canonical())
                .isEqualTo("text/xml; charset=UTF-8");
        assertThat(SoapServlet.parseContentType("text/xml; note=\"a; \"\t; ;").canonical())
                .isEqualTo("text/xml; note=\"a; \"");
    }

    @Test
    void shouldRejectDocumentType_beforeDispatchingAWellFormedEnvelope() throws Exception {
        assertRejectedBeforeDispatch("""
                <!DOCTYPE soap:Envelope>
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><ws:login xmlns:ws="http://ws.oscarehr.org/"/></soap:Body>
                </soap:Envelope>""".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void shouldRejectConflictingXmlEncoding_beforeDispatchingAWellFormedEnvelope() throws Exception {
        assertRejectedBeforeDispatch("""
                \ufeff<?xml version="1.0" encoding="UTF-8"?>
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><ws:login xmlns:ws="http://ws.oscarehr.org/"/></soap:Body>
                </soap:Envelope>""".getBytes(StandardCharsets.UTF_16BE));
    }

    @Test
    void shouldRejectXml11_beforeDispatchingAWellFormedEnvelope() throws Exception {
        assertRejectedBeforeDispatch("""
                <?xml version="1.1" encoding="UTF-8"?>
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><ws:login xmlns:ws="http://ws.oscarehr.org/"/></soap:Body>
                </soap:Envelope>""".getBytes(StandardCharsets.UTF_8));
    }

    // The header check reads only the first 32 KiB, and only on an initialized, authenticated service.
    @Test
    void shouldReturnClientFault_whenLargeXml11RequestReachesAnAuthenticatedService() throws Exception {
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var servlet = new SoapServlet(beans, new FixtureTokenValidator());
        servlet.init(new MockServletConfig());
        try {
            var response = postRaw(servlet, "/ws/ScheduleService", "<?xml version=\"1.1\"?>"
                    + "<Envelope xmlns=\"http://schemas.xmlsoap.org/soap/envelope/\"><Body><a>"
                    + "x".repeat(SoapServlet.MAX_PREAUTH_HEADER_BYTES) + "</a></Body></Envelope>");
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsString()).contains(">soap:Client</faultcode>");
        } finally {
            servlet.destroy();
        }
    }

    private static void assertRejectedBeforeDispatch(byte[] body) throws Exception {
        var request = new MockHttpServletRequest("POST", "/ws/LoginService");
        request.setServletPath("/ws/LoginService");
        request.setContentType("text/xml");
        request.setContent(body);
        var response = new MockHttpServletResponse();
        var dispatcher = mock(SoapServlet.EndpointDispatcher.class);
        var servlet = new SoapServlet(new DefaultListableBeanFactory(), new FixtureTokenValidator(),
                new SoapRequestGuardInInterceptor(), dispatcher);
        servlet.doPost(request, response);
        verifyNoInteractions(dispatcher);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).contains(">soap:Client</faultcode>");
    }

    @Test
    void shouldReplayEveryByteAfterXmlPreflight() throws Exception {
        var request = new MockHttpServletRequest("POST", "/carlos/ws/LoginService");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/LoginService");
        request.setContentType("text/xml; charset=utf8");
        request.addHeader("X-Other", "first");
        request.addHeader("X-Other", "second");
        byte[] body = "<request><label>café</label></request>".getBytes(StandardCharsets.UTF_8);
        request.addHeader("SOAPAction", "urn:fixture");
        request.setContent(body);
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var dispatched = new AtomicBoolean();
        var servlet = new SoapServlet(beans, new FixtureTokenValidator(),
                new SoapRequestGuardInInterceptor(), (replayed, response) -> {
            dispatched.set(true);
            assertThat(replayed.getCharacterEncoding()).isEqualTo("UTF-8");
            assertThat(replayed.getContentType()).isEqualToIgnoringCase("text/xml; charset=UTF-8");
            assertThat(replayed.getHeader("content-type")).isEqualTo(replayed.getContentType());
            assertThat(java.util.Collections.list(replayed.getHeaders("Content-Type"))).containsExactly(replayed.getContentType());
            assertThat(replayed.getHeader("X-Other")).isEqualTo("first");
            assertThat(java.util.Collections.list(replayed.getHeaders("X-Other"))).containsExactly("first", "second");
            assertThat(replayed.getHeader("SOAPAction")).isEqualTo("urn:fixture");
            assertThat(replayed.getHeader("X-Absent")).isNull();
            var input = replayed.getInputStream();
            assertThat(input.isReady()).isTrue();
            assertThat(input.isFinished()).isFalse();
            assertThatThrownBy(() -> input.setReadListener(null)).isInstanceOf(IllegalStateException.class);
            for (byte value : body) assertThat(input.read()).isEqualTo(Byte.toUnsignedInt(value));
            assertThat(input.read()).isEqualTo(-1);
            assertThat(input.isFinished()).isTrue();
        });
        servlet.init(new MockServletConfig());
        try {
            servlet.doPost(request, new MockHttpServletResponse());
            assertThat(dispatched).isTrue();
        } finally {
            servlet.destroy();
        }
    }

    @Test
    void shouldLeaveConnectionHeadersAlone_whenAResponseWasCommittedBeforeRejection() throws Exception {
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var dispatcher = mock(SoapServlet.EndpointDispatcher.class);
        var servlet = new SoapServlet(beans, new FixtureTokenValidator(), new SoapRequestGuardInInterceptor(), dispatcher);
        servlet.init(new MockServletConfig());
        try (var ignored = mockStatic(LogAction.class)) {
            for (String type : List.of("text/plain", "text/xml")) {
                var request = new MockHttpServletRequest("POST", "/ws/ScheduleService");
                request.setServletPath("/ws/ScheduleService");
                request.setContentType(type);
                request.setContent(WireProbe.envelope("", "wrong").getBytes(StandardCharsets.UTF_8));
                var response = new MockHttpServletResponse();
                response.setCommitted(true);
                servlet.doPost(request, response);
                assertThat(response.getHeader("Connection")).isNull();
            }
            verifyNoInteractions(dispatcher);
        } finally {
            servlet.destroy();
        }
    }

    @Test
    void shouldPreserveTheCauseForTheErrorFilter_whenDispatchFailsUnexpectedly() {
        var failure = new IllegalStateException("synthetic dispatch failure");
        var servlet = new SoapServlet(new DefaultListableBeanFactory(), new FixtureTokenValidator(),
                new SoapRequestGuardInInterceptor(), (request, response) -> { throw failure; });
        assertThatThrownBy(() -> postRaw(servlet, "/ws/LoginService", WireProbe.envelope("", "")))
                .isInstanceOf(jakarta.servlet.ServletException.class).hasCause(failure);
    }

    @Test
    void shouldDelegateFailedBodyReadsToTheApplicationErrorFilter() throws Exception {
        var guard = mock(SoapRequestGuardInInterceptor.class);
        when(guard.open(any())).thenThrow(new IOException("synthetic read diagnostic"));
        var servlet = new SoapServlet(new DefaultListableBeanFactory(), new FixtureTokenValidator(), guard);
        var request = new MockHttpServletRequest("POST", "/carlos/ws/LoginService");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/LoginService");
        request.setContentType("text/xml");
        var response = new MockHttpServletResponse();
        var filter = new ResponseSanitizationFilter();
        var settings = mock(CarlosProperties.class);
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(settings);
            filter.init(new MockFilterConfig());
            filter.doFilter(request, response, servlet::service);
        }
        verify(guard).open(any());
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).isNotBlank().doesNotContain("synthetic read diagnostic", "IOException");
    }

    @Test
    void shouldPreserveProfileConversionsAndPagingHeaders() throws Exception {
        SoapProfileChecks.verify();
    }

    @Test
    void shouldOmitNextCursor_whenTheSchedulePageIsComplete() {
        var response = new MockHttpServletResponse();
        var input = new SoapRequestContext(new MockHttpServletRequest(), response);
        input.attributes().put(ScheduleSyncHeaders.KEY, new ScheduleSyncHeaders.Selection(true, 0, 0, 1, new byte[0], null));
        input.attributes().put(ScheduleSyncHeaders.RESULT, new ScheduleSyncHeaders.Result(false, null));
        SoapServlet.responseHeaders(input);
        assertThat(response.getHeader(ScheduleSyncHeaders.MORE)).isEqualTo("false");
        assertThat(response.getHeader(ScheduleSyncHeaders.NEXT)).isNull();
    }

    @Test
    void shouldNotDuplicateVaryHeader_whenResponseAlreadyVariesOnProfileOrWildcard() {
        var existingProfileResponse = new MockHttpServletResponse();
        existingProfileResponse.addHeader("Vary", "Accept-Encoding, " + XmlWireProfile.HEADER);
        SoapServlet.responseHeaders(new SoapRequestContext(new MockHttpServletRequest(), existingProfileResponse));
        assertThat(existingProfileResponse.getHeaders("Vary")).containsExactly("Accept-Encoding, " + XmlWireProfile.HEADER);

        var wildcardResponse = new MockHttpServletResponse();
        wildcardResponse.addHeader("Vary", "*");
        SoapServlet.responseHeaders(new SoapRequestContext(new MockHttpServletRequest(), wildcardResponse));
        assertThat(wildcardResponse.getHeaders("Vary")).containsExactly("*");
    }

    @Test
    void shouldRejectUnknownRequiredHeadersAndKeepTypedDetailsEmpty_forLoginFaults() throws Exception {
        var login = mock(LoginWs.class);
        when(login.login("42", "fixture")).thenThrow(new NotAuthorisedException("Login failed"));
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, type == LoginWs.class ? login : mock(type)));
        var servlet = new SoapServlet(beans, new FixtureTokenValidator());
        servlet.init(new MockServletConfig());
        try {
            var required = loginFault(servlet, "<x:Unknown xmlns:x='urn:unknown' soap:mustUnderstand='1'/>");
            assertThat(required.getFaultCodeAsQName().getLocalPart()).isEqualTo("MustUnderstand");
            verifyNoInteractions(login);
            var fault = loginFault(servlet, "");
            assertThat(fault.getFaultString()).isEqualTo("Login failed");
            var entries = fault.getDetail().getDetailEntries();
            var entry = entries.next();
            assertThat(entry.getElementQName()).isEqualTo(new QName("http://ws.oscarehr.org/", "NotAuthorisedException"));
            assertThat(entry.hasChildNodes()).isFalse();
            assertThat(entries.hasNext()).isFalse();
        } finally {
            servlet.destroy();
        }
    }

    @Test
    void shouldInvokeScopedAdviceAndHideDiagnostics_whenLoginFailsInternally() throws Exception {
        var called = new AtomicBoolean();
        var proxy = new ProxyFactory(new LoginWs());
        proxy.addAdvice((MethodInterceptor) invocation -> {
            assertThat(invocation.getMethod().getName()).isEqualTo("login");
            assertThat(SoapRequestContext.current().request().getServletPath()).isEqualTo("/ws/LoginService");
            called.set(true);
            throw new IllegalStateException("private diagnostic");
        });
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name,
                type == LoginWs.class ? proxy.getProxy() : mock(type)));
        var servlet = new SoapServlet(beans, new FixtureTokenValidator());
        servlet.init(new MockServletConfig());
        try {
            var fault = loginFault(servlet, "");
            assertThat(called).isTrue();
            assertThat(fault.getFaultCodeAsQName().getLocalPart()).isEqualTo("Server");
            assertThat(fault.getFaultString()).doesNotContain("private diagnostic", "IllegalStateException");
            assertThat(fault.hasDetail()).isFalse();
            assertThat(SoapRequestContext.current()).isNull();
        } finally {
            servlet.destroy();
        }
    }

    @Test
    void shouldRejectNonWsdlGet_withHttp405() throws Exception {
        var servlet = new SoapServlet();
        for (String query : List.of("", "xsd=1", "info=true")) {
            var request = new MockHttpServletRequest("GET", "/carlos/ws/LoginService");
            request.setContextPath("/carlos");
            request.setServletPath("/ws/LoginService");
            if (!query.isEmpty()) request.setQueryString(query);
            var response = new MockHttpServletResponse();
            servlet.doGet(request, response);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
    }

    @Test
    void shouldRejectMalformedContentTypeAndDuplicateHeader_andDecodeUtf32Preflight() throws Exception {
        var servlet = new SoapServlet();
        for (String badType : List.of("", " ", "text/xml; x", "application/xml",
                "text/xml; charset=999999", "text/xml; charset=ISO-2022-CN", "text/xml; charset=utf_8",
                "text/xml; charset=UTF-8; charset=ISO-8859-1")) {
            var request = new MockHttpServletRequest("POST", "/carlos/ws/LoginService");
            request.setContextPath("/carlos");
            request.setServletPath("/ws/LoginService");
            if (!badType.isEmpty()) request.setContentType(badType);
            request.setContent("<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body/></soap:Envelope>"
                    .getBytes(StandardCharsets.UTF_8));
            var response = new MockHttpServletResponse();
            servlet.doPost(request, response);
            assertThat(response.getStatus()).as(badType).isEqualTo(415);
        }

        String dupHeader = "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<soap:Header/><soap:Header/><soap:Body/></soap:Envelope>";
        assertThatThrownBy(() -> SoapServlet.checkEnvelope(
                new java.io.ByteArrayInputStream(dupHeader.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8.name()))
                .isInstanceOfSatisfying(SoapRequestRejection.class, r -> assertThat(r.getStatusCode()).isEqualTo(400));

        String utf32Xml = "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body/></soap:Envelope>";
        for (java.nio.charset.Charset order : List.of(java.nio.charset.Charset.forName("UTF-32BE"),
                java.nio.charset.Charset.forName("UTF-32LE"))) {
            SoapServlet.checkEnvelope(
                    new java.io.ByteArrayInputStream(utf32Xml.getBytes(order)), StandardCharsets.UTF_32.name());
        }
    }

    @Test
    void shouldPreserveVersionMismatch_whenCheckingAnAuthenticatedServiceHeader() throws Exception {
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var servlet = new SoapServlet(beans, new FixtureTokenValidator());
        servlet.init(new MockServletConfig());
        try {
            for (String namespace : List.of("http://www.w3.org/2003/05/soap-envelope", "urn:unknown")) {
                String xml = "<Envelope xmlns='" + namespace + "'><Header/><Body/></Envelope>";
                var response = postRaw(servlet, "/ws/ScheduleService", xml);
                assertThat(response.getStatus()).isEqualTo(500);
                assertThat(response.getContentAsString()).contains(">soap:VersionMismatch</faultcode>");
            }
        } finally {
            servlet.destroy();
        }
    }

    @Test
    void shouldRejectDtdAndMissingHeaderEvents_beforeAuthentication() throws Exception {
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var dispatcher = mock(SoapServlet.EndpointDispatcher.class);
        var servlet = new SoapServlet(beans, new FixtureTokenValidator(), new SoapRequestGuardInInterceptor(), dispatcher);
        servlet.init(new MockServletConfig());
        try (var factories = mockStatic(BoundedXmlInputFactory.class); var ignored = mockStatic(LogAction.class)) {
            // The JDK normally throws before returning either of these event sequences.
            var dtd = mock(BoundedXmlInputFactory.ReaderHandle.class);
            when(dtd.hasNext()).thenReturn(true, false);
            when(dtd.next()).thenReturn(XMLStreamConstants.DTD);
            var empty = mock(BoundedXmlInputFactory.ReaderHandle.class);
            factories.when(() -> BoundedXmlInputFactory.createReader(any(InputStream.class), any(String.class)))
                    .thenReturn(dtd, empty);

            var denied = postRaw(servlet, "/ws/ScheduleService", "<!DOCTYPE r><r/>");
            assertThat(denied.getStatus()).isEqualTo(500);
            assertThat(denied.getContentAsString()).contains(">soap:Client</faultcode>");
            verify(dtd).close();
            var missing = postRaw(servlet, "/ws/ScheduleService", "<r/>");
            assertThat(missing.getStatus()).isEqualTo(400);
            assertThat(missing.getContentAsString()).contains("ns1:SecurityError");
            verify(empty).close();
            verifyNoInteractions(dispatcher);
        } finally {
            servlet.destroy();
        }
    }

    @Test
    void shouldPreserveCdataAndSpaceEvents_whenReadingTheSecurityToken() throws Exception {
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        String xml = WireProbe.envelope(WireProbe.operation("getAppointment", "<arg0>1</arg0>"),
                "<![CDATA[fixture]]> <![CDATA[only]]>");
        var servlet = new SoapServlet(beans, new FixtureTokenValidator("fixture only"),
                new SoapRequestGuardInInterceptor(), (request, response) -> {
            assertThat(SoapRequestContext.current().isAuthenticated()).isTrue();
            response.setStatus(204);
        });
        servlet.init(new MockServletConfig());
        try (var header = BoundedXmlInputFactory.createReader(new StringReader(xml));
             var preflight = BoundedXmlInputFactory.createReader(new StringReader(xml));
             var factories = mockStatic(BoundedXmlInputFactory.class);
             var ignored = mockStatic(LogAction.class)) {
            // The JDK reports both as CHARACTERS. Simulate providers that distinguish them.
            var events = mock(BoundedXmlInputFactory.ReaderHandle.class, delegatesTo(header));
            doAnswer(call -> {
                int event = header.next();
                if (event != XMLStreamConstants.CHARACTERS) return event;
                return header.isWhiteSpace() ? XMLStreamConstants.SPACE : XMLStreamConstants.CDATA;
            }).when(events).next();
            factories.when(() -> BoundedXmlInputFactory.createReader(any(InputStream.class), any(String.class)))
                    .thenReturn(events, preflight);
            assertThat(postRaw(servlet, "/ws/ScheduleService", xml).getStatus()).isEqualTo(204);
            verify(events).close();
        } finally {
            servlet.destroy();
        }
    }

    @Test
    void shouldIgnoreCommentsAndKeepCharacterData_whenReadingTheSoapHeader() throws Exception {
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        String xml = WireProbe.envelope(WireProbe.operation("getAppointment", "<arg0>1</arg0>"),
                "fixture-<!--note-->&#13;<![CDATA[only]]>").replace(">42</w:Username>", "><!--account-->42</w:Username>");
        var servlet = new SoapServlet(beans, new FixtureTokenValidator("fixture-\ronly"),
                new SoapRequestGuardInInterceptor(), (request, response) -> {
            assertThat(SoapRequestContext.current().isAuthenticated()).isTrue();
            assertThat(request.getInputStream().readAllBytes()).isEqualTo(xml.getBytes(StandardCharsets.UTF_8));
            response.setStatus(204);
        });
        servlet.init(new MockServletConfig());
        try (var ignored = mockStatic(LogAction.class)) {
            assertThat(postRaw(servlet, "/ws/ScheduleService", xml).getStatus()).isEqualTo(204);
        } finally {
            servlet.destroy();
        }
    }

    @Test
    void shouldStopTimingReceiptOnlyWhenTheSoapPrefixReachedEof() throws Exception {
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var clock = new AtomicLong();
        var guard = new SoapRequestGuardInInterceptor(SoapRequestGuardInInterceptor.MAX_INBOUND_BODY_BYTES, clock::get);
        String xml = WireProbe.envelope(WireProbe.operation("getAppointment", "<arg0>1</arg0>"), "fixture-only");
        byte[] expected = xml.getBytes(StandardCharsets.UTF_8);
        var servlet = new SoapServlet(beans, new FixtureTokenValidator(), guard, (request, response) -> {
            assertThat(request.getInputStream().readAllBytes()).isEqualTo(expected);
            response.setStatus(204);
        });
        servlet.init(new MockServletConfig());
        try (var audit = mockStatic(LogAction.class)) {
            audit.when(() -> LogAction.addLogSynchronous(any(OscarLog.class))).thenAnswer(call -> {
                clock.addAndGet(SoapRequestGuardInInterceptor.DEFAULT_RECEIVE_TIMEOUT.toNanos());
                return null;
            });
            assertThat(postRaw(servlet, "/ws/ScheduleService", xml).getStatus()).isEqualTo(204);

            // A full prefix still requires a timed read to distinguish EOF from more bytes.
            String full = xml + " ".repeat(SoapServlet.MAX_PREAUTH_HEADER_BYTES - expected.length);
            assertThat(postRaw(servlet, "/ws/ScheduleService", full).getStatus()).isEqualTo(408);
            assertThat(postRaw(servlet, "/ws/ScheduleService", full + " ").getStatus()).isEqualTo(408);
        } finally {
            servlet.destroy();
        }
    }

    @Test
    void shouldRejectUnauthenticatedOversizedLabUploadPreSaaj_withoutReadingBodyOrSpilling() throws Exception {
        var beans = new DefaultListableBeanFactory();
        SoapEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var servlet = new SoapServlet(beans, new FixtureTokenValidator());
        servlet.init(new MockServletConfig());
        try {
            var closed = new java.util.concurrent.atomic.AtomicBoolean();
            var bytesRead = new java.util.concurrent.atomic.AtomicInteger();
            byte[] header = WireProbe.envelope("", "wrong").replace("</s:Body></s:Envelope>", "").getBytes(StandardCharsets.UTF_8);
            int totalBodyBytes = 2 * 1024 * 1024;
            var request = new MockHttpServletRequest("POST", "/carlos/ws/LabUploadService") {
                @Override public long getContentLengthLong() { return -1; }
                @Override public jakarta.servlet.ServletInputStream getInputStream() {
                    return new org.springframework.mock.web.DelegatingServletInputStream(new java.io.InputStream() {
                        private int pos;
                        @Override public void close() {
                            closed.set(true);
                        }
                        @Override public int read() {
                            if (pos < header.length) {
                                bytesRead.incrementAndGet();
                                return header[pos++] & 0xFF;
                            }
                            if (pos < totalBodyBytes) {
                                bytesRead.incrementAndGet();
                                pos++;
                                return 'A';
                            }
                            return -1;
                        }
                    });
                }
            };
            request.setContextPath("/carlos");
            request.setServletPath("/ws/LabUploadService");
            request.setContentType("text/xml; charset=UTF-8");
            var response = new MockHttpServletResponse();

            servlet.doPost(request, response);

            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getHeader("Connection")).isEqualTo("close");
            assertThat(closed).isTrue();
            assertThat(bytesRead.get()).isLessThanOrEqualTo(SoapServlet.MAX_PREAUTH_HEADER_BYTES);
            assertThat(response.getContentAsString()).contains("ns1:SecurityError");

            // Oversized >32 KiB header fails fast with 400 ns1:SecurityError.
            String hugeHeader = "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Header>"
                    + "<x>" + "A".repeat(SoapServlet.MAX_PREAUTH_HEADER_BYTES + 1024) + "</x></soap:Header><soap:Body/></soap:Envelope>";
            assertThat(postRaw(servlet, "/ws/ScheduleService", hugeHeader).getStatus()).isEqualTo(400);
            String soap = "http://schemas.xmlsoap.org/soap/envelope/";
            for (String message : List.of(
                    "<Body xmlns=\"" + soap + "\"/>",
                    "<Envelope xmlns=\"" + soap + "\">\n<Body/></Envelope>",
                    "<Envelope xmlns=\"" + soap + "\"><Header xmlns=\"urn:other\"/><Body/></Envelope>")) {
                assertThat(postRaw(servlet, "/ws/ScheduleService", message).getStatus()).isEqualTo(400);
            }
            // Non-Envelope root, empty Envelope, and malformed XML before header.
            assertThat(postRaw(servlet, "/ws/ScheduleService", "<other/>").getStatus()).isEqualTo(400);
            assertThat(postRaw(servlet, "/ws/ScheduleService",
                    "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"/>").getStatus()).isEqualTo(400);
            assertThat(postRaw(servlet, "/ws/ScheduleService", "<unterminated").getStatus()).isEqualTo(500);
            assertThat(postRaw(servlet, "/ws/ScheduleService",
                    "<!DOCTYPE foo><soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"/>").getStatus()).isEqualTo(500);
            assertThat(postRaw(servlet, "/ws/ScheduleService", "<!DOCTYPE foo><foo/>"
                    + " ".repeat(SoapServlet.MAX_PREAUTH_HEADER_BYTES)).getStatus()).isEqualTo(500);
            // Default namespace + unprefixed element + namespaced attribute inside Header.
            String defaultNs = "<Envelope xmlns=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                    + "<Header><?note test?><w:Security xmlns:w=\"" + org.apache.wss4j.common.WSS4JConstants.WSSE_NS + "\" "
                    + "xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:mustUnderstand=\"1\">"
                    + "<extra/><w:UsernameToken><w:Username>42</w:Username>"
                    + "<w:Password Type=\"" + org.apache.wss4j.common.WSS4JConstants.PASSWORD_TEXT + "\">wrong</w:Password>"
                    + "</w:UsernameToken></w:Security></Header><Body/></Envelope>";
            assertThat(postRaw(servlet, "/ws/ScheduleService", defaultNs).getStatus()).isEqualTo(401);
            assertThat(SoapEndpoints.requiresAuthentication((String) null)).isFalse();
            assertThat(SoapEndpoints.requiresAuthentication("LoginService")).isFalse();
        } finally {
            servlet.destroy();
        }
    }

    private static MockHttpServletResponse postRaw(SoapServlet servlet, String servletPath, String xml) throws Exception {
        var req = new MockHttpServletRequest("POST", "/carlos" + servletPath);
        req.setContextPath("/carlos");
        req.setServletPath(servletPath);
        req.setContentType("text/xml; charset=UTF-8");
        req.setContent(xml.getBytes(StandardCharsets.UTF_8));
        var res = new MockHttpServletResponse();
        servlet.doPost(req, res);
        return res;
    }

    private static jakarta.xml.soap.SOAPFault loginFault(SoapServlet servlet, String header) throws Exception {
        var request = new MockHttpServletRequest("POST", "/ws/LoginService");
        request.setServletPath("/ws/LoginService");
        request.setContentType("text/xml");
        request.setContent("""
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Header>%s</soap:Header>
                  <soap:Body><ws:login xmlns:ws="http://ws.oscarehr.org/">
                    <arg0>42</arg0><arg1>fixture</arg1>
                  </ws:login></soap:Body>
                </soap:Envelope>""".formatted(header).getBytes(StandardCharsets.UTF_8));
        var response = new MockHttpServletResponse();
        servlet.doPost(request, response);
        assertThat(response.getStatus()).isEqualTo(500);
        var message = MessageFactory.newInstance().createMessage(null,
                new java.io.ByteArrayInputStream(response.getContentAsByteArray()));
        assertThat(message.getSOAPHeader()).isNull();
        return message.getSOAPBody().getFault();
    }
}
