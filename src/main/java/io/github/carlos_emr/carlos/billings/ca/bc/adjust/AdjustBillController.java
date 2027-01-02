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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingReProcessBillController.java.
 * Modifications by CARLOS Contributors, 2027: populate AdjustBillPageViewModel and BillStatusViewModel.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillNotSavedException.Reason;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * The invoice list of BC (Bill Status) and the page that adjusts one claim, with their saves. The menus and the reports
 * of Teleplan that a clinic has stored link to {@value #ADDRESS}: with {@code billingmaster_no} it opens the claim.
 *
 * @since 2003-03-14
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class AdjustBillController {

    /** The claims that were not saved, on Bill Status: the invoice and the key of the reason. */
    public static final String NOT_SAVED = "billsNotSaved";

    private static final String ADDRESS = "/billing/CA/BC/reprocessBill";
    private static final String BILL_STATUS = "billing/CA/BC/billStatus";
    private static final Pattern CLAIM_NUMBER = Pattern.compile("\\d{1,9}");

    private final AdjustBillLoader pages;
    private final AdjustBillService bills;
    private final BillStatusViewModelAssembler billStatusViews;

    /**
     * Constructs the controller with claim loader, adjustment service, and bill status assembler.
     *
     * @param pages           AdjustBillLoader claim view model loader
     * @param bills           AdjustBillService claim mutation service
     * @param billStatusViews BillStatusViewModelAssembler bill status view model builder
     */
    public AdjustBillController(AdjustBillLoader pages, AdjustBillService bills,
                                BillStatusViewModelAssembler billStatusViews) {
        this.pages = pages;
        this.bills = bills;
        this.billStatusViews = billStatusViews;
    }

    /**
     * A page from before the update still names its button in {@code submit} or {@code submitOperation}: it gets a refusal
     * instead of the page, so that nobody takes the page for a stored change.
     *
     * @param claim   String optional billing master number
     * @param close   boolean whether the window closes itself after a save that asked for it
     * @param user    LoggedInInfo current signed-in user
     * @param request HttpServletRequest current servlet request
     * @param model   Model view model attributes
     * @return String view name for Adjust Bill or Bill Status
     */
    @GetMapping(value = ADDRESS, params = {"!submit", "!submitOperation"})
    public String show(@RequestParam(name = "billingmaster_no", required = false) String claim,
                       @RequestParam(defaultValue = "false") boolean close, LoggedInInfo user,
                       HttpServletRequest request, Model model) {
        if (claim == null || !CLAIM_NUMBER.matcher(claim).matches()) {
            model.addAttribute("billStatus", billStatusViews.assemble(request, user));
            return BILL_STATUS;
        }
        Optional<AdjustBillViewModel> page = pages.open(Integer.parseInt(claim), user);
        if (page.isEmpty()) {
            model.addAttribute("billStatus", billStatusViews.assemble(request, user));
            return BILL_STATUS;
        }
        AdjustBillViewModel adjust = page.get();
        HttpSession session = request.getSession(false);
        Properties providerBean = session != null && session.getAttribute("providerBean") instanceof Properties props
                ? props : null;
        AdjustBillPageViewModel pageModel = pages.details(adjust, providerBean);
        model.addAttribute("adjust", adjust);
        model.addAttribute("adjustPage", pageModel);
        model.addAttribute("billTransactions", adjust.billTransactions());
        model.addAttribute("billTypeFragment", adjust.billTypeFragment());
        if (!pageModel.billTypeKey().isEmpty()) {
            model.addAttribute("billTypeKey", pageModel.billTypeKey());
        }
        model.addAttribute("close", close);
        return "billing/CA/BC/adjustBill";
    }

    @PostMapping("/billing/CA/BC/reprocessBillSave")
    public String save(@Valid @ModelAttribute AdjustBillForm form, BindingResult problems, LoggedInInfo user,
                       HttpServletRequest request, HttpServletResponse response) throws IOException {
        return adjust(form, BillOperation.SAVE, problems, user, request, response);
    }

    @PostMapping("/billing/CA/BC/reprocessBillResubmit")
    public String resubmit(@Valid @ModelAttribute AdjustBillForm form, BindingResult problems, LoggedInInfo user,
                           HttpServletRequest request, HttpServletResponse response) throws IOException {
        return adjust(form, BillOperation.RESUBMIT, problems, user, request, response);
    }

    @PostMapping("/billing/CA/BC/reprocessBillResubmitAndClose")
    public String resubmitAndClose(@Valid @ModelAttribute AdjustBillForm form, BindingResult problems, LoggedInInfo user,
                                   HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!isSaved(form, BillOperation.RESUBMIT, problems, user, request, response)) {
            return null;
        }
        return "redirect:" + LocalAddress.of(ADDRESS).with("billingmaster_no", form.claim()).with("close", "true");
    }

    @PostMapping("/billing/CA/BC/reprocessBillSettle")
    public String settle(@Valid @ModelAttribute AdjustBillForm form, BindingResult problems, LoggedInInfo user,
                         HttpServletRequest request, HttpServletResponse response) throws IOException {
        return adjust(form, BillOperation.SETTLE, problems, user, request, response);
    }

    @PostMapping("/billing/CA/BC/reprocessBillRevertToPaidWithExplanation")
    public String revert(@Valid @ModelAttribute AdjustBillForm form, BindingResult problems, LoggedInInfo user,
                         HttpServletRequest request, HttpServletResponse response) throws IOException {
        return adjust(form, BillOperation.REVERT_TO_PAID_WITH_EXPLANATION, problems, user, request, response);
    }

    @PostMapping("/billing/CA/BC/reprocessBillResubmitSelected")
    public String resubmitSelected(@Valid @ModelAttribute SelectedBillsForm form, BindingResult problems, LoggedInInfo user,
                                   Model model, HttpServletRequest request, HttpServletResponse response) throws IOException {
        return saveSelected(form, BillOperation.RESUBMIT, problems, user, model, request, response);
    }

    @PostMapping("/billing/CA/BC/reprocessBillSettleSelected")
    public String settleSelected(@Valid @ModelAttribute SelectedBillsForm form, BindingResult problems, LoggedInInfo user,
                                 Model model, HttpServletRequest request, HttpServletResponse response) throws IOException {
        return saveSelected(form, BillOperation.SETTLE, problems, user, model, request, response);
    }

    /** Opens the claim again after the save. */
    private String adjust(AdjustBillForm form, BillOperation operation, BindingResult problems, LoggedInInfo user,
                          HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!isSaved(form, operation, problems, user, request, response)) {
            return null;
        }
        return "redirect:" + LocalAddress.of(ADDRESS).with("billingmaster_no", form.claim());
    }

    /** @return false if the claim was refused; the answer is written then */
    private boolean isSaved(AdjustBillForm form, BillOperation operation, BindingResult problems, LoggedInInfo user,
                            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (problems.hasErrors()) {
            refuse(Reason.VALUES, request, response);
            return false;
        }
        try {
            bills.save(form, operation, user);
            return true;
        } catch (BillNotSavedException refused) {
            refuse(refused.reason(), request, response);
            return false;
        }
    }

    private String saveSelected(SelectedBillsForm form, BillOperation operation, BindingResult problems, LoggedInInfo user,
                                Model model, HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (problems.hasErrors()) {
            return refuse(Reason.VALUES, request, response);
        }
        try {
            bills.saveSelected(form, operation, user);
        } catch (BillNotSavedException refused) {
            if (refused.reason() == Reason.NO_SUCH_BILL) {
                return refuse(refused.reason(), request, response);
            }
            model.addAttribute(NOT_SAVED, Map.of(Integer.toString(refused.invoice()), refused.reason().text()));
            model.addAttribute("billStatus", billStatusViews.assemble(request, user));
            return BILL_STATUS;
        }
        return "redirect:" + ADDRESS;
    }

    /** The error page says why. What was typed is still there when the user goes back. */
    private static String refuse(Reason reason, HttpServletRequest request, HttpServletResponse response) throws IOException {
        RefusalNotice.send(request, response, reason.status().value(), reason.text(), reason.forTheLog());
        return null;
    }
}
