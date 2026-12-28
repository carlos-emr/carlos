/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.Locale;
import java.util.Objects;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.method.HandlerMethod;

/**
 * The page request the current thread is answering.
 *
 * <p>The page servlet opens one before it creates the controller and closes it when the answer is
 * complete. A page that includes another page has two: the inner one is current until the include
 * returns. It belongs to one thread and must not be handed to another.</p>
 *
 * <p>Code that can be given the request should be given it. This is for code that is also called
 * where there is no request, and asks {@link #current()} to find out.</p>
 *
 * @since 2026-12-28
 */
public final class PageRequestContext implements AutoCloseable {

    private static final ThreadLocal<PageRequestContext> CURRENT = new ThreadLocal<>();

    private final PageRequestContext outer;
    private final HttpServletRequest request;
    private final HttpServletResponse response;
    private final ServletContext servletContext;
    private Locale language;
    private HandlerMethod handler;

    private PageRequestContext(HttpServletRequest request, HttpServletResponse response, ServletContext servletContext) {
        this.outer = CURRENT.get();
        this.request = request;
        this.response = response;
        this.servletContext = servletContext;
    }

    /** Makes a request the current one until the returned object is closed. */
    public static PageRequestContext open(HttpServletRequest request, HttpServletResponse response,
                                          ServletContext servletContext) {
        PageRequestContext context = new PageRequestContext(request, response, servletContext);
        CURRENT.set(context);
        return context;
    }

    /**
     * Replaces the current response until the returned object is closed, to catch what an include
     * writes. Everything else stays as it is; there may be no page request at all.
     */
    public static PageRequestContext openFor(HttpServletResponse response) {
        PageRequestContext around = CURRENT.get();
        if (around == null) {
            return open(null, response, null);
        }
        PageRequestContext context = open(around.request, response, around.servletContext);
        context.language = around.language;
        context.handler = around.handler;
        return context;
    }

    /** The page request of this thread, or {@code null} outside of one. */
    public static PageRequestContext current() {
        return CURRENT.get();
    }

    public HttpServletRequest request() {
        return request;
    }

    public HttpServletResponse response() {
        return response;
    }

    public ServletContext servletContext() {
        return servletContext;
    }

    /** The language of messages and numbers: the browser's, unless the user chose another one. */
    public Locale language() {
        if (language != null) {
            return language;
        }
        return request == null ? Locale.getDefault() : request.getLocale();
    }

    void language(Locale chosen) {
        this.language = Objects.requireNonNull(chosen);
    }

    /** The page's handler; {@code null} until it is found. */
    HandlerMethod handler() {
        return handler;
    }

    void handler(HandlerMethod found) {
        this.handler = found;
    }

    @Override
    public void close() {
        if (outer == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(outer);
        }
    }
}
