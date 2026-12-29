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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDiskCreationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnDiskService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LogSafe;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/ON/onregenreport.jsp}. The legacy JSP
 * regenerated an existing MOH disk (keyed by {@code diskId}) by calling
 * {@link BillingDiskCreationService} and
 * {@link io.github.carlos_emr.carlos.billings.ca.on.service.OhipClaimFileService}
 * to rewrite the OHIP claim file + HTML preview, then forwarded to
 * {@code ViewBillingONMRI}. The regeneration logic now lives in
 * {@link BillingOnDiskService#regenerateDisk}; this action enforces
 * {@code _billing} {@code w} + POST and chains to the display action.
 *
 * @since 2026-04-13
 */
@PageController
public class ViewOnReportRegenerationController extends PageSupport {

    private final BillingOnDiskService onBillingDiskService;

    public ViewOnReportRegenerationController(BillingOnDiskService onBillingDiskService) {
        this.onBillingDiskService = onBillingDiskService;
    }
    @PostMapping("/billing/CA/ON/ViewOnregenreport")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(name = "input", forward = "/billing/CA/ON/ViewBillingONMRI")
    @Outcome(forward = "/billing/CA/ON/ViewBillingONMRI")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        try {
            onBillingDiskService.regenerateDisk(request);
        } catch (BillingValidationException rejected) {
            // A disk with no billable member left, or a member whose claim file
            // cannot be built, is explained on the MRI page instead of the fixed-text
            // validation error page.
            request.setAttribute("ohipGenerationError", rejected.getMessage());
            return INPUT;
        }
        LogAction.addLog(loggedInInfo, LogConst.GENERATE, LogConst.CON_OHIP, null, null,
                "regenerate diskId=" + LogSafe.sanitize(request.getParameter("diskId"))
                        + "; billCenter=" + LogSafe.sanitize(request.getParameter("billcenter")));
        return SUCCESS;
    }
}
