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

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLocalProofReservation;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.LoadedProfile;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * What CARLOS asks somebody who signs in with ONE ID before it opens a session (§6.2): a forced change of the
 * password, the authenticator code, the PIN, the password on a shared computer, and the Acceptable Use Agreement.
 * Only {@link PrimarySessionCompletionService} opens the session, after every one of these has passed.
 *
 * @since 2026-12-05
 */
@Controller
@PublicPage
public class OneIdDirectChallengeController {

    private static final String PAGE = "login/oneIdDirectChallenge";

    private final OneIdFeatureAvailability availability;
    // The services need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdProfileRuntimeLoader> profiles;
    private final ObjectProvider<OneIdDirectLoginService> signIns;
    private final ObjectProvider<PrimarySessionCompletionService> sessions;

    public OneIdDirectChallengeController(OneIdFeatureAvailability availability,
            ObjectProvider<OneIdProfileRuntimeLoader> profiles, ObjectProvider<OneIdDirectLoginService> signIns,
            ObjectProvider<PrimarySessionCompletionService> sessions) {
        this.availability = availability;
        this.profiles = profiles;
        this.signIns = signIns;
        this.sessions = sessions;
    }

    @GetMapping("/oneId/directChallenge")
    public String show(HttpServletRequest request, HttpServletResponse response, Model model) {
        LoadedProfile loaded = profileForSignIn();
        if (loaded == null) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        OneIdWebReplies.applySensitiveHeaders(response);
        OneIdDirectLoginService.ChallengeViewState challenge = pending(request, loaded);
        if (!challenge.valid()) {
            return OneIdWebReplies.status(request, response, challenge.reasonCode(), null);
        }
        model.addAttribute("oneIdChallenge", challenge);
        return PAGE;
    }

    @PostMapping("/oneId/directChallenge")
    public String submit(@ModelAttribute OneIdDirectChallengeForm form, HttpServletRequest request,
            HttpServletResponse response, Model model) throws IOException {
        LoadedProfile loaded = profileForSignIn();
        if (loaded == null) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        OneIdWebReplies.applySensitiveHeaders(response);
        OneIdDirectLoginService signIn = signIns.getObject();
        String remoteIp = OneIdWebReplies.clientIp(request);
        // Held until the answer has been counted and committed, and the page for another try is made.
        try (OneIdLocalProofReservation reservation = signIn.reserveLocalProof(request, loaded.config(), remoteIp)) {
            OneIdDirectLoginService.DirectLoginOutcome outcome = signIn.submitLocalProof(request, response,
                    loaded.config(), loaded.profile(), form.submission(), remoteIp, reservation);
            switch (outcome.status()) {
                case RETRYABLE_PROOF_ERROR -> {
                    model.addAttribute("oneIdChallenge", pending(request, loaded));
                    model.addAttribute("oneIdChallengeError", outcome.reasonCode());
                    return PAGE;
                }
                case UAO_PICKER_REQUIRED -> {
                    return OneIdWebReplies.seeOther(response,
                            OneIdReturnDestination.ONEID_UAO_SELECT.resolvePath(request.getContextPath()));
                }
                case COMPLETED -> {
                    sessions.getObject().deliverPostCommitRedirect(response,
                            PrimarySessionCompletionService.buildDefaultProviderSchedulePath(request), null);
                    return null;
                }
                default -> {
                    return OneIdWebReplies.status(request, response, outcome.reasonCode(), outcome.supportRef());
                }
            }
        }
    }

    private OneIdDirectLoginService.ChallengeViewState pending(HttpServletRequest request, LoadedProfile loaded) {
        return signIns.getObject().inspectPendingChallenge(
                request, loaded.config(), loaded.profile(), OneIdWebReplies.clientIp(request));
    }

    /** {@code null} where nobody can sign in with ONE ID: no table is read for it outside Ontario. */
    private LoadedProfile profileForSignIn() {
        return availability.isOntarioBillingRegion()
                ? profiles.getObject().loadActiveProfile()
                        .filter(loaded -> loaded.config().isDirectLoginEnabled()).orElse(null)
                : null;
    }
}
