/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import com.oracle.webservices.api.message.BasePropertySet;
import com.oracle.webservices.api.message.PropertySet;
import com.sun.xml.ws.api.message.Packet;
import com.sun.xml.ws.api.server.WSEndpoint;
import com.sun.xml.ws.api.server.WebServiceContextDelegate;
import com.sun.xml.ws.transport.Headers;
import com.sun.xml.ws.transport.http.HttpAdapter;
import com.sun.xml.ws.transport.http.WSHTTPConnection;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.xml.ws.WebServiceException;
import jakarta.xml.ws.handler.MessageContext;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
import java.security.Principal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Synchronous servlet transport connection for Metro {@link HttpAdapter} endpoints.
 *
 * <p>Replaces Metro's {@code ServletAdapter}/{@code ServletConnectionImpl} path so the servlet
 * container never initializes {@code HighAvailabilityProvider} or requires
 * {@code org.glassfish.ha:ha-api}.
 */
final class MetroServletConnection extends WSHTTPConnection implements WebServiceContextDelegate {
    private static final BasePropertySet.PropertyMap MODEL =
            parse(MetroServletConnection.class, MethodHandles.lookup());

    private final HttpAdapter adapter;
    private final ServletContext context;
    private final HttpServletRequest request;
    private final HttpServletResponse response;
    private int status;
    private Headers requestHeaders;
    private Headers responseHeaders;
    private InputStream input;
    private OutputStream output;

    MetroServletConnection(HttpAdapter adapter, ServletContext context,
                           HttpServletRequest request, HttpServletResponse response) {
        this.adapter = adapter;
        this.context = context;
        this.request = request;
        this.response = response;
    }

    @Override
    @PropertySet.Property({MessageContext.HTTP_REQUEST_HEADERS, Packet.INBOUND_TRANSPORT_HEADERS})
    public Map<String, List<String>> getRequestHeaders() {
        if (requestHeaders == null) {
            var headers = new Headers();
            var names = request.getHeaderNames();
            if (names != null) {
                while (names.hasMoreElements()) {
                    String name = names.nextElement();
                    var values = request.getHeaders(name);
                    if (values != null) {
                        List<String> list = headers.computeIfAbsent(name, ignored -> new ArrayList<>());
                        while (values.hasMoreElements()) {
                            list.add(values.nextElement());
                        }
                    }
                }
            }
            requestHeaders = headers;
        }
        return requestHeaders;
    }

    @Override
    public Set<String> getRequestHeaderNames() {
        return getRequestHeaders().keySet();
    }

    @Override
    public List<String> getRequestHeaderValues(String headerName) {
        return getRequestHeaders().get(headerName);
    }

    @Override
    @SuppressFBWarnings(
            value = "SERVLET_HEADER",
            justification = "Metro WSHTTPConnection transport SPI exposes request headers after MetroSoapServlet ingress guards and Content-Type normalization; authentication relies on WS-Security SOAP headers, not HTTP headers")
    public String getRequestHeader(String headerName) {
        return request.getHeader(headerName);
    }

    @Override
    public void setResponseHeaders(Map<String, List<String>> headers) {
        if (headers == null) {
            responseHeaders = null;
            return;
        }
        if (responseHeaders == null) {
            responseHeaders = new Headers();
        } else {
            responseHeaders.clear();
        }
        responseHeaders.putAll(headers);
    }

    @Override
    public void setResponseHeader(String key, List<String> values) {
        if (responseHeaders == null) {
            responseHeaders = new Headers();
        }
        responseHeaders.put(key, values);
    }

    @Override
    @PropertySet.Property({MessageContext.HTTP_RESPONSE_HEADERS, Packet.OUTBOUND_TRANSPORT_HEADERS})
    public Map<String, List<String>> getResponseHeaders() {
        return responseHeaders;
    }

    @Override
    public void setContentTypeResponseHeader(String value) {
        response.setContentType(value);
    }

    @Override
    public void setContentLengthResponseHeader(int value) {
        response.setContentLength(value);
    }

    @Override
    public void setStatus(int status) {
        this.status = status;
    }

    @Override
    @PropertySet.Property(MessageContext.HTTP_RESPONSE_CODE)
    public int getStatus() {
        return status;
    }

    @Override
    public InputStream getInput() throws IOException {
        if (input == null) {
            input = request.getInputStream();
        }
        return input;
    }

    @Override
    public OutputStream getOutput() throws IOException {
        if (output == null) {
            if (status > 0) {
                response.setStatus(status);
            }
            if (responseHeaders != null) {
                for (var entry : responseHeaders.entrySet()) {
                    String name = entry.getKey();
                    List<String> values = entry.getValue();
                    if (name == null
                            || values == null
                            || AsciiStrings.equalsIgnoreCase("Content-Type", name)
                            || AsciiStrings.equalsIgnoreCase("Content-Length", name)) {
                        continue;
                    }
                    for (String value : values) {
                        response.addHeader(name, value);
                    }
                }
            }
            output = response.getOutputStream();
        }
        return output;
    }

    @Override
    public WebServiceContextDelegate getWebServiceContextDelegate() {
        return this;
    }

    @Override
    public Principal getUserPrincipal(Packet request) {
        return this.request.getUserPrincipal();
    }

    @Override
    public boolean isUserInRole(Packet request, String role) {
        return this.request.isUserInRole(role);
    }

    @Override
    public String getEPRAddress(Packet request, WSEndpoint endpoint) {
        var resolver = adapter.owner.createPortAddressResolver(getBaseAddress(), endpoint.getImplementationClass());
        String address = resolver.getAddressFor(endpoint.getServiceName(), endpoint.getPortName().getLocalPart());
        if (address == null) {
            throw new WebServiceException("No endpoint address available for port " + endpoint.getPortName());
        }
        return address;
    }

    @Override
    public String getWSDLAddress(Packet request, WSEndpoint endpoint) {
        String address = getEPRAddress(request, endpoint);
        return adapter.getEndpoint().getPort() != null ? address + "?wsdl" : null;
    }

    @Override
    @PropertySet.Property(MessageContext.HTTP_REQUEST_METHOD)
    public String getRequestMethod() {
        return request.getMethod();
    }

    @Override
    @PropertySet.Property(MessageContext.QUERY_STRING)
    @SuppressFBWarnings(
            value = "SERVLET_QUERY_STRING",
            justification = "Metro WSHTTPConnection transport SPI exposes the query string normalized by MetroSoapServlet.metadataRequest strictly for Metro WSDL/XSD metadata matching, never as an output or authorization sink")
    public String getQueryString() {
        return request.getQueryString();
    }

    @Override
    @PropertySet.Property(MessageContext.PATH_INFO)
    public String getPathInfo() {
        return request.getPathInfo();
    }

    @Override
    public String getRequestURI() {
        return request.getRequestURI();
    }

    @Override
    public String getRequestScheme() {
        return request.getScheme();
    }

    @Override
    @SuppressFBWarnings(
            value = "SERVLET_SERVER_NAME",
            justification = "Metro WSHTTPConnection transport SPI exposes the servlet container's resolved server name (normalized by Tomcat RemoteIpValve when proxied) rather than raw forwarded headers")
    public String getServerName() {
        return request.getServerName();
    }

    @Override
    public int getServerPort() {
        return request.getServerPort();
    }

    @Override
    public String getContextPath() {
        return request.getContextPath();
    }

    /**
     * Resolve the public base origin from the container-resolved request attributes rather than
     * raw forwarded headers, matching Tomcat's {@code RemoteIpValve}.
     */
    @Override
    @SuppressFBWarnings(
            value = "SERVLET_SERVER_NAME",
            justification = "Builds the WSDL soap:address base origin from the container-resolved request attributes (matching Tomcat RemoteIpValve) while deliberately ignoring raw X-Forwarded-* headers")
    public String getBaseAddress() {
        String host = request.getServerName();
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) {
            host = "[" + host + "]";
        }
        String scheme = request.getScheme();
        int port = request.getServerPort();
        boolean defaultPort = (port == 80 && AsciiStrings.equalsIgnoreCase("http", scheme))
                || (port == 443 && AsciiStrings.equalsIgnoreCase("https", scheme));
        String authority = defaultPort ? host : host + ":" + port;
        return scheme + "://" + authority + Objects.requireNonNullElse(request.getContextPath(), "");
    }

    @Override
    public boolean isSecure() {
        return request.isSecure();
    }

    @Override
    public String getProtocol() {
        return request.getProtocol();
    }

    @Override
    public Principal getUserPrincipal() {
        return request.getUserPrincipal();
    }

    @Override
    public boolean isUserInRole(String role) {
        return request.isUserInRole(role);
    }

    @Override
    public Object getRequestAttribute(String name) {
        return request.getAttribute(name);
    }

    @Override
    @PropertySet.Property(MessageContext.SERVLET_CONTEXT)
    public ServletContext getContext() {
        return context;
    }

    @PropertySet.Property(MessageContext.SERVLET_RESPONSE)
    public HttpServletResponse getResponse() {
        return response;
    }

    @PropertySet.Property(MessageContext.SERVLET_REQUEST)
    public HttpServletRequest getRequest() {
        return request;
    }

    @PropertySet.Property("com.sun.xml.ws.transport.http.servlet.requestURL")
    public String getRequestURL() {
        return request.getRequestURL().toString();
    }

    @Override
    protected BasePropertySet.PropertyMap getPropertyMap() {
        return MODEL;
    }
}
