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

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoService;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.login.NativeLocalAuthBridge;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/** Finds out what the ONE ID link and the connections of this session allow the user to do next. */
@Service
public class OneIdAccountViewModelAssembler {

    // The services need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdProfileRuntimeLoader> profiles;
    private final ObjectProvider<OneIdAccountLinkDao> links;
    private final ObjectProvider<OneIdBrowserGrantDao> grants;
    private final ObjectProvider<OneIdUaoService> organisations;
    private final Clock clock;

    public OneIdAccountViewModelAssembler(ObjectProvider<OneIdProfileRuntimeLoader> profiles,
            ObjectProvider<OneIdAccountLinkDao> links, ObjectProvider<OneIdBrowserGrantDao> grants,
            ObjectProvider<OneIdUaoService> organisations, @Qualifier("oneIdClock") Clock clock) {
        this.profiles = profiles;
        this.links = links;
        this.grants = grants;
        this.organisations = organisations;
        this.clock = clock;
    }

    OneIdAccountViewModel assemble(LoggedInInfo user, HttpServletRequest request) {
        OneIdProfileRuntimeLoader loader = profiles.getObject();
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> profile = loader.loadActiveProfile();
        Security account = user.getLoggedInSecurity();
        boolean linked = account != null && account.getSecurityNo() != null && links.getObject()
                .findByDeploymentAndSecurityNo(
                        OneIdExactBytes.toUtf8Bytes(loader.getTrustRoots().getDeploymentId()), account.getSecurityNo())
                .isPresent();
        boolean gatewayEnabled = profile.map(loaded -> loaded.config().isGatewayEnabled()).orElse(false);
        SessionConnection connection = resolveSessionConnection(request, gatewayEnabled);
        // Connect asks for a step-up grant. It is offered when the session has none it can use
        // and none waiting at the picker; a Direct ONE ID session needs one only for the gateway.
        boolean canConnect = linked
                && profile.map(loaded -> loaded.config().isStepUpEnabled()).orElse(false)
                && !connection.stepUpInUse()
                && (!connection.directSession() || gatewayEnabled);
        // Not while a connection waits at the picker: the notice shown then already leads there.
        boolean canSwitch = connection.usable() != null
                && !connection.awaitingOrganisation()
                && profile.map(loaded -> hasSeveralOrganisations(loaded, connection.usable())).orElse(false);
        return new OneIdAccountViewModel(profile.isPresent(), linked, connection.usable(),
                connection.awaitingOrganisation(), canConnect, canSwitch,
                account != null && NativeLocalAuthBridge.requiresPin(account, request.getRemoteAddr()),
                account != null && MfaManager.isOscarMfaEnabled() && Boolean.TRUE.equals(account.isUsingMfa()));
    }

    /**
     * What the session's ONE ID handles come to.
     *
     * @param usable               OneIdBrowserGrant the grant shown as the session's connection,
     *                             or {@code null}
     * @param awaitingOrganisation boolean the session's step-up grant waits at the picker
     * @param stepUpInUse          boolean the session's step-up grant is waiting, or is usable for
     *                             what a connect would give: with the gateway on that means it
     *                             holds a gateway token that has not expired
     * @param directSession        boolean the session was opened with ONE ID and that grant is live
     */
    private record SessionConnection(
            OneIdBrowserGrant usable, boolean awaitingOrganisation, boolean stepUpInUse, boolean directSession) {
    }

    private SessionConnection resolveSessionConnection(HttpServletRequest req, boolean gatewayEnabled) {
        HttpSession session = req.getSession(false);
        if (session == null) {
            return new SessionConnection(null, false, false, false);
        }
        Instant now = clock.instant();
        // The step-up grant first, as the gateway chooses (OneIdGrantEnforcementService#resolveGatewayGrant):
        // a session that signed in with ONE ID and then connected or switched organisation holds
        // both, and showing the direct one would name an organisation that is no longer in use.
        // Unlike the gateway, the page falls back to the direct grant when the step-up grant has
        // ended: the page says what the session still has, and the direct grant is the session.
        OneIdBrowserGrant stepUp = findGrant(session.getAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE));
        OneIdBrowserGrant direct = findGrant(session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE));
        boolean stepUpActive = isLive(stepUp, PrimarySessionCompletionService.GRANT_STATUS_ACTIVE, now);
        boolean stepUpWaiting = isLive(stepUp, OneIdStepUpService.GRANT_STATUS_PENDING_UAO, now);
        boolean directActive = isLive(direct, PrimarySessionCompletionService.GRANT_STATUS_ACTIVE, now);
        OneIdBrowserGrant ownGrant = directActive ? direct : null;
        OneIdBrowserGrant usable = stepUpActive ? stepUp : ownGrant;
        // With the gateway on, a connect is what brings the gateway's token. An active step-up
        // grant can be without one: the gateway answered 401, the second trip of a connect was
        // abandoned, or the gateway was switched off and on. The gateway refuses such a session,
        // so the page must still offer Connect, or the user would have no way back but to
        // disconnect, which ends a session that was opened with ONE ID.
        boolean stepUpServesConnect = stepUpActive && (!gatewayEnabled || holdsLiveGatewayToken(stepUp, now));
        return new SessionConnection(usable, stepUpWaiting, stepUpServesConnect || stepUpWaiting, directActive);
    }

    /** Whether the grant holds a gateway token that has not expired. */
    private static boolean holdsLiveGatewayToken(OneIdBrowserGrant grant, Instant now) {
        return grant != null
                && grant.getEncryptedAccessToken() != null
                && !grant.getEncryptedAccessToken().isBlank()
                && grant.getAccessTokenExpiresAt() != null
                && now.isBefore(grant.getAccessTokenExpiresAt());
    }

    private OneIdBrowserGrant findGrant(Object handle) {
        if (!(handle instanceof String raw) || raw.isBlank()) {
            return null;
        }
        return grants.getObject().findByGrantHandleSha256(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(raw))).orElse(null);
    }

    /** A grant in the given status and inside its idle, absolute and broker limits. */
    private static boolean isLive(OneIdBrowserGrant grant, String status, Instant now) {
        return grant != null
                && status.equals(grant.getStatus())
                && OneIdStepUpService.isInsideLimits(grant, now);
    }

    /** Whether the picker would offer the user of this grant more than one organisation. */
    private boolean hasSeveralOrganisations(OneIdProfileRuntimeLoader.LoadedProfile loaded, OneIdBrowserGrant grant) {
        try {
            List<OneIdUaoService.UaoOption> options = organisations.getObject().eligibleOptions(loaded.profile(), grant);
            return options != null && options.size() > 1;
        } catch (RuntimeException unreadable) {
            // Stored entitlements that cannot be opened: no switch is offered. The picker itself
            // reports the reason if the user reaches it another way.
            MiscUtils.getLogger().warn("ONE ID account page could not read the organisations to switch among: {}",
                    unreadable.getClass().getSimpleName());
            return false;
        }
    }
}
