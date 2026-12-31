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

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnStatusViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnErrorReportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The list of invoices by status, with the claims that the Ministry of Health has rejected.
 *
 * @since 2026-12-29
 */
@Controller
public class InvoiceStatusController {

    private final BillingOnStatusViewModelAssembler invoices;
    private final BillingOnErrorReportService rejectedClaims;

    public InvoiceStatusController(BillingOnStatusViewModelAssembler invoices,
                                   BillingOnErrorReportService rejectedClaims) {
        this.invoices = invoices;
        this.rejectedClaims = rejectedClaims;
    }

    /**
     * {@code _team_billing_only} is no right to open the page: it only limits the list to the bills of the user's team.
     * The form sends GET; {@code ViewBillStatus} forwards both methods here.
     */
    @GetOrPostMapping("/billing/CA/ON/ViewBillingONStatus")
    @RequiresPrivilege("_billing")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("statusModel", invoices.assemble(request, user));
        return "billing/CA/ON/billingONStatus";
    }

    /** Ticks a rejected claim off, or takes the tick away again, and tells the script of the page which of the two. */
    @PostMapping("/billing/CA/ON/BillingONStatusERUpdateStatus")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public void updateRejectedClaim(@RequestParam(required = false) String id,
                                    @RequestParam(required = false) String val, HttpServletResponse response)
            throws IOException {
        if (StringUtils.isAnyEmpty(id, val)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "id and val parameters are required");
        } else if (!rejectedClaims.updateErrorReportStatus(id, val)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "error-report record not found");
        } else {
            response.setContentType("text/plain");
            response.getWriter().print("Y".equals(val) ? "checked" : "uncheck");
        }
    }
}
