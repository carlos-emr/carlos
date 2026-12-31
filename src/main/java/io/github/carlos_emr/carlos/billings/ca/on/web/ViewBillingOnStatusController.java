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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnStatusViewModel;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnStatusViewModelAssembler;

/**
 * View gate for {@code billing/CA/ON/billingONStatus.jsp}. Enforces
 * {@code _billing r} for page access and exposes a
 * {@link BillingOnStatusViewModel} on the request at attribute
 * {@code statusModel} so the JSP can read request parameter echoes +
 * default-value resolution via EL.
 *
 * <p>{@code _team_billing_only} is consulted separately as a *filter flag*
 * (does this user see only their team's bills?) and is captured on the view
 * model rather than being a page-access gate. Earlier docs/code on this gate
 * incorrectly used {@code _team_billing_only} as the access privilege; that
 * was relaxed to {@code _billing r} to match the companion mutation action
 * {@code BillingOnStatusErUpdateStatusController}.</p>
 *
 * <p>Parameter parsing + default resolution is delegated to
 * {@link BillingOnStatusViewModelAssembler} so this action stays a thin gate.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class ViewBillingOnStatusController extends PageSupport {
    private final BillingOnStatusViewModelAssembler assembler;

    private BillingOnStatusViewModel statusModel;

    public ViewBillingOnStatusController(BillingOnStatusViewModelAssembler assembler) {
        this.assembler = assembler;
    }

    @GetOrPostMapping("/billing/CA/ON/ViewBillingONStatus")
    // _team_billing_only is no right to open the page: it only limits the list to the bills of the user's team.
    @RequiresPrivilege("_billing")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingONStatus.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        this.statusModel = assembler.assemble(request, loggedInInfo);
        request.setAttribute("statusModel", this.statusModel);
        return SUCCESS;
    }

    public BillingOnStatusViewModel getStatusModel() {
        return statusModel;
    }
}
