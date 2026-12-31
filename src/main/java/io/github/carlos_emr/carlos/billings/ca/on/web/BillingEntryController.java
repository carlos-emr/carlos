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

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingEditWithApptNoViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnFormViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnReviewViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingShortcutPg1ViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnReviewDiagPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * A new bill: the form, the bill of an appointment once more, the first page of a hospital bill, and the review
 * before a bill is saved.
 *
 * @since 2026-12-29
 */
@Controller
public class BillingEntryController {

    private final BillingOnFormViewModelAssembler form;
    private final BillingEditWithApptNoViewModelAssembler billOfAppointment;
    private final BillingShortcutPg1ViewModelAssembler hospitalBill;
    private final BillingOnReviewDiagPersister diagnoses;
    private final BillingOnReviewViewModelAssembler review;

    public BillingEntryController(BillingOnFormViewModelAssembler form,
                                  BillingEditWithApptNoViewModelAssembler billOfAppointment,
                                  BillingShortcutPg1ViewModelAssembler hospitalBill,
                                  BillingOnReviewDiagPersister diagnoses, BillingOnReviewViewModelAssembler review) {
        this.form = form;
        this.billOfAppointment = billOfAppointment;
        this.hospitalBill = hospitalBill;
        this.diagnoses = diagnoses;
        this.review = review;
    }

    /** A link opens the form; the review posts the bill back to it for a change, and what chooses the province forwards both. */
    @GetOrPostMapping("/billing/CA/ON/billingView")
    @RequiresPrivilege("_billing")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("formModel", form.assemble(request, user));
        return "billing/CA/ON/billingON";
    }

    @PostMapping("/billing/CA/ON/BillingEditWithApptNo")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String showForAppointment(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("editApptModel", billOfAppointment.assemble(request, user));
        return "billing/CA/ON/billingEditWithApptNo";
    }

    /** A link opens the page; its second page forwards back to it with POST. */
    @GetOrPostMapping("/billing/CA/ON/billingShortcutPg1View")
    @RequiresPrivilege("_billing")
    public String showHospitalBill(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("shortcutPg1Model", hospitalBill.assemble(request, user));
        return "billing/CA/ON/billingShortcutPg1";
    }

    /** Also adds the diagnosis of the bill to the patient's register if the form asks for it. */
    @PostMapping("/billing/CA/ON/ViewBillingONReview")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String review(HttpServletRequest request, LoggedInInfo user, Model model) {
        // First: a review must not appear as if all went well when the diagnosis could not be added.
        diagnoses.persistIfRequested(request, user.getLoggedInProviderNo());
        model.addAttribute("reviewModel", review.assemble(request, user));
        // Each rendering of the review saves one bill: BillingOnSaveController claims this token, so a repeated
        // save cannot write a second bill for the patient (#4225).
        model.addAttribute("formSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_SAVE, request.getParameter("demographic_no")));
        return "billing/CA/ON/billingONReview";
    }
}
