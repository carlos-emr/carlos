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
/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingView2Action.java and BillingUpdateBilling2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcBillViewLoader;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcReceiptService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Shows a stored bill in British Columbia and the receipt that the patient gets.
 *
 * <p>Each window shows the invoices that its own address names. A receipt shows all invoices of a private bill, which
 * is stored as one invoice for each service (#4673).</p>
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class BcReceiptController {

    private static final String RECEIPT = "/billing/CA/BC/billingViewReceipt";
    private static final String NUMBER = "billing_no";
    /** The model of both pages. */
    static final String BILL = "billView";

    private final BcBillViewLoader bills;
    private final BcReceiptService receipts;
    private final BcBillReceiptViewModelAssembler receiptViewModel;

    public BcReceiptController(BcBillViewLoader bills, BcReceiptService receipts,
                               BcBillReceiptViewModelAssembler receiptViewModel) {
        this.bills = bills;
        this.receipts = receipts;
        this.receiptViewModel = receiptViewModel;
    }

    /** The bill, as the reports open it. */
    @GetMapping(value = "/billing/CA/BC/billingView", params = "receipt!=yes")
    @RequiresPrivilege("_billing")
    public String show(@RequestParam(NUMBER) List<Integer> numbers, LoggedInInfo user, Model model) {
        model.addAttribute(BILL, bill(user, numbers));
        return "billing/CA/BC/billingView";
    }

    /** The receipt, which can be sent to somebody else than the patient. */
    @GetMapping(RECEIPT)
    @RequiresPrivilege("_billing")
    public String receipt(@RequestParam(NUMBER) List<Integer> numbers, LoggedInInfo user, Model model) {
        BcBillViewModel loaded = bill(user, numbers);
        model.addAttribute(BILL, loaded);
        model.addAttribute("receiptPage", receiptViewModel.assemble(loaded));
        return "billing/CA/BC/billReceipt";
    }

    private BcBillViewModel bill(LoggedInInfo user, List<Integer> numbers) {
        if (numbers.isEmpty() || numbers.contains(null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return bills.load(user, numbers).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** "Update Invoice" of the receipt, which shows it again, with the invoice first to which the note belongs. */
    @PostMapping("/billing/CA/BC/UpdateBilling")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String update(@ModelAttribute BcReceiptForm form, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response) throws IOException {
        if (!form.isComplete()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (form.hasPostalCodeThatIsTooLong()) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.postalCodeTooLong", "The recipient's postal code is too long to store.");
            return null;
        }
        switch (receipts.update(user, form.billingNo(), form.receiptBillingNo(), form.recipient(), form.messageNotes())) {
            case UNKNOWN_INVOICE -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            case SEVERAL_PATIENTS -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            default -> { /* updated: shown below */ }
        }
        Set<Integer> numbers = new LinkedHashSet<>();
        numbers.add(form.billingNo());
        numbers.addAll(form.receiptBillingNo());
        return "redirect:" + address(numbers);
    }

    /** @param numbers the invoices of the receipt, with the one first that says who was seen, when and by whom */
    static LocalAddress address(Iterable<Integer> numbers) {
        LocalAddress receipt = LocalAddress.of(RECEIPT);
        numbers.forEach(number -> receipt.with(NUMBER, number));
        return receipt;
    }
}
