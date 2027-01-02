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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * The statements of account for the private bills that are not paid yet: the list, and the pages to print.
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege("_billing")
public class PrivateStatementController {

    /** The two pages share the name of the practitioner's number, which their script sends back. */
    private static final String PRACTITIONER = "providerId";

    private final PrivateStatementLoader statements;

    public PrivateStatementController(PrivateStatementLoader statements) {
        this.statements = statements;
    }

    /** @param practitioner the list shows the bills of this one; {@code %} or nothing stands for all */
    @GetMapping("/billing/CA/BC/privateBilling/Statements")
    public String list(@RequestParam(name = PRACTITIONER, required = false) String practitioner, LoggedInInfo user, Model model) {
        String chosen = BcPrivateBillingStatementRepository.providerFilter(practitioner);
        model.addAttribute("providers", statements.practitioners());
        model.addAttribute(PRACTITIONER, chosen);
        model.addAttribute("bills", statements.unpaid(user, chosen));
        return "billing/CA/BC/privateBilling/viewStatement";
    }

    /** @param selection the ticked statements, in the form that {@link BcPrivateBillingBillRef#parse} reads */
    @PostMapping("/billing/CA/BC/privateBilling/StatementPreview")
    public String preview(@RequestParam("billIds") String selection,
                          @RequestParam(name = PRACTITIONER, required = false) String practitioner,
                          @RequestParam(defaultValue = "false") boolean billToClinic, LoggedInInfo user, Model model) {
        List<BcPrivateBillingBillRef> chosen;
        try {
            chosen = BcPrivateBillingBillRef.parse(selection);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String ofPractitioner = BcPrivateBillingStatementRepository.providerFilter(practitioner);
        model.addAttribute("date", LocalDate.now(ZoneId.systemDefault()).toString());
        model.addAttribute("billToClinic", billToClinic);
        model.addAttribute(PRACTITIONER, ofPractitioner);
        model.addAttribute("billIds", BcPrivateBillingBillRef.format(chosen));
        model.addAttribute("patientBills", statements.printable(user, chosen, ofPractitioner, billToClinic));
        return "billing/CA/BC/privateBilling/printPreview";
    }

    /** The addresses of the former statements, which users have among their bookmarks (#6097), lead to the private bills. */
    @GetMapping({"/billing/CA/BC/privateBilling/ViewStatement", "/billing/CA/BC/privateBilling/PrintPreview"})
    public String privateBills(@RequestParam(name = PRACTITIONER, defaultValue = "") String practitioner) {
        LocalAddress bills = LocalAddress.of("/billing/CA/BC/reprocessBill").with("showPRIV", "show");
        if (!practitioner.isBlank() && !BcPrivateBillingStatementRepository.ALL_PROVIDERS.equals(practitioner)) {
            bills = bills.with("providerview", practitioner);
        }
        return "redirect:" + bills;
    }
}
