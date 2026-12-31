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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingShortcutPg1ViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingShortcutPg2Service;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The hospital bill: the same services on several dates, with one claim for each date. The first page takes the bill, the
 * second shows what each date costs and saves the claims.
 *
 * @since 2026-12-31
 */
@Controller
public class HospitalBillController {

    private static final String PATIENT_PARAMETER = "demographic_no";
    private static final String CONFIRMATION = "billing/CA/ON/billingShortcutPg2";

    private final BillingShortcutPg1ViewModelAssembler form;
    private final BillingShortcutPg2Service bills;

    public HospitalBillController(BillingShortcutPg1ViewModelAssembler form, BillingShortcutPg2Service bills) {
        this.form = form;
        this.bills = bills;
    }

    /** A link opens the page; the confirmation posts the bill back to it for a change. */
    @GetOrPostMapping("/billing/CA/ON/billingShortcutPg1View")
    @RequiresPrivilege("_billing")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("shortcutPg1Model", form.assemble(request, user));
        return "billing/CA/ON/billingShortcutPg1";
    }

    /** Shows what each service date costs, and why the bill cannot be saved if it cannot. */
    @PostMapping("/billing/CA/ON/billingShortcutPg2View")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String review(HttpServletRequest request, Model model) {
        model.addAttribute("shortcutPg2Model", bills.review(request));
        // Each rendering of the confirmation saves one bill, whichever of its buttons is pressed (#4225).
        model.addAttribute("formSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_HOSPITAL_SAVE, request.getParameter(PATIENT_PARAMETER)));
        return CONFIRMATION;
    }

    /**
     * Saves a claim for each service date and closes the window. A page that was loaded before the confirmation had an address
     * of its own sends its {@code Next} here with {@code submit}, and each button with {@code button}: it must not save.
     */
    @PostMapping(value = "/billing/CA/ON/BillingShortcutPg2Save", params = {"!button", "!submit"})
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String save(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        return saveOnce(request, response, user, () -> {
            model.addAttribute("shortcutPg2Model", bills.review(request));
            model.addAttribute("hospitalBillSaved", true);
            return CONFIRMATION;
        });
    }

    /** Saves a claim for each service date and goes back to the first page, for the next bill of the patient. */
    @PostMapping("/billing/CA/ON/BillingShortcutPg2SaveAndBack")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String saveAndGoBack(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user) {
        return saveOnce(request, response, user, () -> "redirect:" + nextBill(request.getParameter(PATIENT_PARAMETER), user));
    }

    /**
     * Saves the claims, once for each time that the confirmation was shown (#4225). A second click gets the answer of the
     * first one. A save that failed can be tried again from the same page.
     */
    private String saveOnce(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                            Supplier<String> savedPage) {
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.BILLING_ON_HOSPITAL_SAVE,
                request.getParameter(PATIENT_PARAMETER), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            // A request without a token is saved: nothing tells it from the first one of its page.
            case PROCEED, ABSENT -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    bills.save(request, user.getLoggedInProviderNo(), claim);
                    if (claim != null) {
                        claim.saved("");
                    }
                }
            }
            case ALREADY_SAVED -> {
                // The same answer once more, with nothing written.
            }
            default -> {
                FormSubmissionGuard.refuse(request, response, attempt.verdict());
                return "common/formSubmissionRefused";
            }
        }
        return savedPage.get();
    }

    /** The first page of a hospital bill without an appointment, as the link on the master record opens it. */
    private static LocalAddress nextBill(String patientNo, LoggedInInfo user) {
        CarlosProperties settings = CarlosProperties.getInstance();
        return LocalAddress.of("/billing/CA/ON/billingShortcutPg1View")
                .with("billRegion", "")
                .with("billForm", settings.getProperty("hospital_view", settings.getProperty("default_view")))
                .with("hotclick", "")
                .with("appointment_no", 0)
                .with(PATIENT_PARAMETER, patientNo)
                .with("providerview", 1)
                .with("user_no", user.getLoggedInProviderNo())
                .with("apptProvider_no", "none")
                .with("appointment_date", LocalDate.now(ZoneId.systemDefault()))
                .with("start_time", "0:00:00")
                .with("bNewForm", 1)
                .with("status", "t");
    }
}
