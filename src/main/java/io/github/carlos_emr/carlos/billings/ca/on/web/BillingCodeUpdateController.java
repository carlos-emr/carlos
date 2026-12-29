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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCodeUpdateViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCodeUpdateViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/ON/billingCodeUpdate.jsp}. Enforces
 * {@code _billing w} privilege AND POST-only (the JSP-era scriptlet
 * persisted BillingService description edits during render).
 *
 * <p>Also assembles a {@link BillingCodeUpdateViewModel} via
 * {@link BillingCodeUpdateViewModelAssembler}, which both runs the persist
 * mutation when applicable and tells the JSP which client-side script
 * branch to emit.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class BillingCodeUpdateController extends PageSupport {

    private final BillingCodeUpdateViewModelAssembler billingCodeUpdateAssembler;

    private final ServiceCodePersister serviceCodePersister;

    public BillingCodeUpdateController(BillingCodeUpdateViewModelAssembler billingCodeUpdateAssembler,
                                     ServiceCodePersister serviceCodePersister) {
        this.billingCodeUpdateAssembler = billingCodeUpdateAssembler;
        this.serviceCodePersister = serviceCodePersister;
    }
    @PostMapping("/billing/CA/ON/BillingCodeUpdate")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingCodeUpdate.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        persistDescriptionUpdateIfRequested(request);

        BillingCodeUpdateViewModel model = billingCodeUpdateAssembler.assemble(request, loggedInInfo);
        request.setAttribute("codeUpdateModel", model);

        return SUCCESS;
    }

    /**
     * Trigger the {@code BillingService} description-merge when the form was
     * submitted via the "update &lt;code&gt;" branch (legacy JSP cleaved the
     * last 5 chars off the submit value). The Confirm branch is read-only
     * and skipped here.
     */
    private void persistDescriptionUpdateIfRequested(HttpServletRequest request) {
        String update = request.getParameter("update");
        if (update == null || update.length() < 5 || "Confirm".equals(update)) {
            return;
        }
        String code = update.substring(update.length() - 5);
        String newDescription = request.getParameter(code);
        if (newDescription == null) {
            return;
        }
        serviceCodePersister.updateDescriptionByServiceCode(code, newDescription);
    }
}
