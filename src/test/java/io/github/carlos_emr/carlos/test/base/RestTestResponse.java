/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.base;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.GenericHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;

/**
 * Immutable HTTP response returned by {@link RestTestClient}, mirroring the JAX-RS {@code Response}
 * inspection methods used across CARLOS endpoint tests.
 *
 * @since 2026-12-27
 */
public final class RestTestResponse implements AutoCloseable {

    private final int status;
    private final HttpHeaders headers;
    private final byte[] body;
    private final List<HttpMessageConverter<?>> converters;

    public RestTestResponse(int status, HttpHeaders headers, byte[] body,
                            List<HttpMessageConverter<?>> converters) {
        this.status = status;
        this.headers = HttpHeaders.readOnlyHttpHeaders(headers);
        this.body = body == null ? new byte[0] : body.clone();
        this.converters = List.copyOf(converters);
    }

    /** Returns the HTTP status code. */
    public int getStatus() {
        return status;
    }

    /** Returns all response headers. */
    public HttpHeaders getHeaders() {
        return headers;
    }

    /** Returns a comma-joined header value, or {@code null} if the header is absent. */
    public String getHeaderString(String name) {
        List<String> values = headers.get(name);
        if (values == null || values.isEmpty()) {
            return null;
        }
        return String.join(",", values);
    }

    /** Returns the parsed {@code Content-Type} media type, or {@code null} if absent. */
    public MediaType getMediaType() {
        return headers.getContentType();
    }

    /** Returns the {@code Location} URI, or {@code null} if absent. */
    public URI getLocation() {
        return headers.getLocation();
    }

    /** Reports whether the response carried any body bytes. */
    public boolean hasEntity() {
        return body.length > 0;
    }

    /**
     * Reads the response body as the requested type using the client's registered
     * {@link HttpMessageConverter}s.
     */
    @SuppressWarnings("unchecked")
    public <T> T readEntity(Class<T> type) {
        if (type == String.class) {
            return (T) new String(body, responseCharset());
        }
        if (type == byte[].class) {
            return (T) body.clone();
        }
        if (type == InputStream.class) {
            return (T) new ByteArrayInputStream(body);
        }
        return readWithConverters(type, type);
    }

    /**
     * Reads the response body as a parameterized generic type (replacing JAX-RS {@code GenericType}).
     */
    public <T> T readEntity(ParameterizedTypeReference<T> typeReference) {
        Type type = typeReference.getType();
        Class<?> raw = type instanceof java.lang.reflect.ParameterizedType pt && pt.getRawType() instanceof Class<?> c
                ? c : (type instanceof Class<?> c ? c : Object.class);
        return readWithConverters(raw, type);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private <T> T readWithConverters(Class<?> rawType, Type targetType) {
        MediaType mediaType = getMediaType();
        MediaType effective = mediaType != null ? mediaType : MediaType.APPLICATION_JSON;
        HttpInputMessage message = new HttpInputMessage() {
            @Override
            public InputStream getBody() {
                return new ByteArrayInputStream(body);
            }

            @Override
            public HttpHeaders getHeaders() {
                return headers;
            }
        };
        try {
            for (HttpMessageConverter converter : converters) {
                if (converter instanceof GenericHttpMessageConverter generic) {
                    if (generic.canRead(targetType, null, effective)) {
                        return (T) generic.read(targetType, null, message);
                    }
                } else if (converter.canRead(rawType, effective)) {
                    return (T) converter.read(rawType, message);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to deserialize test response body", e);
        }
        throw new IllegalStateException("No HttpMessageConverter can read " + targetType + " for " + effective);
    }

    private Charset responseCharset() {
        MediaType mediaType = getMediaType();
        Charset charset = mediaType == null ? null : mediaType.getCharset();
        return charset != null ? charset : StandardCharsets.UTF_8;
    }

    @Override
    public void close() {
        // Response bytes are already buffered in memory.
    }
}
