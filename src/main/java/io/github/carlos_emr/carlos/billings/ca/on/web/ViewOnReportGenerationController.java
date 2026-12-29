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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDiskCreationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnDiskService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidBillingGroupException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidOhipProviderFieldsException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Mutation gate for {@code billing/CA/ON/ongenreport.jsp}. The legacy JSP
 * iterated providers (solo + group), used {@link BillingDiskCreationService} +
 * {@link io.github.carlos_emr.carlos.billings.ca.on.service.OhipClaimFileService}
 * to write the MOH disk/billing files, then {@code <jsp:forward>}'d to
 * {@code ViewBillingONMRI}. The full disk-creation pass now lives in
 * {@link BillingOnDiskService#generateNewDisk}; this action enforces
 * {@code _billing} {@code w} + POST and chains to the display action.
 *
 * @since 2026-04-13
 */
@PageController
public class ViewOnReportGenerationController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final BillingOnDiskService onBillingDiskService;

    public ViewOnReportGenerationController(SecurityInfoManager securityInfoManager,
                                  BillingOnDiskService onBillingDiskService) {
        this.securityInfoManager = securityInfoManager;
        this.onBillingDiskService = onBillingDiskService;
    }
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/billing/CA/ON/ViewOngenreport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(forward = "/billing/CA/ON/ViewBillingONMRI")
    @Outcome(name = "input", forward = "/billing/CA/ON/ViewBillingONMRI")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            // RFC 7231 §6.5.5: 405 responses MUST include the Allow header.
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        try {
            onBillingDiskService.generateNewDisk(request);
        } catch (InvalidBillingGroupException invalidGroup) {
            request.setAttribute("ohipInvalidGroupProviders", invalidGroup.getProviderNumbers());
            return INPUT;
        } catch (InvalidOhipProviderFieldsException invalidFields) {
            // Refused before any disk was allocated, like an invalid group number.
            request.setAttribute("ohipInvalidProviderFields", invalidFields.getProblems());
            return INPUT;
        } catch (BillingValidationException rejected) {
            // Other validation (a selected provider that is not billable, a bad date
            // range, a claim file that cannot be built) is reported on the MRI page,
            // not as an error page. Disks completed earlier in an All Providers run
            // stay committed, so the run is audited as stopped rather than omitted.
            request.setAttribute("ohipGenerationError", rejected.getMessage());
            LogAction.addLog(loggedInInfo, LogConst.GENERATE, LogConst.CON_OHIP, null, null,
                    "provider_no=" + LogSafe.sanitize(request.getParameter("providers"))
                            + "; billCenter=" + LogSafe.sanitize(request.getParameter("billcenter"))
                            + "; dateBegin=" + LogSafe.sanitize(request.getParameter("xml_vdate"))
                            + "; dateEnd=" + LogSafe.sanitize(request.getParameter("xml_appointment_date"))
                            + "; outcome=stopped: " + LogSafe.sanitize(rejected.getClass().getSimpleName()));
            return INPUT;
        }
        // Audit the generation as OSCAR 19's ongenreport.jsp did: the selected
        // provider, MOH office and date window, no claim or patient data.
        LogAction.addLog(loggedInInfo, LogConst.GENERATE, LogConst.CON_OHIP, null, null,
                "provider_no=" + LogSafe.sanitize(request.getParameter("providers"))
                        + "; billCenter=" + LogSafe.sanitize(request.getParameter("billcenter"))
                        + "; dateBegin=" + LogSafe.sanitize(request.getParameter("xml_vdate"))
                        + "; dateEnd=" + LogSafe.sanitize(request.getParameter("xml_appointment_date")));
        return SUCCESS;
    }
}
