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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.LoadedProfile;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Finds the ONE ID grant for which the organisation picker chooses, and checks that this browser holds it. */
@Component
public class OneIdPickerGrantResolver {

    // The services need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdDirectLoginService> signIns;
    private final ObjectProvider<OneIdStepUpService> connections;

    public OneIdPickerGrantResolver(ObjectProvider<OneIdDirectLoginService> signIns,
            ObjectProvider<OneIdStepUpService> connections) {
        this.signIns = signIns;
        this.connections = connections;
    }

    /** @param pendingDirectLogin a sign-in with ONE ID waits for the organisation: nobody is signed in to CARLOS yet */
    record PickerGrant(OneIdBrowserGrant grant, boolean pendingDirectLogin) {
    }

    /** @return empty when the session holds no grant that the picker may serve */
    Optional<PickerGrant> resolve(HttpServletRequest request, LoadedProfile loaded) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }
        OneIdProfileConfig config = loaded.config();
        if (holdsHandle(session, OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE)) {
            // LoginFilter lets this page through before sign-in and leaves the check to it: the
            // organisation comes after the local proof, and never for a sign-in that has ended.
            OneIdDirectLoginService signIn = signIns.getIfAvailable();
            return signIn == null ? Optional.empty()
                    : signIn.findGrantAwaitingOrganisation(request, config).map(grant -> new PickerGrant(grant, true));
        }
        // Without the service that verifies a connection there is no grant to trust.
        OneIdStepUpService stepUp = connections.getIfAvailable();
        return stepUp == null ? Optional.empty() : connection(request, session, stepUp, config, loaded.profile())
                .map(grant -> new PickerGrant(grant, false));
    }

    private static Optional<OneIdBrowserGrant> connection(HttpServletRequest request, HttpSession session,
            OneIdStepUpService stepUp, OneIdProfileConfig config, OneIdRegistrationProfile profile) {
        Optional<OneIdBrowserGrant> inUse = stepUp.verifyDualProofGrant(request, config, profile, false)
                .map(OneIdStepUpService.VerifiedStepUpGrant::grant);
        if (inUse.isPresent() || !holdsHandle(session, OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE)) {
            return inUse;
        }
        // The session keeps the handle of a step-up grant that has ended without a
        // disconnect (revoked, or past a limit). A session opened with ONE ID is then still
        // connected by its own grant, which the ONE ID account page shows together with the
        // way here, so that is the grant this picker serves (OntarioMD SSO03.05).
        return stepUp.verifyPendingUaoGrant(request, config, profile)
                .or(() -> stepUp.verifyPrimaryGrant(request, config, profile, false)
                        .map(OneIdStepUpService.VerifiedStepUpGrant::grant));
    }

    private static boolean holdsHandle(HttpSession session, String attribute) {
        return session.getAttribute(attribute) instanceof String handle && !handle.isBlank();
    }
}
