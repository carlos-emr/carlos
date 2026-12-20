/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import java.io.IOException;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Refuses, with {@code 400}, a request whose raw path means something different once the container
 * decodes and normalises it.
 *
 * <p>Tomcat maps a request on its decoded, normalised path: path parameters ({@code ;x}) are
 * dropped, {@code %xx} escapes decoded and dot segments resolved. Struts 7.5 routes on that path
 * too, so {@code /tickler/addTickler;.ico} and {@code /ws/..;/tickler/addTickler} both run
 * {@code addTickler}. Every CARLOS path decision reads {@link ContainerRequestPath} for that
 * reason, but a check that reads the raw URI, in CARLOS or in a library, can still be shown one
 * name while the container runs another. Refusing the aliases at the edge closes that whole class,
 * whatever a later component reads.</p>
 *
 * <p>Before inspecting the in-context path, the filter validates that the raw request URI matches
 * the configured {@link ServletContext#getContextPath()} on a path segment boundary (covering root
 * and non-root deployments as well as a trailing {@code ;jsessionid=}), and refuses non-canonical
 * or mismatched request context paths and leading double-slash prefixes on root deployments.</p>
 *
 * <p>Refused in the path below the context path: any path parameter except a trailing
 * {@code ;jsessionid=} (CARLOS tracks sessions by cookie only, but a stale link may carry one);
 * a backslash; a {@code .} or {@code ..} segment; a control character; a malformed escape; and an
 * escape that decodes to {@code . / \ % ;} or a control character. Ordinary escapes such as
 * {@code %20} pass, because REST clients send them in {@code /ws/rs} path parameters. So does an
 * internal {@code //} after the first segment: Tomcat merges it before mapping and nothing in
 * CARLOS judges the raw path any more, while legacy pages build some links by concatenation.
 * Packaged installs also set Tomcat's {@code rejectSuspiciousURIs}; this filter gives a plain WAR
 * deployment the same edge.</p>
 *
 * @since 2026-12-04
 */
public final class CanonicalRequestPathFilter extends HttpFilter {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** A session id Tomcat would ignore, accepted only as the last thing in the path. */
    private static final Pattern TRAILING_SESSION_ID =
            Pattern.compile(";jsessionid=[^/;]*$", Pattern.CASE_INSENSITIVE);

    /** Configured context path captured from {@link ServletContext} on init, or null if not initialized. */
    private volatile String configuredContextPath;

    @Override
    public void init() throws ServletException {
        configuredContextPath = ContainerRequestPath.configuredContextPath(getServletContext());
    }

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String reason = validateRequestPath(request, configuredContextPath);
        if (reason == null) {
            chain.doFilter(request, response);
            return;
        }
        LOGGER.warn("Refused a non-canonical request path: reason={}, uri={}, remote={}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                reason, LogSafe.sanitizeUri(request.getRequestURI()), LogSafe.sanitize(request.getRemoteAddr()));
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid request path");
    }

    static String validateRequestPath(HttpServletRequest request, String configuredContext) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return null;
        }
        String rawRequestContext = request.getContextPath();
        if (rawRequestContext != null && !rawRequestContext.isEmpty()
                && !ContainerRequestPath.isCanonicalContextPath(rawRequestContext)) {
            return "non-canonical-context-path";
        }
        String authoritativeContext = authoritativeContextPath(configuredContext, request);
        if (authoritativeContext != null && rawRequestContext != null
                && !authoritativeContext.equals(rawRequestContext)) {
            return "context-path-mismatch";
        }
        String effectiveContext = authoritativeContext != null
                ? authoritativeContext
                : ContainerRequestPath.normalizeContextPath(rawRequestContext);
        String belowContext = ContainerRequestPath.stripContextPathAtSegmentBoundary(uri, effectiveContext);
        if (belowContext == null) {
            return "context-path-mismatch";
        }
        if (effectiveContext.isEmpty() && belowContext.startsWith("//")) {
            return "leading-double-slash";
        }
        return rejectionReason(belowContext);
    }

    private static String authoritativeContextPath(String configuredContext, HttpServletRequest request) {
        if (configuredContext != null) {
            return ContainerRequestPath.normalizeContextPath(configuredContext);
        }
        String scPath = ContainerRequestPath.configuredContextPath(request.getServletContext());
        return (scPath == null || scPath.isEmpty()) ? null : scPath;
    }

    /**
     * Extracts the raw path below the request's canonical context path at a segment boundary,
     * returning {@code null} when the raw URI does not match the context path on a segment boundary.
     *
     * @param request HttpServletRequest the incoming HTTP request
     * @return String the path below context, or {@code null} on context-path mismatch
     */
    static String pathBelowContext(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String effectiveContext = ContainerRequestPath.contextPath(request);
        return ContainerRequestPath.stripContextPathAtSegmentBoundary(uri, effectiveContext);
    }

    /**
     * Why the container would rewrite this raw path, or {@code null} when it names exactly what
     * the container will run.
     */
    static String rejectionReason(String rawPath) {
        String path = TRAILING_SESSION_ID.matcher(rawPath).replaceFirst("");
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == ';') {
                return "path-parameter";
            }
            if (c == '\\') {
                return "backslash";
            }
            if (isControl(c)) {
                return "control-character";
            }
            if (c == '%') {
                int decoded = i + 2 < path.length() ? hexByte(path.charAt(i + 1), path.charAt(i + 2)) : -1;
                if (decoded < 0) {
                    return "malformed-escape";
                }
                if (decoded == '.' || decoded == '/' || decoded == '\\' || decoded == '%' || decoded == ';'
                        || isControl((char) decoded)) {
                    return "encoded-separator";
                }
            }
        }
        for (String segment : path.split("/", -1)) {
            if (".".equals(segment) || "..".equals(segment)) {
                return "dot-segment";
            }
        }
        return null;
    }

    private static boolean isControl(char c) {
        return c < 0x20 || c == 0x7f;
    }

    private static int hexByte(char high, char low) {
        int h = Character.digit(high, 16);
        int l = Character.digit(low, 16);
        return h < 0 || l < 0 ? -1 : (h << 4) | l;
    }
}
