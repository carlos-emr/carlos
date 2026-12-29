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

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET /oneId/callbackContinue} — Top-level same-origin continuation endpoint reached via
 * {@code 303 See Other} from a zero-session {@code POST /oneId/callback} under
 * {@code response_mode=form_post}, so the browser sends its original {@code SameSite=Lax}
 * {@code JSESSIONID} alongside the correlation cookie (§4.2).
 *
 * @since 2026-12-05
 */
@PageController
public final class OneIdCallbackContinueController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdAuthorizationFlowService authFlowService;

    @FormField
    private String ct;

    /**
     * Default Struts constructor using lazy Spring resolution.
     */
    public OneIdCallbackContinueController() {
        this(null, null);
    }

    OneIdCallbackContinueController(
            OneIdFeatureAvailability availability,
            OneIdAuthorizationFlowService authFlowService) {
        this.availability = availability;
        this.authFlowService = authFlowService;
    }

    public void setCt(String ct) {
        this.ct = ct;
    }

    @RequestMapping(path = "/oneId/callbackContinue", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();

        if (!"GET".equalsIgnoreCase(req.getMethod())) {
            return rejectMethod(resp, "GET");
        }

        OneIdFeatureAvailability avail = availability != null ? availability : new OneIdFeatureAvailability();
        if (!avail.isOntarioBillingRegion()) {
            return sendUnavailable(resp, avail);
        }

        OneIdAuthorizationFlowService flow = resolveBean(authFlowService, OneIdAuthorizationFlowService.class);
        if (flow == null) {
            return sendUnavailable(resp, avail);
        }

        String token = (ct != null && !ct.isBlank()) ? ct : req.getParameter("ct");
        OneIdAuthorizationFlowService.CallbackOutcome outcome =
                flow.handleFormPostContinuation(req, resp, token, resolveClientIp(req));
        if ("ONEID_UNAVAILABLE".equals(outcome.reasonCode())) {
            return sendUnavailable(resp, avail);
        }
        if ("RATE_LIMITED".equals(outcome.reasonCode())) {
            return sendTooManyRequests(resp);
        }
        return redirectSeeOther(resp, outcome.redirectPath());
    }
}
