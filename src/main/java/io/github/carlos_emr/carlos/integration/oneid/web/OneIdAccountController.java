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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoService;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Clinician self-service Ontario ONE ID account page ({@code GET /provider/oneIdAccount}) showing
 * link status, active Direct/Step-Up grant &amp; UAO state, and POST forms for Link, Connect
 * Step-Up, Disconnect, and Unlink (requiring {@code _oneid.use r} inside Ontario).
 *
 * <p><strong>What the page shows as the session's ONE ID connection.</strong> A session keeps
 * the handle of a step-up grant after that grant has ended without a disconnect (its time ran
 * out, or a picker was abandoned). The page therefore shows a grant only while it can still be
 * used: the step-up grant when it is active and inside its limits, otherwise the Direct ONE ID
 * grant the session was opened with. A step-up grant waiting for the organisation choice is
 * shown as waiting, with the way to the picker. <em>Connect</em> is offered whenever the session
 * has no usable step-up grant and could use one: always for a password session, and for a Direct
 * ONE ID session when the gateway is on, because the gateway's token is asked for by a connect.
 * With the gateway on, a step-up grant that holds no unexpired gateway token is not usable in
 * that sense, so Connect is offered beside it.</p>
 *
 * <p><em>Switch organization</em> leads to CARLOS's picker and is offered only when the user has
 * more than one organisation to switch among (OntarioMD SSO03.05), for the grant shown as the
 * session's connection; the picker resolves that same grant. The page reads; it never clears a
 * handle or changes a grant.</p>
 *
 * @since 2026-12-05
 */
@PageController
public class OneIdAccountController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileRuntimeLoader profileLoader;
    private final transient OneIdAccountLinkDao accountLinkDao;
    private final transient OneIdBrowserGrantDao browserGrantDao;
    private final transient OneIdUaoService uaoService;
    private final transient Clock clock;

    private static final Logger logger = MiscUtils.getLogger();

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAccountController() {
        this(new OneIdFeatureAvailability(), null, null, null, null, null, Clock.systemUTC());
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAccountController(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdAccountLinkDao accountLinkDao,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdUaoService uaoService,
            Clock clock) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.profileLoader = profileLoader;
        this.accountLinkDao = accountLinkDao;
        this.browserGrantDao = browserGrantDao;
        this.uaoService = uaoService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @RequestMapping(path = "/provider/oneIdAccount", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/oneIdAccount.jsp")
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();

        SecurityInfoManager sim = resolveBean(securityInfoManager, SecurityInfoManager.class);
        LoggedInInfo info = requirePrivilege(sim, req, OneIdPrivileges.USE, "r");

        applySensitiveHeaders(resp);

        if (!"GET".equalsIgnoreCase(req.getMethod()) && !"HEAD".equalsIgnoreCase(req.getMethod())) {
            resp.setHeader("Allow", "GET, HEAD");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        OneIdProfileRuntimeLoader loader = resolveBean(profileLoader, OneIdProfileRuntimeLoader.class);
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = loader.loadActiveProfile();
        String deploymentId = loader.getTrustRoots().getDeploymentId();
        Integer secNo = info.getLoggedInSecurity() != null ? info.getLoggedInSecurity().getSecurityNo() : null;

        OneIdAccountLinkDao linkDao = resolveBean(accountLinkDao, OneIdAccountLinkDao.class);
        Optional<OneIdAccountLink> linkOpt = secNo == null
                ? Optional.empty()
                : linkDao.findByDeploymentAndSecurityNo(OneIdExactBytes.toUtf8Bytes(deploymentId), secNo);

        io.github.carlos_emr.carlos.commn.model.Security sec = info.getLoggedInSecurity();
        boolean stepUpEnabled = loadedOpt.map(lp -> lp.config().isStepUpEnabled()).orElse(false);
        boolean gatewayEnabled = loadedOpt.map(lp -> lp.config().isGatewayEnabled()).orElse(false);
        SessionConnection connection = resolveSessionConnection(req, gatewayEnabled);

        req.setAttribute("oneIdProfileActive", loadedOpt.isPresent());
        req.setAttribute("oneIdDirectEnabled", loadedOpt.map(lp -> lp.config().isDirectLoginEnabled()).orElse(false));
        req.setAttribute("oneIdStepUpEnabled", stepUpEnabled);
        req.setAttribute("oneIdGatewayEnabled", gatewayEnabled);
        req.setAttribute("oneIdLinked", linkOpt.isPresent());
        req.setAttribute("oneIdLink", linkOpt.orElse(null));
        req.setAttribute("oneIdActiveGrant", connection.usable());
        req.setAttribute("oneIdAwaitingOrganization", connection.awaitingOrganisation());
        // Connect asks for a step-up grant. It is offered when the session has none it can use
        // and none waiting at the picker; a Direct ONE ID session needs one only for the gateway.
        req.setAttribute("oneIdCanConnect", stepUpEnabled
                && linkOpt.isPresent()
                && !connection.stepUpInUse()
                && (!connection.directSession() || gatewayEnabled));
        // Not while a connection waits at the picker: the notice shown then already leads there.
        req.setAttribute("oneIdCanSwitchOrganization",
                connection.usable() != null
                        && !connection.awaitingOrganisation()
                        && loadedOpt.map(lp -> hasSeveralOrganisations(lp, connection.usable())).orElse(false));
        req.setAttribute("oneIdRequiresPin",
                sec != null && io.github.carlos_emr.carlos.login.NativeLocalAuthBridge.requiresPin(sec, req.getRemoteAddr()));
        req.setAttribute("oneIdRequiresMfa",
                sec != null
                        && io.github.carlos_emr.carlos.managers.MfaManager.isOscarMfaEnabled()
                        && Boolean.TRUE.equals(sec.isUsingMfa()));
        req.setAttribute("oneIdIsDirectPrimary",
                req.getSession(false) != null
                        && req.getSession(false).getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE) != null);
        return SUCCESS;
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
        OneIdBrowserGrant usable = stepUpActive ? stepUp : (directActive ? direct : null);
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
        OneIdBrowserGrantDao dao = resolveBean(browserGrantDao, OneIdBrowserGrantDao.class);
        return dao.findByGrantHandleSha256(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(raw))).orElse(null);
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
            List<OneIdUaoService.UaoOption> options =
                    resolveBean(uaoService, OneIdUaoService.class).eligibleOptions(loaded.profile(), grant);
            return options != null && options.size() > 1;
        } catch (RuntimeException unreadable) {
            // Stored entitlements that cannot be opened: no switch is offered. The picker itself
            // reports the reason if the user reaches it another way.
            logger.warn("ONE ID account page could not read the organisations to switch among: {}",
                    unreadable.getClass().getSimpleName());
            return false;
        }
    }
}
