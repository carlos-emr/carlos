/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The in-context request path the servlet container mapped: {@code servletPath + pathInfo}.
 *
 * <p>Security filters that decide by path must judge the path that will actually run. Tomcat
 * keeps {@link HttpServletRequest#getRequestURI()} exactly as the client sent it (percent-encoded,
 * with path parameters and dot segments), but maps the request, and since Struts 7.5 (S2-086,
 * CVE-2026-133642) Struts selects the action, from the decoded and normalised servlet path. For
 * {@code GET /carlos/tickler/%61ddTickler} the raw URI names no known action while
 * {@code addTickler} runs, and {@code /carlos/ws/%2e%2e/admin/x} starts with an exempt prefix while
 * {@code /admin/x} runs. Comparing against this path closes both gaps.
 *
 * <p>This is a request-dispatch helper for filters mapped on {@code REQUEST}; it does not read the
 * {@code jakarta.servlet.include.*} attributes.
 *
 * @since 2026-12-03
 */
public final class ContainerRequestPath {

    private ContainerRequestPath() {
    }

    /**
     * Returns the decoded, normalised path within the context, without the context path.
     *
     * @param request the current request
     * @return {@code servletPath + pathInfo}; when the container supplied neither (which Tomcat
     *         never does for a mapped request, but request doubles may), the raw request URI with
     *         the context path removed
     */
    public static String of(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        String pathInfo = request.getPathInfo();
        if ((servletPath == null || servletPath.isEmpty()) && pathInfo == null) {
            String uri = request.getRequestURI();
            String contextPath = request.getContextPath();
            if (uri == null) {
                return "";
            }
            return contextPath != null && uri.startsWith(contextPath)
                    ? uri.substring(contextPath.length())
                    : uri;
        }
        return (servletPath == null ? "" : servletPath) + (pathInfo == null ? "" : pathInfo);
    }
}
