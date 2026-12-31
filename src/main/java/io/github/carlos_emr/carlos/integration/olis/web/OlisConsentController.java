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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * What a clinician does about a block that OLIS has reported: leave it, or override it in the consent viewlet of the
 * province. Every answer is JSON for the script of the search page.
 *
 * @since 2026-12-20
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class OlisConsentController {

    private static final String RIGHTS =
            "checks _lab, _olis and _demographic, for the patient when the request names one";

    private final OlisRequestResolver requests;
    private final OlisConsentDecisionService decisions;
    // Created on first use, because not every clinic has OLIS.
    private final ObjectProvider<OlisPcoiSessionService> viewlets;

    public OlisConsentController(OlisRequestResolver requests, OlisConsentDecisionService decisions,
            ObjectProvider<OlisPcoiSessionService> viewlets) {
        this.requests = requests;
        this.decisions = decisions;
        this.viewlets = viewlets;
    }

    /** Records that the block stays. */
    @PostMapping("/olis/consentDecision")
    @RequiresSignIn(RIGHTS)
    public void decide(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Locale locale,
            @ModelAttribute OlisConsentDecisionForm form) throws IOException {
        var asked = requests.clinical(request, user, "r");
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, decisions.record(asked, form, locale));
    }

    /** Records that the block is to be overridden, and answers with the address of the viewlet. */
    @PostMapping("/olis/consentContext")
    @RequiresSignIn(RIGHTS)
    public void openViewlet(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Locale locale,
            @ModelAttribute OlisConsentContextForm form) throws IOException {
        var asked = requests.clinical(request, user, "r");
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK,
                viewlets.getObject().open(asked, form, request, locale));
    }

    /**
     * Records whether the viewlet has appeared on the page.
     *
     * @param status one of {@link DhdrConsentCodes.AttemptStatus}
     */
    @PostMapping("/olis/viewletAttempt")
    @RequiresSignIn(RIGHTS)
    public void recordAttempt(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam(required = false) String status) throws IOException {
        var asked = requests.clinical(request, user, "r");
        DhdrConsentCodes.AttemptStatus attempt = parseAttemptStatus(status);
        if (attempt == null) {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "INVALID_ATTEMPT_STATUS"));
            return;
        }
        viewlets.getObject().recordAttempt(asked, attempt);
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK,
                Map.of("ok", true, "attemptStatus", attempt.name()));
    }

    /** Ends the consent step with what the viewlet has said, and answers whether to search again. */
    @PostMapping("/olis/viewletOutcome")
    @RequiresSignIn(RIGHTS)
    public void recordOutcome(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute OlisViewletOutcomeForm form) throws IOException {
        var asked = requests.clinical(request, user, "r");
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK, viewlets.getObject().end(asked, form, request));
    }

    @ExceptionHandler
    public void refuse(OlisRefusedException refused, HttpServletResponse response) throws IOException {
        refused.answer(response);
    }

    private static DhdrConsentCodes.AttemptStatus parseAttemptStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return DhdrConsentCodes.AttemptStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException _) {
            return null;
        }
    }
}
