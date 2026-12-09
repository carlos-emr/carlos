/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Canonical container-path and context-path utilities for servlet filters and actions.
 *
 * <p>Security filters that decide by path must judge the path that will actually run. Tomcat
 * keeps {@link HttpServletRequest#getRequestURI()} exactly as the client sent it (percent-encoded,
 * with path parameters and dot segments), but maps the request, and Struts selects the action,
 * from the decoded and normalised servlet path. For {@code GET /carlos/tickler/%61ddTickler} the raw
 * URI names no known action while {@code addTickler} runs, and {@code /carlos/ws/%2e%2e/admin/x}
 * starts with an exempt prefix while {@code /admin/x} runs; both were already true under Struts 7.4.
 * Struts 7.5 (S2-086) goes further and maps from {@code servletPath + pathInfo} alone, so
 * {@code /carlos/tickler/addTickler;.ico}, which 7.4 refused, now runs {@code addTickler} while its
 * raw URI ends in {@code .ico}. Comparing against this path closes all three gaps.
 *
 * <p>Application-generated destinations (redirects, cookie paths, injected script bases) must also
 * derive their context prefix from the container's configured {@link ServletContext#getContextPath()}
 * rather than raw request-derived prefixes, so malformed or non-canonical request paths cannot
 * steer a local destination into a scheme-relative or off-site URL.</p>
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
     * @param request HttpServletRequest the current request
     * @return String {@code servletPath + pathInfo}; when the container supplied neither (which
     *         Tomcat never does for a mapped request, but request doubles may), the request URI
     *         with the context path stripped at a segment boundary and path parameters removed
     */
    public static String of(HttpServletRequest request) {
        if (request == null) {
            return "";
        }
        String servletPath = request.getServletPath();
        String pathInfo = request.getPathInfo();
        if ((servletPath == null || servletPath.isEmpty()) && pathInfo == null) {
            String uri = request.getRequestURI();
            if (uri == null) {
                return "";
            }
            String contextPath = contextPath(request);
            String stripped = stripContextPathAtSegmentBoundary(uri, contextPath);
            String withoutContext = stripped != null ? stripped : uri;
            return stripPathParameters(withoutContext);
        }
        return (servletPath == null ? "" : servletPath) + (pathInfo == null ? "" : pathInfo);
    }

    /**
     * Returns the configured context path from a {@link ServletContext}, normalised to {@code ""}
     * for the root context or a canonical {@code /segment} prefix, or {@code null} when no
     * {@link ServletContext} is available.
     *
     * @param servletContext ServletContext the servlet context (may be {@code null})
     * @return String canonical context path, or {@code null} when {@code servletContext} is null
     */
    public static String configuredContextPath(ServletContext servletContext) {
        if (servletContext == null) {
            return null;
        }
        return normalizeContextPath(servletContext.getContextPath());
    }

    /**
     * Resolves the canonical context path for {@code request}, preferring the configured
     * {@link ServletContext#getContextPath()} over {@link HttpServletRequest#getContextPath()}.
     *
     * <p>When a non-empty configured context path is present on the {@link ServletContext}, it is
     * always returned. When the {@link ServletContext} is absent or reports the root context
     * {@code ""}, a request-derived context path is accepted only if it is strictly canonical
     * (starts with a single {@code /}, no {@code //}, no path parameters, escapes, backslashes,
     * dot segments or control characters); any malformed or scheme-relative prefix fails closed to
     * {@code ""}.</p>
     *
     * @param request HttpServletRequest the current HTTP request (may be {@code null})
     * @return String canonical context path ({@code ""} for root, or {@code /segment...})
     */
    public static String contextPath(HttpServletRequest request) {
        return contextPath(null, request);
    }

    /**
     * Resolves the canonical context path using an explicitly captured {@code configuredContextPath}
     * (from {@code FilterConfig.getServletContext()}) when available, otherwise falling back to
     * {@link #contextPath(HttpServletRequest)}.
     *
     * @param configuredContextPath String context path captured during filter initialization, or
     *                              {@code null} if not initialized with a {@link ServletContext}
     * @param request               HttpServletRequest the current HTTP request (may be {@code null})
     * @return String canonical context path ({@code ""} for root, or {@code /segment...})
     */
    public static String contextPath(String configuredContextPath, HttpServletRequest request) {
        if (configuredContextPath != null) {
            return normalizeContextPath(configuredContextPath);
        }
        if (request == null) {
            return "";
        }
        ServletContext servletContext = request.getServletContext();
        String scPath = servletContext == null ? null : normalizeContextPath(servletContext.getContextPath());
        if (scPath != null && !scPath.isEmpty()) {
            return scPath;
        }
        String reqContext = request.getContextPath();
        return normalizeContextPath(reqContext);
    }

    /**
     * Builds a safe same-origin local application path (for redirects or links) by prefixing
     * {@code pathWithinContext} with the canonical context path of {@code request}.
     *
     * @param request           HttpServletRequest the current HTTP request
     * @param pathWithinContext String context-relative destination starting with a single {@code /}
     * @return String validated same-origin path guaranteed not to start with {@code //} or contain CR/LF
     * @throws IllegalArgumentException if {@code pathWithinContext} is not a safe relative application path
     */
    public static String localPath(HttpServletRequest request, String pathWithinContext) {
        return localPath(contextPath(request), pathWithinContext);
    }

    /**
     * Builds a safe same-origin local application path from an already-resolved context path.
     *
     * @param contextPath       String canonical context path ({@code ""} or {@code /segment...})
     * @param pathWithinContext String context-relative destination starting with a single {@code /}
     * @return String validated same-origin path guaranteed not to start with {@code //} or contain CR/LF
     * @throws IllegalArgumentException if {@code pathWithinContext} is not a safe relative application path
     */
    public static String localPath(String contextPath, String pathWithinContext) {
        if (pathWithinContext == null
                || !pathWithinContext.startsWith("/")
                || pathWithinContext.startsWith("//")
                || pathWithinContext.startsWith("/\\")
                || containsControlChar(pathWithinContext)) {
            throw new IllegalArgumentException("Destination must be a safe single-slash local path");
        }
        return normalizeContextPath(contextPath) + pathWithinContext;
    }

    /**
     * Normalises a candidate context path to {@code ""} (root) or a validated canonical prefix.
     * Any non-canonical value (such as {@code //evil.com}, {@code /carlos;x=1}, {@code /%63arlos},
     * or values with dot segments, backslashes, or control characters) is rejected and returns {@code ""}.
     *
     * @param rawContextPath String candidate context path
     * @return String canonical context path ({@code ""} for root or invalid input)
     */
    public static String normalizeContextPath(String rawContextPath) {
        if (rawContextPath == null || rawContextPath.isEmpty() || "/".equals(rawContextPath)) {
            return "";
        }
        return isCanonicalContextPath(rawContextPath) ? rawContextPath : "";
    }

    /**
     * Reports whether {@code candidate} is a canonical servlet context path per Jakarta Servlet
     * rules: either empty (root context) or starting with a single {@code /}, not ending with
     * {@code /}, and free of repeated slashes, path parameters, percent-escapes, backslashes,
     * dot segments, and control characters.
     *
     * @param candidate String the candidate context path
     * @return boolean {@code true} when {@code candidate} is strictly canonical
     */
    public static boolean isCanonicalContextPath(String candidate) {
        if (candidate == null) {
            return false;
        }
        if (candidate.isEmpty()) {
            return true;
        }
        if (!candidate.startsWith("/") || candidate.endsWith("/") || candidate.contains("//")) {
            return false;
        }
        for (int i = 0; i < candidate.length(); i++) {
            char c = candidate.charAt(i);
            if (c == ';' || c == '%' || c == '\\' || c == '?' || c == '#' || isControlChar(c)) {
                return false;
            }
        }
        for (String segment : candidate.substring(1).split("/", -1)) {
            if (".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Validates that {@code rawUri} begins with {@code contextPath} on a path segment boundary
     * (end of URI, {@code /}, or {@code ;}) and returns the remainder below the context path.
     *
     * <p>For a non-root context {@code /carlos}:
     * <ul>
     *   <li>{@code /carlos} → {@code ""}</li>
     *   <li>{@code /carlos/login} → {@code "/login"}</li>
     *   <li>{@code /carlos;jsessionid=ABC} → {@code ";jsessionid=ABC"}</li>
     *   <li>{@code /carlos2/login}, {@code //carlos/login}, {@code /other/login} → {@code null} (mismatch)</li>
     * </ul>
     * For the root context {@code ""}: {@code rawUri} must start with {@code /} (otherwise {@code null}).</p>
     *
     * @param rawUri      String the raw request URI
     * @param contextPath String canonical context path ({@code ""} or {@code /segment...})
     * @return String the path below {@code contextPath}, or {@code null} when {@code rawUri} does
     *         not match {@code contextPath} at a segment boundary
     */
    public static String stripContextPathAtSegmentBoundary(String rawUri, String contextPath) {
        if (rawUri == null) {
            return null;
        }
        String safeContext = normalizeContextPath(contextPath);
        if (safeContext.isEmpty()) {
            return rawUri.startsWith("/") ? rawUri : null;
        }
        if (!rawUri.startsWith(safeContext)) {
            return null;
        }
        if (rawUri.length() == safeContext.length()) {
            return "";
        }
        char boundary = rawUri.charAt(safeContext.length());
        if (boundary == '/' || boundary == ';') {
            return rawUri.substring(safeContext.length());
        }
        return null;
    }

    /**
     * Strips path parameters ({@code ;key=value}) from every segment of {@code path}.
     *
     * @param path String the path to clean
     * @return String path with segment path parameters removed
     */
    public static String stripPathParameters(String path) {
        if (path == null || path.indexOf(';') < 0) {
            return path;
        }
        StringBuilder cleaned = new StringBuilder(path.length());
        boolean inParam = false;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == ';') {
                inParam = true;
            } else if (c == '/') {
                inParam = false;
                cleaned.append(c);
            } else if (!inParam) {
                cleaned.append(c);
            }
        }
        return cleaned.toString();
    }

    private static boolean containsControlChar(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (isControlChar(value.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isControlChar(char c) {
        return c < 0x20 || c == 0x7f;
    }
}
