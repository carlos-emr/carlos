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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * {@code POST /oneId/login} — Anonymous CSRF-protected Direct ONE ID Login launch action.
 *
 * <p>Rejects non-POST methods with {@code 405 Method Not Allowed} ({@code Allow: POST}), returns
 * controlled off-state responses ({@code 404} non-ON / {@code 503} ON) when Direct ONE ID Login
 * is inactive, and refuses launch if an authenticated {@code "user"} session already exists.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdLogin2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdAuthorizationFlowService authFlowService;

    /**
     * Default Struts constructor using lazy Spring resolution.
     */
    public OneIdLogin2Action() {
        this(null, null);
    }

    OneIdLogin2Action(
            OneIdFeatureAvailability availability,
            OneIdAuthorizationFlowService authFlowService) {
        this.availability = availability;
        this.authFlowService = authFlowService;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();

        if (!"POST".equalsIgnoreCase(req.getMethod())) {
            return rejectMethod(resp, "POST");
        }

        OneIdFeatureAvailability avail = availability != null ? availability : new OneIdFeatureAvailability();
        if (!avail.isOntarioBillingRegion()) {
            return sendUnavailable(resp, avail);
        }

        // Refuse Direct Login launch when an authenticated primary session already exists.
        HttpSession existing = req.getSession(false);
        if (existing != null && existing.getAttribute("user") != null) {
            return redirectToStatus(req, resp, "ALREADY_AUTHENTICATED", null);
        }

        OneIdAuthorizationFlowService flow = resolveBean(authFlowService, OneIdAuthorizationFlowService.class);
        if (flow == null) {
            return sendUnavailable(resp, avail);
        }

        OneIdAuthorizationFlowService.LaunchOutcome outcome = flow.launchAuthorization(
                req,
                resp,
                OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN,
                null,
                null,
                OneIdReturnDestination.ONEID_DIRECT_CHALLENGE,
                null,
                resolveClientIp(req));

        if (!outcome.launched()) {
            if ("ONEID_UNAVAILABLE".equals(outcome.reasonCode())
                    || "DIRECT_LOGIN_DISABLED".equals(outcome.reasonCode())) {
                return sendUnavailable(resp, avail);
            }
            return redirectToStatus(req, resp, outcome.reasonCode(), outcome.supportRef());
        }
        return redirectExternalNavigation(resp, outcome.authorizeRedirectUrl());
    }
}
