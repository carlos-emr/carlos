/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.nio.charset.StandardCharsets;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.server.RequestPath;
import org.springframework.web.util.UriUtils;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;

/**
 * The path one dispatch is for: the path the container decoded and normalised, which is also the
 * one the security filters judged.
 *
 * <p>Spring would read the raw request address and decode it itself. The two readings can differ
 * ({@code /a//b}, an escaped percent sign), and then a filter would have judged one address while
 * another one ran. The container's path is therefore the only one used here, and it is escaped once
 * before it is given to Spring so that nothing is decoded twice.</p>
 *
 * @since 2026-12-28
 */
public final class PagePath {

    private PagePath() {
    }

    /**
     * The decoded path within the application. Inside a page's include it is the included address,
     * not the address of the page around it.
     */
    public static String of(HttpServletRequest request) {
        if (isIncluded(request)) {
            return text(request.getAttribute(RequestDispatcher.INCLUDE_SERVLET_PATH))
                    + text(request.getAttribute(RequestDispatcher.INCLUDE_PATH_INFO));
        }
        return ContainerRequestPath.of(request);
    }

    /** Whether this dispatch is an include, whose output becomes part of another page. */
    static boolean isIncluded(HttpServletRequest request) {
        return request.getAttribute(RequestDispatcher.INCLUDE_SERVLET_PATH) != null
                || request.getAttribute(RequestDispatcher.INCLUDE_PATH_INFO) != null;
    }

    /** The same path in the form Spring's address patterns are matched against. */
    static RequestPath parse(HttpServletRequest request) {
        // A semicolon is legal in an encoded path, where it starts a path parameter. In a decoded
        // path it is an ordinary character of the name, so it is escaped as well.
        String encoded = UriUtils.encodePath(of(request), StandardCharsets.UTF_8).replace(";", "%3B");
        return RequestPath.parse(encoded, null);
    }

    private static String text(Object attribute) {
        return attribute == null ? "" : attribute.toString();
    }
}
