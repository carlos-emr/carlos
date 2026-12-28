/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The request and response of the page this thread is answering, for code that is not given them.
 *
 * @since 2026-12-28
 */
public final class CurrentRequest {

    private CurrentRequest() {
    }

    /** @throws IllegalStateException outside of a page request */
    public static HttpServletRequest getRequest() {
        return page().request();
    }

    /** @throws IllegalStateException outside of a page request */
    public static HttpServletResponse getResponse() {
        return page().response();
    }

    /** @throws IllegalStateException outside of a page request */
    public static ServletContext getServletContext() {
        return page().servletContext();
    }

    private static PageRequestContext page() {
        PageRequestContext page = PageRequestContext.current();
        if (page == null) {
            throw new IllegalStateException("No page request is being answered by this thread");
        }
        return page;
    }
}
