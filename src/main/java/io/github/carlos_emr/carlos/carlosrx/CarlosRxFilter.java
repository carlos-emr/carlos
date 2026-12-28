/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.carlosrx;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

/**
 * Binds only /carlosrx requests to the independent prescribing workspace.
 *
 * @since 2026-12-26
 */
public final class CarlosRxFilter extends HttpFilter {
    private static final String MODULE = CarlosRxFilter.class.getName();

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String path = request.getServletPath();
        if (path.endsWith(".js") || path.endsWith(".css") || path.endsWith(".gif")) {
            chain.doFilter(request, response);
            return;
        }
        // Never replay a post from a stale tab against a different module's draft.
        if (!RxPageResolver.enabled(LoggedInInfo.getLoggedInInfoFromSession(request))) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        request.setAttribute(MODULE, Boolean.TRUE);
        chain.doFilter(new HttpServletRequestWrapper(request) {
            private CarlosRxSession workspace;

            @Override
            public HttpSession getSession(boolean create) {
                HttpSession current = super.getSession(create);
                if (current == null) return null;
                if (workspace == null || workspace.delegate() != current) {
                    workspace = new CarlosRxSession(current);
                }
                return workspace;
            }

            @Override
            public HttpSession getSession() {
                return getSession(true);
            }
        }, response);
    }

    /** Whether the request passed through the independent prescribing workspace filter. */
    public static boolean isWorkspace(HttpServletRequest request) {
        return Boolean.TRUE.equals(request.getAttribute(MODULE));
    }

    /** Return to the submitting module, including errors and post/redirect/get continuations. */
    public static String route(HttpServletRequest request, String legacy, String carlosRx) {
        return isWorkspace(request) ? carlosRx : legacy;
    }
}
