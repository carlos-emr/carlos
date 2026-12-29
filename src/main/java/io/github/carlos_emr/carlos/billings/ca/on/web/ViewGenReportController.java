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

import io.github.carlos_emr.carlos.billings.ca.on.service.OhipReportGenerationService;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/ON/genreport.jsp}. The JSP's scriptlet
 * performs billActivityDao.persist() audit writes. Enforces {@code _billing} w privilege AND POST-only
 * before forwarding to the JSP. GET requests return 405.
 * <p>
 * Class name retains the {@code View...} prefix for consistency with sibling
 * gate actions in this migration; behavior is mutation-gate.
 * Pattern matches the POST-only intent already documented by
 * {@code HttpMethodGuardFilter} for similar reconciliation JSPs
 * (ongenreport, gensimulation).
 *
 * @since 2026-04-13
 */
@PageController
public class ViewGenReportController extends PageSupport {

    private final OhipReportGenerationService service;

    public ViewGenReportController(OhipReportGenerationService service) {
        this.service = service;
    }
    @PostMapping("/billing/CA/ON/ViewGenReport")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(name = "groupReport", forward = "/billing/CA/ON/ViewGenGroupReport")
    @Outcome(name = "ohipReport", forward = "/billing/CA/ON/ViewBillingOHIPreport")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        java.util.List<OhipReportGenerationService.FailedProvider> skipped =
                service.generateReport(loggedInInfo, request, OhipReportGenerationService.Mode.SOLO_REPORT);
        // Surface per-provider rollbacks to the success page so the
        // operator can re-run for the named providers; without this the
        // page renders as if every selected provider's report shipped.
        request.setAttribute("skippedProviders", skipped);

        // Hybrid clinics need a follow-up GROUP_REPORT pass for the group
        // providers; non-hybrid skips straight to the display page.
        return service.isHybridBilling() ? "groupReport" : "ohipReport";
    }
}
