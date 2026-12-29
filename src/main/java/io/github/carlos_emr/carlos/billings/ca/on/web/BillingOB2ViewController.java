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
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOhipBillingHistoryViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipBillingHistoryViewModelAssembler;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code billing/CA/ON/billingOB2.jsp}, the read-only OHIP
 * billing-history popup ("OB" = OHIP Billing, not obstetric).
 *
 * <p>Enforces {@code _billing r}, validates the {@code billing_no} parameter
 * (1-9 digits), and assembles a {@link BillingOhipBillingHistoryViewModel} via
 * {@link BillingOhipBillingHistoryViewModelAssembler} so the JSP can read pre-resolved records
 * instead of doing 6 inline {@code SpringUtils.getBean} lookups.</p>
 *
 * <p>This replaces the legacy routing via the BC-namespaced
 * {@code billing/CA/BC/billingView} action (which did no work for the ON
 * case other than returning result name {@code "ON"}). ON callers now
 * point directly at {@code billing/CA/ON/ViewBillingOB2}; the BC action
 * source is not modified.</p>
 *
 * @since 2026-04-26
 */
@PageController
public class BillingOB2ViewController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    private final BillingOhipBillingHistoryViewModelAssembler billingOB2Assembler;

    public BillingOB2ViewController(SecurityInfoManager securityInfoManager,
                                  BillingOhipBillingHistoryViewModelAssembler billingOB2Assembler) {
        this.securityInfoManager = securityInfoManager;
        this.billingOB2Assembler = billingOB2Assembler;
    }
    // OB stands for OHIP Billing here, not for obstetrics.
    @RequestMapping(path = "/billing/CA/ON/ViewBillingOB2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingOB2.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        // Same input-validation guard the BC action applies to its private
        // path: only accept 1-9 digit billing_no; otherwise 400 Bad Request.
        String billingNoParam = request.getParameter("billing_no");
        if (billingNoParam == null || !billingNoParam.matches("\\d{1,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        BillingOhipBillingHistoryViewModel model = billingOB2Assembler.assemble(billingNoParam);
        request.setAttribute("ob2Model", model);

        return SUCCESS;
    }
}
