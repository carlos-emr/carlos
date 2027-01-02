/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnCorrectionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The correction of an Ontario bill: the page, and the two ways to save it. Whether the user may correct this bill, and
 * whether the bill is still the one that the page showed, is for {@link BillingCorrectionService} to check.
 *
 * @since 2026-04-25
 */
@Controller
public class BillingCorrectionController {

    private static final String PAGE = "billing/CA/ON/billingONCorrection";

    private final BillingOnCorrectionViewModelAssembler form;
    private final BillingCorrectionService bills;

    public BillingCorrectionController(BillingOnCorrectionViewModelAssembler form, BillingCorrectionService bills) {
        this.form = form;
        this.bills = bills;
    }

    /** The bill of {@code billing_no} or {@code claim_no}; without them the page only asks for a number. */
    @GetMapping("/billing/CA/ON/BillingONCorrection")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("correctionModel", form.assemble(request, user));
        return PAGE;
    }

    /**
     * Saves the correction and closes the window. Administration shows the page in a frame that nobody can close; its form
     * sends {@code adminSubmit}, and the page stays, says that the bill is saved and asks for the next number.
     */
    @PostMapping(value = "/billing/CA/ON/UpdateBillingONCorrection", params = "submit!=Save&Correct Another")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String save(@RequestParam(name = "xml_billing_no", defaultValue = "") String billNo,
                       @RequestParam(name = "adminSubmit", required = false) String administration,
                       HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        return save(billNo, administration == null, request, response, user, model);
    }

    /** Saves the correction and asks for the number of the next bill. */
    @PostMapping("/billing/CA/ON/UpdateBillingONCorrectionCorrectAnother")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String saveAndCorrectAnother(@RequestParam(name = "xml_billing_no", defaultValue = "") String billNo,
                                        HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                                        Model model) {
        return save(billNo, false, request, response, user, model);
    }

    private String save(String billNo, boolean closeWindow, HttpServletRequest request, HttpServletResponse response,
                        LoggedInInfo user, Model model) {
        if (billNo.isEmpty()) {
            return show(request, user, model);
        }
        try {
            bills.updateInvoice(user, request);
        } catch (BillingCorrectionRefusedException refused) {
            // Nothing of the correction is saved. Any other BillingValidationException gets the general page of the module.
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setHeader("Cache-Control", "no-store");
            model.addAttribute("correctionRefusalKey", refused.messageKey());
            model.addAttribute("correctionRefusalArgument", refused.argument());
            // The service has read the number before it could refuse, so this cannot fail.
            model.addAttribute("correctionBillingNo", Integer.valueOf(billNo));
            return "billing/CA/ON/billingCorrectionRefused";
        }
        return closeWindow ? "forward:/close.html"
                : CommittedBillingView.render(form, request, response, user, billNo, PAGE);
    }
}
