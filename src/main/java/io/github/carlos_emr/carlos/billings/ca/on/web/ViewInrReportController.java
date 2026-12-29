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
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingInrReportViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code billing/CA/ON/inr/reportINR.jsp}, the INR Batch
 * Billing report. Enforces {@code _billing} {@code r} privilege and
 * assembles a {@link BillingInrReportViewModel} via
 * {@link BillingInrReportViewModelAssembler} so the JSP body is pure
 * presentation — replacing the legacy ~12 inline scriptlets and the dead
 * {@code ResultSet rsclinic} JDBC placeholder.
 *
 * @since 2026-04-13
 */
@PageController
public class ViewInrReportController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    private final BillingInrReportViewModelAssembler billingInrReportAssembler;

    public ViewInrReportController(SecurityInfoManager securityInfoManager,
                                    BillingInrReportViewModelAssembler billingInrReportAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.billingInrReportAssembler = billingInrReportAssembler;
    }
    @RequestMapping(path = "/billing/CA/ON/ViewInrReportINR", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/inr/reportINR.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        BillingInrReportViewModel model = billingInrReportAssembler
                .assemble(request, loggedInInfo);
        request.setAttribute("reportInrModel", model);

        return SUCCESS;
    }
}
