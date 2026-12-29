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
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.EditBillingPaymentTypeViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.EditBillingPaymentTypeViewModelAssembler;

/**
 * View-scope gate for {@code billing/CA/ON/editBillingPaymentType.jsp}. Enforces
 * {@code _admin.billing} w privilege before forwarding to the JSP, then assembles
 * the {@link EditBillingPaymentTypeViewModel} on the request as
 * {@code paymentTypeModel} so the JSP body can render in pure EL.
 *
 * <p>This action is read-only: the assembler does not mutate any state, it only
 * echoes the {@code id}/{@code type} request parameters into a viewmodel that
 * the JSP renders. The actual create/update happens via separate, POST-only
 * actions ({@code billing/CA/ON/createPaymentType},
 * {@code billing/CA/ON/updatePaymentType}). GET is therefore allowed so the
 * "Edit" / "Create" links on {@code manageBillingPaymentType.jsp} can open the
 * form.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class EditBillingPaymentTypeController extends PageSupport {

    private final EditBillingPaymentTypeViewModelAssembler assembler;

    public EditBillingPaymentTypeController(EditBillingPaymentTypeViewModelAssembler assembler) {
        this.assembler = assembler;
    }

    @GetOrPostMapping("/billing/CA/ON/EditBillingPaymentType")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/editBillingPaymentType.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        request.setAttribute("paymentTypeModel", assembler.assemble(request, loggedInInfo));
        return SUCCESS;
    }
}
