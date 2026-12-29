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

package io.github.carlos_emr.carlos.login;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action class that handles user logout and session cleanup for CARLOS EMR.
 *
 * <p>This action manages three logout scenarios:
 * <ul>
 *   <li>Standard logout - User explicitly logs out</li>
 *   <li>Session timeout - User session expires due to inactivity</li>
 *   <li>Login failure - Logout triggered after failed authentication</li>
 * </ul>
 *
 * <p>Logout operations performed:
 * <ol>
 *   <li>Invalidate HTTP session to clear all session attributes</li>
 *   <li>Log logout event with user ID and IP address for audit trail</li>
 *   <li>Clear all browser cookies by setting maxAge to 0</li>
 *   <li>Return SUCCESS to redirect user to login page</li>
 * </ol>
 *
 * <p>Security considerations:
 * <ul>
 *   <li>Session invalidation prevents session fixation attacks</li>
 *   <li>Cookie clearing ensures complete logout across browser tabs</li>
 *   <li>Audit logging provides PHI-compliant access tracking</li>
 *   <li>Safe handling of null sessions (already logged out)</li>
 * </ul>
 *
 * <p>Usage from JSP/URL:
 * <pre>
 * /logout                     # Standard logout
 * /logout?method=sessionTimeout  # Session timeout
 * /logout?method=failure         # Login failure
 * </pre>
 *
 * <p>Struts configuration (struts.xml):
 * <pre>
 * &lt;action name="logout" class="io.github.carlos_emr.carlos.login.LogoutController"&gt;
 *     &lt;result name="success" type="redirect"&gt;/index&lt;/result&gt;
 *     &lt;result name="brokerLogoutDeferred"&gt;/WEB-INF/jsp/login/logout.jsp&lt;/result&gt;
 * &lt;/action&gt;
 * </pre>
 *
 * @see Login2Action for authentication and session creation
 * @see LogAction for audit logging
 * @since 2026-02-10
 */
@PageController
public class LogoutController extends PageSupport {
    /** Struts result of a completed CARLOS logout whose ONE ID logout could not be confirmed. */
    static final String BROKER_LOGOUT_DEFERRED = "brokerLogoutDeferred";

    private final ObjectProvider<OneIdLogoutService> oneIdLogoutService;

    public LogoutController(ObjectProvider<OneIdLogoutService> oneIdLogoutService) {
        this.oneIdLogoutService = oneIdLogoutService;
    }

    /**
     * Main execution method that routes to specific logout handler based on method parameter.
     *
     * <p>Rejects non-POST requests with 405 before any side effect fires: session
     * invalidation and cookie deletion are mutations and must not be triggered by
     * a GET link click or browser pre-fetch.
     *
     * <p>No {@code SecurityInfoManager.hasPrivilege()} check is performed here.
     * {@code /logout} is listed in {@code LoginFilter.EXEMPT_URLS} specifically
     * because it must accept requests even after the session has already expired
     * (session-timeout flow). Calling {@code hasPrivilege()} on a null or expired
     * session would block the very cleanup this action is meant to perform.
     *
     * <p>This method examines the "method" request parameter to determine which
     * logout scenario applies:
     * <ul>
     *   <li>method=sessionTimeout → {@link #sessionTimeout}</li>
     *   <li>method=failure → {@link #failure}</li>
     *   <li>no method parameter → {@link #logout} (standard logout)</li>
     * </ul>
     *
     * @return String Struts2 result name (SUCCESS after POST; NONE after 405 for non-POST)
     */
    @RequestMapping(path = "/logout", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(redirect = "/index")
    // Not a redirect: the page reads request attributes.
    @Outcome(name = "brokerLogoutDeferred", view = "/WEB-INF/jsp/login/logout.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Logout invalidates the session and deletes cookies — reject non-POST to
        // prevent these side effects from firing on a plain GET link or pre-fetch.
        if (!"POST".equals(request.getMethod().toUpperCase(Locale.ROOT))) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        String method = request.getParameter("method");

        // Route to appropriate logout handler based on method parameter
        if ("sessionTimeout".equals(method)) {
            return sessionTimeout(request, response);
        } else if ("failure".equals(method)) {
            return failure(request, response);
        }

        // Default to standard logout if no method specified
        return logout(request, response);
    }

    /**
     * Handles logout due to session timeout.
     *
     * <p>Called when user's session expires due to inactivity (default 2 hours).
     * Currently delegates to {@link #logout} for session cleanup.
     *
     * @return String Struts2 result name (SUCCESS)
     */
    public String sessionTimeout(HttpServletRequest request, HttpServletResponse response) {
        return logout(request, response);
    }

    /**
     * Handles logout after login failure.
     *
     * <p>Called when authentication fails and user is redirected to logout page.
     * Currently delegates to {@link #logout} for session cleanup.
     *
     * @return String Struts2 result name (SUCCESS)
     */
    public String failure(HttpServletRequest request, HttpServletResponse response) {
        return logout(request, response);
    }

    /**
     * Performs complete logout operation including session invalidation, audit logging, and cookie cleanup.
     *
     * <p>Logout operations performed:
     * <ol>
     *   <li>Retrieve existing session (if any) - does not create new session</li>
     *   <li>Extract user ID from session for audit logging</li>
     *   <li>Invalidate session to clear all attributes and prevent reuse</li>
     *   <li>Log logout event with user ID and client IP address</li>
     *   <li>Expire every cookie the request carried, at the context path and at {@code /}</li>
     * </ol>
     *
     * <p>Cookie cleanup creates fresh deletion cookies (empty value, maxAge=0) for each
     * cookie name found in the request, avoiding reflection of attacker-controlled cookie
     * values into Set-Cookie response headers. A browser sends a cookie's name and value but
     * not the path it was set with, and only a deletion at that same path removes it, so each
     * name is expired at every path {@code deletionPaths(contextPath)} returns: the context path,
     * where the session cookie lives, and {@code /}, where the eForm generator and the download
     * scripts set theirs (just {@code /} at the root context). For each name and path it:
     * <ul>
     *   <li>Creates a new Cookie with that name and an empty value</li>
     *   <li>Sets the path from {@code deletionPaths(contextPath)}; the original cookie's path is
     *       never copied (the request does not carry it)</li>
     *   <li>Keeps the original cookie's domain only when the request reported one</li>
     *   <li>Sets maxAge to 0 for immediate browser deletion</li>
     *   <li>Sets Secure (conditional on HTTPS), HttpOnly, and SameSite=Strict</li>
     *   <li>Adds the fresh deletion cookie to the response</li>
     * </ul>
     *
     * <p>Audit logging:
     * <ul>
     *   <li>Logs logout event only if user ID is available in session</li>
     *   <li>Records user ID, action type (LOGOUT), context (LOGIN), and IP address</li>
     *   <li>Provides PHI-compliant audit trail for security and compliance</li>
     * </ul>
     *
     * @return String Struts2 result name: SUCCESS for the login page, "brokerLogoutDeferred" for the
     *         logout page with the ONE ID notice, or NONE after the redirect to the ONE ID logout
     * @see HttpSession#invalidate() for session cleanup
     * @see Cookie#setMaxAge(int) for cookie expiration
     * @see LogAction#addLog for audit logging
     */
    // FindSecBugs INSECURE_COOKIE/COOKIE_USAGE: logout writes empty maxAge(0) deletion cookies only.
    // Do not add persistent or sensitive cookie writes under this suppression.
    @SuppressFBWarnings(value = {"INSECURE_COOKIE", "COOKIE_USAGE", "UNVALIDATED_REDIRECT"}, justification = "logout only creates empty maxAge(0) deletion cookies with HttpOnly and SameSite, and redirects only to a server-pinned ONE ID endSessionUrl built by OneIdLogoutService")
    public String logout(HttpServletRequest request, HttpServletResponse response) {

        // Retrieve existing session without creating new one
        HttpSession session = request.getSession(false);
        String oneIdHandleSnapshot = null;
        String oneIdAdditionalHandleSnapshot = null;
        Integer actorSecurityNo = null;

        // Invalidate session and log logout event if session exists
        if (session != null) {
            String user = (String) session.getAttribute("user");
            Object directHandle = session.getAttribute(io.github.carlos_emr.carlos.utility.SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
            Object stepUpHandle = session.getAttribute(
                    io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);
            // A Direct ONE ID session can also hold a step-up grant (a reconnect or an organisation
            // switch). The step-up grant is the one in use, so it leads; the other is ended with it.
            // Handing over only the first found would leave the second active after logout.
            String directSnapshot = directHandle instanceof String s && !s.isBlank() ? s : null;
            String stepUpSnapshot = stepUpHandle instanceof String s && !s.isBlank() ? s : null;
            if (stepUpSnapshot != null) {
                oneIdHandleSnapshot = stepUpSnapshot;
                oneIdAdditionalHandleSnapshot = directSnapshot;
            } else {
                oneIdHandleSnapshot = directSnapshot;
            }
            io.github.carlos_emr.carlos.utility.LoggedInInfo info =
                    io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request);
            if (info != null && info.getLoggedInSecurity() != null) {
                actorSecurityNo = info.getLoggedInSecurity().getSecurityNo();
            }
            if (actorSecurityNo == null) {
                Object secObj = session.getAttribute(
                        io.github.carlos_emr.carlos.utility.SessionConstants.LOGGED_IN_SECURITY);
                if (secObj instanceof io.github.carlos_emr.carlos.commn.model.Security sec) {
                    actorSecurityNo = sec.getSecurityNo();
                }
            }

            PendingMfaChallenges.clearFromSession(session);
            LoginCredentialCache.getInstance().invalidateFromSession(session);
            // ALWAYS invalidate local session immediately before any DB or broker calls.
            session.invalidate();
            // Log logout event for audit trail (only if user was logged in)
            if (user != null) {
                try {
                    LogAction.addLog(user, LogConst.LOGOUT, LogConst.CON_LOGIN, "", request.getRemoteAddr());
                } catch (RuntimeException ignoredAuditErr) {
                    // Local session is already destroyed; never fail logout on audit/maintenance barrier.
                }
            }
        }

        // Delete deployment-owned ONE ID cookies at their exact issued paths (<contextPath> and <contextPath>/oneId).
        io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService
                .clearDeploymentOneIdCookies(request, response);

        // Clear deployment session cookie using its exact context path without disturbing sibling apps.
        String contextPath = ContainerRequestPath.contextPath(request);
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (String path : deletionPaths(contextPath)) {
                for (Cookie cookie : cookies) {
                    if (io.github.carlos_emr.carlos.integration.oneid.session.OneIdAssuranceCookie.isAssuranceCookieName(cookie.getName())
                            || io.github.carlos_emr.carlos.integration.oneid.session.OneIdCorrelationCookie.isCorrelationCookieName(cookie.getName())) {
                        continue;
                    }
                    Cookie deletion = new Cookie(cookie.getName(), "");
                    deletion.setMaxAge(0);
                    deletion.setPath(path);
                    if (cookie.getDomain() != null) {
                        deletion.setDomain(cookie.getDomain());
                    }
                    // Browsers reject Secure cookies set over HTTP, including deletions.
                    deletion.setSecure(request.isSecure());
                    deletion.setHttpOnly(true);
                    deletion.setAttribute("SameSite", "JSESSIONID".equals(cookie.getName()) ? "Lax" : "Strict");
                    response.addCookie(deletion);
                }
            }
        }

        request.setAttribute("logoutCompleted", Boolean.TRUE);

        // Only resolve ONE ID logout orchestration when the departed session actually held a ONE ID grant.
        if (oneIdHandleSnapshot != null) {
            try {
                io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService oneIdLogoutService =
                        this.oneIdLogoutService.getObject();
                io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService.FullLogoutOutcome outcome =
                        oneIdLogoutService.handleFullCarlosLogout(
                                oneIdHandleSnapshot, oneIdAdditionalHandleSnapshot, actorSecurityNo,
                                request, response, request.getRemoteAddr());
                if (outcome.endSessionRedirectUrl() != null && !outcome.endSessionRedirectUrl().isBlank()) {
                    return io.github.carlos_emr.carlos.integration.oneid.web.OneIdControllerSupport
                            .redirectExternalNavigation(response, outcome.endSessionRedirectUrl());
                }
                if (outcome.brokerLogoutDeferred()) {
                    return brokerLogoutDeferred(request);
                }
            } catch (java.io.IOException | RuntimeException oneIdErr) {
                return brokerLogoutDeferred(request);
            }
        }

        return SUCCESS;
    }

    /**
     * Leads to the logout page with the notice that the ONE ID session may still be open. This result
     * forwards: the redirect of an ordinary logout would lose the notice with the request.
     */
    private String brokerLogoutDeferred(HttpServletRequest request) {
        request.setAttribute("oneIdBrokerLogoutDeferred", Boolean.TRUE);
        return BROKER_LOGOUT_DEFERRED;
    }

    /** The context path where the session cookie lives, then the root; just the root at the root context. */
    static List<String> deletionPaths(String contextPath) {
        String safeContext = ContainerRequestPath.normalizeContextPath(contextPath);
        if (safeContext.isEmpty()) {
            return List.of("/");
        }
        return List.of(safeContext, "/");
    }
}
