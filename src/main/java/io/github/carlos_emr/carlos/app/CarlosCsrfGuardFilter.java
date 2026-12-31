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
package io.github.carlos_emr.carlos.app;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.upload.MultipartBoundary;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.owasp.csrfguard.CsrfGuard;
import org.owasp.csrfguard.CsrfValidator;
import org.owasp.csrfguard.http.InterceptRedirectResponse;
import org.owasp.csrfguard.session.LogicalSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * CARLOS CSRF Guard filter for CSRFGuard 4.5.
 *
 * <p>A custom filter is necessary because the stock {@code org.owasp.csrfguard.CsrfGuardFilter}
 * does not wrap multipart/form-data requests, causing CSRF token extraction to consume the input
 * stream and break downstream file upload processing.</p>
 *
 * <p>Operates in <strong>blocking mode</strong>: validates CSRF tokens and rejects requests
 * that fail validation. CSRFGuard logs invalid requests, and this filter returns an explicit
 * 403 response when validation fails.</p>
 *
 * <p>Additionally wraps multipart/form-data requests with {@link MultiReadHttpServletRequest}
 * so that the request body input stream can be read multiple times — once by {@link CsrfValidator}
 * for CSRF token extraction, and again by downstream servlets for normal request processing.</p>
 *
 * <p>Finding a token in a multipart body means buffering the body in heap and scanning it, and
 * this filter runs before {@code LoginFilter} and the page servlet. An unauthenticated
 * mutating ({@code POST}/{@code PUT}/{@code DELETE}/{@code PATCH}) multipart request on any
 * non-{@code /ws/*} route — including CSRF-exempt routes such as {@code /logout} or {@code /login} —
 * is therefore refused (403) before a byte of its body is read or spooled to disk. For protected
 * authenticated multipart requests, a missing or invalid RFC 2046 boundary is refused before
 * buffering (400), and a declared body above {@link MultiReadHttpServletRequest#MAX_BODY_SIZE} is
 * refused (413). Unprotected safe methods (such as {@code GET}/{@code HEAD}) and {@code /ws/*}
 * web-service routes pass straight through with the original {@link HttpServletRequest}
 * unwrapped.</p>
 *
 * <p>The shipped configuration exempts {@code /oneId/login} from CSRFGuard because
 * {@code OneIdLoginController} validates a signed, stateless launch token. If a deployment
 * still applies session-based validation there, the filter can redirect a same-origin
 * submission without a session back to the login page on validation failure.</p>
 *
 * <p>Replaces the legacy {@code OscarCsrfGuardFilter} (deleted in the CSRFGuard 4.5 migration)
 * which used CSRFGuard 3.1.0 APIs.</p>
 *
 * @since 2026-02-22
 */
public class CarlosCsrfGuardFilter implements Filter {

    private static final Logger LOGGER = LoggerFactory.getLogger(CarlosCsrfGuardFilter.class);

    /** The login page, told by a fixed value to say that it had been open for too long. */
    private static final String EXPIRED_ONE_ID_LOGIN_PAGE = "/index?login=oneIdExpired";

    /** Logout routes exempt from CSRF token generation so clinicians on shared workstations can always sign out. */
    private static final Set<String> LOGOUT_PATHS = Set.of("/logout", "/logoutPage");

    /** Body-bearing mutating HTTP methods for which unauthenticated non-{@code /ws/*} multipart requests are refused. */
    private static final Set<String> MULTIPART_BODY_METHODS = Set.of("POST", "PUT", "DELETE", "PATCH");

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        // CsrfGuard manages its own configuration lifecycle via CsrfGuard.getInstance()
    }

    /**
     * Validates the CSRF token on each request.
     *
     * <p>Flow: wraps multipart requests with {@link MultiReadHttpServletRequest} for dual-read
     * support, delegates token validation to {@link CsrfValidator#isValid}, generates tokens
     * if absent for the current session via {@code TokenService} (failing closed with HTTP 503
     * on genuine token-generation errors, skipping on concurrent session invalidation and
     * CSRF-exempt logout routes), then continues the filter chain on success.</p>
     *
     * @param request      the servlet request
     * @param response     the servlet response
     * @param filterChain  the filter chain
     * @throws IOException      if an I/O error occurs
     * @throws ServletException if a servlet error occurs
     */
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain filterChain) throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            LOGGER.warn("CSRF filter received non-HTTP request type: {}", request.getClass().getName());
            filterChain.doFilter(request, response);
            return;
        }

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        CsrfGuard csrfGuard;
        try {
            csrfGuard = CsrfGuard.getInstance();
        } catch (Exception e) {
            LOGGER.error("CsrfGuard is not initialized — cannot validate CSRF tokens. "
                    + "Rejecting {} request",
                    httpRequest.getMethod(), e);
            httpResponse.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return;
        }

        if (!csrfGuard.isEnabled()) {
            filterChain.doFilter(request, response);
            return;
        }

        if (statesSeveralContentTypes(httpRequest)) {
            LOGGER.warn("Refusing a {} request with several Content-Type headers", LogSafe.sanitize(httpRequest.getMethod()));
            httpResponse.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        // Refuse unauthenticated mutating multipart requests on all non-/ws/* routes before any
        // byte is read. Only protected authenticated multipart requests are wrapped with
        // MultiReadHttpServletRequest here; the page servlet wraps the others when it runs a page.
        if (isMultipartContent(httpRequest)) {
            boolean protectedRequest = isProtectedRequest(httpRequest);
            if ((protectedRequest || (isMultipartBodyMethod(httpRequest) && !isWebServicePath(httpRequest)))
                    && !hasAuthenticatedSession(httpRequest)) {
                LOGGER.warn("Refusing multipart {} request without an authenticated session "
                        + "before reading its body", httpRequest.getMethod());
                httpResponse.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            if (protectedRequest) {
                if (MultipartBoundary.of(requestContentType(httpRequest)).isEmpty()) {
                    LOGGER.warn("Refusing multipart {} request whose boundary is missing, ambiguous or not a "
                            + "valid RFC 2046 boundary", httpRequest.getMethod());
                    httpResponse.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    return;
                }
                // Reject oversized requests before buffering the entire body into memory.
                long contentLength = httpRequest.getContentLengthLong();
                if (contentLength > MultiReadHttpServletRequest.MAX_BODY_SIZE) {
                    LOGGER.warn("Rejecting oversized multipart request ({} bytes) for {} method",
                            contentLength, httpRequest.getMethod());
                    httpResponse.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                    return;
                }
                httpRequest = new MultiReadHttpServletRequest(httpRequest);
            }
        }

        // Everything after the wrap must release the parts the upload servlets spooled to disk.
        try {
            InterceptRedirectResponse interceptResponse = new InterceptRedirectResponse(httpResponse, httpRequest, csrfGuard);

            // Asked before the validation, which may create a session.
            boolean loginPageExpired = isExpiredOneIdLoginPage(httpRequest);

            // Validate the request (CsrfValidator logs violations and invokes configured actions)
            boolean valid;
            try {
                valid = new CsrfValidator().isValid(forContainerPath(httpRequest), interceptResponse);
            } catch (Exception e) {
                // The validator reads the token parameter. A body the container cannot decode is a
                // malformed request, not a forged one: it gets the container's own answer (#6991).
                var malformed = MalformedRequestParameters.in(e);
                if (malformed != null) {
                    MalformedRequestParameters.refuse(malformed, httpRequest, httpResponse);
                    return;
                }
                LOGGER.error("Unexpected error during CSRF validation for {} method — rejecting with 403",
                        httpRequest.getMethod(), e);
                httpResponse.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            if (httpRequest instanceof MultiReadHttpServletRequest form) {
                if (valid && form.getContentLengthLong() < 0) {
                    // No length was announced, so only the body itself shows whether it is too large. A valid
                    // token in a header has not needed it yet.
                    form.texts();
                }
                if (form.isTooLarge()) {
                    LOGGER.warn("Rejecting oversized multipart request without a declared length for {} method",
                            httpRequest.getMethod());
                    httpResponse.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                    return;
                }
            }
            if (!valid) {
                LOGGER.warn("CSRF validation failed for {} method — request blocked",
                        httpRequest.getMethod());
                // Actions such as Log have already been executed by CsrfValidator.
                // Send 403 explicitly unless another action already committed the response.
                if (!httpResponse.isCommitted()) {
                    if (loginPageExpired) {
                        httpResponse.setStatus(HttpServletResponse.SC_SEE_OTHER);
                        httpResponse.setHeader("Location",
                                ContainerRequestPath.localPath(httpRequest, EXPIRED_ONE_ID_LOGIN_PAGE));
                    } else if (httpRequest instanceof MultiReadHttpServletRequest form
                            && form.refusalIfRead().isPresent()) {
                        // Nothing of a form that breaks a rule is used, so its token was not found
                        // either. "Forbidden" would tell the user nothing about that. A token in a header
                        // was judged without the form, which is not received for the answer.
                        RefusalNotice.send(httpRequest, httpResponse, HttpServletResponse.SC_BAD_REQUEST,
                                "upload.refused.form", "The form was not accepted");
                    } else {
                        httpResponse.sendError(HttpServletResponse.SC_FORBIDDEN);
                    }
                }
                return;
            }

            // Generate session/page tokens if not yet created for this request.
            // Logout routes (/logout, /logoutPage) are CSRF-exempt and must stay reachable during a
            // token-service outage so clinicians on shared workstations can always sign out.
            if (!isLogoutPath(httpRequest)) {
                HttpSession sessionBefore = null;
                try {
                    sessionBefore = httpRequest.getSession(false);
                    LogicalSession logicalSession = csrfGuard.getLogicalSessionExtractor().extract(httpRequest);
                    if (logicalSession != null) {
                        csrfGuard.getTokenService().generateTokensIfAbsent(
                                logicalSession.getKey(), httpRequest.getMethod(), httpRequest.getRequestURI());
                    }
                } catch (Exception e) {
                    if (e instanceof IllegalStateException && isSessionInvalidated(httpRequest, sessionBefore)) {
                        LOGGER.warn("Session ended during CSRF token generation for validated {} request — "
                                + "skipping token generation",
                                LogSafe.sanitize(httpRequest.getMethod()), e);
                    } else {
                        LOGGER.error("Failed to generate CSRF tokens for validated {} request — "
                                + "rejecting with 503 so the failure is visible immediately",
                                LogSafe.sanitize(httpRequest.getMethod()), e);
                        if (!httpResponse.isCommitted()) {
                            httpResponse.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                        }
                        return;
                    }
                }
            }

            // Validation passed — continue the filter chain
            filterChain.doFilter(httpRequest, interceptResponse);
        } finally {
            if (httpRequest instanceof MultiReadHttpServletRequest multiRead && !multiRead.isAsyncStarted()) {
                multiRead.deleteParts();
            }
        }
    }

    /**
     * Reports whether the request is the ONE ID button of CARLOS's own login page, pressed after
     * the page's session had ended. Only the browser's {@code Sec-Fetch-Site} header is asked where
     * it comes from: behind {@code Referrer-Policy: no-referrer} a form post carries
     * {@code Origin: null} and no {@code Referer}.
     */
    // FindSecBugs SERVLET_HEADER: the header only chooses between two refusals, an error page and
    // the login page; it never lets a request through.
    @SuppressFBWarnings(value = "SERVLET_HEADER",
            justification = "chooses between two refusals (error page or login page); never lets a request through")
    private static boolean isExpiredOneIdLoginPage(HttpServletRequest request) {
        return "POST".equals(request.getMethod())
                && "/oneId/login".equals(ContainerRequestPath.of(request))
                && "same-origin".equals(request.getHeader("Sec-Fetch-Site"))
                && request.getSession(false) == null;
    }

    /**
     * Presents the request to CSRFGuard's validator under the path the container will run.
     *
     * <p>CSRFGuard matches its unprotected-page patterns against {@code getRequestURI()}, the raw
     * URI as sent. Tomcat and the page servlet use the decoded, normalised servlet path instead:
     * {@code /carlos/ws/..;/tickler/addTickler} runs the page {@code /tickler/addTickler} while its
     * raw URI matches {@code /ws/*}, and the raw URI of {@code POST /carlos/tickler/addTickler;.ico}
     * matches the {@code *.ico} exemption. Judging the container path
     * ({@link ContainerRequestPath}) makes the exemptions apply only to what they name. Only the
     * validation sees this view; token generation and the chain keep the real request.
     *
     * @param request the current request
     * @return a view of {@code request} whose request URI is the context path plus the container path
     */
    static HttpServletRequest forContainerPath(HttpServletRequest request) {
        String containerUri = request.getContextPath() + ContainerRequestPath.of(request);
        return new HttpServletRequestWrapper(request) {
            @Override
            public String getRequestURI() {
                return containerUri;
            }
        };
    }

    /**
     * Reports whether CSRFGuard will demand a token for this request: a protected method on a page
     * that is not exempt, judged on the container path exactly as the validation below judges it.
     *
     * @param request the current request
     * @return {@code true} if {@link CsrfValidator} would validate a token for it
     */
    private static boolean isProtectedRequest(HttpServletRequest request) {
        return new CsrfValidator()
                .isProtectedPageAndMethod(forContainerPath(request).getRequestURI(), request.getMethod())
                .isProtected();
    }

    /**
     * Reports whether the container-resolved request path is one of the CSRF-exempt logout routes
     * ({@code /logout} or {@code /logoutPage}) that must remain reachable during token-service
     * failures.
     *
     * @param request the current request
     * @return {@code true} for {@code /logout} or {@code /logoutPage}
     */
    private static boolean isLogoutPath(HttpServletRequest request) {
        return LOGOUT_PATHS.contains(ContainerRequestPath.of(request));
    }

    /**
     * Reports whether the request belongs to a logged-in session, by the rule {@code LoginFilter}
     * applies: a session whose sign-in is finished and whose {@code user} attribute is present and,
     * when text, not blank. Never creates a session.
     *
     * @param request the current request
     * @return {@code true} only for a session with a usable {@code user} attribute
     */
    private static boolean hasAuthenticatedSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || Boolean.TRUE.equals(session.getAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION))) {
            return false;
        }
        Object user = session.getAttribute("user");
        return user instanceof String name ? !name.isBlank() : user != null;
    }

    /**
     * Reports whether the request's HTTP session was invalidated concurrently (for example, by a
     * logout in another tab between CSRF validation and token generation). Per the Jakarta Servlet
     * specification, accessing metadata on an invalidated {@link HttpSession} throws
     * {@link IllegalStateException}, whereas {@link HttpServletRequest#getSession(boolean)} with
     * {@code false} returns {@code null} once Tomcat marks the session invalid. Checking the
     * {@code sessionBefore} reference captured before token generation handles both behaviors.
     *
     * @param request       the current request
     * @param sessionBefore the session present before token generation, or {@code null} if none was obtained
     * @return {@code true} if the container reports the session is invalidated
     */
    private static boolean isSessionInvalidated(HttpServletRequest request, HttpSession sessionBefore) {
        try {
            HttpSession session = sessionBefore != null ? sessionBefore : request.getSession(false);
            if (session == null) {
                return false;
            }
            session.getCreationTime();
            return false;
        } catch (IllegalStateException _) {
            return true;
        }
    }

    private static boolean isMultipartBodyMethod(HttpServletRequest request) {
        return MULTIPART_BODY_METHODS.contains(
                Objects.requireNonNullElse(request.getMethod(), "").toUpperCase(Locale.ROOT));
    }

    private static boolean isWebServicePath(HttpServletRequest request) {
        return ContainerRequestPath.of(request).startsWith("/ws/");
    }

    /** The container goes by the first one, and a program in front of it perhaps by another. */
    private static boolean statesSeveralContentTypes(HttpServletRequest request) {
        Enumeration<String> stated = request.getHeaders("Content-Type");
        if (stated == null || !stated.hasMoreElements()) {
            return false;
        }
        stated.nextElement();
        return stated.hasMoreElements();
    }

    /**
     * Checks whether the request content type indicates multipart/form-data.
     *
     * <p>Replaces {@code org.apache.commons.fileupload.servlet.ServletFileUpload.isMultipartContent()}
     * to eliminate the commons-fileupload dependency.</p>
     *
     * @param request the HTTP servlet request to check
     * @return {@code true} if the request content type starts with "multipart/"
     */
    private static boolean isMultipartContent(HttpServletRequest request) {
        String contentType = requestContentType(request);
        return contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("multipart/");
    }

    // FindSecBugs SERVLET_CONTENT_TYPE: client Content-Type is inspected only to detect
    // multipart/* requests and enforce strict RFC 2046 boundary + authenticated-session + size
    // guards; it is never trusted to bypass CSRF protection or echoed back.
    @SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE",
            justification = "client Content-Type is inspected only to enforce multipart boundary, session, and size guards; never trusted to bypass CSRF or echoed")
    private static String requestContentType(HttpServletRequest request) {
        return request.getContentType();
    }

    @Override
    public void destroy() {
        // No cleanup required
    }
}
