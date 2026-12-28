/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.base;

import jakarta.servlet.Servlet;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpOutputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.http.converter.GenericHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.util.UriUtils;

/**
 * Fluent test requests backed by either a same-thread Spring/Servlet dispatch or JDK
 * {@link HttpClient}.
 *
 * <p>Same-thread dispatch keeps {@code SpringUtils} static mocks active on the caller thread while
 * exercising the full {@link io.github.carlos_emr.carlos.webserv.rest.RestServlet} pipeline and
 * client/server {@link HttpMessageConverter}s.</p>
 */
public final class RestTestClient implements AutoCloseable {

    private final Transport transport;
    private final String base;
    private final List<HttpMessageConverter<?>> converters;
    private final HttpHeaders headers = new HttpHeaders();
    private final List<Map.Entry<String, String>> queryParams = new ArrayList<>();
    private String currentPath;
    private String contentType = MediaType.APPLICATION_JSON_VALUE;

    private RestTestClient(Transport transport, String base, List<HttpMessageConverter<?>> converters) {
        this.transport = transport;
        this.base = stripTrailingSlash(base);
        this.converters = List.copyOf(converters);
        this.currentPath = "";
    }

    /** Creates a test client that sends real HTTP requests using JDK {@link HttpClient}. */
    public static RestTestClient create(String base) {
        return new RestTestClient(new JdkHttpTransport(HttpClient.newHttpClient()), base, buildConverters(List.of()));
    }

    /** Creates a same-thread test client dispatching directly into the given servlet. */
    public static RestTestClient local(String base, Servlet servlet, MockHttpServletRequest request,
                                       List<?> providers) {
        return local(base, servlet, () -> request, providers);
    }

    /** Creates a same-thread test client with a per-request servlet fixture supplier. */
    public static RestTestClient local(String base, Servlet servlet, Supplier<HttpServletRequest> request,
                                       List<?> providers) {
        String basePath = URI.create(base).getPath();
        if (basePath == null) {
            basePath = "";
        }
        if (basePath.length() > 1 && basePath.endsWith("/")) {
            basePath = basePath.substring(0, basePath.length() - 1);
        }
        return new RestTestClient(new ServletTransport(servlet, request, basePath), base, buildConverters(providers));
    }

    /** Starts a fresh request anchored at the base URI with copied default headers and content type. */
    public RestTestClient fresh() {
        RestTestClient next = new RestTestClient(transport, base, converters);
        headers.forEach((name, values) -> next.headers.addAll(name, values));
        return next.type(contentType);
    }

    /** Appends a path segment to the current target path. */
    public RestTestClient path(String segment) {
        if (segment == null || segment.isEmpty()) {
            return this;
        }
        if (currentPath.isEmpty()) {
            currentPath = segment.startsWith("/") ? segment : "/" + segment;
        } else if (currentPath.endsWith("/") && segment.startsWith("/")) {
            currentPath = currentPath + segment.substring(1);
        } else if (!currentPath.endsWith("/") && !segment.startsWith("/")) {
            currentPath = currentPath + "/" + segment;
        } else {
            currentPath = currentPath + segment;
        }
        return this;
    }

    /** Clears accumulated headers and query parameters and resets the path from the base URI. */
    public RestTestClient replacePath(String path) {
        headers.clear();
        queryParams.clear();
        currentPath = "";
        return path(path);
    }

    /** Appends one or more query parameter values. */
    public RestTestClient query(String name, Object... values) {
        if (values != null) {
            for (Object value : values) {
                queryParams.add(new AbstractMap.SimpleImmutableEntry<>(name, String.valueOf(value)));
            }
        }
        return this;
    }

    /** Adds a request header (delegating {@code Content-Type} to {@link #type(String)}). */
    public RestTestClient header(String name, Object value) {
        if (HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)) {
            return type(value == null ? null : value.toString());
        }
        if (value != null) {
            headers.add(name, value.toString());
        }
        return this;
    }

    /** Replaces or removes a request header. */
    public RestTestClient replaceHeader(String name, Object value) {
        if (HttpHeaders.CONTENT_TYPE.equalsIgnoreCase(name)) {
            return type(value == null ? null : value.toString());
        }
        if (value == null) {
            headers.remove(name);
        } else {
            headers.set(name, value.toString());
        }
        return this;
    }

    public RestTestClient accept(String type) {
        return replaceHeader(HttpHeaders.ACCEPT, type);
    }

    public RestTestClient accept(MediaType type) {
        return accept(type == null ? null : type.toString());
    }

    public RestTestClient type(String type) {
        this.contentType = type;
        return this;
    }

    public RestTestClient type(MediaType type) {
        return type(type == null ? null : type.toString());
    }

    public RestTestResponse get() { return invoke("GET", null); }
    public RestTestResponse options() { return invoke("OPTIONS", null); }
    public RestTestResponse delete() { return invoke("DELETE", null); }
    public RestTestResponse post(Object value) { return invoke("POST", value); }
    public RestTestResponse put(Object value) { return invoke("PUT", value); }

    /** Executes an HTTP request with an optional entity body. */
    public RestTestResponse invoke(String method, Object value) {
        Object payload = value;
        MediaType payloadMediaType = null;
        if (payload instanceof RestTestEntity<?> wrapped) {
            payload = wrapped.entity();
            payloadMediaType = wrapped.mediaType();
        } else if (payload instanceof RestTestForm form) {
            payload = form.asMap();
            payloadMediaType = MediaType.APPLICATION_FORM_URLENCODED;
        }
        // Match prior test-client contract: PUT always carries an empty entity when value is null.
        if (payload == null && "PUT".equals(method)) {
            payload = new byte[0];
        }

        HttpHeaders outgoingHeaders = new HttpHeaders();
        headers.forEach((name, values) -> outgoingHeaders.addAll(name, values));

        byte[] bodyBytes = new byte[0];
        if (payload != null) {
            MediaType effectiveType = payloadMediaType != null
                    ? payloadMediaType
                    : (contentType != null ? MediaType.parseMediaType(contentType) : MediaType.APPLICATION_JSON);
            bodyBytes = serializeBody(payload, effectiveType, outgoingHeaders);
        }

        return transport.execute(method, base, currentPath, queryParams, outgoingHeaders, bodyBytes, converters);
    }

    @Override
    public void close() {
        transport.close();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private byte[] serializeBody(Object payload, MediaType mediaType, HttpHeaders outgoingHeaders) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        HttpHeaders messageHeaders = new HttpHeaders();
        messageHeaders.setContentType(mediaType);
        HttpOutputMessage message = new HttpOutputMessage() {
            @Override
            public OutputStream getBody() {
                return out;
            }

            @Override
            public HttpHeaders getHeaders() {
                return messageHeaders;
            }
        };
        try {
            if (payload instanceof byte[] bytes) {
                outgoingHeaders.setContentType(mediaType);
                return bytes;
            }
            if (payload instanceof String text) {
                java.nio.charset.Charset charset = mediaType.getCharset() != null
                        ? mediaType.getCharset() : StandardCharsets.UTF_8;
                outgoingHeaders.setContentType(mediaType);
                return text.getBytes(charset);
            }
            for (HttpMessageConverter converter : converters) {
                if (converter instanceof GenericHttpMessageConverter generic) {
                    if (generic.canWrite(payload.getClass(), payload.getClass(), mediaType)) {
                        generic.write(payload, payload.getClass(), mediaType, message);
                        mergeContentType(outgoingHeaders, messageHeaders, mediaType);
                        return out.toByteArray();
                    }
                } else if (converter.canWrite(payload.getClass(), mediaType)) {
                    converter.write(payload, mediaType, message);
                    mergeContentType(outgoingHeaders, messageHeaders, mediaType);
                    return out.toByteArray();
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to serialize REST test request body", e);
        }
        throw new IllegalStateException("No HttpMessageConverter can write "
                + payload.getClass().getName() + " for " + mediaType);
    }

    private static void mergeContentType(HttpHeaders outgoing, HttpHeaders messageHeaders, MediaType fallback) {
        MediaType actual = messageHeaders.getContentType();
        outgoing.setContentType(actual != null ? actual : fallback);
    }

    private static List<HttpMessageConverter<?>> buildConverters(List<?> providers) {
        List<HttpMessageConverter<?>> list = new ArrayList<>();
        list.add(new ByteArrayHttpMessageConverter());
        StringHttpMessageConverter stringConverter = new StringHttpMessageConverter(StandardCharsets.UTF_8);
        stringConverter.setWriteAcceptCharset(false);
        list.add(stringConverter);
        boolean hasJackson = false;
        for (Object provider : providers) {
            if (provider instanceof HttpMessageConverter<?> converter) {
                list.add(converter);
                if (converter instanceof MappingJackson2HttpMessageConverter) {
                    hasJackson = true;
                }
            }
        }
        if (!hasJackson) {
            list.add(new MappingJackson2HttpMessageConverter());
        }
        FormHttpMessageConverter formConverter = new FormHttpMessageConverter();
        formConverter.setCharset(StandardCharsets.UTF_8);
        list.add(formConverter);
        return list;
    }

    private static String stripTrailingSlash(String value) {
        if (value.length() > 1 && value.endsWith("/")) {
            return value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static String encodeRawQuery(List<Map.Entry<String, String>> params) {
        if (params.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < params.size(); i++) {
            if (i > 0) {
                sb.append('&');
            }
            var entry = params.get(i);
            sb.append(UriUtils.encodeQueryParam(entry.getKey(), StandardCharsets.UTF_8));
            sb.append('=');
            sb.append(UriUtils.encodeQueryParam(entry.getValue(), StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private sealed interface Transport permits ServletTransport, JdkHttpTransport {
        RestTestResponse execute(String method, String base, String path,
                                 List<Map.Entry<String, String>> queryParams,
                                 HttpHeaders headers, byte[] body,
                                 List<HttpMessageConverter<?>> converters);
        void close();
    }

    /** Same-thread servlet transport keeping SpringUtils static mocks active on the caller thread. */
    private record ServletTransport(Servlet servlet, Supplier<HttpServletRequest> source, String basePath)
            implements Transport {

        @Override
        public RestTestResponse execute(String method, String base, String path,
                                        List<Map.Entry<String, String>> queryParams,
                                        HttpHeaders headers, byte[] body,
                                        List<HttpMessageConverter<?>> converters) {
            try {
                HttpServletRequest template = source.get();
                String effectivePath = path.isEmpty() ? "/" : path;
                String requestPath = effectivePath;
                String rawQuery = encodeRawQuery(queryParams);
                MockHttpServletRequest input = new MockHttpServletRequest(
                        template.getServletContext(),
                        method,
                        template.getContextPath() + basePath + requestPath);
                input.setContextPath(template.getContextPath());
                input.setServletPath(basePath);
                input.setPathInfo(requestPath);
                input.setRemoteAddr(template.getRemoteAddr());
                input.setScheme(template.getScheme());
                input.setServerName(template.getServerName());
                input.setServerPort(template.getServerPort());
                input.setSession(template.getSession(false));
                template.getAttributeNames().asIterator().forEachRemaining(name ->
                        input.setAttribute(name, template.getAttribute(name)));
                input.setParameters(template.getParameterMap());
                if (rawQuery != null) {
                    input.setQueryString(rawQuery);
                    Map<String, List<String>> grouped = new LinkedHashMap<>();
                    for (var entry : queryParams) {
                        grouped.computeIfAbsent(entry.getKey(), _ -> new ArrayList<>()).add(entry.getValue());
                    }
                    grouped.forEach((name, values) -> input.setParameter(name, values.toArray(String[]::new)));
                }
                headers.forEach((name, values) -> {
                    for (String value : values) {
                        input.addHeader(name, value);
                    }
                });
                if (body.length > 0) {
                    input.setContent(body);
                }

                MockHttpServletResponse output = new MockHttpServletResponse();
                servlet.service(input, output);

                HttpHeaders responseHeaders = new HttpHeaders();
                for (String name : output.getHeaderNames()) {
                    responseHeaders.addAll(name, output.getHeaders(name));
                }
                if (responseHeaders.getContentType() == null && output.getContentType() != null) {
                    responseHeaders.set(HttpHeaders.CONTENT_TYPE, output.getContentType());
                }
                return new RestTestResponse(output.getStatus(), responseHeaders,
                        output.getContentAsByteArray(), converters);
            } catch (IOException | ServletException failure) {
                throw new IllegalStateException("REST test servlet dispatch failed", failure);
            }
        }

        @Override
        public void close() {
            // No network resources to close.
        }
    }

    /** Loopback/live HTTP transport backed by JDK {@link HttpClient}. */
    private record JdkHttpTransport(HttpClient httpClient) implements Transport {

        @Override
        public RestTestResponse execute(String method, String base, String path,
                                        List<Map.Entry<String, String>> queryParams,
                                        HttpHeaders headers, byte[] body,
                                        List<HttpMessageConverter<?>> converters) {
            try {
                String rawQuery = encodeRawQuery(queryParams);
                String fullUrl = base + path + (rawQuery == null ? "" : "?" + rawQuery);
                HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(fullUrl));
                headers.forEach((name, values) -> {
                    for (String value : values) {
                        builder.header(name, value);
                    }
                });
                HttpRequest.BodyPublisher publisher = body.length > 0
                        ? HttpRequest.BodyPublishers.ofByteArray(body)
                        : HttpRequest.BodyPublishers.noBody();
                builder.method(method, publisher);
                HttpResponse<byte[]> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
                HttpHeaders responseHeaders = new HttpHeaders();
                response.headers().map().forEach(responseHeaders::addAll);
                return new RestTestResponse(response.statusCode(), responseHeaders, response.body(), converters);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("REST HTTP test request interrupted", e);
            } catch (IOException e) {
                throw new IllegalStateException("REST HTTP test request failed", e);
            }
        }

        @Override
        public void close() {
            httpClient.close();
        }
    }
}
