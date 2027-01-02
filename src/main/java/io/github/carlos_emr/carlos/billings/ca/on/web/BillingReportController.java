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

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnNewReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnPaymentViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportControlViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportFragmentViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportCenterViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportControlViewModel;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The billing reports of a provider: which appointments are not billed yet, which are, and which claims are not settled.
 * There are two of them. Doctors and administrators get the newer one; everybody else chooses a report in the report
 * centre. The forms send their choices with POST, links and calendars open the same pages with GET. The report of the
 * payments received stands on its own.
 */
@Controller
public class BillingReportController {

    private final SecurityInfoManager security;
    private final ReportProviderDao reportProviders;
    private final BillingOnNewReportViewModelAssembler newReports;
    private final BillingReportControlViewModelAssembler choices;
    private final BillingReportFragmentViewModelAssembler reports;
    private final BillingOnPaymentViewModelAssembler payments;

    public BillingReportController(SecurityInfoManager security, ReportProviderDao reportProviders,
                                   BillingOnNewReportViewModelAssembler newReports,
                                   BillingReportControlViewModelAssembler choices,
                                   BillingReportFragmentViewModelAssembler reports,
                                   BillingOnPaymentViewModelAssembler payments) {
        this.security = security;
        this.reportProviders = reportProviders;
        this.newReports = newReports;
        this.choices = choices;
        this.reports = reports;
        this.payments = payments;
    }

    /** The REST answer with the menu of a user names this address, so it stays as it is. */
    @GetOrPostMapping("/billing/CA/ON/ViewBillingReportCenter")
    @RequiresPrivilege("_report")
    public String showCenter(@RequestParam(name = "providerview", required = false) String provider,
                             @RequestParam(name = "xml_vdate", required = false) String start,
                             @RequestParam(name = "xml_appointment_date", required = false) String end,
                             LoggedInInfo user, Model model) {
        if (OscarRoleObjectPrivilege.hasExactActiveRole(security, user, "admin", "doctor")) {
            return "forward:/billing/CA/ON/ViewBillingONNewReport";
        }
        model.addAttribute("reportCenterModel", BillingReportCenterViewModel.builder()
                .providerRows(providers())
                .selectedProviderView(provider)
                .xmlVdate(start)
                .xmlAppointmentDate(end)
                .build());
        return "billing/CA/ON/billingReportCenter";
    }

    private List<BillingReportCenterViewModel.ProviderRow> providers() {
        return reportProviders.search_reportprovider("billingreport").stream()
                .map(row -> new BillingReportCenterViewModel.ProviderRow(row.providerNo(), row.firstName(), row.lastName()))
                .toList();
    }

    @GetOrPostMapping("/billing/CA/ON/ViewBillingReportControl")
    @RequiresPrivilege("_report")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        BillingReportControlViewModel chosen = choices.assemble(request, user);
        model.addAttribute("billingReportControlModel", chosen);
        model.addAttribute("billingReportFragmentModel", reports.assemble(request, user, chosen.getReportAction()));
        return "billing/CA/ON/billingReportControl";
    }

    @GetOrPostMapping("/billing/CA/ON/ViewBillingONNewReport")
    @RequiresPrivilege("_billing")
    public String showNewReport(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("model", newReports.assemble(request, user));
        return "billing/CA/ON/billingONNewReport";
    }

    /**
     * The payments of a period: from the Ministry, premiums, and from everybody else. The menu shows the link to those who
     * have one of these rights; without one of the first two they see only their own payments.
     */
    @GetMapping("/billing/CA/ON/BillingONPayment")
    @RequiresPrivilege({"_admin", "_admin.billing", "_admin.invoices"})
    public String showPayments(HttpServletRequest request, LoggedInInfo user, Model model) {
        boolean ownOnly = !security.hasPrivilege(user, "_admin", "r", null)
                && !security.hasPrivilege(user, "_admin.billing", "r", null);
        boolean teamOnly = security.hasPrivilege(user, "_team_billing_only", "r", null);
        try {
            model.addAttribute("paymentModel", payments.assemble(request, user, ownOnly, teamOnly));
        } catch (SecurityException noInvoices) {
            // A provider who may see only their own invoices and has no OHIP number.
            MiscUtils.getLogger().warn("Payments refused: {}", LogSafe.exceptionTrace(noInvoices));
            return "redirect:/noRights.html";
        }
        return "billing/CA/ON/billingONPayment";
    }
}
