/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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

import java.util.OptionalInt;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingEditWithApptNoViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnFormViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnReviewViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingShortcutPg1ViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimSubmissionService.Payment;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnReviewDiagPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReviewedBillService;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingPatientNumber;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Verdict;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * A new bill: the form, the bill of an appointment once more, the first page of a hospital bill, the review of a bill,
 * and the four ways to save it.
 *
 * @since 2026-12-29
 */
@Controller
public class BillingEntryController {

    private static final String SAVE_RESULT = "billing/CA/ON/billingONSave";
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final BillingOnFormViewModelAssembler form;
    private final BillingEditWithApptNoViewModelAssembler billOfAppointment;
    private final BillingShortcutPg1ViewModelAssembler hospitalBill;
    private final BillingOnReviewDiagPersister diagnoses;
    private final BillingOnReviewViewModelAssembler review;
    private final ReviewedBillService bills;
    private final UserPropertyDAO preferences;

    public BillingEntryController(BillingOnFormViewModelAssembler form,
                                  BillingEditWithApptNoViewModelAssembler billOfAppointment,
                                  BillingShortcutPg1ViewModelAssembler hospitalBill,
                                  BillingOnReviewDiagPersister diagnoses, BillingOnReviewViewModelAssembler review,
                                  ReviewedBillService bills, UserPropertyDAO preferences) {
        this.form = form;
        this.billOfAppointment = billOfAppointment;
        this.hospitalBill = hospitalBill;
        this.diagnoses = diagnoses;
        this.review = review;
        this.bills = bills;
        this.preferences = preferences;
    }

    /** A link opens the form; the review posts the bill back to it for a change, and {@code /billing} forwards both. */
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
        // Each rendering of the review saves one bill, whichever of its buttons is pressed (#4225).
        model.addAttribute("formSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_SAVE, request.getParameter("demographic_no")));
        return "billing/CA/ON/billingONReview";
    }

    /** Closes the window, or goes on to the billing form that the user has chosen for the workload management. */
    @PostMapping(value = "/billing/CA/ON/BillingONSave", params = "!billingAction")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String save(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        return saveOnce(request, response, user, Payment.AS_ENTERED, model, () -> {
            String nextForm = workloadForm(user);
            if (StringUtils.isEmpty(nextForm) || nextForm.equals(request.getParameter("curBillForm"))) {
                return SAVE_RESULT;
            }
            String back = addressToReturnTo(request);
            if (!back.isEmpty()) {
                model.addAttribute("workloadUrlBack", LocalAddress.of(back).with("curBillForm", nextForm));
            }
            return "billing/CA/ON/billingONSaveWorkloadRedirect";
        });
    }

    @PostMapping("/billing/CA/ON/BillingONSaveAddAnother")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String saveAndAddAnother(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        return saveOnce(request, response, user, Payment.AS_ENTERED, model, () -> {
            model.addAttribute("addAnotherBill", true);
            model.addAttribute("safeUrlBack", addressToReturnTo(request));
            return SAVE_RESULT;
        });
    }

    @PostMapping("/billing/CA/ON/BillingONSavePrint")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String saveAndPrint(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        return saveOnce(request, response, user, Payment.AS_ENTERED, model, () -> "billing/CA/ON/billingONSavePrintInvoice");
    }

    /** Records that a third-party bill is paid in full. */
    @PostMapping("/billing/CA/ON/BillingONSettlePrint")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String settleAndPrint(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        return saveOnce(request, response, user, Payment.IN_FULL, model, () -> "billing/CA/ON/billingONSavePrintInvoice");
    }

    /**
     * Saves the bill, once for each time that the review was shown (#4225). A second click, or a reload of the result, gets
     * the result of the first save. A save that failed can be tried again from the same page.
     *
     * @param savedPage gives the page for a bill that is saved; its number is in the model by then
     */
    private String saveOnce(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Payment payment,
                            Model model, Supplier<String> savedPage) {
        String patientNo = request.getParameter("demographic_no");
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.BILLING_ON_SAVE, patientNo,
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED, ABSENT -> {
                // A request without a token is saved: nothing tells it from the first one of its page.
            }
            case ALREADY_SAVED -> {
                int savedNo = ConversionUtils.fromIntString(attempt.result());
                if (savedNo <= 0) {
                    return refuse(request, response, Verdict.UNCONFIRMED);
                }
                model.addAttribute("billingNo", savedNo);
                return savedPage.get();
            }
            default -> {
                return refuse(request, response, attempt.verdict());
            }
        }
        OptionalInt billNo;
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            billNo = bills.save(request, payment, user.getLoggedInProviderNo(), claim);
            if (billNo.isPresent() && claim != null) {
                claim.saved(String.valueOf(billNo.getAsInt()));
            }
        } catch (BillingValidationException refused) {
            LOGGER.error("Bill save rolled back: {}", LogSafe.exceptionTrace(refused));
            model.addAttribute("billingFailureReason", refused.getMessage());
            billNo = OptionalInt.empty();
        }
        if (billNo.isEmpty()) {
            model.addAttribute("billingFailed", true);
            return SAVE_RESULT;
        }
        model.addAttribute("billingNo", billNo.getAsInt());
        // The numbers of the bill and the patient only: health number, diagnosis and fees stay in the tables of the bills.
        LogAction.addLog(user, LogConst.ADD, LogConst.CON_BILLING, String.valueOf(billNo.getAsInt()),
                BillingPatientNumber.of(patientNo), null);
        return savedPage.get();
    }

    private static String refuse(HttpServletRequest request, HttpServletResponse response, Verdict verdict) {
        FormSubmissionGuard.refuse(request, response, verdict);
        return "common/formSubmissionRefused";
    }

    private String workloadForm(LoggedInInfo user) {
        UserProperty chosen = preferences.getProp(user.getLoggedInProviderNo(), UserProperty.WORKLOAD_MANAGEMENT);
        return chosen == null ? null : chosen.getValue();
    }

    /** The address of this server that the window goes back to, or an empty text if the request names none that is safe. */
    private static String addressToReturnTo(HttpServletRequest request) {
        String address = StringUtils.defaultString(request.getParameter("url_back"));
        if (address.isEmpty() || address.startsWith("/") && !address.startsWith("//") && !address.contains("..")
                && StringUtils.containsNone(address, "\\\r\n")) {
            return address;
        }
        LOGGER.warn("Rejected url_back parameter: {}", () -> LogSafe.sanitize(address)); // NOSONAR javasecurity:S5145 -- sanitized with LogSafe
        return "";
    }
}
