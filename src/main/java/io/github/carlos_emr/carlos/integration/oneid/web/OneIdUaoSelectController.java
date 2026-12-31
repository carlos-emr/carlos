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
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.LoadedProfile;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdPickerReturn;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.integration.oneid.web.OneIdPickerGrantResolver.PickerGrant;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.List;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The page on which a user chooses the organisation (UAO) that ONE ID works for, and the choice itself (§6.4).
 * Somebody who signs in with ONE ID chooses before CARLOS has a session for them, so the addresses are public; which
 * grant the page may serve, and whether it needs a right, is checked here.
 *
 * <p>Enforces the OIDC Spec §3.3.1 / Gateway Spec §4.0 mid-session UAO switch rule: whenever UAO
 * is cryptographically carried in broker tokens ({@code BROKER}, {@code FEDERATION_ENTITLEMENT},
 * or {@code gatewayEnabled == true}), switching UAO mid-session launches a fresh OIDC authorization
 * carrying {@code uao=<OID:UPI>} rather than mutating {@code selected_uao_upi} onto an existing
 * bearer token. Authenticated grant operations enforce {@code _oneid.use r} and dual-proof Step-Up
 * verification.</p>
 *
 * <p>A "Connect ONE ID" that had to stop here ends where it asked to end, when the callback kept
 * that destination for this grant ({@link OneIdPickerReturn}); otherwise on the ONE ID account
 * page. Every outcome of a submission discards the kept destination.</p>
 *
 * <p>With the gateway enabled this page is how the organisation is chosen: OntarioMD requires the
 * EMR's own prompt, over the organisations the EMR holds for the user, and does not accept
 * Ontario Health's picker (SSO03.01, SSO03.03). The sign-in that leads here therefore asks ONE ID
 * for identity only, and a choice made here is followed at once by a request for the gateway's
 * token that names it.</p>
 *
 * @since 2026-12-05
 */
@Controller
@PublicPage
public class OneIdUaoSelectController {

    private final SecurityInfoManager rights;
    private final OneIdFeatureAvailability availability;
    private final OneIdPickerGrantResolver pickerGrants;
    private final Clock clock;
    // The services need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdProfileRuntimeLoader> profiles;
    private final ObjectProvider<OneIdUaoService> organisations;
    private final ObjectProvider<OneIdDirectLoginService> signIns;
    private final ObjectProvider<OneIdAuthorizationFlowService> flows;
    private final ObjectProvider<PrimarySessionCompletionService> sessions;

    public OneIdUaoSelectController(SecurityInfoManager rights, OneIdFeatureAvailability availability,
            OneIdPickerGrantResolver pickerGrants, @Qualifier("oneIdClock") Clock clock, ObjectProvider<OneIdProfileRuntimeLoader> profiles,
            ObjectProvider<OneIdUaoService> organisations, ObjectProvider<OneIdDirectLoginService> signIns,
            ObjectProvider<OneIdAuthorizationFlowService> flows,
            ObjectProvider<PrimarySessionCompletionService> sessions) {
        this.rights = rights;
        this.availability = availability;
        this.pickerGrants = pickerGrants;
        this.clock = clock;
        this.profiles = profiles;
        this.organisations = organisations;
        this.signIns = signIns;
        this.flows = flows;
        this.sessions = sessions;
    }

    @GetMapping("/oneId/uaoSelect")
    public String show(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) {
        LoadedProfile loaded = activeProfile();
        if (loaded == null) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        OneIdWebReplies.applySensitiveHeaders(response);
        PickerGrant picker = pickerGrants.resolve(request, loaded).orElse(null);
        if (picker == null) {
            return OneIdWebReplies.status(request, response, "NO_ACTIVE_ONEID_GRANT", null);
        }
        checkRight(user, picker);
        OneIdBrowserGrant grant = picker.grant();
        List<OneIdUaoService.UaoOption> options = organisations.getObject().eligibleOptions(loaded.profile(), grant);
        if (options == null || options.isEmpty()) {
            return OneIdWebReplies.status(request, response, "NO_ACTIVE_UAO", null);
        }
        model.addAttribute("oneIdUaoOptions", options);
        model.addAttribute("oneIdCurrentUaoUpi", grant.getSelectedUaoUpi());
        // Only a signed-in user can have another CARLOS window to tell about the change.
        model.addAttribute("oneIdAnnounceSwitch", !picker.pendingDirectLogin());
        model.addAttribute("oneIdRequiresReauthSwitch", switchNeedsFreshSignIn(loaded, grant));
        return "provider/oneIdUaoSelect";
    }

    @PostMapping("/oneId/uaoSelect")
    public String choose(@RequestParam(required = false) String selectedUaoUpi, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            return submit(selectedUaoUpi, user, request, response);
        } finally {
            // A destination kept for this picker is used at most once. Whatever this submission
            // came to (the redirect, an error, a fresh sign-in for a switch, an exception), it
            // must not be left behind to redirect a later, unrelated use of the picker.
            OneIdPickerReturn.discard(request.getSession(false));
        }
    }

    private String submit(String chosen, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        LoadedProfile loaded = activeProfile();
        if (loaded == null) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        OneIdWebReplies.applySensitiveHeaders(response);
        PickerGrant picker = pickerGrants.resolve(request, loaded).orElse(null);
        if (picker == null) {
            return OneIdWebReplies.status(request, response, "NO_ACTIVE_ONEID_GRANT", null);
        }
        checkRight(user, picker);
        OneIdBrowserGrant grant = picker.grant();
        if (switchNeedsFreshSignIn(loaded, grant)) {
            return signInAgain(chosen, grant, request, response);
        }
        // A connection that waits here is put into use with the choice; a sign-in goes on below.
        boolean waitingConnection = !picker.pendingDirectLogin()
                && OneIdStepUpService.GRANT_STATUS_PENDING_UAO.equals(grant.getStatus());
        String remoteIp = OneIdWebReplies.clientIp(request);
        try {
            if (waitingConnection) {
                organisations.getObject().bindAndActivate(
                        grant, loaded.profile(), loaded.config(), chosen, grant.getExpectedProviderNo(), remoteIp);
            } else {
                organisations.getObject().bindSelectedUao(grant, loaded.profile(), loaded.config(), chosen,
                        grant.getExpectedProviderNo(), isActive(grant), remoteIp);
            }
        } catch (IllegalArgumentException | IllegalStateException refused) {
            return OneIdWebReplies.status(request, response, "UAO_NOT_AUTHORIZED", null);
        }
        if (picker.pendingDirectLogin()) {
            return finishSignIn(loaded, request, response);
        }
        // Back to where the reconnect started, when the callback kept that for this grant.
        OneIdReturnDestination destination = OneIdPickerReturn.resolve(
                request.getSession(false), grant.getGrantHandleSha256(), clock.instant());
        if (waitingConnection && loaded.config().isGatewayEnabled()) {
            // With the gateway on, the sign-in that led here asked for identity only, so that
            // this picker and not ONE ID's would make the choice (OntarioMD SSO03.01, SSO03.03).
            // Now ask ONE ID for the gateway's token, naming the organisation just chosen; the
            // user is already signed in there, and the request ends where the connect asked to.
            // Where that cannot be started the grant keeps the organisation; a later connect names it.
            return OneIdWebReplies.launch(request, response, flows.getObject().launchGatewayTokenRequest(
                    request, response, grant.getSecurityNo(), grant.getExpectedProviderNo(), destination,
                    grant.getSelectedUaoUpi(), remoteIp));
        }
        return OneIdWebReplies.seeOther(response, destination.resolvePath(request.getContextPath()));
    }

    /**
     * A switch names the organisation switched to. Without one there is nothing to ask ONE ID for, and the launch
     * would treat the request as a connect.
     */
    private String signInAgain(String chosen, OneIdBrowserGrant grant, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (StringUtils.isBlank(chosen)) {
            return OneIdWebReplies.status(request, response, "UAO_NOT_AUTHORIZED", null);
        }
        return OneIdWebReplies.launch(request, response, flows.getObject().launchAuthorization(
                request, response, OneIdAuthorizationFlowService.FLOW_UAO_SWITCH, grant.getSecurityNo(),
                grant.getExpectedProviderNo(), OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT, chosen,
                OneIdWebReplies.clientIp(request)));
    }

    /** The sign-in waited for the organisation only: now CARLOS opens its session. */
    private String finishSignIn(LoadedProfile loaded, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        OneIdDirectLoginService.DirectLoginOutcome outcome = signIns.getObject().completeAfterUaoSelection(
                request, response, loaded.config(), false, null, OneIdWebReplies.clientIp(request));
        if (outcome.status() != OneIdDirectLoginService.OutcomeStatus.COMPLETED) {
            return OneIdWebReplies.status(request, response, outcome.reasonCode(), outcome.supportRef());
        }
        sessions.getObject().deliverPostCommitRedirect(
                response, PrimarySessionCompletionService.buildDefaultProviderSchedulePath(request), null);
        return null;
    }

    /** {@code null} outside Ontario and where ONE ID is not in use: no table is read for it outside Ontario. */
    private LoadedProfile activeProfile() {
        return availability.isOntarioBillingRegion()
                ? profiles.getObject().loadActiveProfile().orElse(null) : null;
    }

    private void checkRight(LoggedInInfo user, PickerGrant picker) {
        if (!picker.pendingDirectLogin()
                && !rights.hasPrivilege(user, OneIdPrivileges.USE, SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (" + OneIdPrivileges.USE + ")");
        }
    }

    private boolean switchNeedsFreshSignIn(LoadedProfile loaded, OneIdBrowserGrant grant) {
        return isActive(grant) && organisations.getObject()
                .requiresReauthForMidSessionUaoSwitch(loaded.profile(), loaded.config());
    }

    private static boolean isActive(OneIdBrowserGrant grant) {
        return PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(grant.getStatus());
    }
}
