/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ValueConstants;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Preserves Jersey's first-value scalar binding and Java valueOf semantics. Spring's
 * numeric conversion would strip embedded whitespace and accept hexadecimal identifiers,
 * potentially selecting a different record before the resource method is invoked.
 */
public final class RestScalarArgumentResolver implements HandlerMethodArgumentResolver {
    private static final Set<Class<?>> NUMERIC = Set.of(Integer.class, int.class, Long.class, long.class);
    private static final String FORM_FIELDS = RestScalarArgumentResolver.class.getName() + ".formFields";
    @SuppressWarnings("unchecked")
    private static final Class<? extends MultiValueMap<String, ?>> FORM_TYPE =
            (Class<? extends MultiValueMap<String, ?>>) (Class<?>) MultiValueMap.class;
    private final FormHttpMessageConverter formReader = new FormHttpMessageConverter();

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        Class<?> type = parameter.getParameterType();
        if (parameter.hasParameterAnnotation(PathVariable.class)) {
            return NUMERIC.contains(type);
        }
        return parameter.hasParameterAnnotation(RequestParam.class)
                && (NUMERIC.contains(type) || type == String.class || type == boolean.class || type == Boolean.class);
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory)
            throws IOException, MissingServletRequestParameterException {
        Class<?> type = parameter.getParameterType();
        PathVariable path = parameter.getParameterAnnotation(PathVariable.class);
        if (path != null) {
            Map<?, ?> variables = (Map<?, ?>) webRequest.getAttribute(
                    HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
            String value = (String) variables.get(name(path.value(), path.name(), parameter));
            return number(type.isPrimitive() && value.trim().isEmpty() ? "0" : value, type, false);
        }

        RequestParam param = parameter.getParameterAnnotation(RequestParam.class);
        String name = name(param.value(), param.name(), parameter);
        // All scalar fields of URL-encoded POST resources were @FormParam. The other
        // published request parameters are @QueryParam, including those on JSON writes.
        PostMapping post = parameter.getMethodAnnotation(PostMapping.class);
        boolean form = post != null && Arrays.asList(post.consumes()).contains(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        String value = form ? formValue(webRequest.getNativeRequest(HttpServletRequest.class), name)
                : webRequest.getParameter(name);
        // Jersey treated all-ASCII-whitespace primitive input as absent. Never trim
        // a nonblank identifier, or " 12" could silently select record 12.
        if (value == null || (type.isPrimitive() ? value.trim().isEmpty() : type != String.class && value.isEmpty())) {
            if (!ValueConstants.DEFAULT_NONE.equals(param.defaultValue())) {
                value = param.defaultValue();
            } else if (param.required()) {
                throw new MissingServletRequestParameterException(name, type.getSimpleName());
            } else {
                return null;
            }
        }
        if (type == String.class) {
            return value;
        }
        if (type == boolean.class || type == Boolean.class) {
            return Boolean.valueOf(value);
        }
        return number(value, type, form);
    }

    /** Shares Jersey's parameter name selection with the list argument resolver. */
    public static String name(String value, String name, MethodParameter parameter) {
        if (!value.isEmpty()) {
            return value;
        }
        return name.isEmpty() ? java.util.Objects.toString(parameter.getParameterName(), "") : name;
    }

    /** Matching and form binding both distinguish an absent content type from a supplied one. */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = "SERVLET_CONTENT_TYPE",
            justification = "Checks only for absence when matching @Consumes and binding forms. Never echoes the value.")
    public static boolean missingContentType(HttpServletRequest request) {
        return !StringUtils.hasLength(request.getContentType());
    }

    private static Number number(String value, Class<?> type, boolean form) {
        try {
            if (type == Long.class || type == long.class) {
                return Long.valueOf(value);
            }
            return Integer.valueOf(value);
        } catch (NumberFormatException invalid) {
            throw form ? new RestBadRequestException() : new RestNotFoundException();
        }
    }

    /**
     * Read a replayable or intact form before consulting the servlet's query-first
     * parameter map. Jersey used that map only when a filter had drained the entity.
     * Cache the decoded body once per request for multi-field forms such as consent.
     */
    private String formValue(HttpServletRequest request, String name) throws IOException {
        // Jersey matched requests without Content-Type but refused @FormParam binding
        // before invoking the resource. Use the surface's normal exception mapper.
        if (missingContentType(request)) {
            throw new IllegalStateException("Form parameters require a Content-Type");
        }
        @SuppressWarnings("unchecked")
        MultiValueMap<String, String> fields = (MultiValueMap<String, String>) request.getAttribute(FORM_FIELDS);
        if (fields == null) {
            // ServletServerHttpRequest ordinarily rebuilds forms without a query from
            // getParameterMap(), losing the distinction between "field" and "field=".
            var body = new PushbackInputStream(request.getInputStream());
            int first = body.read();
            if (first == -1) {
                return request.getParameter(name);
            }
            body.unread(first);
            fields = formReader.read(FORM_TYPE, new ServletServerHttpRequest(request) {
                @Override public InputStream getBody() { return body; }
            });
            request.setAttribute(FORM_FIELDS, fields);
        }
        return fields.getFirst(name);
    }
}
