/**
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

package io.github.carlos_emr.carlos.webserv;

import java.io.IOException;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * Our www services are inherently stateless so we want to prevent excessive session object build up. This is caused because
 * the oscar permissions system sets credentials into the session space upon authentication.
 */
// @WebFilter(urlPatterns={"/ws/*"})
public class WebServiceSessionInvalidatingFilter implements jakarta.servlet.Filter {
    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        // nothing
    }

    @Override
    public void doFilter(ServletRequest tmpRequest, ServletResponse tmpResponse, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) tmpRequest;
        boolean hadSession = request.getSession(false) != null;

        try {
            chain.doFilter(tmpRequest, tmpResponse);
        } finally {
            String path = ContainerRequestPath.of(request);
            // Only invalidate sessions minted during stateless SOAP/WS calls; never destroy a
            // pre-existing browser session (prevents cross-site GET logout CSRF) or REST/OAuth sessions.
            if (!hadSession && !isSessionPreservingPath(path)) {
                HttpSession session = request.getSession(false);
                if (session != null) session.invalidate();
            }
        }
    }

    private static boolean isSessionPreservingPath(String path) {
        return matchesPrefix(path, "/ws/rs")
                || matchesPrefix(path, "/ws/oauth")
                || matchesPrefix(path, "/ws/services");
    }

    private static boolean matchesPrefix(String path, String prefix) {
        return path.equals(prefix) || path.startsWith(prefix + "/");
    }

    @Override
    public void destroy() {
        // can't think of anything to do right now.
    }
}
