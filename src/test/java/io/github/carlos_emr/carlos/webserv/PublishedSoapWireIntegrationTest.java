/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import com.sun.xml.ws.transport.http.servlet.WSServletDelegate;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.ResponseSanitizationFilter;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import jakarta.activation.MimeType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import javax.xml.namespace.QName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Deploy the production servlets. The WAR gate additionally compares every HTTP body to the release. */
@Tag("integration")
@Tag("xml")
class PublishedSoapWireIntegrationTest {
    @Test
    void shouldServeAllContracts(@TempDir Path work) throws Exception {
        long started = System.nanoTime();
        try (var server = new MetroServer();
             var probe = new WireProbe(server.start(work), server.calls, work.resolve("responses"))) {
            probe.run(started, server.operations, server.samples);
            server.samples.checkInvalidInputs();
        }
    }

    @Test
    void shouldPublishWsdlWithContainerResolvedOrigin() throws Exception {
        var beans = new DefaultListableBeanFactory();
        MetroEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var servlet = new MetroSoapServlet(beans, new FixtureTokenValidator());
        servlet.init(new MockServletConfig());
        try {
            assertWsdlOrigin(servlet, "wsdl", "https", "clinic.example", 8443, "https://clinic.example:8443");
            // A container-resolved origin also takes precedence over unrelated forwarded values.
            assertWsdlOrigin(servlet, "lang=en&Wsdl=", "https", "clinic.example", 443, "https://clinic.example");
            assertWsdlOrigin(servlet, "wsdl", "http", "localhost", 80, "http://localhost");
            assertWsdlOrigin(servlet, "wsdl", "http", "::1", 8080, "http://[::1]:8080");
            assertWsdlOrigin(servlet, "wsdl", "https", "[::1]", 443, "https://[::1]");
        } finally {
            servlet.destroy();
        }
    }

    private static void assertWsdlOrigin(MetroSoapServlet servlet, String query, String scheme,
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
        var servlet = new MetroSoapServlet(new DefaultListableBeanFactory(), new FixtureTokenValidator());
        assertThatThrownBy(() -> servlet.init(new MockServletConfig()))
                .isInstanceOf(jakarta.servlet.ServletException.class)
                .hasRootCauseInstanceOf(org.springframework.beans.factory.NoSuchBeanDefinitionException.class);
    }

    @Test
    void shouldRejectInvalidRequestsBeforeDispatch() throws Exception {
        new MetroIngressChecks().verify();
    }

    @Test
    void shouldCanonicalizeOnlyTheSoapCharsetWhenItIsAnAlias() throws Exception {
        var mime = new MimeType(MetroSoapServlet.soapContentType(
                "Text/Xml; action=\"\"; CHARSET=\"ISO_8859-1:1987\"; note=\"urn:test;charset=819\"; version=1"));
        assertThat(mime.getBaseType()).isEqualTo("text/xml");
        assertThat(mime.getParameter("charset")).isEqualToIgnoringCase("ISO-8859-1");
        assertThat(mime.getParameter("action")).isEmpty();
        assertThat(mime.getParameter("note")).isEqualTo("urn:test;charset=819");
        assertThat(mime.getParameter("version")).isEqualTo("1");
        assertThat(new MimeType(MetroSoapServlet.soapContentType("text/xml; charset=latin1")).getParameter("charset"))
                .isEqualToIgnoringCase("ISO-8859-1");
        for (String value : List.of("text/xml", "text/xml; charset=\"UTF-8\"",
                "text/xml; charset=999999", "text/xml; charset=\"unterminated", "text/xml; charset=819; charset=UTF-8",
                "application/xml; charset=819")) {
            assertThat(MetroSoapServlet.soapContentType(value)).isEqualTo(value);
        }
    }

    @Test
    void shouldIgnoreEmptySoapParametersOutsideQuotedValues() {
        assertThat(MetroSoapServlet.soapContentType("Text/XML; ;\t; charset=UTF-8;; note=\"a\\\";;b\";"))
                .isEqualTo("text/xml; charset=UTF-8; note=\"a\\\";;b\"");
        assertThat(MetroSoapServlet.soapContentType("text/xml;;")).isEqualTo("text/xml");
    }

    @Test
    void shouldReplayEveryByteAfterXmlPreflight() throws Exception {
        var request = new MockHttpServletRequest("POST", "/carlos/ws/LoginService");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/LoginService");
        request.setContentType("text/xml");
        byte[] body = "<request>café</request>".getBytes(StandardCharsets.UTF_8);
        request.setContent(body);
        var beans = new DefaultListableBeanFactory();
        MetroEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var servlet = new MetroSoapServlet(beans, new FixtureTokenValidator());
        try (var delegates = mockConstruction(WSServletDelegate.class)) {
            servlet.init(new MockServletConfig());
            var delegate = delegates.constructed().getFirst();
            doAnswer(call -> {
                var input = call.getArgument(0, HttpServletRequest.class).getInputStream();
                assertThat(input.isReady()).isTrue();
                assertThat(input.isFinished()).isFalse();
                for (byte value : body) assertThat(input.read()).isEqualTo(Byte.toUnsignedInt(value));
                assertThat(input.read()).isEqualTo(-1);
                assertThat(input.isFinished()).isTrue();
                return null;
            }).when(delegate).doPost(any(), any(), any());
            servlet.doPost(request, new MockHttpServletResponse());
            verify(delegate).doPost(any(), any(), any());
        } finally {
            servlet.destroy();
        }
    }

    @Test
    void shouldDelegateFailedBodyReadsToTheApplicationErrorFilter() throws Exception {
        var guard = mock(SoapRequestGuardInInterceptor.class);
        when(guard.open(any())).thenThrow(new IOException("synthetic read diagnostic"));
        var servlet = new MetroSoapServlet(new DefaultListableBeanFactory(), new FixtureTokenValidator(), guard);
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
        MetroProfileChecks.verify();
    }

    @Test
    void shouldKeepLoginFaultStringAndClearOnlyThePublishedLoginDetail() throws Exception {
        try (var wsdl = getClass().getResourceAsStream("/wsdl/published/LoginService.wsdl")) {
            var parser = XmlUtils.createSecureDocumentBuilderFactory();
            parser.setNamespaceAware(true);
            var handler = new MetroSoapHandler(parser.newDocumentBuilder().parse(wsdl).getDocumentElement(), null);
            var context = mock(SOAPMessageContext.class);
            var message = MessageFactory.newInstance().createMessage();
            var fault = message.getSOAPBody().addFault();
            fault.setFaultString("Login failed");
            var detail = fault.addDetail();
            var login = detail.addDetailEntry(new QName("http://ws.oscarehr.org/", "NotAuthorisedException", "ws"));
            login.addChildElement("message").addTextNode("Login failed");
            var other = detail.addDetailEntry(new QName("urn:example", "NotAuthorisedException", "other"));
            other.addTextNode("Preserved");
            when(context.getMessage()).thenReturn(message);
            assertThat(handler.handleFault(context)).isTrue();
            assertThat(login.hasChildNodes()).isTrue();
            when(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY)).thenReturn(true);
            assertThat(handler.handleFault(context)).isTrue();
            assertThat(message.getSOAPHeader()).isNull();
            assertThat(fault.getFaultString()).isEqualTo("Login failed");
            assertThat(login.hasChildNodes()).isFalse();
            assertThat(other.getTextContent()).isEqualTo("Preserved");
        }
    }

    @Test
    void shouldLeaveInlineDocumentResponsesOnTheStreamingWriter() throws Exception {
        assertStreamingResponse("DocumentService");
    }

    @Test
    void shouldLeaveBulkPrescriptionResponsesOnTheStreamingWriter() throws Exception {
        assertStreamingResponse("PrescriptionService");
    }

    private void assertStreamingResponse(String service) throws Exception {
        try (var wsdl = getClass().getResourceAsStream("/wsdl/published/" + service + ".wsdl")) {
            var parser = XmlUtils.createSecureDocumentBuilderFactory();
            parser.setNamespaceAware(true);
            var handler = new MetroSoapHandler(parser.newDocumentBuilder().parse(wsdl).getDocumentElement(), null);
            for (var profile : List.of(XmlWireProfile.GLASSFISH_LEGACY, XmlWireProfile.MOXY_LEGACY)) {
                var context = mock(SOAPMessageContext.class);
                when(context.get(MessageContext.MESSAGE_OUTBOUND_PROPERTY)).thenReturn(true);
                when(context.getMessage()).thenReturn(MessageFactory.newInstance().createMessage());
                XmlWireProfile.bind(profile).run(() -> assertThat(handler.handleMessage(context)).isTrue());
                // SOAPMessageContext.getMessage() alone makes Metro materialize the whole page.
                verify(context, never()).getMessage();
            }
        }
    }

    @Test
    void shouldDisableStatusPageAndRejectNonWsdlGet_withHttp405() throws Exception {
        assertThat(com.sun.xml.ws.transport.http.HttpAdapter.publishStatusPage).isFalse();
        var servlet = new MetroSoapServlet();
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
        var servlet = new MetroSoapServlet();
        for (String badType : List.of("", "text/xml; x", "application/xml",
                "text/xml; charset=999999", "text/xml; charset=UTF-8; charset=ISO-8859-1")) {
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
        assertThatThrownBy(() -> MetroSoapServlet.checkEnvelope(
                new java.io.ByteArrayInputStream(dupHeader.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8))
                .isInstanceOfSatisfying(SoapRequestRejection.class, r -> assertThat(r.getStatusCode()).isEqualTo(400));

        String utf32Xml = "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body/></soap:Envelope>";
        for (java.nio.charset.Charset order : List.of(java.nio.charset.Charset.forName("UTF-32BE"),
                java.nio.charset.Charset.forName("UTF-32LE"))) {
            MetroSoapServlet.checkEnvelope(
                    new java.io.ByteArrayInputStream(utf32Xml.getBytes(order)), StandardCharsets.UTF_32);
        }
    }

    @Test
    void shouldRejectUnauthenticatedOversizedLabUploadPreSaaj_withoutReadingBodyOrSpilling() throws Exception {
        var beans = new DefaultListableBeanFactory();
        MetroEndpoints.services().forEach((name, type) -> beans.registerSingleton(name, mock(type)));
        var servlet = new MetroSoapServlet(beans, new FixtureTokenValidator());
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
            assertThat(bytesRead.get()).isLessThanOrEqualTo(MetroSoapServlet.MAX_PREAUTH_HEADER_BYTES);
            assertThat(response.getContentAsString()).contains("ns1:SecurityError");

            // Oversized >32 KiB header fails fast with 400 ns1:SecurityError.
            String hugeHeader = "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Header>"
                    + "<x>" + "A".repeat(MetroSoapServlet.MAX_PREAUTH_HEADER_BYTES + 1024) + "</x></soap:Header><soap:Body/></soap:Envelope>";
            assertThat(postRaw(servlet, "/ws/ScheduleService", hugeHeader).getStatus()).isEqualTo(400);
            // Non-Envelope root, empty Envelope, and malformed XML before header.
            assertThat(postRaw(servlet, "/ws/ScheduleService", "<other/>").getStatus()).isEqualTo(400);
            assertThat(postRaw(servlet, "/ws/ScheduleService",
                    "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"/>").getStatus()).isEqualTo(400);
            assertThat(postRaw(servlet, "/ws/ScheduleService", "<unterminated").getStatus()).isEqualTo(500);
            assertThat(postRaw(servlet, "/ws/ScheduleService",
                    "<!DOCTYPE foo><soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"/>").getStatus()).isEqualTo(500);
            // Default namespace + unprefixed element + namespaced attribute inside Header.
            String defaultNs = "<Envelope xmlns=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                    + "<Header><w:Security xmlns:w=\"" + org.apache.wss4j.common.WSS4JConstants.WSSE_NS + "\" "
                    + "xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:mustUnderstand=\"1\">"
                    + "<extra/><w:UsernameToken><w:Username>42</w:Username>"
                    + "<w:Password Type=\"" + org.apache.wss4j.common.WSS4JConstants.PASSWORD_TEXT + "\">wrong</w:Password>"
                    + "</w:UsernameToken></w:Security></Header><Body/></Envelope>";
            assertThat(postRaw(servlet, "/ws/ScheduleService", defaultNs).getStatus()).isEqualTo(401);
            assertThat(MetroEndpoints.requiresAuthentication((String) null)).isFalse();
            assertThat(MetroEndpoints.requiresAuthentication("LoginService")).isFalse();
        } finally {
            servlet.destroy();
        }
    }

    private static MockHttpServletResponse postRaw(MetroSoapServlet servlet, String servletPath, String xml) throws Exception {
        var req = new MockHttpServletRequest("POST", "/carlos" + servletPath);
        req.setContextPath("/carlos");
        req.setServletPath(servletPath);
        req.setContentType("text/xml; charset=UTF-8");
        req.setContent(xml.getBytes(StandardCharsets.UTF_8));
        var res = new MockHttpServletResponse();
        servlet.doPost(req, res);
        return res;
    }
}
