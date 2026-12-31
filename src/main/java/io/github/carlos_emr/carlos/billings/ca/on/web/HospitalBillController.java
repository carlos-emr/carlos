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

import jakarta.servlet.http.HttpServletRequest;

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
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The hospital bill: the same services on several dates, with one claim for each date. The first page takes the bill, the
 * second shows what each date costs and saves the claims.
 *
 * @since 2026-12-31
 */
@Controller
public class HospitalBillController {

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
        return "billing/CA/ON/billingShortcutPg2";
    }

    /**
     * Saves a claim for each service date and closes the window. A page that was loaded before the confirmation had an address
     * of its own sends its {@code Next} here with {@code submit}, and each button with {@code button}: it must not save.
     */
    @PostMapping(value = "/billing/CA/ON/BillingShortcutPg2Save", params = {"!button", "!submit"})
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String save(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("shortcutPg2Model", bills.save(request, user.getLoggedInProviderNo()));
        model.addAttribute("hospitalBillSaved", true);
        return "billing/CA/ON/billingShortcutPg2";
    }

    /** Saves a claim for each service date and goes back to the first page, for the next bill of the patient. */
    @PostMapping("/billing/CA/ON/BillingShortcutPg2SaveAndBack")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String saveAndGoBack(HttpServletRequest request, LoggedInInfo user) {
        bills.save(request, user.getLoggedInProviderNo());
        return "redirect:" + nextBill(request.getParameter("demographic_no"), user);
    }

    /** The first page of a hospital bill without an appointment, as the link on the master record opens it. */
    private static LocalAddress nextBill(String patientNo, LoggedInInfo user) {
        CarlosProperties settings = CarlosProperties.getInstance();
        return LocalAddress.of("/billing/CA/ON/billingShortcutPg1View")
                .with("billRegion", "")
                .with("billForm", settings.getProperty("hospital_view", settings.getProperty("default_view")))
                .with("hotclick", "")
                .with("appointment_no", 0)
                .with("demographic_no", patientNo)
                .with("providerview", 1)
                .with("user_no", user.getLoggedInProviderNo())
                .with("apptProvider_no", "none")
                .with("appointment_date", LocalDate.now())
                .with("start_time", "0:00:00")
                .with("bNewForm", 1)
                .with("status", "t");
    }
}
