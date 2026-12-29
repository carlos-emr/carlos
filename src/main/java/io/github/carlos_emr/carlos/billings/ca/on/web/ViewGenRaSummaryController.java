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
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.GenerateRaSummaryViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.GenerateRaSummaryViewModelAssembler;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/ON/genRASummary.jsp}, the OHIP RA
 * payment-summary report.
 *
 * <p>Enforces {@code _billing w} privilege AND POST-only (the JSP-era
 * scriptlet performed RA-header merge during render; that write now runs
 * through {@link RaHeaderTotalsPersister} after the read-only assembler builds
 * the totals model).</p>
 *
 * <p>The assembler call replaces the 5 inline {@code SpringUtils.getBean}
 * lookups (RaHeaderDao, RaDetailDao, ProviderDao, BillingDao + duplicate)
 * the JSP used to perform.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class ViewGenRaSummaryController extends PageSupport {

    private final GenerateRaSummaryViewModelAssembler genRASummaryAssembler;
    private final RaHeaderTotalsPersister raHeaderTotalsPersister;

    public ViewGenRaSummaryController(GenerateRaSummaryViewModelAssembler genRASummaryAssembler,
                                    RaHeaderTotalsPersister raHeaderTotalsPersister) {
        this.genRASummaryAssembler = genRASummaryAssembler;
        this.raHeaderTotalsPersister = raHeaderTotalsPersister;
    }
    @PostMapping("/billing/CA/ON/ViewGenRASummary")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/genRASummary.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        GenerateRaSummaryViewModel model = genRASummaryAssembler.assemble(request, loggedInInfo);
        raHeaderTotalsPersister.mergeSummaryTotals(model);
        request.setAttribute("raSummaryModel", model);

        return SUCCESS;
    }
}
