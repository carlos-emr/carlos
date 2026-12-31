/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.sec;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;

import org.apache.logging.log4j.Logger;

/**
 * Shared response policy for unauthenticated requests that reach protected routes.
 *
 * <p>{@link LoginFilter} is the canonical authentication gate, but other filters and servlets keep
 * lightweight session checks as defence-in-depth. Keeping the response decision here prevents
 * those fallback checks from drifting into route-specific redirect/status-code choices.</p>
 *
 * <p>Browser page requests receive the legacy login redirect. AJAX and structured/download routes
 * receive direct {@code 401} responses: callers whose {@code Accept} header includes
 * {@code application/json} get a small JSON error body, while other status-code routes get plain
 * text so scripted clients do not parse a login page as data.</p>
 */
public final class UnauthenticatedRejectionResolver {
    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String LOGOUT_PATH = "/logoutPage";
    /** The sign-in page, where {@code LogoutController} itself sends the browser once it is done. */
    private static final String SIGN_IN_PATH = "/index";

    /**
     * Paths whose unauthenticated responses are consumed by scripts, downloads, or generated
     * content clients. A request matches an entry exactly or as a child path, for example
     * {@code /form/createpdf/a.pdf} matches {@code /form/createpdf} but {@code /form/createpdfs} does not. The
     * {@code List.of(...)} contents are unmodifiable, and the unit test pins the exact route
     * set so future migrations cannot accidentally change the rejection contract.
     */
    private static final List<String> STATUS_CODE_PATHS = List.of(
            "/patientlistbyappt",
            "/servlet/BackupDownload",
            "/servlet/OscarDownload",
            "/billing/CA/ON/OhipFileDownload",
            "/contentRenderingServlet",
            "/imageRenderingServlet",
            "/eform/createpdf",
            "/eform/createcustomedpdf",
            "/form/createpdf",
            "/form/createcustomedpdf",
            "/carlosrx/createcustomedpdf"
    );

    private UnauthenticatedRejectionResolver() {
        // Utility class.
    }

    /**
     * Rejects an unauthenticated request using the route-type policy.
     *
     * <p>Browser pages carrying an expired session ID go directly to sign-in, as in
     * {@link #rejectEndedSessionRequest}. Other pages retain the legacy logout flow.
     * AJAX, API-like, and download routes receive a status code instead
     * of login HTML. JSON-preferring status routes receive {@code application/json}; other
     * status-code routes receive {@code text/plain}.</p>
     */
    public static void rejectUnauthenticatedRequest(
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        reject(request, response, SessionEndedDuringRequest.sessionEnded(request) ? SIGN_IN_PATH : LOGOUT_PATH);
    }

    /**
     * Rejects a request whose session another request ended while this one was running
     * ({@link SessionEndedDuringRequest}). Scripts and downloads get the same {@code 401} as
     * {@link #rejectUnauthenticatedRequest}, but a browser page goes straight to the sign-in page
     * instead of {@code /logoutPage}.
     *
     * <p>{@code /logoutPage} broadcasts a logout to every tab and then POSTs {@code /logout} with
     * whatever session the browser holds by the time it runs. If the clinician has already signed
     * in again in another tab, that POST and broadcast would end the new sign-in. Here there is
     * nothing left to log out: the session this request carried is gone, and the logout that
     * ended it has already told the other tabs.</p>
     *
     * @param request the request whose session ended while it ran, as the client sent it
     * @param response the response, answered with the sign-in redirect or a {@code 401}
     * @throws IOException when the redirect or the {@code 401} body cannot be written
     */
    public static void rejectEndedSessionRequest(
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        reject(request, response, SIGN_IN_PATH);
    }

    /**
     * Answers a browser page with a redirect to {@code browserPagePath} and every other route with
     * the {@code 401} status contract, unless the response is already committed.
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    private static void reject(
            HttpServletRequest request,
            HttpServletResponse response,
            String browserPagePath) throws IOException {

        boolean statusCodeRoute = isStatusCodeRoute(request);
        String routeType = statusCodeRoute ? "status-code" : "browser-page";
        String method = LogSafe.sanitize(request.getMethod());
        String uri = LogSafe.sanitizeUri(normalizedRequestUri(request));
        String remote = LogSafe.sanitize(request.getRemoteAddr());
        String acceptHint = LogSafe.sanitize(request.getHeader("Accept"));

        if (response.isCommitted()) {
            LOGGER.warn(
                    "Unable to reject unauthenticated request because response is already "
                            + "committed: method={}, uri={}, routeType={}, remote={}, acceptHint={}",
                    method,
                    uri,
                    routeType,
                    remote,
                    acceptHint);
            auditCommittedRejection(routeType, request.getRemoteAddr());
            return;
        }

        if (statusCodeRoute) {
            writeStatusCodeRejection(request, response);
        } else {
            response.sendRedirect(ContainerRequestPath.localPath(request, browserPagePath));
        }

        LOGGER.info(
                "Rejected unauthenticated request: method={}, uri={}, routeType={}, remote={}, acceptHint={}",
                method,
                uri,
                routeType,
                remote,
                acceptHint);
    }

    private static void auditCommittedRejection(String routeType, String remoteAddr) {
        try {
            LogAction.addLog("", LogConst.LOGIN, LogConst.CON_LOGIN,
                    "unauthenticated_rejection_committed:" + routeType, remoteAddr);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Unable to audit committed unauthenticated rejection: routeType={}",
                    LogSafe.sanitize(routeType), e);
        }
    }

    /**
     * Writes the direct {@code 401} rejection body for AJAX, API-like, and generated-content paths.
     *
     * <p>The status-code route decision is separate from body format. XML, PDF, and download
     * callers still get a status code, but only callers whose {@code Accept} header mentions JSON
     * receive a JSON body. This deliberately uses {@link HttpServletResponse#setStatus(int)} plus
     * an explicit body instead of {@code sendError}; the container error-page mechanism would
     * otherwise replace the JSON/text contract with login or error-page HTML. The body writer also
     * tolerates upstream filters that already obtained the servlet output stream.</p>
     */
    private static void writeStatusCodeRejection(
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (RequestNegotiation.acceptsJson(request)) {
            response.setContentType("application/json;charset=UTF-8");
            writeBody(request, response, "{\"error\":\"unauthorized\"}");
            return;
        }
        response.setContentType("text/plain;charset=UTF-8");
        writeBody(request, response, "Unauthorized");
    }

    /**
     * Writes the small direct-response body after content negotiation has already been decided.
     *
     * <p>The request is only used for PHI-safe diagnostic context if upstream wrappers have already
     * obtained the servlet output stream and the writer path is unavailable.</p>
     */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private static void writeBody(
            HttpServletRequest request,
            HttpServletResponse response,
            String body) throws IOException {

        try {
            response.getWriter().write(body);
        } catch (IllegalStateException writerUnavailable) {
            LOGGER.warn(
                    "Response writer unavailable while writing unauthenticated rejection body; "
                            + "falling back to output stream: method={}, uri={}, remote={}",
                    LogSafe.sanitize(request.getMethod()),
                    LogSafe.sanitize(normalizedRequestUri(request)),
                    LogSafe.sanitize(request.getRemoteAddr()),
                    writerUnavailable);
            response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        }
    }

    static boolean isStatusCodeRoute(HttpServletRequest request) {
        return RequestNegotiation.isAjax(request)
                || prefersStructuredResponse(request)
                || isDownloadOrGeneratedContentPath(request);
    }

    private static boolean prefersStructuredResponse(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        if (accept == null || accept.isBlank()) {
            return false;
        }

        String lowerAccept = accept.toLowerCase(Locale.ROOT);
        if (lowerAccept.contains("text/html")) {
            return false;
        }

        // Accept: */* is deliberately treated as ambiguous browser-style traffic. Callers that
        // need a 401 should send an explicit structured media type or the AJAX header.
        return RequestNegotiation.acceptsJson(request)
                || lowerAccept.contains("application/xml")
                || lowerAccept.contains("text/xml")
                || lowerAccept.contains("text/javascript")
                || lowerAccept.contains("application/javascript")
                || lowerAccept.contains("application/pdf")
                || lowerAccept.contains("application/octet-stream");
    }

    private static boolean isDownloadOrGeneratedContentPath(HttpServletRequest request) {
        return matchesStatusCodePath(normalizedPathWithinContext(request));
    }

    static boolean matchesStatusCodePath(String path) {
        for (String statusCodePath : STATUS_CODE_PATHS) {
            if (path.equals(statusCodePath) || path.startsWith(statusCodePath + "/")) {
                return true;
            }
        }
        return false;
    }

    static Stream<String> statusCodePathsForTesting() {
        return STATUS_CODE_PATHS.stream();
    }

    private static String normalizedPathWithinContext(HttpServletRequest request) {
        String normalizedUri = normalizedRequestUri(request);
        String contextPath = ContainerRequestPath.contextPath(request);
        if (!contextPath.isEmpty()) {
            String withoutContext = ContainerRequestPath.stripContextPathAtSegmentBoundary(normalizedUri, contextPath);
            if (withoutContext != null) {
                return withoutContext.isEmpty() ? "/" : withoutContext;
            }
        }
        return normalizedUri;
    }

    private static String normalizedRequestUri(HttpServletRequest request) {
        String normalized = LoginFilter.normalizeUri(request.getRequestURI());
        return normalized == null ? "" : normalized;
    }
}
