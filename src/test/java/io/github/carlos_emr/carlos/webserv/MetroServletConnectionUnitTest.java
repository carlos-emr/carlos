/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.model.wsdl.WSDLPort;
import com.sun.xml.ws.api.server.PortAddressResolver;
import com.sun.xml.ws.api.server.WSEndpoint;
import com.sun.xml.ws.transport.http.HttpAdapter;
import com.sun.xml.ws.transport.http.HttpAdapterList;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.handler.MessageContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

import javax.xml.namespace.QName;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Direct contract tests for {@link MetroServletConnection}. */
@Tag("unit")
class MetroServletConnectionUnitTest {

    private static MockHttpServletRequest sampleRequest(Principal principal) {
        var request = new MockHttpServletRequest("POST", "/carlos/ws/LoginService");
        request.setContextPath("/carlos");
        request.setServletPath("/ws/LoginService");
        request.setPathInfo("/extra");
        request.setQueryString("wsdl");
        request.setScheme("https");
        request.setSecure(true);
        request.setProtocol("HTTP/1.1");
        request.setServerName("clinic.example");
        request.setServerPort(8443);
        request.addHeader("X-Custom", "first");
        request.addHeader("x-custom", "second");
        request.setAttribute("carlos.attr", "present");
        request.setUserPrincipal(principal);
        request.addUserRole("clinician");
        request.setContent("payload".getBytes(StandardCharsets.UTF_8));
        return request;
    }

    @Test
    void shouldExposeServletRequestMetadataAndInputStream_whenCreatedFromHttpRequest() throws Exception {
        var context = new MockServletContext();
        Principal principal = () -> "doctor-1";
        var request = sampleRequest(principal);
        var response = new MockHttpServletResponse();

        var connection = new MetroServletConnection(null, context, request, response);

        assertThat(connection.getRequestHeaders().get("X-Custom")).containsExactly("first", "second");
        assertThat(connection.getRequestHeaderNames()).contains("X-Custom");
        assertThat(connection.getRequestHeaderValues("x-custom")).containsExactly("first", "second");
        assertThat(connection.getRequestHeader("X-Custom")).isEqualTo("first");
        assertThat(connection.getRequestMethod()).isEqualTo("POST");
        assertThat(connection.getQueryString()).isEqualTo("wsdl");
        assertThat(connection.getPathInfo()).isEqualTo("/extra");
        assertThat(connection.getRequestURI()).isEqualTo("/carlos/ws/LoginService");
        assertThat(connection.getRequestScheme()).isEqualTo("https");
        assertThat(connection.getServerName()).isEqualTo("clinic.example");
        assertThat(connection.getServerPort()).isEqualTo(8443);
        assertThat(connection.getContextPath()).isEqualTo("/carlos");
        assertThat(connection.getBaseAddress()).isEqualTo("https://clinic.example:8443/carlos");
        assertThat(connection.isSecure()).isTrue();
        assertThat(connection.getProtocol()).isEqualTo("HTTP/1.1");
        assertThat(connection.getRequestAttribute("carlos.attr")).isEqualTo("present");
        assertThat(connection.getRequestURL()).isEqualTo("https://clinic.example:8443/carlos/ws/LoginService");

        var input = connection.getInput();
        assertThat(connection.getInput()).isSameAs(input);
        assertThat(new String(input.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("payload");
    }

    @Test
    void shouldExposePropertySetMappingsAndSecurityContext_whenCreatedFromHttpRequest() {
        var context = new MockServletContext();
        Principal principal = () -> "doctor-1";
        var request = sampleRequest(principal);
        var response = new MockHttpServletResponse();

        var connection = new MetroServletConnection(null, context, request, response);

        assertThat(connection.getWebServiceContextDelegate()).isSameAs(connection);
        assertThat(connection.getUserPrincipal()).isSameAs(principal);
        assertThat(connection.getUserPrincipal(new Packet())).isSameAs(principal);
        assertThat(connection.isUserInRole("clinician")).isTrue();
        assertThat(connection.isUserInRole(new Packet(), "clinician")).isTrue();
        assertThat(connection.getContext()).isSameAs(context);
        assertThat(connection.getRequest()).isSameAs(request);
        assertThat(connection.getResponse()).isSameAs(response);

        // PropertySet mappings read by Metro handlers and WebServiceContext.
        assertThat(connection.get(MessageContext.SERVLET_CONTEXT)).isSameAs(context);
        assertThat(connection.get(MessageContext.SERVLET_REQUEST)).isSameAs(request);
        assertThat(connection.get(MessageContext.SERVLET_RESPONSE)).isSameAs(response);
        assertThat(connection.get(MessageContext.HTTP_REQUEST_METHOD)).isEqualTo("POST");
        assertThat(connection.get(MessageContext.QUERY_STRING)).isEqualTo("wsdl");
        assertThat(connection.get(MessageContext.PATH_INFO)).isEqualTo("/extra");
        assertThat(connection.get(MessageContext.HTTP_REQUEST_HEADERS)).isSameAs(connection.getRequestHeaders());
        assertThat(connection.get("com.sun.xml.ws.transport.http.servlet.requestURL"))
                .isEqualTo("https://clinic.example:8443/carlos/ws/LoginService");
    }

    @Test
    void shouldHandleNullHeaderEnumerations_whenContainerReturnsNone() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeaderNames()).thenReturn(null);
        var connection = new MetroServletConnection(null, mock(ServletContext.class), request, new MockHttpServletResponse());
        assertThat(connection.getRequestHeaders()).isEmpty();
    }

    @Test
    void shouldWriteStatusAndFilteredHeaders_whenOpeningOutputStream() throws Exception {
        var request = new MockHttpServletRequest("POST", "/carlos/ws/LoginService");
        var response = new MockHttpServletResponse();
        var connection = new MetroServletConnection(null, new MockServletContext(), request, response);

        connection.setContentTypeResponseHeader("text/xml;charset=UTF-8");
        connection.setContentLengthResponseHeader(5);
        connection.setStatus(201);
        assertThat(connection.getStatus()).isEqualTo(201);
        assertThat(connection.get(MessageContext.HTTP_RESPONSE_CODE)).isEqualTo(201);

        connection.setResponseHeader("X-Single", List.of("initial"));
        var headers = new LinkedHashMap<String, List<String>>();
        headers.put(null, List.of("ignored"));
        headers.put("Content-Type", List.of("text/plain"));
        headers.put("Content-Length", List.of("999"));
        headers.put("X-Trace", List.of("alpha", "beta"));
        connection.setResponseHeaders(headers);
        connection.setResponseHeader("X-Null", (List<String>) null);
        assertThat(connection.getResponseHeaders()).containsKey("X-Trace");

        var out = connection.getOutput();
        assertThat(connection.getOutput()).isSameAs(out);
        out.write("hello".getBytes(StandardCharsets.UTF_8));
        out.close();

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(response.getContentType()).isEqualTo("text/xml;charset=UTF-8");
        assertThat(response.getContentLength()).isEqualTo(5);
        assertThat(response.getHeaders("X-Trace")).containsExactly("alpha", "beta");
        assertThat(response.getHeaders("X-Null")).isEmpty();
        assertThat(response.getContentAsString()).isEqualTo("hello");

        connection.setResponseHeaders(null);
        assertThat(connection.getResponseHeaders()).isNull();
        connection.setResponseHeaders(Map.of("X-Reset", List.of("one")));
        assertThat(connection.getResponseHeaders()).containsOnlyKeys("X-Reset");
    }

    @Test
    void shouldPreserveDefaultStatus_whenOutputOpenedBeforeSetStatus() throws Exception {
        var request = new MockHttpServletRequest("POST", "/carlos/ws/LoginService");
        var response = new MockHttpServletResponse();
        var connection = new MetroServletConnection(null, new MockServletContext(), request, response);

        var out = connection.getOutput();
        out.write("ok".getBytes(StandardCharsets.UTF_8));
        out.close();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("ok");
    }

    @Test
    void shouldResolveBaseEprAndWsdlAddresses_forHttpHttpsAndIpv6Origins() {
        var request = new MockHttpServletRequest("GET", "/carlos/ws/LoginService");
        request.setContextPath("/carlos");
        request.setScheme("http");
        request.setServerName("localhost");
        request.setServerPort(80);

        @SuppressWarnings("unchecked")
        HttpAdapterList<HttpAdapter> owner = mock(HttpAdapterList.class);
        PortAddressResolver resolver = mock(PortAddressResolver.class);
        @SuppressWarnings("unchecked")
        WSEndpoint<LoginWs> endpoint = mock(WSEndpoint.class);
        WSDLPort wsdlPort = mock(WSDLPort.class);
        var serviceName = new QName("http://ws.oscarehr.org/", "LoginWsService");
        var portName = new QName("http://ws.oscarehr.org/", "LoginWsPort");
        when(endpoint.getImplementationClass()).thenReturn(LoginWs.class);
        when(endpoint.getServiceName()).thenReturn(serviceName);
        when(endpoint.getPortName()).thenReturn(portName);
        when(endpoint.getPort()).thenReturn(wsdlPort);
        when(owner.createPortAddressResolver("http://localhost/carlos", LoginWs.class)).thenReturn(resolver);
        when(resolver.getAddressFor(serviceName, "LoginWsPort")).thenReturn("http://localhost/carlos/ws/LoginService");

        HttpAdapter adapter = new HttpAdapter(endpoint, owner, "/ws/LoginService") { };
        var connection = new MetroServletConnection(adapter, new MockServletContext(), request, new MockHttpServletResponse());

        assertThat(connection.getBaseAddress()).isEqualTo("http://localhost/carlos");
        assertThat(connection.getEPRAddress(new Packet(), endpoint)).isEqualTo("http://localhost/carlos/ws/LoginService");
        assertThat(connection.getWSDLAddress(new Packet(), endpoint)).isEqualTo("http://localhost/carlos/ws/LoginService?wsdl");

        when(endpoint.getPort()).thenReturn(null);
        assertThat(connection.getWSDLAddress(new Packet(), endpoint)).isNull();

        when(resolver.getAddressFor(serviceName, "LoginWsPort")).thenReturn(null);
        var packet = new Packet();
        assertThatThrownBy(() -> connection.getEPRAddress(packet, endpoint))
                .isInstanceOf(WebServiceException.class)
                .hasMessageContaining("LoginWsPort");

        request.setScheme("https");
        request.setServerName("::1");
        request.setServerPort(443);
        assertThat(connection.getBaseAddress()).isEqualTo("https://[::1]/carlos");

        request.setServerName("[::1]");
        request.setServerPort(8443);
        assertThat(connection.getBaseAddress()).isEqualTo("https://[::1]:8443/carlos");

        HttpServletRequest nullContextRequest = mock(HttpServletRequest.class);
        when(nullContextRequest.getScheme()).thenReturn("https");
        when(nullContextRequest.getServerName()).thenReturn("clinic.example");
        when(nullContextRequest.getServerPort()).thenReturn(443);
        when(nullContextRequest.getContextPath()).thenReturn(null);
        var nullContextConnection = new MetroServletConnection(
                adapter, new MockServletContext(), nullContextRequest, new MockHttpServletResponse());
        assertThat(nullContextConnection.getBaseAddress()).isEqualTo("https://clinic.example");
    }
}
