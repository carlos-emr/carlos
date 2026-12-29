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
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.ObjectProvider;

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

    private final OneIdFeatureAvailability availability;
    private final ObjectProvider<OneIdAuthorizationFlowService> authFlowService;

    OneIdCallbackController(
            OneIdFeatureAvailability availability,
            ObjectProvider<OneIdAuthorizationFlowService> authFlowService) {
        this.availability = availability;
        this.authFlowService = authFlowService;
    }

    @GetOrPostMapping("/oneId/callback")
    @PublicPage
    // handleCallback reads the raw body: nothing may ask for a parameter before it.
    @BarePage
    public String execute(HttpServletRequest req, HttpServletResponse resp) throws Exception {
        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        OneIdAuthorizationFlowService flow = authFlowService.getIfAvailable();
        if (flow == null) {
            return sendUnavailable(resp, availability);
        }

        OneIdAuthorizationFlowService.CallbackOutcome outcome =
                flow.handleCallback(req, resp, resolveClientIp(req));
        if ("ONEID_UNAVAILABLE".equals(outcome.reasonCode())) {
            return sendUnavailable(resp, availability);
        }
        if ("RATE_LIMITED".equals(outcome.reasonCode())) {
            return sendTooManyRequests(resp);
        }
        return redirectSeeOther(resp, outcome.redirectPath());
    }
}
