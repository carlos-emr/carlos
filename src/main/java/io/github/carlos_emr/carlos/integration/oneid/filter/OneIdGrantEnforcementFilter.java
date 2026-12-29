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

import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.sec.UnauthenticatedRejectionResolver;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * Request-boundary Direct ONE ID grant enforcement filter mapped in {@code web.xml} <em>after</em>
 * {@code CdsImportMaintenanceFilter} and <em>before</em> {@code UserActivityFilter}, Struts,
 * servlets, and {@code CXFServlet} {@code /ws/*} ({@code REQUEST} dispatcher only).
 *
 * <p>Executes <strong>zero SQL queries and zero Spring lookups</strong> on ordinary password
 * sessions (whenever {@link SessionConstants#ONEID_PRIMARY_GRANT_HANDLE} is absent from the
 * session). For Direct ONE ID primary sessions, delegates to
 * {@link OneIdGrantEnforcementService#enforceDirectPrimarySession(HttpServletRequest, HttpServletResponse)}
 * whose transactions complete strictly <em>before</em> {@code chain.doFilter(...)} runs (preserving
 * {@code DbConnectionFilter} invariants). When the session cannot be checked because a read failed,
 * the answer is a 503 and the session is kept.</p>
 *
 * @since 2026-12-05
 */
public class OneIdGrantEnforcementFilter implements Filter {

    private final Supplier<OneIdGrantEnforcementService> serviceSupplier;

    /** Default servlet-container constructor resolving the Spring bean lazily on Direct ONE ID traffic only. */
    public OneIdGrantEnforcementFilter() {
        this(() -> SpringUtils.getBean(OneIdGrantEnforcementService.class));
    }

    /** Constructor for deterministic unit testing. */
    public OneIdGrantEnforcementFilter(OneIdGrantEnforcementService service) {
        this(() -> service);
    }

    private OneIdGrantEnforcementFilter(Supplier<OneIdGrantEnforcementService> serviceSupplier) {
        this.serviceSupplier = serviceSupplier;
    }

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        // Lazy Spring lookup; no startup DB access.
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest httpReq) || !(response instanceof HttpServletResponse httpResp)) {
            chain.doFilter(request, response);
            return;
        }

        HttpSession session = httpReq.getSession(false);
        if (session == null || session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE) == null) {
            // Fast path for native password sessions and anonymous requests: zero SQL, zero Spring lookup!
            chain.doFilter(httpReq, httpResp);
            return;
        }

        OneIdGrantEnforcementService service = serviceSupplier.get();
        OneIdGrantEnforcementService.EnforcementAction action =
                service.enforceDirectPrimarySession(httpReq, httpResp);

        if (action == OneIdGrantEnforcementService.EnforcementAction.REJECT_UNAUTHENTICATED) {
            UnauthenticatedRejectionResolver.rejectUnauthenticatedRequest(httpReq, httpResp);
            return;
        }

        if (action == OneIdGrantEnforcementService.EnforcementAction.TEMPORARILY_UNAVAILABLE) {
            // Nothing is served, and the session stays for the next request. The heartbeat gets the
            // same answer: its page script takes only a readable {"valid":false} as a sign-out.
            httpResp.setHeader("Cache-Control", "no-store");
            httpResp.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return;
        }

        // ALLOW or HEARTBEAT_INVALIDATED (where session is already invalidated so
        // SessionHeartbeatController returns 200 {"valid":false} and broadcasts logout).
        chain.doFilter(httpReq, httpResp);
    }

    @Override
    public void destroy() {
        // Nothing to release.
    }
}
