/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Gives a handler method the request and the response.
 *
 * <p>Nothing else is supported. Spring's own list ends with a resolver that fills any object from
 * the request parameters, which would let a caller set the fields of whatever type a handler
 * happens to ask for.</p>
 *
 * @since 2026-12-28
 */
final class ServletArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == HttpServletRequest.class
                || parameter.getParameterType() == HttpServletResponse.class;
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        return parameter.getParameterType() == HttpServletRequest.class
                ? webRequest.getNativeRequest(HttpServletRequest.class)
                : webRequest.getNativeResponse(HttpServletResponse.class);
    }
}
