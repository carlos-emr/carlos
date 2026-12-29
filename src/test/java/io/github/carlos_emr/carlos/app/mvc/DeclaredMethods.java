/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * The HTTP methods that a handler declares. The page servlet answers every other one with 405 and
 * does not call the handler; a test that calls a handler directly does not go through this.
 *
 * <pre>{@code
 * DeclaredMethods.refuse(controller, "save", request, response);
 *
 * assertThat(response.getStatus()).isEqualTo(405);
 * }</pre>
 *
 * @since 2026-12-29
 */
public final class DeclaredMethods {

    private DeclaredMethods() {
    }

    /**
     * Answers a request with a method that the handler does not take, as the page servlet does.
     *
     * @param handler the name of the handler method
     * @throws AssertionError if the handler takes the method of the request
     */
    public static void refuse(Object controller, String handler, HttpServletRequest request,
                              HttpServletResponse response) throws IOException {
        Set<String> declared = of(DeclaredRights.typeOf(controller), handler);
        if (declared.contains(request.getMethod())) {
            throw new AssertionError(handler + " of " + controller + " takes " + request.getMethod());
        }
        response.setHeader("Allow", String.join(", ", declared));
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    /**
     * @param handler the name of the handler method
     * @return the declared methods in the order of Spring's enumeration; HEAD comes with GET
     */
    public static Set<String> of(Class<?> controller, String handler) {
        return of(DeclaredRights.handler(controller, handler));
    }

    /** What {@link #of(Class, String)} says for a handler method that the test has already. */
    public static Set<String> of(Method handler) {
        Set<String> methods = new LinkedHashSet<>();
        Stream.of(AnnotatedElementUtils.findMergedAnnotation(handler, RequestMapping.class).method()).sorted()
                .forEach(method -> {
                    methods.add(method.name());
                    if (method == RequestMethod.GET) {
                        methods.add(RequestMethod.HEAD.name());
                    }
                });
        return methods;
    }
}
