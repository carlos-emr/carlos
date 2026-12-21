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
 * {@code LoginFilter}, and Struts guarantees that neither downstream filters nor the action stack
 * can accidentally mint an anonymous {@code HttpSession} or emit {@code Set-Cookie: JSESSIONID=...}
 * that would overwrite a clinician's {@code SameSite=Lax} session cookie during a cross-site
 * {@code form_post} or passive logout return.</p>
 *
 * @since 2026-12-05
 */
public class SessionCreationForbiddenRequestWrapper extends HttpServletRequestWrapper {

    /**
     * Wraps {@code request} so all session creation and lookup calls return {@code null}.
     *
     * @param request HttpServletRequest underlying servlet request
     */
    public SessionCreationForbiddenRequestWrapper(HttpServletRequest request) {
        super(request);
    }

    @Override
    public HttpSession getSession() {
        return null;
    }

    @Override
    public HttpSession getSession(boolean create) {
        return null;
    }

    @Override
    public String changeSessionId() {
        throw new IllegalStateException("Session creation/mutation is forbidden on passive ONE ID endpoints");
    }
}
