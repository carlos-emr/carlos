/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.ResponseSanitizationFilter;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import jakarta.activation.MimeType;
import jakarta.xml.soap.MessageFactory;
import jakarta.xml.ws.handler.MessageContext;
import jakarta.xml.ws.handler.soap.SOAPMessageContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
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
import static org.mockito.Mockito.mock;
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
        assertThat(MetroSoapServlet.soapContentType(null)).isNull();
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
        var dispatched = new AtomicBoolean();
        var servlet = new MetroSoapServlet(beans, new FixtureTokenValidator(),
                new SoapRequestGuardInInterceptor(), (replayed, response) -> {
            dispatched.set(true);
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
    void shouldNotDuplicateVaryHeader_whenResponseAlreadyVariesOnProfileOrWildcard() {
        var existingProfileResponse = new MockHttpServletResponse();
        existingProfileResponse.addHeader("Vary", "Accept-Encoding, " + XmlWireProfile.HEADER);
        MetroSoapServlet.responseHeaders(new SoapRequestContext(new MockHttpServletRequest(), existingProfileResponse));
        assertThat(existingProfileResponse.getHeaders("Vary")).containsExactly("Accept-Encoding, " + XmlWireProfile.HEADER);

        var wildcardResponse = new MockHttpServletResponse();
        wildcardResponse.addHeader("Vary", "*");
        MetroSoapServlet.responseHeaders(new SoapRequestContext(new MockHttpServletRequest(), wildcardResponse));
        assertThat(wildcardResponse.getHeaders("Vary")).containsExactly("*");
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
}
