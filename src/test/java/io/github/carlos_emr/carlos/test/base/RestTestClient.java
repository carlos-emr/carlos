/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.base;

import jakarta.servlet.Servlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.ServletException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.Response;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.Future;
import java.util.function.Supplier;
import org.glassfish.jersey.client.ClientConfig;
import org.glassfish.jersey.client.ClientRequest;
import org.glassfish.jersey.client.ClientResponse;
import org.glassfish.jersey.client.spi.AsyncConnectorCallback;
import org.glassfish.jersey.client.spi.Connector;
import org.glassfish.jersey.uri.UriComponent;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Fluent test requests backed by a Jersey HTTP client or a same-thread servlet connector. */
public final class RestTestClient implements AutoCloseable {
    private final Client client;
    private final String base;
    private final MultivaluedHashMap<String, Object> headers = new MultivaluedHashMap<>();
    private WebTarget target;
    private String contentType = MediaType.APPLICATION_JSON;

    private RestTestClient(Client client, String base) {
        this.client = client;
        this.base = base;
        this.target = client.target(base);
    }

    public static RestTestClient create(String base) {
        return new RestTestClient(ClientBuilder.newClient(), base);
    }

    public static RestTestClient local(String base, Servlet servlet, MockHttpServletRequest request, List<?> providers) {
        return local(base, servlet, () -> request, providers);
    }

    public static RestTestClient local(String base, Servlet servlet, Supplier<HttpServletRequest> request, List<?> providers) {
        var config = new ClientConfig().connectorProvider((client, settings) ->
                new ServletConnector(servlet, request, java.net.URI.create(base).getPath()));
        providers.forEach(config::register);
        return new RestTestClient(ClientBuilder.newClient(config), base);
    }

    public RestTestClient fresh() {
        var next = new RestTestClient(client, base);
        headers.forEach(next.headers::addAll);
        return next.type(contentType);
    }

    public RestTestClient path(String path) {
        target = target.path(path);
        return this;
    }

    public RestTestClient replacePath(String path) {
        headers.clear();
        target = client.target(base).path(path);
        return this;
    }

    public RestTestClient query(String name, Object... values) {
        // A JSON query value may contain braces, which Jersey otherwise treats as URI templates.
        Object[] encoded = java.util.Arrays.stream(values)
                .map(value -> UriComponent.encode(String.valueOf(value), UriComponent.Type.QUERY_PARAM_SPACE_ENCODED))
                .toArray();
        target = target.queryParam(name, encoded);
        return this;
    }

    public RestTestClient header(String name, Object value) {
        if ("Content-Type".equalsIgnoreCase(name)) return type(value.toString());
        headers.add(name, value);
        return this;
    }

    public RestTestClient replaceHeader(String name, Object value) {
        if ("Content-Type".equalsIgnoreCase(name)) return type(value == null ? null : value.toString());
        if (value == null) headers.remove(name);
        else headers.putSingle(name, value);
        return this;
    }

    public RestTestClient accept(String type) { return replaceHeader("Accept", type); }
    public RestTestClient type(String type) { contentType = type; return this; }
    public Response get() { return invoke("GET", null); }
    public Response options() { return invoke("OPTIONS", null); }
    public Response delete() { return invoke("DELETE", null); }
    public Response post(Object value) { return invoke("POST", value); }
    public Response put(Object value) { return invoke("PUT", value); }

    public Response invoke(String method, Object value) {
        var request = target.request().headers(headers);
        if (value instanceof Entity<?> entity) return request.method(method, entity);
        // Jersey requires an entity for PUT even when the endpoint takes only query parameters.
        if (value == null && "PUT".equals(method)) value = new byte[0];
        return value == null ? request.method(method) : request.method(method, Entity.entity(value, contentType));
    }

    @Override public void close() { client.close(); }

    /** Keep SpringUtils static mocks on the calling thread while exercising both message body providers. */
    private record ServletConnector(Servlet servlet, Supplier<HttpServletRequest> source, String base) implements Connector {
        @Override public String getName() { return "servlet"; }
        @Override public void close() { }

        @Override public Future<?> apply(ClientRequest request, AsyncConnectorCallback callback) {
            throw new UnsupportedOperationException("Synchronous test requests only");
        }

        @Override public ClientResponse apply(ClientRequest request) {
            try {
                var template = source.get();
                var content = new ByteArrayOutputStream();
                request.setStreamProvider(length -> content);
                if (request.hasEntity()) request.writeEntity();
                var uri = request.getUri();
                String path = uri.getRawPath().substring(base.length());
                var input = new MockHttpServletRequest(template.getServletContext(), request.getMethod(),
                        template.getContextPath() + base + path);
                input.setContextPath(template.getContextPath());
                input.setServletPath(base);
                input.setPathInfo(path);
                input.setRemoteAddr(template.getRemoteAddr());
                input.setScheme(template.getScheme());
                input.setServerName(template.getServerName());
                input.setServerPort(template.getServerPort());
                input.setSession(template.getSession(false));
                template.getAttributeNames().asIterator().forEachRemaining(name ->
                        input.setAttribute(name, template.getAttribute(name)));
                input.setParameters(template.getParameterMap());
                input.setQueryString(uri.getRawQuery());
                UriComponent.decodeQuery(uri, true).forEach((name, values) ->
                        input.setParameter(name, values.toArray(String[]::new)));
                request.getStringHeaders().forEach((name, values) ->
                        values.forEach(value -> input.addHeader(name, value)));
                input.setContent(content.toByteArray());
                var output = new MockHttpServletResponse();
                servlet.service(input, output);
                var response = new ClientResponse(Response.Status.fromStatusCode(output.getStatus()), request);
                output.getHeaderNames().forEach(name -> response.getHeaders().addAll(name, output.getHeaders(name)));
                response.setEntityStream(new ByteArrayInputStream(output.getContentAsByteArray()));
                return response;
            } catch (IOException | ServletException failure) {
                throw new ProcessingException(failure);
            }
        }
    }
}
