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

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import org.springframework.web.bind.annotation.GetMapping;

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

    @GetMapping("/status/SessionHeartbeat")
    @PublicPage
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        HttpSession session = request.getSession(false);
        SessionHeartbeat.write(response, "{\"valid\":" + (session != null && session.getAttribute("user") != null) + "}");

        return NONE;
    }
}
