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
import io.github.carlos_emr.carlos.billings.ca.on.service.RaHeaderTotalsPersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GenerateRaDescriptionViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.GenerateRaDescriptionViewModelAssembler;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/ON/genRADesc.jsp}, the OHIP RA
 * (Remittance Advice) reconciliation report.
 *
 * <p>Enforces {@code _billing w} privilege AND POST-only (the JSP-era
 * scriptlet performed RA-header merge + premium parsing during render; those
 * writes now run through {@link RaHeaderTotalsPersister} before the read-only
 * assembler builds the JSP model).</p>
 *
 * <p>The assembler call replaces the 3 inline {@code SpringUtils.getBean}
 * lookups (RaHeaderDao, BillingONPremiumDao, ProviderDao) the JSP used to
 * perform.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class ViewGenRaDescController extends PageSupport {

    private final GenerateRaDescriptionViewModelAssembler genRADescAssembler;
    private final RaHeaderTotalsPersister raHeaderTotalsPersister;

    public ViewGenRaDescController(GenerateRaDescriptionViewModelAssembler genRADescAssembler,
                                 RaHeaderTotalsPersister raHeaderTotalsPersister) {
        this.genRADescAssembler = genRADescAssembler;
        this.raHeaderTotalsPersister = raHeaderTotalsPersister;
    }
    @PostMapping("/billing/CA/ON/ViewGenRADesc")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/genRADesc.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        raHeaderTotalsPersister.refreshDescriptionHeaderAndPremiums(
                loggedInInfo, parseInt(request.getParameter("rano")), request.getLocale());
        GenerateRaDescriptionViewModel model = genRADescAssembler.assemble(request, loggedInInfo);
        request.setAttribute("raDescModel", model);

        return SUCCESS;
    }

    private static Integer parseInt(String s) {
        if (s == null) return null;
        try {
            return Integer.valueOf(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
