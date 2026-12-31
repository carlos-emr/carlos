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

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.billing.CA.BillingPatientNameLoader;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipBillingHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnHistorySpecialistViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingPatientNumber;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The bills of a patient and what became of them.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresPrivilege("_billing")
public class BillingHistoryController {

    private final BillingOnHistoryViewModelAssembler history;
    private final BillingOnHistorySpecialistViewModelAssembler historyForSpecialist;
    private final BillingOnDisplayViewModelAssembler bill;
    private final BillingOhipBillingHistoryViewModelAssembler retiredBill;
    private final BillingPatientNameLoader patientNames;
    private final SecurityInfoManager rights;

    public BillingHistoryController(BillingOnHistoryViewModelAssembler history,
                                    BillingOnHistorySpecialistViewModelAssembler historyForSpecialist,
                                    BillingOnDisplayViewModelAssembler bill,
                                    BillingOhipBillingHistoryViewModelAssembler retiredBill,
                                    BillingPatientNameLoader patientNames, SecurityInfoManager rights) {
        this.history = history;
        this.historyForSpecialist = historyForSpecialist;
        this.bill = bill;
        this.retiredBill = retiredBill;
        this.patientNames = patientNames;
        this.rights = rights;
    }

    @GetMapping("/billing/CA/ON/ViewBillingONHistory")
    @RequiresSignIn("checks _billing for the patient")
    public String show(@RequestParam(name = "demographic_no", required = false) String number, LoggedInInfo user,
                       Model model) {
        String patient = BillingPatientNumber.of(number);
        PatientRecordAccess.requireCanonicalOrGeneral(rights, user, patient, "_billing", SecurityInfoManager.READ);
        model.addAttribute("historyModel", history.assemble(user, patient));
        auditRead(user, patient);
        return "billing/CA/ON/billingONHistory";
    }

    /** A link opens the list, and its form posts the choice of days and codes. */
    @GetOrPostMapping("/billing/CA/ON/ViewBillingONHistorySpec")
    public String showForSpecialist(@RequestParam(name = "demographic_no", required = false) String patient,
                                    @RequestParam(required = false) String day,
                                    @RequestParam(required = false) String serviceCode,
                                    HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("historySpecModel", historyForSpecialist.assemble(patient,
                patientNames.name(request), day, serviceCode));
        auditRead(user, patient);
        return "billing/CA/ON/billingONHistorySpec";
    }

    /** A link opens the bill, and its form posts the number of another one. */
    @GetOrPostMapping("/billing/CA/ON/ViewBillingONDisplay")
    public String showBill(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("displayModel", bill.assemble(request, user));
        return "billing/CA/ON/billingONDisplay";
    }

    /** A bill of the older billing table. OB stands for OHIP billing here, not for obstetrics. */
    @GetMapping("/billing/CA/ON/ViewBillingOB2")
    public String showRetiredBill(@RequestParam(name = "billing_no", required = false) String billingNo,
                                  HttpServletResponse response, Model model) throws IOException {
        if (billingNo == null || !billingNo.matches("\\d{1,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        model.addAttribute("ob2Model", retiredBill.assemble(billingNo));
        return "billing/CA/ON/billingOB2";
    }

    /**
     * The page lists every invoice of the patient with its dates, codes and amounts, so opening it is a read of the
     * patient's billing record: one row for the page, never one for each invoice. A request that names no patient
     * lists nothing and leaves no row.
     */
    private static void auditRead(LoggedInInfo user, String demographicNo) {
        String patient = BillingPatientNumber.of(demographicNo);
        if (patient != null) {
            LogAction.addLog(user, LogConst.READ, LogConst.CON_BILLING_HISTORY, patient, patient, null);
        }
    }
}
