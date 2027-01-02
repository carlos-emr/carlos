/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 *
 * The three steps, and that two of them only report, come from struts.xml.
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Uses what browsers offer against attacks that start on another web site.
 *
 * <p>A browser says in its {@code Sec-Fetch-*} headers where a request comes from. A request from
 * another site is refused before the controller runs, unless it is a GET that opens a page, as a plain
 * link does. In a frame of another site the browser does not show that page, because of the
 * {@code frame-ancestors} of {@code ResponseDefaultsFilter}. Another host or port of the clinic's own
 * domain is the same site for a browser: what it posts is left to the CSRF token. A client that sends
 * no such headers is not a browser of today and is left to the other checks.</p>
 *
 * <p>The two report-only headers do not block anything. They let a developer see in the browser's
 * console what a stricter policy would block.</p>
 *
 * @since 2026-12-28
 */
final class BrowserPolicyInterceptor implements HandlerInterceptor {

    private static final Logger LOGGER = LogManager.getLogger(BrowserPolicyInterceptor.class);
    private static final String DEPENDS_ON = "Sec-Fetch-Dest,Sec-Fetch-Mode,Sec-Fetch-Site,Sec-Fetch-User";
    private static final String CONTENT_POLICY = "Content-Security-Policy-Report-Only";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PageHandlerMapping mapping;

    BrowserPolicyInterceptor(PageHandlerMapping mapping) {
        this.mapping = mapping;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (mapping.route(((HandlerMethod) handler).getMethod()).bare()) {
            return true;
        }
        response.setHeader("Vary", DEPENDS_ON);
        // Not later: the container takes no header after an error or after a page to which the handler forwards itself.
        reportOnly(request, response);
        if (isWelcome(request)) {
            return true;
        }
        LOGGER.warn("Refused a request to {} that another web site sent", LogSafe.sanitize(PagePath.of(request)));
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
        return false;
    }

    // FindSecBugs SERVLET_HEADER: a browser fills in these headers itself and lets no page set them. Another client can
    // send what it likes and gains nothing: the token, the session and the right are checked all the same.
    @SuppressFBWarnings(value = "SERVLET_HEADER", justification = "a browser fills in these headers itself; another client "
            + "gains nothing by sending others, because the token, the session and the right are checked all the same")
    private static boolean isWelcome(HttpServletRequest request) {
        String site = request.getHeader("Sec-Fetch-Site");
        if (StringUtils.isEmpty(site) || Strings.CI.equalsAny(site, "same-origin", "same-site", "none")) {
            return true;
        }
        boolean reads = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
        return reads && Strings.CI.equals(request.getHeader("Sec-Fetch-Mode"), "navigate")
                && !Strings.CI.equalsAny(request.getHeader("Sec-Fetch-Dest"), "embed", "object");
    }

    /** Completes the headers for a handler that has begun the session, as a sign-in does. */
    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
                           ModelAndView answer) {
        if (!mapping.route(((HandlerMethod) handler).getMethod()).bare()) {
            reportOnly(request, response);
        }
    }

    static void reportOnly(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cross-Origin-Embedder-Policy-Report-Only", "require-corp");
        if (request.getSession(false) != null && !response.containsHeader(CONTENT_POLICY)) {
            byte[] nonce = new byte[18];
            RANDOM.nextBytes(nonce);
            response.setHeader(CONTENT_POLICY, "object-src 'none'; script-src 'nonce-"
                    + Base64.getUrlEncoder().encodeToString(nonce)
                    + "' 'strict-dynamic' http: https:; base-uri 'none'; ");
        }
    }
}
