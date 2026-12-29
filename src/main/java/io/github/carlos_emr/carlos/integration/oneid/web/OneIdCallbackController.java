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
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET|POST /oneId/callback} — OIDC redirect callback endpoint, a {@link BarePage} so that
 * nothing reads a parameter before it does, and CSRF-exempt in
 * {@code Owasp.CsrfGuard.properties} (protected instead by single-use {@code state} +
 * host-only {@code OneIdCorrelationCookie} + RFC 9207 {@code iss}/{@code client_id} +
 * zero-session {@code form_post} continuation).
 *
 * @since 2026-12-05
 */
@PageController
public final class OneIdCallbackController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdAuthorizationFlowService authFlowService;

    /**
     * Default Struts constructor using lazy Spring resolution.
     */
    public OneIdCallbackController() {
        this(null, null);
    }

    OneIdCallbackController(
            OneIdFeatureAvailability availability,
            OneIdAuthorizationFlowService authFlowService) {
        this.availability = availability;
        this.authFlowService = authFlowService;
    }

    @RequestMapping(path = "/oneId/callback", method = {RequestMethod.GET, RequestMethod.POST})
    // handleCallback reads the raw body: nothing may ask for a parameter before it.
    @BarePage
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        String method = req.getMethod();

        if (!"GET".equalsIgnoreCase(method) && !"POST".equalsIgnoreCase(method)) {
            return rejectMethod(resp, "GET, POST");
        }

        OneIdFeatureAvailability avail = availability != null ? availability : new OneIdFeatureAvailability();
        if (!avail.isOntarioBillingRegion()) {
            return sendUnavailable(resp, avail);
        }

        OneIdAuthorizationFlowService flow = resolveBean(authFlowService, OneIdAuthorizationFlowService.class);
        if (flow == null) {
            return sendUnavailable(resp, avail);
        }

        OneIdAuthorizationFlowService.CallbackOutcome outcome =
                flow.handleCallback(req, resp, resolveClientIp(req));
        if ("ONEID_UNAVAILABLE".equals(outcome.reasonCode())) {
            return sendUnavailable(resp, avail);
        }
        if ("RATE_LIMITED".equals(outcome.reasonCode())) {
            return sendTooManyRequests(resp);
        }
        return redirectSeeOther(resp, outcome.redirectPath());
    }
}
