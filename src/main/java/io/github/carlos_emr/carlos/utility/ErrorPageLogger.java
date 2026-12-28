/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Logs JSP-render exceptions captured by the global {@code <error-page>}
 * handler. Extracted from the {@code errorpage.jsp} scriptlet so the logic
 * is unit-testable without a JSP container.
 *
 * <p>JSP-render exceptions used to vanish into a generic "CARLOS Error 500"
 * page with no stack trace in catalina.out — operations could not diagnose
 * anything that lived in JSP-render. This helper makes every JSP a free
 * post-mortem trail without per-page try/catch.</p>
 *
 * @since 2026-04-25
 */
public final class ErrorPageLogger {

    private ErrorPageLogger() {
        // utility
    }

    /**
     * Logs a diagnostic entry for the error page invocation.
     *
     * <ul>
     *   <li>If an exception is available (via {@code explicitException} or the
     *       {@code jakarta.servlet.error.exception} request attribute), logs at ERROR
     *       level with the full stack trace, HTTP method, sanitized URI, and status code.</li>
     *   <li>If no exception is available but Tomcat error-dispatch attributes are present
     *       (the common {@code sendError()} path where the exception was not propagated),
     *       logs at WARN level with the available status, URI, and message — providing at
     *       least a minimal trace in the absence of a stack trace.</li>
     *   <li>If neither an exception nor any error attributes are present, this method is a
     *       no-op — safe to call in any context.</li>
     *   <li>If the page tells the user that the server was busy with other reports
     *       ({@link ReportLimitNotice#isBusy}), nothing is logged: the report queue already has.</li>
     * </ul>
     *
     * @param explicitException the exception bound to the JSP page-context
     *                          (i.e., {@code pageContext.exception}); may be {@code null}
     * @param request           the request from which to read the
     *                          {@code jakarta.servlet.error.*} attributes
     */
    public static void logIfPresent(Throwable explicitException, ServletRequest request) {
        // The error page itself MUST NEVER throw — if it did, the user would
        // see a different (more confusing) error page than the one the JSP
        // hierarchy is supposed to produce, and a stack-trace log loop is
        // possible if errorpage.jsp is itself the next page Tomcat tries to
        // render. Wrap the entire body in a defensive try/catch and swallow
        // anything that escapes the log call (for example, a logging backend
        // failure while formatting a throwable, or an unexpected servlet
        // container attribute state during error-page dispatch).
        try {
            if (ReportLimitNotice.isBusy(request)) {
                // Not a failure: the server was busy with other reports, and the report queue has
                // already logged the refusal with its numbers. An error with a trace would hide that.
                return;
            }

            Throwable t = explicitException;
            if (t == null && request != null) {
                Object attr = request.getAttribute("jakarta.servlet.error.exception");
                if (attr instanceof Throwable) {
                    t = (Throwable) attr;
                }
            }

            // Strip the query string AND any path parameters (`;jsessionid=...`,
            // etc.) off the captured request_uri before logging:
            //  - billing flows pass mixed identifiers in the query; some are
            //    clinical/accounting identifiers even though demographic_no
            //    itself is not PHI per CLAUDE.md
            //  - Tomcat can include `;jsessionid=...` as a path parameter on
            //    cookieless requests, which is sensitive and would let an
            //    operator with log access hijack the session.
            // Path-only is enough to diagnose the failure site.
            Object uri = sanitizeUri(request != null
                    ? request.getAttribute("jakarta.servlet.error.request_uri")
                    : null);
            Object status = sanitizeForLog(request != null
                    ? request.getAttribute("jakarta.servlet.error.status_code")
                    : null);
            // For HttpServletRequest, also attempt to log the original request
            // method when available — useful for distinguishing GET vs POST
            // failures on the same URI.
            Object method = sanitizeForLog((request instanceof HttpServletRequest)
                    ? ((HttpServletRequest) request).getMethod()
                    : null);

            if (t == null) {
                // No exception is available. This happens when sendError() is called
                // without propagating the exception object — the most common case is
                // Struts intercepting an unmapped exception and calling sendError(500)
                // rather than rethrowing. Tomcat does not set
                // jakarta.servlet.error.exception in this code path.
                //
                // Log a WARN using whatever error attributes Tomcat DID set so that
                // the failed request leaves at least a minimal trace in the log.
                // When no attributes are present at all (non-error invocation of this
                // helper) the no-op path remains quiet.
                Object message = request != null
                        ? request.getAttribute("jakarta.servlet.error.message")
                        : null;
                Object safeMessage = sanitizeForLog(message);
                if (status != null || uri != null || message != null) {
                    String sanitizationProp = CarlosProperties.getInstance().getProperty(ResponseSanitizationFilter.ENABLED_PROPERTY, "").trim();
                    boolean sanitizationEnabled = sanitizationProp.isEmpty() || Boolean.parseBoolean(sanitizationProp);
                    boolean displayError = !sanitizationEnabled && CarlosProperties.getInstance().isPropertyActive(ResponseSanitizationFilter.DISPLAY_ERROR_PROPERTY);
                    MiscUtils.getLogger().warn(
                            "errorpage.jsp triggered without exception "
                            + "(method={}, uri={}, status={}, message={}) "
                            + "— sendError() was called without propagating the exception",
                            method, uri, status,
                            displayError ? safeMessage : (message != null ? "[present — set DISPLAY_ERROR=true, response.sanitization.enabled=false to log]" : null));
                }
                return;
            }

            MiscUtils.getLogger().error(
                    "errorpage.jsp captured exception (method={}, uri={}, status={})",
                    method, uri, status, t);
        } catch (Throwable suppressed) { // NOSONAR — error page must never throw
            // Last-ditch: this is the exception raised while trying to log the original error.
            // Log only its class; calling toString() can expose PHI from exception messages when
            // the normal logging pipeline has already failed.
            try {
                String suppressedSummary = suppressed.getClass().getName();
                System.err.println("ErrorPageLogger: suppressed exception during error logging (" + suppressedSummary + ")");
            } catch (Throwable ignored) {
                // Last-ditch logging must never make the error page fail.
            }
        }
    }

    /**
     * Strips the query string and any path parameters (e.g. {@code ;jsessionid=...}) from
     * a raw {@code jakarta.servlet.error.request_uri} value before it is written to logs.
     */
    private static Object sanitizeUri(Object rawUri) {
        if (!(rawUri instanceof String)) {
            return sanitizeForLog(rawUri);
        }
        String s = (String) rawUri;
        int q = s.indexOf('?');
        if (q >= 0) {
            s = s.substring(0, q);
        }
        return LogSafe.sanitizeUri(s);
    }

    private static Object sanitizeForLog(Object raw) {
        return raw == null ? null : LogSafe.sanitize(String.valueOf(raw));
    }
}
