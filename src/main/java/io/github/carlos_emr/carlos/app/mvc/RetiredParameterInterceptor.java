/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.ArrayUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.mvc.condition.NameValueExpression;
import org.springframework.web.servlet.mvc.condition.ParamsRequestCondition;
import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Refuses a request with a parameter that its address no longer takes, for example
 * {@code params = "!method"}. Going on without it would do something else than the caller meant.
 *
 * <p>Spring would look at the parameters to find the handler, so before anybody has asked whether the
 * user may use the address.</p>
 *
 * @since 2026-12-31
 */
final class RetiredParameterInterceptor implements HandlerInterceptor {

    private static final Logger LOGGER = LogManager.getLogger(RetiredParameterInterceptor.class);

    private final Map<Method, List<NameValueExpression<String>>> retired = new ConcurrentHashMap<>();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (retired.computeIfAbsent(((HandlerMethod) handler).getMethod(), RetiredParameterInterceptor::declaredFor)
                .stream().noneMatch(parameter -> isSent(parameter, request))) {
            return true;
        }
        LOGGER.warn("Refused a request to {} with a parameter the address no longer takes",
                LogSafe.sanitize(PagePath.of(request)));
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return false;
    }

    /** What {@link PageDeclaration} lets a handler declare: names, and values of a name. */
    private static List<NameValueExpression<String>> declaredFor(Method handler) {
        RequestMapping declared = AnnotatedElementUtils.findMergedAnnotation(handler, RequestMapping.class);
        return declared == null ? List.of()
                : List.copyOf(new ParamsRequestCondition(declared.params()).getExpressions());
    }

    /** Looks at every value: an address and its form can each bring one. */
    private static boolean isSent(NameValueExpression<String> parameter, HttpServletRequest request) {
        return parameter.getValue() == null ? WebUtils.hasSubmitParameter(request, parameter.getName())
                : ArrayUtils.contains(request.getParameterValues(parameter.getName()), parameter.getValue());
    }
}
