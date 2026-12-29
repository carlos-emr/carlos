/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOhipSimulationViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnProviderScope;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code billing/CA/ON/billingOHIPsimulation.jsp}. Enforces
 * {@code _billing r} privilege, evaluates the privacy filter trio
 * ({@code _team_billing_only}, {@code _site_access_privacy},
 * {@code _team_access_privacy}) the legacy JSP did via
 * {@code <security:oscarSec>} scriptlets, and assembles a
 * {@link BillingOhipSimulationViewModel} via
 * {@link BillingOhipSimulationViewModelAssembler} so the JSP body becomes
 * pure presentation.
 *
 * @since 2026-04-13
 */
@PageController
public class ViewBillingOhipSimulationController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final BillingOhipSimulationViewModelAssembler billingOHIPSimulationAssembler;
    public ViewBillingOhipSimulationController(SecurityInfoManager securityInfoManager,
                                             BillingOhipSimulationViewModelAssembler billingOHIPSimulationAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.billingOHIPSimulationAssembler = billingOHIPSimulationAssembler;
    }

    @RequestMapping(path = "/billing/CA/ON/ViewBillingOHIPsimulation", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingOHIPsimulation.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Reject sessionless requests up front. SecurityInfoManagerImpl.hasPrivilege
        // dereferences loggedInInfo and emits an internal ERROR log on null, which
        // pollutes the log signal for real privilege denials.
        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        var scope = BillingOnProviderScope.forLogin(securityInfoManager, loggedInInfo);
        BillingOhipSimulationViewModel model = billingOHIPSimulationAssembler.assemble(request, loggedInInfo,
                scope.teamBillingOnly(), scope.siteAccessPrivacy(), scope.teamAccessPrivacy());
        request.setAttribute("simulationModel", model);
        // Audit the dry run as OSCAR 19's billingOHIPsimulation.jsp did: only when a
        // report was requested, not when the form is merely displayed.
        if ("Create Report".equals(request.getParameter("submit"))) {
            LogAction.addLog(loggedInInfo, LogConst.SIMULATE, LogConst.CON_OHIP, null, null,
                    "provider_no=" + LogSafe.sanitize(request.getParameter("providers"))
                            + "; dateBegin=" + LogSafe.sanitize(request.getParameter("xml_vdate"))
                            + "; dateEnd=" + LogSafe.sanitize(request.getParameter("xml_appointment_date")));
        }

        return SUCCESS;
    }
}
