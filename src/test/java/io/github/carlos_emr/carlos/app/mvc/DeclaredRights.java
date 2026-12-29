/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.reflect.Method;
import java.util.List;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.method.HandlerMethod;

import io.github.carlos_emr.carlos.app.mvc.access.AccessInterceptor;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Asks for the right that a handler declares, as the page servlet does before it calls the handler.
 * A test that calls a handler directly does not go through this check.
 *
 * <pre>{@code
 * assertThatThrownBy(() -> DeclaredRights.check(controller, "save", rights, request))
 *         .isInstanceOf(SecurityException.class).hasMessageContaining("_admin");
 * }</pre>
 *
 * @since 2026-12-29
 */
public final class DeclaredRights {

    private DeclaredRights() {
    }

    /**
     * @param handler the name of the handler method
     * @param rights  who has which right, for example a mock
     * @param request holds the session of the user
     * @throws SecurityException if the user may not use the address; the servlet answers it with 403
     */
    public static void check(Object controller, String handler, SecurityInfoManager rights,
                             HttpServletRequest request) {
        Method method = handler(ClassUtils.getUserClass(controller), handler);
        if (AccessInterceptor.mark(method, ClassUtils.getUserClass(controller)).isEmpty()) {
            throw new AssertionError(method + " does not declare who may use it");
        }
        new AccessInterceptor(PageServletFixture.root(rights))
                .preHandle(request, null, new HandlerMethod(controller, method));
    }

    private static Method handler(Class<?> controller, String name) {
        List<Method> handlers = Stream.of(controller.getMethods())
                .filter(method -> method.getName().equals(name) && !method.isBridge()
                        && AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class))
                .toList();
        if (handlers.size() != 1) {
            throw new AssertionError(controller.getName() + " has " + handlers.size() + " handlers called " + name);
        }
        return handlers.getFirst();
    }
}
