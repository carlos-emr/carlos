/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import com.sun.xml.ws.transport.http.servlet.ServletAdapterList;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.xml.soap.MessageFactory;
import org.apache.cxf.message.ExchangeImpl;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

import java.io.ByteArrayInputStream;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Each rejection must occur before Metro reads the message or invokes a service. */
final class MetroIngressChecks {
    // No delegate is initialized. Calling through to dispatch is a test failure.
    private final MetroSoapServlet servlet = new MetroSoapServlet(new ServletAdapterList(new MockServletContext()));

    void verify() throws Exception {
        reject(415, "Client", req -> req.setContentType("multipart/related"));
        reject(415, "Client", req -> req.addHeader("Content-Encoding", "gzip"));
        reject(400, "Client", req -> {
            req.addHeader(XmlWireProfile.HEADER, "published");
            req.addHeader(XmlWireProfile.HEADER, "published");
        });
        reject(403, "Server", req -> req.setRemoteAddr("192.0.2.42"));
        reject(403, "Server", req -> {
            req.setServletPath("/ws/SystemInfoService/");
            req.setRemoteAddr("192.0.2.42");
        });
        var settings = mock(CarlosProperties.class);
        when(settings.getProperty(SoapEndpointSwitchInInterceptor.DISABLED_ENDPOINTS)).thenReturn("SystemInfoService");
        try (var props = mockStatic(CarlosProperties.class)) {
            props.when(CarlosProperties::getInstance).thenReturn(settings);
            reject(404, "Server", req -> req.setMethod("GET"));
            reject(404, "Server", req -> {
                req.setMethod("GET");
                req.setServletPath("/ws/SystemInfoService/");
                req.setQueryString("Wsdl");
            });
            reject(404, "Server", req -> req.setMethod("POST"));
        }
        var request = new MockHttpServletRequest();
        var input = new MessageImpl();
        new ExchangeImpl().setInMessage(input);
        input.put(AbstractHTTPDestination.HTTP_REQUEST, request);
        var service = (RequestService) new ProxyFactory(new RequestService()).getProxy();
        SoapRequestContext.bind(input).run(() -> assertThat(service.request()).isSameAs(request));
        assertThat(SoapRequestContext.servletDispatch()).isFalse();
        System.out.println("Metro ingress: request guards, disabled endpoint and proxied request context verified");
    }

    static class RequestService extends AbstractWs {
        public HttpServletRequest request() { return getHttpServletRequest(); }
    }

    private void reject(int status, String code, Consumer<MockHttpServletRequest> setup) throws Exception {
        var request = new MockHttpServletRequest("POST", "/carlos/ws/SystemInfoService");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/SystemInfoService");
        request.setContentType("text/xml");
        request.setRemoteAddr("127.0.0.1");
        request.setContent(new byte[0]);
        setup.accept(request);
        var response = new MockHttpServletResponse();
        if ("GET".equals(request.getMethod())) servlet.doGet(request, response);
        else servlet.doPost(request, response);
        assertThat(response.getStatus()).isEqualTo(status);
        var soap = MessageFactory.newInstance().createMessage(null, new ByteArrayInputStream(response.getContentAsByteArray()));
        assertThat(soap.getSOAPBody().getFault().getFaultCodeAsQName().getLocalPart()).isEqualTo(code);
    }
}
