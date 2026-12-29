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
package io.github.carlos_emr.carlos.status.action;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.PrintWriter;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Lightweight JSON endpoint for client-side session-validity polling.
 * Returns {@code {"valid": true|false}}. Intentionally unauthenticated (the
 * endpoint is whitelisted in LoginFilter so stale tabs can discover an
 * expired session without being redirected to the login page).
 *
 * <p>Replaces the former {@code /status/sessionHeartbeat.jsp} which has
 * been deleted. Preserves the {@code session="false"}-equivalent semantics
 * by calling {@code request.getSession(false)} — this action never creates
 * a new session just to observe one.
 *
 * <p>Sets strict no-cache headers so browser caches or proxies never serve
 * stale liveness answers.
 */
@PageController
public final class SessionHeartbeatController extends PageSupport {

    /** Context-relative address of the heartbeat. */
    public static final String PATH = "/status/SessionHeartbeat";

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/status/SessionHeartbeat", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        HttpSession session = request.getSession(false);
        write(response, "{\"valid\":" + (session != null && session.getAttribute("user") != null) + "}");

        return NONE;
    }

    /**
     * Writes the heartbeat's answer for a sign-in that is past its inactivity limit. The filters that
     * refuse such a sign-in use it instead of a redirect: a script follows a redirect without noticing,
     * and takes the logout page for a failed poll. {@code idle} says that the server still holds the
     * session and would turn the next sign-in away, so the window has to end it on the logout page.
     *
     * @param response HttpServletResponse the response to a request for {@link #PATH}
     * @throws IOException if the answer cannot be written
     */
    public static void answerIdle(HttpServletResponse response) throws IOException {
        write(response, "{\"valid\":false,\"idle\":true}");
    }

    // FindSecBugs XSS_SERVLET: the answer is JSON made of fixed words, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "the answer is JSON made of fixed words, not an HTML XSS sink")
    private static void write(HttpServletResponse response, String answer) throws IOException {
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setDateHeader("Expires", 0);
        try (PrintWriter out = response.getWriter()) {
            out.write(answer);
        }
    }
}
