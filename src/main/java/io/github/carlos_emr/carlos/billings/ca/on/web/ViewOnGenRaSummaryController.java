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
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaSummaryViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaSummaryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSummaryTotalsService;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/ON/onGenRASummary.jsp}. The legacy JSP
 * performed multiple BillingRaReportService DAO lookups, computed running totals, and
 * called {@code raHeaderDao.merge(...)} to write the recalculated totals back
 * into the RA header content XML. The data assembly + audit merge now live in
 * {@link OnRaSummaryViewModelAssembler}; this action enforces {@code _billing}
 * {@code w} + POST and stashes the {@link OnRaSummaryViewModel} on the
 * request as {@code model} for the JSP to render.
 *
 * @since 2026-04-13
 */
@PageController
public class ViewOnGenRaSummaryController extends PageSupport {

    private final OnRaSummaryViewModelAssembler onGenRASummaryAssembler;
    private final OnRaSummaryTotalsService totalsService;

    public ViewOnGenRaSummaryController(OnRaSummaryViewModelAssembler onGenRASummaryAssembler,
                                      OnRaSummaryTotalsService totalsService) {
        this.onGenRASummaryAssembler = onGenRASummaryAssembler;
        this.totalsService = totalsService;
    }
    private OnRaSummaryViewModel model;

    @PostMapping("/billing/CA/ON/ViewOnGenRASummary")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/onGenRASummary.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        String proNo = request.getParameter("proNo");
        model = onGenRASummaryAssembler.assemble(request.getParameter("rano"), proNo);
        // The RA list opens the summary with no provider, which the assembler reads as
        // "all". That query matches no detail rows (rows carry a provider's OHIP number),
        // so its totals are all zero; writing them would replace the RA header's stored
        // totals with zeros. Only a summary for a named provider rewrites them.
        if (isNamedProvider(proNo)) {
            totalsService.mergeTotals(model);
        }
        request.setAttribute("model", model);

        return SUCCESS;
    }

    private static boolean isNamedProvider(String proNo) {
        return proNo != null && !proNo.isBlank() && !"all".equals(proNo.trim());
    }

    public OnRaSummaryViewModel getModel() {
        return model;
    }
}
