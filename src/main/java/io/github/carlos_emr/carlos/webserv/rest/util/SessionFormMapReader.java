/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpOutputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdvice;

/**
 * LoginFilter can trigger Tomcat's form parsing before dispatch. Spring recovers
 * {@code @RequestParam} values, but OscarJobService needs the whole form body as a map.
 *
 * <p>Implements both {@link HttpMessageConverter} (for intact form streams) and
 * {@link RequestBodyAdvice} (for streams already drained by servlet parameter parsing, which
 * Spring's {@code EmptyBodyCheckingHttpInputMessage} treats as empty before invoking a converter).</p>
 */
public final class SessionFormMapReader
        implements HttpMessageConverter<MultiValueMap<String, String>>, RequestBodyAdvice {

    private final FormHttpMessageConverter delegate;

    public SessionFormMapReader() {
        this.delegate = new FormHttpMessageConverter();
        this.delegate.setCharset(StandardCharsets.UTF_8);
    }

    @Override
    public boolean canRead(Class<?> clazz, MediaType mediaType) {
        return MultiValueMap.class.isAssignableFrom(clazz)
                && (mediaType == null || MediaType.APPLICATION_FORM_URLENCODED.isCompatibleWith(mediaType));
    }

    @Override
    public boolean canWrite(Class<?> clazz, MediaType mediaType) {
        return false;
    }

    @Override
    public List<MediaType> getSupportedMediaTypes() {
        return List.of(MediaType.APPLICATION_FORM_URLENCODED);
    }

    @Override
    public MultiValueMap<String, String> read(Class<? extends MultiValueMap<String, String>> clazz,
                                              HttpInputMessage inputMessage)
            throws IOException, HttpMessageNotReadableException {
        MultiValueMap<String, String> fields = delegate.read(clazz, inputMessage);
        if (!fields.isEmpty()) {
            return fields;
        }
        return readFromServletParameters();
    }

    @Override
    public void write(MultiValueMap<String, String> value, MediaType contentType, HttpOutputMessage outputMessage)
            throws HttpMessageNotWritableException {
        throw new UnsupportedOperationException("SessionFormMapReader is read-only");
    }

    @Override
    public boolean supports(MethodParameter methodParameter, Type targetType,
                            Class<? extends HttpMessageConverter<?>> converterType) {
        return MultiValueMap.class.isAssignableFrom(methodParameter.getParameterType());
    }

    @Override
    public HttpInputMessage beforeBodyRead(HttpInputMessage inputMessage, MethodParameter parameter,
                                           Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        return inputMessage;
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
                                Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        return body;
    }

    @Override
    public Object handleEmptyBody(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
                                  Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
        MediaType contentType = inputMessage.getHeaders().getContentType();
        if (contentType != null && !MediaType.APPLICATION_FORM_URLENCODED.isCompatibleWith(contentType)) {
            return body;
        }
        return readFromServletParameters();
    }

    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = "SERVLET_QUERY_STRING",
            justification = "Decodes raw query string solely to compute query-parameter value counts so Servlet 6.1 merged parameter map excludes query parameters from the POST form body map")
    private static MultiValueMap<String, String> readFromServletParameters() {
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        HttpServletRequest request = RestRequestContext.current();
        if (request == null) {
            return body;
        }
        // Servlet 6.1 §3.1 puts query values before POST values for each parameter name.
        MultiValueMap<String, String> query = RestDispatchRequestWrapper.decodeQuery(request.getQueryString());
        request.getParameterMap().forEach((name, values) -> {
            int first = query.getOrDefault(name, List.of()).size();
            for (int i = first; i < values.length; i++) {
                body.add(name, values[i]);
            }
        });
        return body;
    }
}
