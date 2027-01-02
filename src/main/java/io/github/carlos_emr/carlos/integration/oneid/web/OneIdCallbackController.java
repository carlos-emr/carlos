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
import io.github.carlos_emr.carlos.app.mvc.NoHead;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService.CallbackOutcome;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Where ONE ID sends the browser back to. The first address is registered with ONE ID: it keeps its name, its methods
 * and its parameters. CSRFGuard does not check it; {@code state}, which is used once, the correlation cookie of the
 * browser and the issuer named in the answer (RFC 9207) protect it instead.
 *
 * @since 2026-12-05
 */
@Controller
public class OneIdCallbackController {

    private final OneIdFeatureAvailability availability;
    private final ObjectProvider<OneIdAuthorizationFlowService> flows;

    public OneIdCallbackController(OneIdFeatureAvailability availability,
            ObjectProvider<OneIdAuthorizationFlowService> flows) {
        this.availability = availability;
        this.flows = flows;
    }

    /** ONE ID answers with a redirect. HEAD would use up the {@code state}, so only GET is answered. */
    @GetMapping("/oneId/callback")
    @PublicPage
    @BarePage
    @NoHead
    public String receive(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return handle(request, response);
    }

    /** ONE ID answers with a form ({@code response_mode=form_post}). */
    @PostMapping("/oneId/callback")
    @PublicPage
    @BarePage
    public String receiveForm(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return handle(request, response);
    }

    /**
     * Second step where ONE ID answers with a form: another site's POST comes without the session cookie of the user,
     * and the GET to which it is redirected brings it (§4.2).
     *
     * @param ct names the stored answer, once
     */
    @GetMapping("/oneId/callbackContinue")
    @PublicPage
    @NoHead
    public String goOn(@RequestParam(required = false) String ct, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        OneIdAuthorizationFlowService flow = flow();
        return flow == null ? OneIdWebReplies.unavailable(response, availability)
                : answer(response,
                        flow.handleFormPostContinuation(request, response, ct, OneIdWebReplies.clientIp(request)));
    }

    /** The service reads the raw body: nothing may ask for a parameter before it does. */
    private String handle(HttpServletRequest request, HttpServletResponse response) throws IOException {
        OneIdAuthorizationFlowService flow = flow();
        return flow == null ? OneIdWebReplies.unavailable(response, availability)
                : answer(response, flow.handleCallback(request, response, OneIdWebReplies.clientIp(request)));
    }

    private OneIdAuthorizationFlowService flow() {
        return availability.isOntarioBillingRegion() ? flows.getIfAvailable() : null;
    }

    private String answer(HttpServletResponse response, CallbackOutcome outcome) throws IOException {
        return switch (StringUtils.defaultString(outcome.reasonCode())) {
            case "ONEID_UNAVAILABLE" -> OneIdWebReplies.unavailable(response, availability);
            case "RATE_LIMITED" -> OneIdWebReplies.tooManyRequests(response);
            default -> OneIdWebReplies.seeOther(response, outcome.redirectPath());
        };
    }
}
