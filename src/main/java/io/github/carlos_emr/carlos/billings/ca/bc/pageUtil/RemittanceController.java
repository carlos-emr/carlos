/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewGenTA2Action.java.
 * Modifications by CARLOS Contributors, 2027: populate remittance view models in controller.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The remittances of MSP that the clinic has imported, and what each says about the claims.
 *
 * <p>Whoever imports remittances, or administers the system, may read the details. The list also needs a right to read
 * reports.</p>
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class RemittanceController {

    private final SecurityInfoManager rights;
    private final RemittanceViewModelAssembler views;

    /**
     * Constructs the controller with privilege checks and the remittance view model assembler.
     *
     * @param rights SecurityInfoManager privilege checker
     * @param views  RemittanceViewModelAssembler remittance view model builder
     */
    public RemittanceController(SecurityInfoManager rights, RemittanceViewModelAssembler views) {
        this.rights = rights;
        this.views = views;
    }

    /** The form that uploads a remittance; {@link RemittanceImportController} takes it. */
    @GetMapping("/billing/CA/BC/ViewBillingTA")
    @RequiresPrivilege({"_report", "_admin.reporting", "_admin"})
    public String chooseFile() {
        return "billing/CA/BC/billingTA";
    }

    @GetMapping("/billing/CA/BC/ViewReconcileReports")
    @RequiresPrivilege("_admin.billing")
    public String list(LoggedInInfo user, Model model) {
        BcBillingAdminPageAccess.requireAny(rights, user, SecurityInfoManager.READ, "_report", "_admin.reporting", "_admin");
        model.addAttribute("reconcileReports", views.reconcileReports());
        return "billing/CA/BC/viewReconcileReports";
    }

    /** The claims that MSP paid with an explanation or refused. */
    @GetMapping("/billing/CA/BC/ViewGenTAS00")
    @RequiresPrivilege(value = {"_admin.billing", "_admin"}, level = SecurityInfoManager.WRITE)
    public String explainedClaims(@RequestParam("rano") int remittance,
                                  @RequestParam(name = "proNo", defaultValue = "") String practitioner, Model model) {
        model.addAttribute("remittanceView", views.explainedClaims(remittance, practitioner));
        return details(remittance, practitioner, model, "billing/CA/BC/genTAS00");
    }

    /** The claims that MSP paid as billed. */
    @GetMapping("/billing/CA/BC/ViewGenTAS01")
    @RequiresPrivilege(value = {"_admin.billing", "_admin"}, level = SecurityInfoManager.WRITE)
    public String claimsPaidAsBilled(@RequestParam("rano") int remittance,
                                     @RequestParam(name = "proNo", defaultValue = "") String practitioner, Model model) {
        model.addAttribute("remittanceView", views.paidAsBilledClaims(remittance, practitioner));
        return details(remittance, practitioner, model, "billing/CA/BC/genTAS01");
    }

    /** The totals of each practitioner, the adjustments and the messages. */
    @GetMapping("/billing/CA/BC/ViewGenTAS22")
    @RequiresPrivilege(value = {"_admin.billing", "_admin"}, level = SecurityInfoManager.WRITE)
    public String summary(@RequestParam("rano") int remittance,
                          @RequestParam(name = "proNo", defaultValue = "") String practitioner, Model model) {
        model.addAttribute("remittanceSummary", views.summary(remittance, practitioner));
        return details(remittance, practitioner, model, "billing/CA/BC/genTAS22");
    }

    /** What all remittances say about one claim. */
    @GetMapping("/billing/CA/BC/ViewGenTAS00ByOfficeNo")
    @RequiresPrivilege(value = {"_admin.billing", "_admin"}, level = SecurityInfoManager.WRITE)
    public String linesOfTheClaim(@RequestParam("officeNo") String officeNumber, Model model) {
        model.addAttribute("officeNo", officeNumber);
        model.addAttribute("claimHistory", views.claimHistory(officeNumber));
        return "billing/CA/BC/genTAS00ByOfficeNo";
    }

    private static String details(int remittance, String practitioner, Model model, String page) {
        model.addAttribute("rano", remittance);
        model.addAttribute("proNo", practitioner);
        return page;
    }
}
