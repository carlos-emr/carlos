/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.sec;

import io.github.carlos_emr.carlos.utility.SessionConstants;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.status.action.SessionHeartbeat2Action;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.CarlosProperties;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Servlet filter that enforces authentication and session management for CARLOS EMR.
 *
 * <p>This filter intercepts all HTTP requests and performs the following security checks:
 * <ol>
 *   <li>Token-based authentication (for API/service requests)</li>
 *   <li>Session existence and validity checking</li>
 *   <li>Inactivity timeout enforcement</li>
 *   <li>URL exemption for public resources (login page, images, web services, etc.)</li>
 * </ol>
 *
 * <p>Security features:
 * <ul>
 *   <li><b>Session validation:</b> Redirects to logout page if no valid session exists</li>
 *   <li><b>Inactivity timeout:</b> Enforces configurable inactivity limit (INACTIVITY_LIMIT_MINS property)</li>
 *   <li><b>Token authentication:</b> Supports SecurityTokenManager for stateless API access</li>
 *   <li><b>Selective timeout:</b> Different URL exemptions for session validation vs. timeout tracking</li>
 * </ul>
 *
 * <p>URL exemption lists:
 * <ul>
 *   <li><b>EXEMPT_URLS:</b> URLs that don't require authentication (login page, public assets, web services)</li>
 *   <li><b>EXEMPT_URLS_FOR_REQUEST_TIMEOUT:</b> URLs that don't reset the inactivity timer (AJAX polling, etc.)</li>
 *   <li><b>EXEMPT_URLS_FOR_REQUEST_TIMEOUT_REDIRECT:</b> unauthenticated public pages exempt from timeout redirect loops</li>
 * </ul>
 *
 * <p>Inactivity timeout behavior:
 * <ul>
 *   <li>Tracks last request time in session attribute "last_request_time"</li>
 *   <li>Compares time since last request to INACTIVITY_LIMIT_MINS property</li>
 *   <li>Redirects to logout page if inactivity limit exceeded</li>
 *   <li>Does not update last request time for URLs in EXEMPT_URLS_FOR_REQUEST_TIMEOUT</li>
 * </ul>
 *
 * <p>Token-based authentication flow:
 * <ol>
 *   <li>Client requests token with request_token=true parameter</li>
 *   <li>Filter delegates to {@link SecurityTokenManager#requestToken}</li>
 *   <li>Client includes token in subsequent requests</li>
 *   <li>Filter validates token via {@link SecurityTokenManager#handleToken}</li>
 *   <li>Valid token sets "user" attribute in session</li>
 * </ol>
 *
 * <p>Configuration (web.xml):
 * <pre>
 * &lt;filter&gt;
 *     &lt;filter-name&gt;LoginFilter&lt;/filter-name&gt;
 *     &lt;filter-class&gt;io.github.carlos_emr.carlos.sec.LoginFilter&lt;/filter-class&gt;
 * &lt;/filter&gt;
 * &lt;filter-mapping&gt;
 *     &lt;filter-name&gt;LoginFilter&lt;/filter-name&gt;
 *     &lt;url-pattern&gt;/*&lt;/url-pattern&gt;
 * &lt;/filter-mapping&gt;
 * </pre>
 *
 * <p>Configuration properties:
 * <ul>
 *   <li>INACTIVITY_LIMIT_MINS - Maximum minutes of inactivity before forced logout</li>
 * </ul>
 *
 * @see SecurityTokenManager for token-based authentication
 * @see io.github.carlos_emr.carlos.login.Login2Action for standard login authentication
 * @see io.github.carlos_emr.carlos.login.Logout2Action for logout and session cleanup
 * @since 2026-02-10
 */
public class LoginFilter implements Filter {

    /** Logger instance for filter events and debugging */
    private static final Logger logger = MiscUtils.getLogger();

    /** Pre-compiled pattern for stripping path parameters (;key=value) from URI segments. */
    private static final Pattern PATH_PARAM_PATTERN = Pattern.compile(";[^/]*");

    /** Pre-compiled pattern for collapsing consecutive slashes. */
    private static final Pattern REPEATED_SLASH_PATTERN = Pattern.compile("/+");

    /** The style sheets, scripts, pictures and fonts a page is drawn with; see {@link #isExemptFromInactivityTimer}. */
    private static final Pattern PAGE_FILE = Pattern.compile(
            ".*\\.(?:css|js|map|png|jpe?g|gif|svg|ico|webp|woff2?|ttf|otf|eot)", Pattern.CASE_INSENSITIVE);

    private static final String LOGOUT_PATH = "/logout";

    /** Session marker stamped only when {@link SecurityTokenManager#handleToken} authenticates a request. */
    private static final String TOKEN_AUTH_SESSION_ATTR = LoginFilter.class.getName() + ".securityTokenAuthenticated";

    /** Tri-state result of per-request account liveness verification. */
    private enum LivenessStatus {
        LIVE, DEAD, UNAVAILABLE
    }

    /** Cached liveness resolver resolved lazily via SpringUtils (container-instantiated filter). */
    private final java.util.concurrent.atomic.AtomicReference<AccountLivenessResolver> accountLivenessResolver =
            new java.util.concurrent.atomic.AtomicReference<>();

    /** CXF authenticates writes to these endpoints and bounds the form body before binding it. */
    private static final String[] OAUTH_ENDPOINTS = {"/ws/oauth", "/ws/services"};

    /** Configured context path captured from {@link jakarta.servlet.ServletContext} on init, if available. */
    private volatile String configuredContextPath;

    /** Package-private injection hook for unit tests. */
    void setAccountLivenessResolver(AccountLivenessResolver accountLivenessResolver) {
        this.accountLivenessResolver.set(accountLivenessResolver);
    }

    private AccountLivenessResolver resolveAccountLivenessResolver() {
        AccountLivenessResolver resolver = this.accountLivenessResolver.get();
        if (resolver == null) {
            resolver = SpringUtils.getBean(AccountLivenessResolver.class);
            this.accountLivenessResolver.set(resolver);
        }
        return resolver;
    }

    /**
     * URLs exempt from authentication requirement.
     *
     * <p>Requests to these URLs bypass session validation and are allowed
     * without an authenticated session. This includes:
     * <ul>
     *   <li>Login/logout pages ({@code /index}, {@code /logoutPage}, {@code /logout}, {@code /login})</li>
     *   <li>Forced password-reset entrypoints ({@code /forcepasswordreset}, {@code /forcepasswordresetSubmit})</li>
     *   <li>Public static resources (images, CSS, JavaScript, fonts)</li>
     *   <li>PDF generation servlets (for external document generation)</li>
     *   <li>Web services (/ws/* for SOAP/REST APIs)</li>
     *   <li>CSRF Guard endpoints (/csrfguard)</li>
     *   <li>MFA endpoints (/mfa/* for multi-factor authentication)</li>
     * </ul>
     *
     * <p>SECURITY NOTE: Any URL added to this list will be publicly accessible
     * without authentication. Ensure no PHI-exposing endpoints are included.
     * The lab upload routes, {@code /signature_pad/}, {@code /LabViewForPdfGenerationServlet} and
     * {@code /oscarFacesheet/token_error.jsp} were removed: each needs a session, and an
     * exemption only let an anonymous caller start an upload or mint a session. Never restore a
     * sessionless lab upload without verifying its signature before anything is written.
     * Exempting a POST endpoint from this filter does not exempt it from CSRFGuard; for example,
     * {@code /forcepasswordresetSubmit} must remain CSRF-protected and must validate the staged
     * credential-cache token before changing a password.
     */
    private static final String[] EXEMPT_URLS = {
            "/images/Oscar.ico",
            "/images/Logo.png",
            "/images/favicon.ico",
            "/images/carlos-logo.png",
            "/library/bootstrap/",
            "/library/jquery/",
            // Flatpickr backs the /share/calendar/ shim below; both are static widget assets
            // (no PHI) the sessionless browser-PDF renderer must fetch without a session.
            //
            // These CANNOT be moved to the renderer's per-render grant instead — that was tried and
            // reverted. The grant is built by statically scanning the composed eForm HTML for
            // <link>/<script> and CSS references, and calendar.js injects flatpickr at RUNTIME
            // (createElement("script"); js.src = basePath + "library/flatpickr/flatpickr.min.js",
            // calendar.js:108-109). A URL that only exists once the page runs is invisible to that
            // scan, so dropping these entries breaks every date-picker eForm render. Same shape as
            // the runtime signature stamp, which needed its own explicit allowance for the same
            // reason. LoginFilterUnitTest pins both.
            "/library/flatpickr/",
            "/share/css/",
            // Static calendar widget assets (no PHI): legacy eForms reference them relatively, and
            // the sessionless browser-PDF renderer must fetch them like /share/css/ above.
            "/share/calendar/",
            "/share/javascript/carlos-ajax.js",
            "/share/javascript/Oscar.js",
            // Not /share/javascript/prototype-compat.js: legacy eForms that load
            // ../share/javascript/prototype.js are aliased to it by EForm in a static <script src>,
            // which the session-less browser-PDF renderer's per-render grant already covers
            // (EFormRendererRequestAuthorization.authorizeReferencedStaticResources). Unlike
            // flatpickr above, nothing injects it at run time, so it needs no global exemption.
            "/login",
            "/logoutPage",
            LOGOUT_PATH,
            "/index",
            "/forcepasswordreset",
            "/forcepasswordresetSubmit",
            "/loginfailed",
            "/eformViewForPdfGenerationServlet",
            "/ws/",
            // Session-less renderer surface (loopback-only). These routes are exempt from the login
            // redirect because each servlet performs its OWN authorization: the render page accepts a
            // render-scoped token OR an authenticated _eform session; the signature route requires a
            // live render grant on the loopback path; the image route accepts a live render grant as a
            // session alternative for shared template assets; the APCache bridge requires a live
            // render grant AND a per-key grant, and derives patient/provider identity from the
            // grant rather than the request. They are NOT uniformly single-use-token gated.
            "/EFormViewForPdfGenerationServlet",
            "/EFormSignatureViewForPdfGenerationServlet",
            "/EFormImageViewForPdfGenerationServlet",
            "/EFormApCacheForPdfGenerationServlet",
            "/js/global.js",
            "/css/fontawesome-all.min.css",
            "/loginResource",
		"/csrfguard",
		"/mfa/",
		// Heartbeat endpoint must be reachable without an active session so windows
		// can detect server-side logout/timeout even after the session has been destroyed
		"/status/SessionHeartbeat",
		// Public/pre-auth Ontario ONE ID protocol endpoints (each enforces Ontario region,
		// HTTP method allowlist, and single-use attempt/pre-auth grant state internally;
		// authenticated routes /oneId/connect, /oneId/linkStart, /oneId/linkConfirm remain protected).
		"/oneId/login",
		"/oneId/callback",
		"/oneId/callbackContinue",
		"/oneId/directChallenge",
		"/oneId/uaoSelect",
		"/oneId/jwks",
		"/oneId/status",
		"/oneId/logoutReturn",
		"/oneId/backchannelLogout"
    };

    /** The old day and week schedule, which refreshes itself. */
    private static final String SCHEDULE_PAGE = "/provider/providercontrol";

    /**
     * URLs exempt from inactivity timeout timer reset.
     *
     * <p>Requests to these URLs do not update the "last_request_time" session
     * attribute, preventing them from extending the user's session. This is
     * important for:
     * <ul>
     *   <li>AJAX polling endpoints (SystemMessage, FacilityMessage, tabAlertsRefresh.jsp)</li>
     *   <li>Static resources that shouldn't reset activity timer (JS, CSS, fonts)</li>
     *   <li>Provider control page refresh (providercontrol.jsp), but not what the user asks of it</li>
     * </ul>
     *
     * <p>By exempting these URLs, background polling and resource loading won't
     * prevent legitimate inactivity timeouts, improving security. A page that refreshes itself loads
     * its files again each time, so one counted file is enough to keep a session signed in for ever:
     * {@link #PAGE_FILE} exempts them wherever they are, and this list names those without a file ending.
     */
    private static final String[] EXEMPT_URLS_FOR_REQUEST_TIMEOUT = {
            // The schedule asks for "/images/null" when a visit's status has no icon.
            "/images/",
            "/csrfguard",
            "/library/bootstrap/",
            "/library/jquery/",
            "/share/css/",
            "/share/javascript/carlos-ajax.js",
            "/share/javascript/Oscar.js",
            "/share/javascript/prototype-compat.js",
            "/login",
            "/logoutPage",
            LOGOUT_PATH,
            "/index",
            "/loginfailed",
            "/eformViewForPdfGenerationServlet",
            "/ws/",
            // Session-less renderer surface (loopback-only). These routes must not refresh the
            // authenticated session's inactivity timer (this list controls the timer only, not the
            // login redirect); each servlet performs its OWN authorization: the render page accepts a
            // render-scoped token OR an authenticated _eform session; the signature route requires a
            // live render grant on the loopback path; the image route accepts a live render grant as a
            // session alternative for shared template assets; the APCache bridge requires a live
            // render grant AND a per-key grant, and derives patient/provider identity from the
            // grant rather than the request. They are NOT uniformly single-use-token gated.
            "/EFormViewForPdfGenerationServlet",
            "/EFormSignatureViewForPdfGenerationServlet",
            "/EFormImageViewForPdfGenerationServlet",
            "/EFormApCacheForPdfGenerationServlet",
            SCHEDULE_PAGE,
            // The script of the schedule page, read again with every refresh of it.
            "/provider/ViewSchedulePageJs",
            "/provider/ViewTabAlertsRefresh",
            // Schedule Workspace background refresh (#7452): the open schedule re-reads its
            // appointments on a timer, which must not keep an idle session alive. Its tab badges
            // refresh through /provider/ViewTabAlertsRefresh above. The workspace page and its
            // user-triggered /schedule/workspace/events reads still count as activity.
            "/schedule/workspace/poll",
            "/js/global.js",
            "/css/fontawesome-all.min.css",
            "/loginResource",
            // Heartbeat polling must not extend the inactivity timer, otherwise
            // background heartbeats would prevent legitimate session timeouts
            "/status/SessionHeartbeat"
    };

    /**
     * Of those, the ones that start the timer of a session that has none; they never move it. A user may
     * sign in to the schedule page and ask for nothing else.
     */
    private static final String[] STARTS_INACTIVITY_TIMER = {"/schedule/workspace/poll", SCHEDULE_PAGE};

    /** The poll of every open window, told by its answer and not by a redirect that the sign-in is over. */
    private static final String[] HEARTBEAT = {SessionHeartbeat2Action.PATH};

    /**
     * URLs exempt from inactivity timeout redirect.
     *
     * <p>If inactivity timeout is exceeded, users are normally redirected to
     * {@code /logoutPage}. However, if the user is already on one of these pages,
     * the redirect is skipped to avoid infinite redirect loops. Keep this list limited
     * to unauthenticated public pages and the logout cleanup action; adding authenticated
     * pages would turn timeout checker failures into a fail-open path for protected content.
     */
    private static final String[] EXEMPT_URLS_FOR_REQUEST_TIMEOUT_REDIRECT = {
            LOGOUT_PATH,
            "/logoutPage",
            "/index",
            "/loginfailed"
    };

    /**
     * Public static files the sign-in flow's shared frame is drawn with
     * ({@code login-shell-head.jspf}, {@code login-brand-panel.jspf} and the favicon), which a
     * session past its inactivity limit may still fetch instead of being redirected.
     *
     * <p>The inactivity redirect lands on {@code /logoutPage} while the session is still signed in
     * and still over the limit: the page itself is exempt above, and only the {@code POST /logout}
     * it sends half a second later ends the session. Without this list every file the page loads
     * would be answered with another redirect to {@code /logoutPage}, so the page would show
     * unstyled and without its logo. Every entry is already served to anonymous visitors through
     * {@link #EXEMPT_URLS}, so a timed-out session learns nothing it could not fetch without a
     * session, and every entry is also in {@link #EXEMPT_URLS_FOR_REQUEST_TIMEOUT}, so fetching
     * one never restarts the timer of the session being logged out. Keep this list to static
     * files; a page or an action here would outlive the timeout. {@link UserActivityFilter} asks
     * {@link #isSignInFrameAsset} the same question.</p>
     *
     * <p>Each entry matches exactly, without the path-info allowance the other lists
     * give their entries ({@code /images/carlos-logo.png/x} is redirected).
     * The unit test checks that each file is public and off the timer.</p>
     */
    static final List<String> SIGN_IN_FRAME_ASSETS = List.of(
            "/images/favicon.ico",
            "/images/carlos-logo.png",
            "/share/css/login-shell.css");

    /**
     * Initializes the filter on application startup.
     *
     * <p>Logs filter initialization for debugging and audit purposes.
     *
     * @param config FilterConfig servlet filter configuration (unused)
     * @throws ServletException if filter initialization fails
     */
    public void init(FilterConfig config) throws ServletException {
        logger.info("Starting Filter : " + getClass().getSimpleName());
        if (config != null) {
            configuredContextPath = ContainerRequestPath.configuredContextPath(config.getServletContext());
        }
        String limitProp = CarlosProperties.getInstance().getProperty("INACTIVITY_LIMIT_MINS");
        if (limitProp == null || limitProp.trim().isEmpty()) {
            logger.warn("INACTIVITY_LIMIT_MINS not configured, using default: 60 minutes");
        } else {
            logger.info("INACTIVITY_LIMIT_MINS configured: {} minutes", limitProp.trim());
        }
    }

    /**
     * Filters every HTTP request to enforce authentication and session management.
     *
     * <p>Request processing flow:
     * <ol>
     *   <li>Check for token-based authentication request/validation</li>
     *   <li>Verify session exists and contains "user" attribute</li>
     *   <li>Check URL against exemption lists</li>
     *   <li>Enforce inactivity timeout if configured</li>
     *   <li>Update last request time if not exempted</li>
     *   <li>Pass request to next filter in chain</li>
     * </ol>
     *
     * <p>Token-based authentication:
     * <ul>
     *   <li>request_token=true → generates and returns new token</li>
     *   <li>token parameter → validates token and sets session "user" attribute</li>
     * </ul>
     *
     * <p>Session validation:
     * <ul>
     *   <li>If no session or no "user" attribute → reject through
     *       {@link UnauthenticatedRejectionResolver} unless URL is exempt</li>
     *   <li>If session exists → check inactivity timeout</li>
     * </ul>
     *
     * <p>Inactivity timeout:
     * <ul>
     *   <li>Compares current time to "last_request_time" session attribute</li>
     *   <li>If exceeded INACTIVITY_LIMIT_MINS → redirect to {@code /logoutPage}; the heartbeat is
     *       answered that the sign-in is no longer valid, so that open windows close</li>
     *   <li>Updates "last_request_time" unless URL is in EXEMPT_URLS_FOR_REQUEST_TIMEOUT</li>
     * </ul>
     *
     * @param request ServletRequest the HTTP request to filter
     * @param response ServletResponse the HTTP response
     * @param chain FilterChain the filter chain to continue processing
     * @throws IOException if I/O error occurs during filtering
     * @throws ServletException if servlet-level error occurs during filtering
     * @see SecurityTokenManager for token-based authentication
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    @SuppressWarnings("java:S6541") // Existing authentication/session gate; broad refactor is outside this PR.
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        logger.debug("Entering LoginFilter.doFilter()");

        // Cast to HTTP-specific interfaces for session and redirect support
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        String contextPath = ContainerRequestPath.contextPath(configuredContextPath, httpRequest);
        // Exemptions are judged against the path the container mapped and Struts dispatches
        // (S2-086), not the raw URI: /carlos/ws/%2e%2e/admin/x starts with the exempt /ws/ prefix
        // as sent, but Tomcat decodes and normalises it to /admin/x, which is what runs.
        String requestURI = contextPath + ContainerRequestPath.of(httpRequest);
        String InActivityLimitInMins = CarlosProperties.getInstance().getProperty("INACTIVITY_LIMIT_MINS");
        if (InActivityLimitInMins == null || InActivityLimitInMins.trim().isEmpty()) {
            InActivityLimitInMins = "60";
        }

        // Handle token-based authentication (for API/service requests)
        SecurityTokenManager stm = SecurityTokenManager.getInstance();
        boolean tokenAuthenticatedRequest = false;
        if (stm != null && !isOAuthWrite(httpRequest.getMethod(), requestURI, contextPath)) {
            // Client requesting new token (request_token=true)
            if (request.getParameter("request_token") != null && request.getParameter("request_token").equals("true")) {
                stm.requestToken(httpRequest, httpResponse, chain);
                return;
            }

            // Client sending token for validation (sets "user" attribute in session if valid)
            if (request.getParameter("token") != null || request.getAttribute("token") != null) {
                boolean success = stm.handleToken(httpRequest, httpResponse, chain);
                if (!success) {
                    logger.warn("Rejected token authentication request: uri={}, remote={}",
                            LogSafe.sanitize(normalizeUri(requestURI)),
                            LogSafe.sanitize(httpRequest.getRemoteAddr()));
                    auditRejectedTokenAuthentication(httpRequest.getRemoteAddr());
                    return;
                }
                tokenAuthenticatedRequest = true;
            }
        }

        // Retrieve existing session without creating new one
        HttpSession session = httpRequest.getSession(false);
        if (tokenAuthenticatedRequest && session != null) {
            try {
                session.setAttribute(TOKEN_AUTH_SESSION_ATTR, Boolean.TRUE);
            } catch (IllegalStateException e) {
                logger.debug("Session already invalidated after token authentication");
                session = null;
            }
        }
        // Re-verify login and provider liveness on every authenticated session request.
        // A transient lookup failure answers 503 while preserving the session so a DB blip does
        // not mass-logout clinicians and discard unsaved notes, while still allowing logout routes
        // so clinicians on shared workstations can always sign out.
        if (session != null && hasAuthenticatedUser(session)) {
            LivenessStatus status = checkLoginLiveness(session);
            if (status == LivenessStatus.UNAVAILABLE) {
                if (!inListOfExemptions(requestURI, contextPath, EXEMPT_URLS_FOR_REQUEST_TIMEOUT_REDIRECT)) {
                    httpResponse.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                    return;
                }
            } else if (status == LivenessStatus.DEAD) {
                try {
                    session.invalidate();
                } catch (IllegalStateException _) {
                    logger.debug("Session already invalidated during liveness check");
                }
                session = null;
            }
        }
        // Redirect to logout page if no valid authenticated session exists
        if (session == null || !hasAuthenticatedUser(session)) {

            // If the requested resource is not exempt, redirect to logout page
            // SECURITY: Root directory auto-exemption was removed to prevent
            // accidental exposure of resources. All exemptions must be explicit.
            if (!inListOfExemptions(requestURI, contextPath, EXEMPT_URLS)
                    && !io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization
                            .permitsStaticRequest(httpRequest)) {
                // The PDF render browser must never be sent to the login page. That rejection is a
                // 302 to /logoutPage, which answers 200 text/html — and the renderer's network gate
                // only counts status >= 400, so a denied stylesheet or background image would be
                // recorded as a successful load and print as a blank region of a clinical PDF. Fail
                // with a status the gate can actually see.
                if (io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization
                        .isRendererRequest(httpRequest)) {
                    logger.warn("Renderer requested a resource outside its grant; denying with 403");
                    httpResponse.sendError(HttpServletResponse.SC_FORBIDDEN);
                    return;
                }
                UnauthenticatedRejectionResolver.rejectUnauthenticatedRequest(httpRequest, httpResponse);
                return;
            }
        }
        // Enforce inactivity timeout if configured and session exists
        else if (session != null && InActivityLimitInMins != null) {
            try {
                long minLimit = Long.parseLong(InActivityLimitInMins);

                Date lastRequestDate = (Date) session.getAttribute("last_request_time");
                Date thisRequestDate = new Date();
                long timeSinceLastRequest = -1;
                if (lastRequestDate != null) {
                    // Calculate time before session expires (convert minutes to milliseconds)
                    long timeBeforeExpire = 60 * 1000 * minLimit;
                    long lastRequest = lastRequestDate.getTime();
                    long thisRequest = thisRequestDate.getTime();
                    timeSinceLastRequest = thisRequest - lastRequest;
                    logger.debug("lastRequestDate.getTime() " + lastRequestDate.getTime() + " thisRequestDate.getTime() " + thisRequestDate.getTime() + " -- " + timeSinceLastRequest);
                    // Redirect to logout if inactivity limit exceeded, unless already on a logout or
                    // login page or fetching a file those pages are drawn with.
                    if (timeSinceLastRequest > timeBeforeExpire
                            && !inListOfExemptions(requestURI, contextPath, EXEMPT_URLS_FOR_REQUEST_TIMEOUT_REDIRECT)
                            && !isSignInFrameAsset(requestURI, contextPath)) {
                        if (matchesExemption(requestURI, contextPath, HEARTBEAT)) {
                            SessionHeartbeat2Action.answerIdle(httpResponse);
                            return;
                        }
                        httpResponse.sendRedirect(ContainerRequestPath.localPath(contextPath, "/logoutPage"));
                        return;
                    }
                }

                // Background polls still pass authentication and expiry checks above.
                // The refresh of either schedule never moves the timer, but starts it in a session that has
                // none: a session that only refreshes must end as well. The other exempt paths are left as they
                // were; a client that only uses /ws/ would otherwise be signed out while it is working.
                boolean startedByPoll = lastRequestDate == null
                        && matchesExemption(requestURI, contextPath, STARTS_INACTIVITY_TIMER);
                if (startedByPoll || (!isExemptFromInactivityTimer(httpRequest, requestURI, contextPath)
                        && (lastRequestDate == null || !Boolean.parseBoolean(httpRequest.getParameter("autoRefresh"))))) {
                    logger.debug("reseting timer list uri {}", LogSafe.sanitizeUri(httpRequest.getRequestURI()));
                    // nosemgrep: tainted-session-from-http-request -- thisRequestDate is a server-generated Date object (new Date()), not user input
                    session.setAttribute("last_request_time", thisRequestDate);
                }
            } catch (Exception e) {
                // Parameters the container could not decode are a fault of this request, not of
                // the inactivity check: answer the request and leave the session signed in (#6991).
                var malformed = io.github.carlos_emr.carlos.app.MalformedRequestParameters.in(e);
                if (malformed != null) {
                    io.github.carlos_emr.carlos.app.MalformedRequestParameters.refuse(malformed, httpRequest, httpResponse);
                    return;
                }
                if (inListOfExemptions(requestURI, contextPath, EXEMPT_URLS_FOR_REQUEST_TIMEOUT_REDIRECT)) {
                    logger.warn("ERROR checking for last activity on timeout-redirect-exempt public page; "
                                    + "skipping redirect to avoid loop. Limit Activity: {} uri={}",
                            LogSafe.sanitize(InActivityLimitInMins),
                            LogSafe.sanitizeUri(httpRequest.getRequestURI()), e);
                } else if (!httpResponse.isCommitted()) {
                    logger.error("ERROR checking for last activity. Failing closed. Limit Activity: {}",
                            LogSafe.sanitize(InActivityLimitInMins), e);
                    try {
                        session.invalidate();
                    } catch (IllegalStateException invalidateFailure) {
                        logger.warn("Unable to invalidate session after inactivity check failure: uri={}",
                                LogSafe.sanitizeUri(httpRequest.getRequestURI()), invalidateFailure);
                    }
                    httpResponse.sendRedirect(ContainerRequestPath.localPath(contextPath, "/logoutPage"));
                    return;
                } else {
                    logger.warn("Unable to redirect after inactivity check failure because response is already committed: uri={}",
                            LogSafe.sanitizeUri(httpRequest.getRequestURI()));
                    return;
                }
            }
        }

        // Continue filter chain processing
        logger.debug("LoginFilter chainning");
        chain.doFilter(request, response);
    }

    /**
     * Checks if a request URI matches any URL in the exemption list.
     *
     * <p>The request URI is first normalized to prevent bypass attempts using
     * path parameters ({@code ;jsessionid=...}), repeated slashes ({@code //}),
     * or dot segments ({@code .} / {@code ..}).
     *
     * <p>This method enforces path-boundary matching to prevent authentication
     * bypass via crafted URLs. The matching rules are:
     * <ul>
     *   <li>Exempt URLs ending with "/" are treated as directory prefixes and
     *       match any URI that starts with the exempt path (e.g., "/ws/" matches
     *       "/ws/anything").</li>
     *   <li>All other exempt URLs require either an exact match or that the
     *       next character in the URI is "/" (e.g., "/css/bootstrap" matches
     *       "/css/bootstrap" and "/css/bootstrap/file.css" but NOT
     *       "/css/bootstrapEvil").</li>
     * </ul>
     *
     * @param requestURI String the full request URI including context path
     * @param contextPath String the servlet context path (e.g., "/carlos")
     * @param EXEMPT_URLS String[] array of exempt URL paths (without context path)
     * @return boolean true if request URI matches any exempt URL with proper
     *         path boundaries, false otherwise
     */
    boolean inListOfExemptions(String requestURI, String contextPath, String[] EXEMPT_URLS) {
        return matchesExemption(requestURI, contextPath, EXEMPT_URLS);
    }

    /**
     * Reports whether requests to {@code requestURI} must not count as the user's own activity:
     * the paths in {@link #EXEMPT_URLS_FOR_REQUEST_TIMEOUT} (background polls such as the tab
     * alerts and the heartbeat, the schedule's self-refresh, and the login and logout pages) and
     * the files pages are drawn with. {@code UserActivityFilter} uses the same list, so the two inactivity timers
     * agree on what is a user request (issue #5305).
     *
     * @param requestURI the full request URI, including the context path
     * @param contextPath the servlet context path
     * @return {@code true} when the URI is exempt from the inactivity timer
     */
    public static boolean isExemptFromInactivityTimer(String requestURI, String contextPath) {
        return requestURI != null && (PAGE_FILE.matcher(normalizeUri(requestURI)).matches()
                || matchesExemption(requestURI, contextPath == null ? "" : contextPath,
                        EXEMPT_URLS_FOR_REQUEST_TIMEOUT));
    }

    /**
     * The same for one request. The old schedule refreshes itself with a GET of its own address. A status click
     * or a change of group is posted to that address, and a click on another day asks for it with
     * {@code Sec-Fetch-User: ?1}, which browsers send only when a person started the navigation: those are the
     * user's own. Browsers leave the header out over plain HTTP, and some never send it; there a click on
     * another day passes for a refresh.
     *
     * @param request the request, for its method and headers
     * @param requestURI the full request URI, including the context path
     * @param contextPath the servlet context path
     * @return {@code true} when the request must not count as the user's activity
     */
    // FindSecBugs SERVLET_HEADER: the header only tells a click from a refresh of a page the session may open
    // anyway; a client that forges it could as well ask for any other page to stay signed in.
    @SuppressFBWarnings(value = "SERVLET_HEADER",
            justification = "tells a click from a self-refresh for the inactivity timer; grants no access")
    public static boolean isExemptFromInactivityTimer(HttpServletRequest request, String requestURI, String contextPath) {
        return isExemptFromInactivityTimer(requestURI, contextPath)
                && !(("POST".equals(request.getMethod()) || "?1".equals(request.getHeader("Sec-Fetch-User")))
                        && matchesExemption(requestURI, contextPath == null ? "" : contextPath,
                                new String[] {SCHEDULE_PAGE}));
    }

    private static boolean isOAuthWrite(String method, String requestURI, String contextPath) {
        // A servlet parameter lookup makes Tomcat consume the form before CXF can check the
        // consent session or enforce the body limit. Only skip the legacy token parameter probe.
        return !"GET".equals(method) && !"HEAD".equals(method)
                && matchesExemption(requestURI, contextPath, OAUTH_ENDPOINTS);
    }

    /**
     * Reports whether {@code requestURI} is one of the public static files the sign-in flow's
     * shared frame is drawn with ({@link #SIGN_IN_FRAME_ASSETS}), which a session past its
     * inactivity limit may still fetch, so that the logout page it is sent to renders styled.
     * {@code UserActivityFilter} uses the same list, so neither timer redirects them.
     *
     * @param requestURI the full request URI, including the context path
     * @param contextPath the servlet context path
     * @return {@code true} when the URI names one of those files
     * @since 2026-12-09
     */
    public static boolean isSignInFrameAsset(String requestURI, String contextPath) {
        if (requestURI == null) {
            return false;
        }
        String context = contextPath == null ? "" : contextPath;
        String uri = normalizeUri(requestURI);
        if (!context.isEmpty() && !uri.startsWith(context)) {
            return false;
        }
        int contextLen = context.length();
        int relLen = uri.length() - contextLen;
        for (String asset : SIGN_IN_FRAME_ASSETS) {
            if (relLen == asset.length() && uri.regionMatches(contextLen, asset, 0, relLen)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesExemption(String requestURI, String contextPath, String[] exemptUrls) {
        requestURI = normalizeUri(requestURI);

        // Treat context root (e.g. /carlos/) as equivalent to /index (welcome file)
        if (isContextRootRequest(requestURI, contextPath)) {
            requestURI = contextPath + "/index";
        }
        if (!contextPath.isEmpty() && !requestURI.startsWith(contextPath)) {
            return false;
        }
        int contextLen = contextPath.length();
        int relLen = requestURI.length() - contextLen;
        for (String exemptUrl : exemptUrls) {
            int exemptLen = exemptUrl.length();
            if (relLen < exemptLen || !requestURI.regionMatches(contextLen, exemptUrl, 0, exemptLen)) {
                continue;
            }
            if (relLen == exemptLen
                    || requestURI.charAt(contextLen + exemptLen) == '/'
                    || exemptUrl.endsWith("/")) {
                return true;
            }
        }

        return false;
    }

    /**
     * Normalizes a URI by stripping path parameters, collapsing repeated
     * slashes, and resolving {@code .} / {@code ..} segments.
     *
     * <p>This prevents bypass attempts where an attacker uses path tricks
     * to match (or avoid matching) exempt URL patterns:
     * <ul>
     *   <li>{@code /login;jsessionid=abc} → {@code /login}</li>
     *   <li>{@code //ws///service} → {@code /ws/service}</li>
     *   <li>{@code /ws/../admin/secret} → {@code /admin/secret}</li>
     * </ul>
     *
     * @param uri the raw request URI
     * @return the normalized URI
     * @see io.github.carlos_emr.carlos.app.HttpMethodGuardFilter#normalizePath(String)
     */
    static String normalizeUri(String uri) {
        if (uri == null || uri.isEmpty()) {
            return uri;
        }
        if (uri.charAt(0) == '/'
                && uri.indexOf(';') < 0
                && uri.indexOf("//") < 0
                && uri.indexOf("/.") < 0) {
            return uri;
        }

        // Strip path parameters from each segment (;jsessionid=..., ;v=1.0, etc.)
        // Uses per-segment stripping so /ws;p=1/service;p=2 → /ws/service
        uri = PATH_PARAM_PATTERN.matcher(uri).replaceAll("");

        // Remember if URI had a trailing slash (important for directory matching)
        boolean hadTrailingSlash = uri.endsWith("/") && uri.length() > 1;

        // Collapse consecutive slashes (e.g., //admin///page.jsp → /admin/page.jsp)
        uri = REPEATED_SLASH_PATTERN.matcher(uri).replaceAll("/");

        // Resolve . and .. segments
        String[] segments = uri.split("/");
        Deque<String> stack = new ArrayDeque<>();
        for (String seg : segments) {
            if (seg.isEmpty() || ".".equals(seg)) {
                continue;
            } else if ("..".equals(seg)) {
                if (!stack.isEmpty()) {
                    stack.removeLast();
                }
            } else {
                stack.addLast(seg);
            }
        }

        StringBuilder normalized = new StringBuilder("/");
        Iterator<String> it = stack.iterator();
        while (it.hasNext()) {
            normalized.append(it.next());
            if (it.hasNext()) {
                normalized.append('/');
            }
        }

        // Preserve trailing slash for directory-style URIs
        if (hadTrailingSlash && normalized.length() > 1 && normalized.charAt(normalized.length() - 1) != '/') {
            normalized.append('/');
        }

        return normalized.toString();
    }

    private static void auditRejectedTokenAuthentication(String remoteAddr) {
        try {
            LogAction.addLog("", LogConst.LOGIN, LogConst.CON_LOGIN,
                    "token_authentication_rejected", remoteAddr);
        } catch (RuntimeException | LinkageError e) {
            logger.warn("Unable to audit rejected token authentication", e);
        }
    }

    private static boolean isContextRootRequest(String requestURI, String contextPath) {
        if (contextPath == null || contextPath.isEmpty()) {
            return "/".equals(requestURI);
        }

        return requestURI.equals(contextPath) || requestURI.equals(contextPath + "/");
    }

    /**
     * Reports whether the session carries usable authenticated-provider state.
     *
     * <p>This is the single definition of "logged in" for the canonical gate. A present but blank
     * {@code user} attribute is treated as unauthenticated: {@code Login2Action} stores the
     * provider number as {@code strAuth[0] != null ? strAuth[0].trim() : ""}, so an empty string is
     * a representable session state, and downstream defence-in-depth checks such as
     * {@code PMMFilter} already fail closed on blank users. Accepting blank here would let that
     * state reach Struts action execution, because Struts terminates the filter chain before the
     * later per-module filters run.</p>
     *
     * @param session the current session; never {@code null} at the call sites below
     * @return {@code true} only when a non-blank {@code user} attribute is present
     */
    private static boolean hasAuthenticatedUser(HttpSession session) {
        Object user;
        try {
            if (Boolean.TRUE.equals(session.getAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION))) {
                return false;
            }
            user = session.getAttribute("user");
        } catch (IllegalStateException e) {
            logger.debug("Session already invalidated while reading user attribute");
            return false;
        }
        if (user == null) {
            return false;
        }

        // Non-String values are not produced by the login flow, but a non-blank foreign type is
        // still more authenticated state than none; only blank text counts as unauthenticated.
        return !(user instanceof String userValue) || !userValue.isBlank();
    }

    /**
     * Evaluates whether the login (or token-authenticated provider) backing an authenticated
     * session is still live.
     *
     * @param session HttpSession non-null authenticated session
     * @return LivenessStatus {@code LIVE} when live; {@code DEAD} when dead, invalidated, or missing
     *         its security code; {@code UNAVAILABLE} when the lookup failed with an exception
     */
    private LivenessStatus checkLoginLiveness(HttpSession session) {
        Object code;
        Object tokenAuthenticated;
        Object userAttr;
        try {
            code = session.getAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE);
            tokenAuthenticated = session.getAttribute(TOKEN_AUTH_SESSION_ATTR);
            userAttr = session.getAttribute("user");
        } catch (IllegalStateException _) {
            logger.debug("Session already invalidated while reading liveness attributes");
            return LivenessStatus.DEAD;
        }
        try {
            if (code instanceof Integer securityNo) {
                return resolveAccountLivenessResolver().isLoginLive(securityNo)
                        ? LivenessStatus.LIVE
                        : LivenessStatus.DEAD;
            }
            if (Boolean.TRUE.equals(tokenAuthenticated) && userAttr instanceof String providerNo) {
                return resolveAccountLivenessResolver().isProviderLive(providerNo)
                        ? LivenessStatus.LIVE
                        : LivenessStatus.DEAD;
            }
        } catch (RuntimeException e) {
            logger.error("Account liveness lookup failed; returning 503 and keeping session", e);
            return LivenessStatus.UNAVAILABLE;
        }
        logger.warn("Rejecting authenticated session without security code");
        return LivenessStatus.DEAD;
    }

    /**
     * Cleanup method called when filter is destroyed on application shutdown.
     *
     * <p>Currently no cleanup is needed for this filter.
     */
    public void destroy() {
    }

}
