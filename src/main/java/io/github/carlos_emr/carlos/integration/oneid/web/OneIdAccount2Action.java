/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.util.Optional;

/**
 * Clinician self-service Ontario ONE ID account page ({@code GET /provider/oneIdAccount}) showing
 * link status, active Direct/Step-Up grant &amp; UAO state, and POST forms for Link, Connect
 * Step-Up, Disconnect, and Unlink (requiring {@code _oneid.use r} inside Ontario).
 *
 * @since 2026-12-05
 */
public class OneIdAccount2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileRuntimeLoader profileLoader;
    private final transient OneIdAccountLinkDao accountLinkDao;
    private final transient OneIdBrowserGrantDao browserGrantDao;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAccount2Action() {
        this(new OneIdFeatureAvailability(), null, null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAccount2Action(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdAccountLinkDao accountLinkDao,
            OneIdBrowserGrantDao browserGrantDao) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.profileLoader = profileLoader;
        this.accountLinkDao = accountLinkDao;
        this.browserGrantDao = browserGrantDao;
    }

    @Override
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

        OneIdBrowserGrant activeGrant = resolveCurrentSessionGrant(req);
        io.github.carlos_emr.carlos.commn.model.Security sec = info.getLoggedInSecurity();

        req.setAttribute("oneIdProfileActive", loadedOpt.isPresent());
        req.setAttribute("oneIdDirectEnabled", loadedOpt.map(lp -> lp.config().isDirectLoginEnabled()).orElse(false));
        req.setAttribute("oneIdStepUpEnabled", loadedOpt.map(lp -> lp.config().isStepUpEnabled()).orElse(false));
        req.setAttribute("oneIdGatewayEnabled", loadedOpt.map(lp -> lp.config().isGatewayEnabled()).orElse(false));
        req.setAttribute("oneIdLinked", linkOpt.isPresent());
        req.setAttribute("oneIdLink", linkOpt.orElse(null));
        req.setAttribute("oneIdActiveGrant", activeGrant);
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

    private OneIdBrowserGrant resolveCurrentSessionGrant(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session == null) {
            return null;
        }
        // The grant the gateway uses: the step-up grant whenever the session holds one, and the
        // Direct ONE ID grant only when it holds none (OneIdGrantEnforcementService#resolveGatewayGrant).
        // A session that signed in with ONE ID and then reconnected or switched organisation holds
        // both; showing the direct one here would name an organisation that is no longer in use.
        Object directObj = session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
        Object stepUpObj = session.getAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);
        String raw = (stepUpObj instanceof String s && !s.isBlank())
                ? s
                : (directObj instanceof String s && !s.isBlank() ? s : null);
        if (raw == null) {
            return null;
        }
        OneIdBrowserGrantDao dao = resolveBean(browserGrantDao, OneIdBrowserGrantDao.class);
        return dao.findByGrantHandleSha256(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(raw))).orElse(null);
    }
}
