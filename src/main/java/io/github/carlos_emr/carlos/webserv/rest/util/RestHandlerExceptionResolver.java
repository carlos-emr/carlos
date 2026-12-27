/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.GeneralExceptionMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.GenericHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Sole {@link HandlerExceptionResolver} for each isolated CARLOS REST {@code DispatcherServlet}.
 *
 * <p>Replaces Spring's {@code DefaultHandlerExceptionResolver} so {@code response.sendError()} is
 * never invoked (preventing Tomcat HTML error pages, mirroring Jersey's
 * {@code RESPONSE_SET_STATUS_OVER_SEND_ERROR = true}), mirrors JAX-RS exception-mapper specificity
 * and parameter-binding status codes ({@code 404} for unconvertible {@code @PathVariable} or query
 * {@code @RequestParam}, {@code 400} for form parameters), and preserves unmapped-exception
 * propagation when no catch-all mapper is registered.</p>
 *
 * @since 2026-12-27
 */
public final class RestHandlerExceptionResolver implements HandlerExceptionResolver {

    private record RegisteredMapper(Class<? extends Throwable> type, RestExceptionMapper<?> mapper) { }

    private final List<RegisteredMapper> specificMappers;
    private final RestExceptionMapper<Exception> catchAllMapper;
    private final GeneralExceptionMapper generalMapper;
    private final List<HttpMessageConverter<?>> converters;

    /**
     * Builds an exception resolver for one REST surface.
     *
     * @param mappers List of surface-specific {@link RestExceptionMapper} beans
     * @param converters List of surface-specific {@link HttpMessageConverter}s
     */
    @SuppressWarnings("unchecked")
    public RestHandlerExceptionResolver(List<RestExceptionMapper<?>> mappers,
                                        List<HttpMessageConverter<?>> converters) {
        this.converters = List.copyOf(converters);
        List<RegisteredMapper> specific = new ArrayList<>();
        RestExceptionMapper<Exception> catchAll = null;
        GeneralExceptionMapper general = null;
        for (RestExceptionMapper<?> mapper : mappers) {
            if (mapper instanceof GeneralExceptionMapper gm) {
                general = gm;
                catchAll = gm;
                continue;
            }
            Class<? extends Throwable> handled = resolveExceptionType(mapper.getClass());
            if (handled == Exception.class || handled == Throwable.class) {
                catchAll = (RestExceptionMapper<Exception>) mapper;
            } else {
                specific.add(new RegisteredMapper(handled, mapper));
            }
        }
        this.specificMappers = List.copyOf(specific);
        this.catchAllMapper = catchAll;
        this.generalMapper = general;
    }

    @Override
    public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response,
                                         Object handler, Exception ex) {
        try {
            // 1. Unwrap HttpMessageNotReadableException caused by RestHttpException (e.g., JAXB 400/413)
            //    or Jackson parse exceptions.
            if (ex instanceof HttpMessageNotReadableException readable) {
                RestHttpException nestedHttp = findCause(readable, RestHttpException.class);
                if (nestedHttp != null) {
                    return writeRestHttpException(request, response, nestedHttp);
                }
                Throwable jackson = findJacksonParseCause(readable);
                if (jackson instanceof Exception jacksonEx && catchAllMapper != null) {
                    return writeEntity(request, response, catchAllMapper.toResponse(jacksonEx));
                }
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return new ModelAndView();
            }

            // 2. Explicit RestHttpException (replaces JAX-RS WebApplicationException).
            if (ex instanceof RestHttpException httpEx) {
                return writeRestHttpException(request, response, httpEx);
            }

            // 3. Most-specific registered RestExceptionMapper (exact JAX-RS specificity).
            ResponseEntity<?> mapped = invokeMostSpecificMapper(ex);
            if (mapped != null) {
                return writeEntity(request, response, mapped);
            }

            // 4. Spring MVC protocol & parameter-binding exceptions (setStatus only — never sendError).
            ModelAndView protocolResult = resolveProtocolException(request, response, ex);
            if (protocolResult != null) {
                return protocolResult;
            }

            // 5. Surface catch-all mapper (GeneralExceptionMapper), if registered.
            if (catchAllMapper != null) {
                return writeEntity(request, response, catchAllMapper.toResponse(ex));
            }

            // 6. No mapper registered: let exception propagate (e.g., CarlosRestTestBase default).
            return null;
        } catch (IOException ioEx) {
            throw new IllegalStateException("Failed to write REST error response", ioEx);
        }
    }

    /**
     * Writes an explicit {@link ResponseEntity} directly to the servlet response using this surface's
     * message converters without calling {@code sendError()}.
     *
     * @param response HttpServletResponse the active servlet response
     * @param entity ResponseEntity the status, headers, and optional body to write
     * @throws IOException if serialization fails
     */
    public void writeResponseEntity(HttpServletResponse response, ResponseEntity<?> entity) throws IOException {
        writeEntity(null, response, entity);
    }

    /**
     * Sanitizes (if a {@link GeneralExceptionMapper} is registered) and writes a
     * {@link RestHttpException} thrown by a pre-dispatch filter.
     *
     * @param response HttpServletResponse the active servlet response
     * @param httpEx RestHttpException the refusal thrown by the filter
     * @throws IOException if serialization fails
     */
    public void resolveRestHttpException(HttpServletResponse response, RestHttpException httpEx) throws IOException {
        writeRestHttpException(null, response, httpEx);
    }

    private ModelAndView writeRestHttpException(HttpServletRequest request, HttpServletResponse response,
                                                RestHttpException httpEx) throws IOException {
        ResponseEntity<?> entity = generalMapper != null
                ? generalMapper.sanitizeRestHttpException(httpEx)
                : httpEx.getResponse();
        return writeEntity(request, response, entity);
    }

    private ModelAndView resolveProtocolException(HttpServletRequest request, HttpServletResponse response,
                                                  Exception ex) {
        if (ex instanceof NoHandlerFoundException || ex instanceof NoResourceFoundException) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return new ModelAndView();
        }
        if (ex instanceof HttpRequestMethodNotSupportedException methodEx) {
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            Set<HttpMethod> supported = methodEx.getSupportedHttpMethods();
            if (supported != null && !supported.isEmpty()) {
                String allow = supported.stream().map(HttpMethod::name).collect(Collectors.joining(", "));
                response.setHeader(HttpHeaders.ALLOW, allow);
            }
            return new ModelAndView();
        }
        if (ex instanceof HttpMediaTypeNotAcceptableException) {
            response.setStatus(HttpServletResponse.SC_NOT_ACCEPTABLE);
            return new ModelAndView();
        }
        if (ex instanceof HttpMediaTypeNotSupportedException) {
            response.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
            return new ModelAndView();
        }
        if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
            response.setStatus(statusForTypeMismatch(request, mismatch));
            return new ModelAndView();
        }
        if (ex instanceof MissingServletRequestParameterException || ex instanceof ServletRequestBindingException) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return new ModelAndView();
        }
        return null;
    }

    /**
     * Matches JAX-RS §3.2 parameter binding failure statuses: unconvertible {@code @PathParam} and
     * {@code @QueryParam} return {@code 404}, while unconvertible {@code @FormParam} returns {@code 400}.
     */
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = {"SERVLET_CONTENT_TYPE", "SERVLET_QUERY_STRING"},
            justification = "Reads Content-Type and query string solely to choose JAX-RS 404 vs 400 status on parameter type mismatch; never echoes or authorizes based on header values")
    private static int statusForTypeMismatch(HttpServletRequest request,
                                             MethodArgumentTypeMismatchException mismatch) {
        MethodParameter param = mismatch.getParameter();
        if (param.hasParameterAnnotation(PathVariable.class)) {
            return HttpServletResponse.SC_NOT_FOUND;
        }
        if (param.hasParameterAnnotation(RequestParam.class)) {
            if (RestDispatchRequestWrapper.isFormUrlEncoded(request.getContentType())) {
                String query = request.getQueryString();
                String name = mismatch.getName();
                boolean inQuery = query != null && !query.isEmpty()
                        && RestDispatchRequestWrapper.decodeQuery(query).containsKey(name);
                return inQuery ? HttpServletResponse.SC_NOT_FOUND : HttpServletResponse.SC_BAD_REQUEST;
            }
            return HttpServletResponse.SC_NOT_FOUND;
        }
        return HttpServletResponse.SC_BAD_REQUEST;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private ResponseEntity<?> invokeMostSpecificMapper(Throwable ex) {
        RegisteredMapper best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (RegisteredMapper candidate : specificMappers) {
            int dist = inheritanceDistance(ex.getClass(), candidate.type());
            if (dist >= 0 && dist < bestDistance) {
                bestDistance = dist;
                best = candidate;
            }
        }
        if (best == null) {
            return null;
        }
        return ((RestExceptionMapper) best.mapper()).toResponse(ex);
    }

    private static int inheritanceDistance(Class<?> actual, Class<?> target) {
        if (!target.isAssignableFrom(actual)) {
            return -1;
        }
        int distance = 0;
        Class<?> current = actual;
        while (current != null && current != target) {
            current = current.getSuperclass();
            distance++;
        }
        return current == target ? distance : Integer.MAX_VALUE - 1;
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Throwable> resolveExceptionType(Class<?> mapperClass) {
        ResolvableType resolved = ResolvableType.forClass(mapperClass).as(RestExceptionMapper.class).getGeneric(0);
        Class<?> raw = resolved.resolve();
        if (raw != null && Throwable.class.isAssignableFrom(raw)) {
            return (Class<? extends Throwable>) raw;
        }
        for (Type iface : mapperClass.getGenericInterfaces()) {
            if (iface instanceof ParameterizedType pt && pt.getRawType() == RestExceptionMapper.class
                    && pt.getActualTypeArguments()[0] instanceof Class<?> arg
                    && Throwable.class.isAssignableFrom(arg)) {
                return (Class<? extends Throwable>) arg;
            }
        }
        return Exception.class;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private ModelAndView writeEntity(HttpServletRequest request, HttpServletResponse response,
                                     ResponseEntity<?> entity) throws IOException {
        response.setStatus(entity.getStatusCode().value());
        HttpHeaders headers = entity.getHeaders();
        MediaType contentType = headers.getContentType();
        headers.forEach((name, values) -> {
            if (io.github.carlos_emr.carlos.utility.AsciiStrings.equalsIgnoreCase(HttpHeaders.CONTENT_TYPE, name)) {
                return;
            }
            for (String value : values) {
                response.addHeader(name, value);
            }
        });
        Object body = entity.getBody();
        if (body == null) {
            if (contentType != null) {
                response.setContentType(contentType.toString());
            }
            return new ModelAndView();
        }
        MediaType targetType = contentType != null ? contentType : negotiateMediaType(request, body);
        if (contentType != null) {
            response.setContentType(contentType.toString());
        }
        ServletServerHttpResponse output = new ServletServerHttpResponse(response);
        for (HttpMessageConverter converter : converters) {
            if (converter instanceof GenericHttpMessageConverter generic) {
                if (generic.canWrite(body.getClass(), body.getClass(), targetType)) {
                    generic.write(body, body.getClass(), targetType, output);
                    output.flush();
                    return new ModelAndView();
                }
            } else if (converter.canWrite(body.getClass(), targetType)) {
                converter.write(body, targetType, output);
                output.flush();
                return new ModelAndView();
            }
        }
        throw new IllegalStateException("No HttpMessageConverter for error body type "
                + body.getClass().getName() + " and media type " + targetType);
    }

    @SuppressWarnings("unchecked")
    private MediaType negotiateMediaType(HttpServletRequest request, Object body) {
        Class<?> bodyClass = body.getClass();
        List<MediaType> accepted = parseAcceptedMediaTypes(request);
        Set<MediaType> producible = request == null ? null
                : (Set<MediaType>) request.getAttribute(
                        org.springframework.web.servlet.HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE);

        if (producible != null && !producible.isEmpty()) {
            for (MediaType accept : accepted) {
                for (MediaType candidate : producible) {
                    if (accept.isCompatibleWith(candidate) && canAnyConverterWrite(bodyClass, candidate)) {
                        return candidate.isConcrete() ? candidate : fallbackConcreteType(body);
                    }
                }
            }
        }
        for (MediaType accept : accepted) {
            if (accept.isConcrete() && canAnyConverterWrite(bodyClass, accept)) {
                return accept;
            }
        }
        return fallbackConcreteType(body);
    }

    private static List<MediaType> parseAcceptedMediaTypes(HttpServletRequest request) {
        if (request == null) {
            return List.of(MediaType.ALL);
        }
        java.util.Enumeration<String> headerValues = request.getHeaders(HttpHeaders.ACCEPT);
        List<MediaType> parsed = new ArrayList<>();
        if (headerValues != null) {
            while (headerValues.hasMoreElements()) {
                String value = headerValues.nextElement();
                if (value != null && !value.isBlank()) {
                    try {
                        parsed.addAll(MediaType.parseMediaTypes(value));
                    } catch (org.springframework.http.InvalidMediaTypeException ignored) {
                        // Ignore malformed Accept tokens and continue negotiating.
                    }
                }
            }
        }
        if (parsed.isEmpty()) {
            return List.of(MediaType.ALL);
        }
        org.springframework.util.MimeTypeUtils.sortBySpecificity(parsed);
        parsed.sort(java.util.Comparator.comparingDouble(MediaType::getQualityValue).reversed());
        return parsed;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private boolean canAnyConverterWrite(Class<?> bodyClass, MediaType mediaType) {
        for (HttpMessageConverter converter : converters) {
            if (converter instanceof GenericHttpMessageConverter generic) {
                if (generic.canWrite(bodyClass, bodyClass, mediaType)) {
                    return true;
                }
            } else if (converter.canWrite(bodyClass, mediaType)) {
                return true;
            }
        }
        return false;
    }

    private static MediaType fallbackConcreteType(Object body) {
        return body instanceof String ? MediaType.TEXT_PLAIN : MediaType.APPLICATION_JSON;
    }

    private static <T extends Throwable> T findCause(Throwable root, Class<T> target) {
        Throwable current = root;
        for (int depth = 0; current != null && depth < 16; depth++, current = current.getCause()) {
            if (target.isInstance(current)) {
                return target.cast(current);
            }
        }
        return null;
    }

    private static Throwable findJacksonParseCause(Throwable root) {
        Throwable current = root;
        for (int depth = 0; current != null && depth < 16; depth++, current = current.getCause()) {
            if (current instanceof com.fasterxml.jackson.core.exc.StreamReadException
                    || current instanceof com.fasterxml.jackson.databind.exc.MismatchedInputException) {
                return current;
            }
        }
        return null;
    }
}
