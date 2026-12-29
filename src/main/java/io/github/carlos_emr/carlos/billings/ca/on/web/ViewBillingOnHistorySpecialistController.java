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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnHistorySpecialistViewModel;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnHistorySpecialistViewModelAssembler;

/**
 * View gate for {@code billing/CA/ON/billingONHistorySpec.jsp}. Enforces {@code _billing}
 * {@code r} privilege and assembles a {@link BillingOnHistorySpecialistViewModel}
 * via {@link BillingOnHistorySpecialistViewModelAssembler} so the JSP can render the
 * pre-resolved billing history rows instead of doing date-range math and
 * JDBC lookups inline.
 *
 * @since 2026-04-13
 */
@PageController
public class ViewBillingOnHistorySpecialistController extends PageSupport {

    private final BillingOnHistorySpecialistViewModelAssembler billingONHistorySpecAssembler;

    public ViewBillingOnHistorySpecialistController(BillingOnHistorySpecialistViewModelAssembler billingONHistorySpecAssembler) {
        this.billingONHistorySpecAssembler = billingONHistorySpecAssembler;
    }
    @GetOrPostMapping("/billing/CA/ON/ViewBillingONHistorySpec")
    @RequiresPrivilege("_billing")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingONHistorySpec.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        BillingOnHistorySpecialistViewModel model = billingONHistorySpecAssembler.assemble(
                request.getParameter("demographic_no"),
                io.github.carlos_emr.carlos.billing.CA.BillingPatientContext.name(request),
                request.getParameter("day"),
                request.getParameter("serviceCode"));
        request.setAttribute("historySpecModel", model);
        ViewBillingOnHistoryController.auditHistoryRead(loggedInInfo, request.getParameter("demographic_no"));

        return SUCCESS;
    }
}
