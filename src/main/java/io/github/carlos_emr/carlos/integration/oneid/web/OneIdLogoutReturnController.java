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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.app.mvc.BarePage;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Strictly passive page for {@code GET /oneId/logoutReturn} (a {@link BarePage},
 * wrapped in {@code SessionCreationForbiddenRequestWrapper}, excluded from
 * {@code LogoutBroadcastFilter} and {@code CsrfGuardScriptInjectionFilter}).
 *
 * <p>Never creates a session, never writes DB state, gates on an active ONE ID profile so
 * disabled Ontario installations return {@code 503} without querying logout-return rows, and
 * displays Local CARLOS Logout, Token Revocation, and ONE ID Broker Logout statuses separately
 * (noting external federated hospital IdPs may retain their own session per {@code DC_GR_14}).</p>
 *
 * @since 2026-12-05
 */
@PageController
public class OneIdLogoutReturnController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdLogoutService logoutService;
    private final transient OneIdProfileRuntimeLoader profileLoader;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdLogoutReturnController() {
        this(new OneIdFeatureAvailability(), null, null);
    }

    /** Constructor for deterministic unit testing without explicit profile loader. */
    public OneIdLogoutReturnController(
            OneIdFeatureAvailability availability,
            OneIdLogoutService logoutService) {
        this(availability, logoutService, null);
    }

    /** Constructor for deterministic unit testing with explicit profile loader. */
    public OneIdLogoutReturnController(
            OneIdFeatureAvailability availability,
            OneIdLogoutService logoutService,
            OneIdProfileRuntimeLoader profileLoader) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.logoutService = logoutService;
        this.profileLoader = profileLoader;
    }

    @RequestMapping(path = "/oneId/logoutReturn", method = {RequestMethod.GET, RequestMethod.POST})
    @BarePage
    @Outcome(view = "/WEB-INF/jsp/login/oneIdLogoutReturn.jsp")
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        applySensitiveHeaders(resp);

        if (!"GET".equalsIgnoreCase(req.getMethod()) && !"HEAD".equalsIgnoreCase(req.getMethod())) {
            return rejectMethod(resp, "GET, HEAD");
        }
        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        OneIdProfileRuntimeLoader loader = resolveBean(profileLoader, OneIdProfileRuntimeLoader.class);
        if (loader == null || loader.loadActiveProfile().isEmpty()) {
            return sendUnavailable(resp, availability);
        }

        OneIdLogoutService svc = resolveBean(logoutService, OneIdLogoutService.class);
        if (svc == null) {
            return sendUnavailable(resp, availability);
        }
        OneIdLogoutService.LogoutReturnState state = svc.inspectLogoutReturn(req.getParameter("state"));
        req.setAttribute("oneIdLogoutState", state);
        return SUCCESS;
    }
}
