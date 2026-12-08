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

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

/**
 * {@code POST /oneId/connect} — Authenticated "Connect ONE ID" Step-Up launch action.
 *
 * <p>Requires {@code POST}, {@code _oneid.use} {@code r}, and a fully initialized local CARLOS
 * session with a confirmed facility. Preserves the clinician's existing {@code JSESSIONID}.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdConnect2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdAuthorizationFlowService authFlowService;

    private String returnDestination;
    private String uao;

    /**
     * Default Struts constructor using lazy Spring resolution.
     */
    public OneIdConnect2Action() {
        this(null, null, null);
    }

    OneIdConnect2Action(
            SecurityInfoManager securityInfoManager,
            OneIdFeatureAvailability availability,
            OneIdAuthorizationFlowService authFlowService) {
        this.securityInfoManager = securityInfoManager;
        this.availability = availability;
        this.authFlowService = authFlowService;
    }

    @StrutsParameter
    public void setReturnDestination(String returnDestination) {
        this.returnDestination = returnDestination;
    }

    @StrutsParameter
    public void setUao(String uao) {
        this.uao = uao;
    }

    @Override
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
        if (session == null
                || Boolean.TRUE.equals(session.getAttribute(SessionConstants.PENDING_FACILITY_SELECTION))
                || session.getAttribute(SessionConstants.CURRENT_FACILITY) == null) {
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
        String flowType = (uao != null && !uao.isBlank())
                ? OneIdAuthorizationFlowService.FLOW_UAO_SWITCH
                : OneIdAuthorizationFlowService.FLOW_STEP_UP;

        OneIdAuthorizationFlowService.LaunchOutcome outcome = flow.launchAuthorization(
                req,
                resp,
                flowType,
                security.getSecurityNo(),
                loggedInInfo.getLoggedInProviderNo(),
                dest,
                uao,
                resolveClientIp(req));

        if (!outcome.launched()) {
            if ("ONEID_UNAVAILABLE".equals(outcome.reasonCode())
                    || "STEP_UP_DISABLED".equals(outcome.reasonCode())) {
                return sendUnavailable(resp, avail);
            }
            return redirectToStatus(req, resp, outcome.reasonCode(), outcome.supportRef());
        }
        return redirectSeeOther(resp, outcome.authorizeRedirectUrl());
    }
}
