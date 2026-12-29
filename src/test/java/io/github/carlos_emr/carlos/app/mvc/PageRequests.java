/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Makes a request the current page request of a test, for page controllers that are called without the servlet.
 * End with {@link #clear()}.
 *
 * @since 2026-12-29
 */
public final class PageRequests {

    private PageRequests() {
    }

    /** Replaces both. Like the page servlet, this makes the request known to Spring as well. */
    public static void open(HttpServletRequest request, HttpServletResponse response) {
        clear();
        PageRequestContext.open(request, response, contextOf(request));
        if (request != null) {
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
        }
    }

    /** Replaces the request and keeps the response. */
    public static void request(HttpServletRequest request) {
        PageRequestContext page = PageRequestContext.current();
        open(request, page == null ? null : page.response());
    }

    /** Replaces the response and keeps the request. */
    public static void response(HttpServletResponse response) {
        PageRequestContext page = PageRequestContext.current();
        open(page == null ? null : page.request(), response);
    }

    /** Leaves the thread without a page request. */
    public static void clear() {
        for (PageRequestContext page = PageRequestContext.current(); page != null; page = PageRequestContext.current()) {
            page.close();
        }
        RequestContextHolder.resetRequestAttributes();
    }

    /**
     * Calls a handler of a controller with what it takes of the two.
     *
     * @param handler the name of the method, usually {@code execute}
     * @return the outcome
     */
    public static String call(Object controller, String handler, HttpServletRequest request,
                              HttpServletResponse response) throws Exception {
        Method method = handler(controller.getClass(), handler);
        Object[] arguments = Arrays.stream(method.getParameterTypes())
                .map(type -> type == HttpServletRequest.class ? request : response).toArray();
        try {
            return (String) method.invoke(controller, arguments);
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Error error) {
                throw error;
            }
            throw (Exception) failure.getCause();
        }
    }

    /** The only public method of this name. */
    public static Method handler(Class<?> controller, String name) {
        List<Method> found = Arrays.stream(controller.getMethods())
                .filter(method -> method.getName().equals(name) && !method.isBridge()).toList();
        if (found.size() != 1) {
            throw new AssertionError(found.size() + " methods " + name + " in " + controller.getName());
        }
        return found.getFirst();
    }

    private static ServletContext contextOf(HttpServletRequest request) {
        return request == null ? null : request.getServletContext();
    }
}
