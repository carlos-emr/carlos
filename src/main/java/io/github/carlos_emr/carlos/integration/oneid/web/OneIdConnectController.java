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
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST /oneId/connect} — Authenticated "Connect ONE ID" Step-Up launch action.
 *
 * <p>Requires {@code POST}, {@code _oneid.use} {@code r}, and a fully initialized local CARLOS
 * session with a confirmed facility. Preserves the clinician's existing {@code JSESSIONID}.</p>
 *
 * <p>A connect is for the organisation the form names, or else for the one the session's ONE ID
 * grant already has, so that a user who has chosen an organisation in this session is not asked
 * again. Only a session with no such organisation leaves the choice to the launch (the user's
 * only organisation, or CARLOS's picker after an identity-only sign-in).</p>
 *
 * @since 2026-12-05
 */
@PageController
public final class OneIdConnectController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdAuthorizationFlowService authFlowService;
    private final transient OneIdGrantEnforcementService grantEnforcementService;

    @FormField
    private String returnDestination;
    @FormField
    private String uao;

    /**
     * Default Struts constructor using lazy Spring resolution.
     */
    public OneIdConnectController() {
        this(null, null, null, null);
    }

    OneIdConnectController(
            SecurityInfoManager securityInfoManager,
            OneIdFeatureAvailability availability,
            OneIdAuthorizationFlowService authFlowService) {
        this(securityInfoManager, availability, authFlowService, null);
    }

    OneIdConnectController(
            SecurityInfoManager securityInfoManager,
            OneIdFeatureAvailability availability,
            OneIdAuthorizationFlowService authFlowService,
            OneIdGrantEnforcementService grantEnforcementService) {
        this.securityInfoManager = securityInfoManager;
        this.availability = availability;
        this.authFlowService = authFlowService;
        this.grantEnforcementService = grantEnforcementService;
    }

    public void setReturnDestination(String returnDestination) {
        this.returnDestination = returnDestination;
    }

    public void setUao(String uao) {
        this.uao = uao;
    }

    @RequestMapping(path = "/oneId/connect", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();

        if (!"POST".equalsIgnoreCase(req.getMethod())) {
            return rejectMethod(resp, "POST");
        }

        SecurityInfoManager secMgr = resolveBean(securityInfoManager, SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = requirePrivilege(secMgr, req, OneIdPrivileges.USE, "r");

        OneIdFeatureAvailability avail = availability != null ? availability : new OneIdFeatureAvailability();
        if (!avail.isOntarioBillingRegion()) {
            return sendUnavailable(resp, avail);
        }

        HttpSession session = req.getSession(false);
        if (session == null) {
            return redirectToStatus(req, resp, "SESSION_NOT_READY", null);
        }

        Security security = loggedInInfo.getLoggedInSecurity();
        if (security == null || security.getSecurityNo() == null) {
            return redirectToStatus(req, resp, "SESSION_NOT_READY", null);
        }

        OneIdAuthorizationFlowService flow = resolveBean(authFlowService, OneIdAuthorizationFlowService.class);
        if (flow == null) {
            return sendUnavailable(resp, avail);
        }

        OneIdReturnDestination dest = OneIdReturnDestination.parseOrDefault(
                returnDestination, OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT);
        // A connect that names no organisation is for the one the session already has, when it
        // has one: the user chose it at sign-in or at an earlier connect and is not asked again.
        // The launch still checks that the organisation is the user's.
        String organisation = (uao != null && !uao.isBlank()) ? uao : sessionOrganisation(req);
        String flowType = organisation != null
                ? OneIdAuthorizationFlowService.FLOW_UAO_SWITCH
                : OneIdAuthorizationFlowService.FLOW_STEP_UP;

        OneIdAuthorizationFlowService.LaunchOutcome outcome = flow.launchAuthorization(
                req,
                resp,
                flowType,
                security.getSecurityNo(),
                loggedInInfo.getLoggedInProviderNo(),
                dest,
                organisation,
                resolveClientIp(req));

        if (!outcome.launched()) {
            if ("ONEID_UNAVAILABLE".equals(outcome.reasonCode())
                    || "STEP_UP_DISABLED".equals(outcome.reasonCode())) {
                return sendUnavailable(resp, avail);
            }
            return redirectToStatus(req, resp, outcome.reasonCode(), outcome.supportRef());
        }
        return redirectExternalNavigation(resp, outcome.authorizeRedirectUrl());
    }

    /**
     * The organisation of the ONE ID grant this session would use for the gateway, or
     * {@code null} when the session holds none that still names an organisation of the user's.
     */
    private String sessionOrganisation(HttpServletRequest req) {
        OneIdGrantEnforcementService enforcement =
                grantEnforcementService != null ? grantEnforcementService : optionalEnforcementBean();
        if (enforcement == null) {
            return null;
        }
        return enforcement.findSessionGrantOrganisation(req).orElse(null);
    }

    private static OneIdGrantEnforcementService optionalEnforcementBean() {
        if (SpringUtils.getBeanFactory() == null) {
            return null;
        }
        try {
            return SpringUtils.getBean(OneIdGrantEnforcementService.class);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }
}
