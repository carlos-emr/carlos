/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Controller;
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
        check(controller, handler(typeOf(controller), handler), rights, request);
    }

    /**
     * The same for a controller with one handler, or with several that declare the same: for a test that asks
     * one thing of many controllers.
     */
    public static void check(Object controller, SecurityInfoManager rights, HttpServletRequest request) {
        check(controller, anyHandler(typeOf(controller)), rights, request);
    }

    private static void check(Object controller, Method handler, SecurityInfoManager rights,
                              HttpServletRequest request) {
        Class<?> type = typeOf(controller);
        if (AccessInterceptor.mark(handler, type).isEmpty()) {
            throw new AssertionError(handler + " does not declare who may use it");
        }
        new AccessInterceptor(PageServletFixture.root(rights)).preHandle(request, null,
                new HandlerMethod(controller, handler) {
                    @Override
                    public Class<?> getBeanType() {
                        return type;
                    }
                });
    }

    /** The class of the controller, also if a test made a subclass of it to replace something. */
    static Class<?> typeOf(Object controller) {
        Class<?> own = ClassUtils.getUserClass(controller);
        for (Class<?> type = own; type != null; type = type.getSuperclass()) {
            if (type.isAnnotationPresent(PageController.class) || type.isAnnotationPresent(Controller.class)) {
                return type;
            }
        }
        return own;
    }

    static Method handler(Class<?> controller, String name) {
        List<Method> handlers = handlers(controller).stream().filter(method -> method.getName().equals(name)).toList();
        if (handlers.size() != 1) {
            throw new AssertionError(controller.getName() + " has " + handlers.size() + " handlers called " + name);
        }
        return handlers.getFirst();
    }

    /** The first handler of a controller whose handlers all declare the same right and the same HTTP methods. */
    static Method anyHandler(Class<?> controller) {
        List<Method> handlers = handlers(controller);
        Set<String> declared = handlers.stream()
                .map(method -> DeclaredMethods.of(method) + " " + AccessInterceptor.mark(method, controller)
                        .map(mark -> mark.synthesize().toString()).orElse("nothing"))
                .collect(Collectors.toSet());
        if (declared.size() != 1) {
            throw new AssertionError(controller.getName() + " declares " + declared + ": say which handler is meant");
        }
        return handlers.getFirst();
    }

    private static List<Method> handlers(Class<?> controller) {
        return Stream.of(controller.getMethods())
                .filter(method -> !method.isBridge() && AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class))
                .sorted(Comparator.comparing(Method::getName)).toList();
    }
}
