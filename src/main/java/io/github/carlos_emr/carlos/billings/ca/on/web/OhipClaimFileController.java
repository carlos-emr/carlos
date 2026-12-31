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
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnMriViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnDiskService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnProviderScope;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipReportGenerationService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidBillingGroupException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidOhipProviderFieldsException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The files of claims for OHIP: list, create, create again, simulate. Every operation ends on the page with the list,
 * which also says what was refused.
 *
 * @since 2026-12-29
 */
@Controller
public class OhipClaimFileController {

    private static final String TO_CLAIM_FILES = "forward:/billing/CA/ON/ViewBillingONMRI";
    private static final String SKIPPED_PROVIDERS = "skippedProviders";

    private final BillingOnMriViewModelAssembler claimFiles;
    private final BillingOnDiskService disks;
    private final OhipReportGenerationService reports;
    private final BillingOhipSimulationViewModelAssembler simulations;
    private final SecurityInfoManager security;

    public OhipClaimFileController(BillingOnMriViewModelAssembler claimFiles, BillingOnDiskService disks,
                                   OhipReportGenerationService reports, BillingOhipSimulationViewModelAssembler simulations,
                                   SecurityInfoManager security) {
        this.claimFiles = claimFiles;
        this.disks = disks;
        this.reports = reports;
        this.simulations = simulations;
        this.security = security;
    }

    /** A link opens the page, and the handlers that write a file forward back to it with POST. */
    @GetOrPostMapping("/billing/CA/ON/ViewBillingONMRI")
    @RequiresPrivilege("_billing")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        try {
            model.addAttribute("mriModel", claimFiles.assemble(request, user));
        } catch (SecurityException | BillingDataLoadException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new BillingDataLoadException("Failed to load OHIP report view model", e);
        }
        // The download of a claim file looks up its directory in the session under this name.
        request.getSession().setAttribute("ohipdownload", CarlosProperties.getInstance().getProperty("HOME_DIR"));
        return "billing/CA/ON/billingONMRI";
    }

    @PostMapping("/billing/CA/ON/ViewOngenreport")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String create(HttpServletRequest request, LoggedInInfo user, Model model) {
        try {
            disks.generateNewDisk(request);
            audit(user, creation(request));
        } catch (InvalidBillingGroupException invalidGroup) {
            model.addAttribute("ohipInvalidGroupProviders", invalidGroup.getProviderNumbers());
        } catch (InvalidOhipProviderFieldsException invalidFields) {
            model.addAttribute("ohipInvalidProviderFields", invalidFields.getProblems());
        } catch (BillingValidationException rejected) {
            // The two refusals above come before anything is written. Here a run for all providers can have finished
            // the files of some of them, so it is audited as stopped.
            model.addAttribute("ohipGenerationError", rejected.getMessage());
            audit(user, creation(request) + "; outcome=stopped: "
                    + LogSafe.sanitize(rejected.getClass().getSimpleName()));
        }
        return TO_CLAIM_FILES;
    }

    private static String creation(HttpServletRequest request) {
        return "provider_no=" + LogSafe.sanitize(request.getParameter("providers"))
                + "; billCenter=" + LogSafe.sanitize(request.getParameter("billcenter"))
                + "; dateBegin=" + LogSafe.sanitize(request.getParameter("xml_vdate"))
                + "; dateEnd=" + LogSafe.sanitize(request.getParameter("xml_appointment_date"));
    }

    @PostMapping("/billing/CA/ON/ViewOnregenreport")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String createAgain(HttpServletRequest request, LoggedInInfo user, Model model) {
        try {
            disks.regenerateDisk(request);
            audit(user, "regenerate diskId=" + LogSafe.sanitize(request.getParameter("diskId"))
                    + "; billCenter=" + LogSafe.sanitize(request.getParameter("billcenter")));
        } catch (BillingValidationException rejected) {
            model.addAttribute("ohipGenerationError", rejected.getMessage());
        }
        return TO_CLAIM_FILES;
    }

    private static void audit(LoggedInInfo user, String what) {
        LogAction.addLog(user, LogConst.GENERATE, LogConst.CON_OHIP, null, null, what);
    }

    /** The reports of the providers who bill alone. Where some bill as a group as well, the group reports follow. */
    @PostMapping("/billing/CA/ON/ViewGenReport")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String createReport(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute(SKIPPED_PROVIDERS,
                reports.generateReport(user, request, OhipReportGenerationService.Mode.SOLO_REPORT));
        return reports.isHybridBilling() ? "forward:/billing/CA/ON/ViewGenGroupReport"
                : TO_CLAIM_FILES;
    }

    @PostMapping("/billing/CA/ON/ViewGenGroupReport")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String createForGroup(@RequestParam(required = false) String monthCode,
                                 @RequestParam(required = false) String providers, HttpServletRequest request,
                                 HttpServletResponse response, LoggedInInfo user, Model model) throws IOException {
        String problem = invalidGroupReport(monthCode, StringUtils.trimToEmpty(providers));
        if (problem != null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, problem);
            return null;
        }
        List<Object> skipped = new ArrayList<>();
        // Those of the reports that were created before, when this address is the second step.
        if (request.getAttribute(SKIPPED_PROVIDERS) instanceof List<?> before) {
            skipped.addAll(before);
        }
        skipped.addAll(reports.generateReport(user, request, OhipReportGenerationService.Mode.GROUP_REPORT));
        model.addAttribute(SKIPPED_PROVIDERS, skipped);
        return TO_CLAIM_FILES;
    }

    private static String invalidGroupReport(String monthCode, String providers) {
        if (monthCode == null || !monthCode.matches("[A-Za-z0-9]{1,10}")) {
            return "Invalid monthCode parameter";
        }
        if (providers.isEmpty()) {
            return "Missing providers parameter";
        }
        return providers.matches("all|[A-Za-z0-9]{6}") ? null : "Invalid providers parameter";
    }

    /** The report has an address of its own, so {@code submit} is refused here. */
    @GetMapping(value = "/billing/CA/ON/ViewBillingOHIPsimulation", params = "!submit")
    @RequiresPrivilege("_billing")
    public String showSimulation(LoggedInInfo user, Model model) {
        model.addAttribute("simulationModel",
                simulations.assemble(user, BillingOnProviderScope.forLogin(security, user)));
        return "billing/CA/ON/billingOHIPsimulation";
    }

    /** Shows what a claim file would contain. It creates no file and changes no claim. */
    @GetMapping("/billing/CA/ON/ViewBillingOHIPsimulationReport")
    @RequiresPrivilege("_billing")
    public String simulate(@ModelAttribute OhipSimulationForm form, HttpServletRequest request, LoggedInInfo user,
                           Model model) {
        model.addAttribute("simulationModel", simulations.simulate(form, user,
                BillingOnProviderScope.forLogin(security, user), request.getContextPath()));
        LogAction.addLog(user, LogConst.SIMULATE, LogConst.CON_OHIP, null, null,
                "provider_no=" + LogSafe.sanitize(form.providers()) + "; dateBegin=" + LogSafe.sanitize(form.start())
                        + "; dateEnd=" + LogSafe.sanitize(form.end()));
        return "billing/CA/ON/billingOHIPsimulation";
    }
}
