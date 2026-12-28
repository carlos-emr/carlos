/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import org.springframework.core.MethodParameter;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodReturnValueHandler;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Looks the returned name up in the outcomes its handler declares.
 *
 * <p>This is the only return value handler of the pages. With Spring's own, a returned text would
 * be a view name, and {@code redirect:} or {@code forward:} in front of request text would choose
 * where the request goes.</p>
 *
 * @since 2026-12-28
 */
final class OutcomeReturnValueHandler implements HandlerMethodReturnValueHandler {

    private final PageHandlerMapping mapping;

    OutcomeReturnValueHandler(PageHandlerMapping mapping) {
        this.mapping = mapping;
    }

    @Override
    public boolean supportsReturnType(MethodParameter returnType) {
        return returnType.getParameterType() == String.class || returnType.getParameterType() == void.class;
    }

    @Override
    public void handleReturnValue(Object returned, MethodParameter returnType, ModelAndViewContainer container,
                                  NativeWebRequest webRequest) throws UndeclaredOutcomeException {
        if (returned == null || PageRoute.HANDLED.equals(returned)) {
            // The handler wrote the response, or decided that an empty one is the answer.
            container.setRequestHandled(true);
            return;
        }
        container.setView(mapping.route(returnType.getMethod()).outcome((String) returned));
    }
}
