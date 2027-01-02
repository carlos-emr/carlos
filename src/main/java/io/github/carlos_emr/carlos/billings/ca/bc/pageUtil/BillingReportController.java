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
 * Modifications by CARLOS Contributors, 2026: rewritten from ViewBillingReportCenter2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * The windows for billing reports of British Columbia.
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege("_report")
public class BillingReportController {

    private final BcBillingReportViewModelAssembler reports;
    private final BillingAccountReportsViewModelAssembler accountReportsViewModel;

    /**
     * Creates the BC billing report controller.
     *
     * @param reports BcBillingReportViewModelAssembler building report control and fragment view models
     * @param accountReportsViewModel BillingAccountReportsViewModelAssembler building account report options
     */
    public BillingReportController(BcBillingReportViewModelAssembler reports,
            BillingAccountReportsViewModelAssembler accountReportsViewModel) {
        this.reports = reports;
        this.accountReportsViewModel = accountReportsViewModel;
    }

    /** The choice of a report. {@code PersonaService} gives this address to programs, with {@code displaymode=billreport}. */
    @GetMapping("/billing/CA/BC/ViewBillingReportCenter")
    public String choose(HttpServletRequest request, Model model) {
        model.addAttribute("billingReportControlModel", reports.assembleControl(request));
        return "billing/CA/BC/billingReportCenter";
    }

    /** The chosen report: visits without a bill, claims that were sent, are open, or were billed for obstetrics or flu. */
    @GetMapping("/billing/CA/BC/ViewBillingReportControl")
    public String show(HttpServletRequest request, Model model) {
        BcBillingReportControlViewModel control = reports.assembleControl(request);
        model.addAttribute("billingReportControlModel", control);
        model.addAttribute("billingReportFragmentModel", reports.assembleFragment(request, control));
        return "billing/CA/BC/billingReportControl";
    }

    /** The form for the reports of the accounts, which are PDF or CSV files. */
    @GetMapping("/billing/CA/BC/ViewBillingAccountReports")
    public String accounts(Model model) {
        model.addAttribute("accountReportsPage", accountReportsViewModel.assemble());
        return "billing/CA/BC/billingAccountReports";
    }
}
