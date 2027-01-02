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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.login.LoginCredentialCache;
import io.github.carlos_emr.carlos.login.PendingMfaChallenges;

/**
 * Keeps CSRFGuard's script servlet ({@code /csrfguard}) from creating sessions for anonymous
 * callers or exposing tokens across origins (including same-site sibling subdomains).
 *
 * <p>{@code JavaScriptServlet} creates a session, and a master token in it, for whoever asks. Each
 * anonymous request therefore cost a two-hour server session, and the token it returned was usable
 * by anyone holding that session cookie. A page only needs the token once someone has started to
 * log in, so this filter passes the request on only when the existing session (never a new one)
 * holds the login state: a logged-in {@code user}, the forced-reset credentials token, or a
 * pending MFA challenge, and {@code Sec-Fetch-Site} (when sent by a modern browser) is
 * {@code same-origin}. Every response carries {@code Cross-Origin-Resource-Policy: same-origin}.
 * Everyone else gets a script that does nothing, with status 200 so a page that loads it reports
 * no error, and {@code no-store} so it is not reused once the visitor has a session.</p>
 *
 * <p>Pages that read the token (for example {@code csrfTokenFetch.js}) find none and refuse the
 * POST, which is the right answer for a visitor who has not logged in: every protected route
 * needs a session anyway. The login, logout and index pages are not CSRF-protected and do not
 * load the token.</p>
 *
 * @since 2026-12-04
 */
public final class CsrfGuardScriptSessionGateFilter extends HttpFilter {

    /** What a caller without login state receives instead of CSRFGuard's script. */
    static final String NO_SESSION_SCRIPT =
            "/* CARLOS: no CSRF token is issued before login has started. */\n";

    /** Session attributes that show login is complete or under way. */
    private static final List<String> LOGIN_STATE_ATTRIBUTES = List.of(
            "user",
            LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR,
            PendingMfaChallenges.AUTH_ATTR,
            PendingMfaChallenges.TOKEN_ATTR,
            PendingMfaChallenges.PROVIDER_NO_ATTR,
            PendingMfaChallenges.LEGACY_REGISTRATION_SECRET_ATTR,
            OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE);

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        response.setHeader("Cross-Origin-Resource-Policy", "same-origin");
        if (isAllowedFetchSite(request) && holdsLoginState(request.getSession(false))) {
            chain.doFilter(request, response);
            return;
        }
        byte[] body = NO_SESSION_SCRIPT.getBytes(StandardCharsets.UTF_8);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/javascript;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.setContentLength(body.length);
        if (!"HEAD".equals(request.getMethod())) {
            response.getOutputStream().write(body);
        }
    }

    private static boolean isAllowedFetchSite(HttpServletRequest request) {
        String fetchSite = request.getHeader("Sec-Fetch-Site");
        return fetchSite == null || "same-origin".equals(fetchSite.trim().toLowerCase(Locale.ROOT));
    }

    private static boolean holdsLoginState(HttpSession session) {
        if (session == null) {
            return false;
        }
        try {
            for (String attribute : LOGIN_STATE_ATTRIBUTES) {
                if (session.getAttribute(attribute) != null) {
                    return true;
                }
            }
            return false;
        } catch (IllegalStateException invalidated) {
            // The session was invalidated while this request held it (a concurrent logout).
            return false;
        }
    }
}
