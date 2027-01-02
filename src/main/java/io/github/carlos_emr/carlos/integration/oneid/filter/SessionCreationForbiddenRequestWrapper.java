/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.filter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpSession;

/**
 * Servlet request wrapper that strictly forbids {@link HttpSession} creation or mutation on
 * passive and cross-site Ontario ONE ID protocol endpoints ({@code POST /oneId/callback},
 * {@code POST /oneId/backchannelLogout}, and {@code GET /oneId/logoutReturn}).
 *
 * <p>Wrapping these requests ahead of {@code CSRFGuard}, {@code LogoutBroadcastFilter},
 * {@code LoginFilter}, and the page servlet guarantees that neither downstream filters nor a page
 * can accidentally mint an anonymous {@code HttpSession} or emit {@code Set-Cookie: JSESSIONID=...}
 * that would overwrite a clinician's {@code SameSite=Lax} session cookie during a cross-site
 * {@code form_post} or passive logout return.</p>
 *
 * <p>Code that can do without a session asks for {@code getSession(false)}, which finds none here.
 * The servlet contract promises a session to everyone who asks for a new one, so such a call ends
 * with an exception that says why there is none, and never with {@code null}.</p>
 *
 * @since 2026-12-05
 */
public class SessionCreationForbiddenRequestWrapper extends HttpServletRequestWrapper {

    private static final String NO_SESSION_HERE =
            "This ONE ID address is answered without a session: a new one would replace the session cookie of the person"
            + " who is signed in. Code that can do without a session asks for getSession(false)";

    /**
     * Wraps {@code request} so that nobody finds, creates or renames a session through it.
     *
     * @param request HttpServletRequest underlying servlet request
     */
    public SessionCreationForbiddenRequestWrapper(HttpServletRequest request) {
        super(request);
    }

    /** @throws IllegalStateException always: this call never answers {@code null}, and a session must not be made */
    @Override
    public HttpSession getSession() {
        throw new IllegalStateException(NO_SESSION_HERE);
    }

    /** @throws IllegalStateException if {@code create} is set, for the same reason as {@link #getSession()} */
    @Override
    public HttpSession getSession(boolean create) {
        if (create) {
            throw new IllegalStateException(NO_SESSION_HERE);
        }
        return null;
    }

    @Override
    public String changeSessionId() {
        throw new IllegalStateException("Session creation/mutation is forbidden on passive ONE ID endpoints");
    }
}
