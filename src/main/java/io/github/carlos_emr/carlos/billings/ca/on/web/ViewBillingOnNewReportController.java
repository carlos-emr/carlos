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
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnNewReportViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnNewReportViewModelAssembler;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View action for {@code billing/CA/ON/billingONNewReport.jsp}. The legacy JSP
 * ran four inline JDBC queries (unbilled / billed / paid / unpaid) and built
 * provider/site dropdown options inline. The data assembly now lives in
 * {@link BillingOnNewReportViewModelAssembler}; this action enforces {@code _billing}
 * {@code r} and stashes the {@link BillingOnNewReportViewModel} on the request
 * as {@code model} for the JSP to render via EL.
 *
 * <p>This page is read-only (no DB writes), so GET / POST are both accepted.
 *
 * @since 2026-04-13
 */
@PageController
public class ViewBillingOnNewReportController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final BillingOnNewReportViewModelAssembler assembler;
    private BillingOnNewReportViewModel model;

    public ViewBillingOnNewReportController(SecurityInfoManager securityInfoManager,
                                         BillingOnNewReportViewModelAssembler assembler) {
        this.securityInfoManager = securityInfoManager;
        this.assembler = assembler;
    }

    @RequestMapping(path = "/billing/CA/ON/ViewBillingONNewReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingONNewReport.jsp")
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

        model = assembler.assemble(request, loggedInInfo);
        request.setAttribute("model", model);

        return SUCCESS;
    }

    public BillingOnNewReportViewModel getModel() {
        return model;
    }
}
