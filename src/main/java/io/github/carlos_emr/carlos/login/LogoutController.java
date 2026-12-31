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
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdAssuranceCookie;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdCorrelationCookie;
import io.github.carlos_emr.carlos.integration.oneid.web.OneIdWebReplies;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Signs the user out: ends the session, deletes the cookies of the browser, and ends the ONE ID session if the user came with one.
 *
 * <p>The address is public, because it also has to work when the session has ended before. Only POST: a link or a browser that loads
 * pages ahead must not sign anybody out.
 *
 * @since 2026-02-10
 */
@Controller
public class LogoutController {

    private static final Logger LOGGER = MiscUtils.getLogger();

    // Needs the settings and keys of ONE ID, so it is created with the first user who came from there.
    private final ObjectProvider<OneIdLogoutService> oneIdLogout;

    public LogoutController(ObjectProvider<OneIdLogoutService> oneIdLogout) {
        this.oneIdLogout = oneIdLogout;
    }

    /** Leads to the sign-in page, to ONE ID to end the session there, or to a page that says that this did not work. */
    @PostMapping("/logout")
    @PublicPage
    public String logout(HttpServletRequest request, HttpServletResponse response, Model model) {
        HttpSession session = request.getSession(false);
        OneIdSession oneId = session == null ? OneIdSession.NONE : OneIdSession.of(session, request);
        if (session != null) {
            end(session, request.getRemoteAddr());
        }
        OneIdGrantEnforcementService.clearDeploymentOneIdCookies(request, response);
        deleteCookies(request, response);
        return oneId.grant() == null ? "redirect:/index" : endOneIdSession(oneId, request, response, model);
    }

    /** Ends the session before anything that can fail: neither the database nor ONE ID may keep it alive. */
    private static void end(HttpSession session, String remoteAddress) {
        String user = (String) session.getAttribute("user");
        PendingMfaChallenges.clearFromSession(session);
        LoginCredentialCache.getInstance().invalidateFromSession(session);
        session.invalidate();
        if (user != null) {
            try {
                LogAction.addLog(user, LogConst.LOGOUT, LogConst.CON_LOGIN, "", remoteAddress);
            } catch (RuntimeException failure) {
                LOGGER.error("A sign-out is missing in the audit log: {}", LogSafe.exceptionTrace(failure));
            }
        }
    }

    /**
     * Deletes each cookie at the context path, where the session cookie is, and at the root, where the eForm generator and the
     * download scripts set theirs: a browser sends no path with a cookie and deletes it only at its own. The values that came are
     * not sent back.
     */
    // FindSecBugs INSECURE_COOKIE/COOKIE_USAGE: these are empty cookies that end at once. Write no other cookie under this suppression.
    @SuppressFBWarnings(value = {"INSECURE_COOKIE", "COOKIE_USAGE"},
            justification = "only empty maxAge(0) deletion cookies with HttpOnly and SameSite")
    private static void deleteCookies(HttpServletRequest request, HttpServletResponse response) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return;
        }
        for (String path : deletionPaths(ContainerRequestPath.contextPath(request))) {
            for (Cookie cookie : cookies) {
                if (OneIdAssuranceCookie.isAssuranceCookieName(cookie.getName())
                        || OneIdCorrelationCookie.isCorrelationCookieName(cookie.getName())) {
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

    /** The context path where the session cookie lives, then the root; just the root at the root context. */
    static List<String> deletionPaths(String contextPath) {
        String safeContext = ContainerRequestPath.normalizeContextPath(contextPath);
        return safeContext.isEmpty() ? List.of("/") : List.of(safeContext, "/");
    }

    private String endOneIdSession(OneIdSession oneId, HttpServletRequest request, HttpServletResponse response, Model model) {
        boolean stillOpen;
        try {
            OneIdLogoutService.FullLogoutOutcome outcome = oneIdLogout.getObject().handleFullCarlosLogout(
                    oneId.grant(), oneId.otherGrant(), oneId.securityNo(), request, response, request.getRemoteAddr());
            if (StringUtils.isNotBlank(outcome.endSessionRedirectUrl())) {
                OneIdWebReplies.externalNavigation(response, outcome.endSessionRedirectUrl());
                return null;
            }
            stillOpen = outcome.brokerLogoutDeferred();
        } catch (IOException | RuntimeException failure) {
            LOGGER.error("The ONE ID session could not be ended: {}", LogSafe.exceptionTrace(failure));
            stillOpen = true;
        }
        if (!stillOpen) {
            return "redirect:/index";
        }
        model.addAttribute("logoutCompleted", true);
        model.addAttribute("oneIdBrokerLogoutDeferred", true);
        return "login/logout";
    }

    /**
     * What a session had of ONE ID.
     *
     * @param grant      the grant in use, or {@code null}
     * @param otherGrant the grant of the sign-in, if a later one (after a reconnect or a change of the organisation) is in use:
     *                   it has to end as well
     * @param securityNo the login of the user, if it is known
     */
    private record OneIdSession(String grant, String otherGrant, Integer securityNo) {

        private static final OneIdSession NONE = new OneIdSession(null, null, null);

        private static OneIdSession of(HttpSession session, HttpServletRequest request) {
            String signIn = handle(session, SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
            String later = handle(session, OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);
            Integer login = loginOf(session, request);
            return later == null ? new OneIdSession(signIn, null, login) : new OneIdSession(later, signIn, login);
        }

        private static String handle(HttpSession session, String name) {
            return session.getAttribute(name) instanceof String handle && !handle.isBlank() ? handle : null;
        }

        private static Integer loginOf(HttpSession session, HttpServletRequest request) {
            LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (user != null && user.getLoggedInSecurity() != null && user.getLoggedInSecurity().getSecurityNo() != null) {
                return user.getLoggedInSecurity().getSecurityNo();
            }
            return session.getAttribute(SessionConstants.LOGGED_IN_SECURITY) instanceof Security login ? login.getSecurityNo() : null;
        }
    }
}
