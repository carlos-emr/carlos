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

/**
 * Makes a request the current page request of a test, for page controllers that are called without the servlet.
 * End with {@link #clear()}.
 *
 * @since 2026-12-29
 */
public final class PageRequests {

    private PageRequests() {
    }

    /** Replaces both. */
    public static void open(HttpServletRequest request, HttpServletResponse response) {
        clear();
        PageRequestContext.open(request, response, contextOf(request));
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
    }

    /**
     * Calls a handler of a controller, with the current request and response if it takes them.
     *
     * @param handler the name of the method, usually {@code execute}
     * @return the outcome
     */
    public static String call(Object controller, String handler) throws Exception {
        List<Method> found = Arrays.stream(controller.getClass().getMethods())
                .filter(method -> method.getName().equals(handler) && !method.isBridge()).toList();
        if (found.size() != 1) {
            throw new AssertionError(found.size() + " methods " + handler + " in " + controller.getClass().getName());
        }
        Object[] arguments = Arrays.stream(found.getFirst().getParameterTypes())
                .map(type -> type == HttpServletRequest.class ? PageRequestContext.current().request()
                        : PageRequestContext.current().response()).toArray();
        try {
            return (String) found.getFirst().invoke(controller, arguments);
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Error error) {
                throw error;
            }
            throw (Exception) failure.getCause();
        }
    }

    private static ServletContext contextOf(HttpServletRequest request) {
        return request == null ? null : request.getServletContext();
    }
}
