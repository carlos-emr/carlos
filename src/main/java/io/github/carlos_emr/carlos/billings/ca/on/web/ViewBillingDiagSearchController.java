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
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingDiagCodeSearchViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code billing/CA/ON/billingDigSearch.jsp}, the diagnostic-code
 * (ICD-9) search popup.
 *
 * <p>Enforces {@code _billing r}, then assembles a
 * {@link BillingDiagCodeSearchViewModel} via {@link BillingDiagCodeViewModelAssembler}'s
 * search method so the JSP reads pre-resolved code rows instead of
 * doing the inline {@code SpringUtils.getBean(DiagnosticCodeDao)}
 * lookup.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class ViewBillingDiagSearchController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    private final BillingDiagCodeViewModelAssembler billingDxCodeAssembler;

    public ViewBillingDiagSearchController(SecurityInfoManager securityInfoManager,
                                        BillingDiagCodeViewModelAssembler billingDxCodeAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.billingDxCodeAssembler = billingDxCodeAssembler;
    }
    @RequestMapping(path = "/billing/CA/ON/ViewBillingDigSearch", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingDigSearch.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        String coderange = request.getParameter("coderange");
        String codedesc = request.getParameter("codedesc");
        if (coderange == null && codedesc == null) {
            // The billing pages open the popup with the code or text typed in their
            // diagnosis box as "name"; OSCAR 19's page searched for it on opening.
            // The popup's own form posts coderange and codedesc instead.
            codedesc = request.getParameter("name");
        }
        BillingDiagCodeSearchViewModel model = billingDxCodeAssembler.assembleSearch(
                coderange, codedesc, request.getParameter("name2"));
        request.setAttribute("digSearchModel", model);

        return SUCCESS;
    }
}
