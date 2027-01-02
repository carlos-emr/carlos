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
 * Original author: Dennis Warren, Company Colcamex Resources, Jun 4, 2012; revised Jun 6, 2012
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from QuickBillingBCController.java and QuickBillingBCSaveController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBillingManager.UnreadablePriceException;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingService.Added;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingService.Saved;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Quick billing: bills of one physician, place and day are put on a list, one patient at a time, and saved together.
 *
 * @since 2012-06-04
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class QuickBillingController {

    private static final String ADDRESS = "/quickBillingBC";
    private static final String VIEW = "billing/CA/BC/quickBillingBC";

    private final QuickBillingService bills;
    private final QuickBillingViewModelAssembler pages;

    public QuickBillingController(QuickBillingService bills, QuickBillingViewModelAssembler pages) {
        this.bills = bills;
        this.pages = pages;
    }

    /** @param saved how many bills were just saved */
    @GetMapping(value = ADDRESS, params = {"!data", "!remove"})
    public String show(@RequestParam(required = false) Integer saved, HttpServletRequest request, Model model) {
        model.addAttribute("page", pages.assemble(QuickBillingQueue.of(request.getSession()), saved, List.of(), null));
        return VIEW;
    }

    @PostMapping("/quickBillingBCAddBill")
    public String addBill(@Valid @ModelAttribute QuickBillForm line, LoggedInInfo user, PageMessages texts,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        QuickBillingQueue queue = QuickBillingQueue.of(request.getSession());
        String problem;
        try {
            Added added = bills.add(queue, line, user);
            if (added == Added.ON_THE_LIST) {
                return "redirect:" + ADDRESS;
            }
            problem = texts.text(added == Added.PATIENT_NOT_FOUND ? "billing.bc.quickBilling.msgPatientNotFound"
                    : "billing.bc.quickBilling.msgHeaderIncomplete");
        } catch (UnreadablePriceException noPrice) {
            problem = texts.text("oscar.billing.CA.BC.billingBC.error.codeWithoutPrice", noPrice.getServiceCode());
        }
        response.setStatus(HttpStatus.CONFLICT.value());
        model.addAttribute("page", pages.assemble(queue, null, List.of(problem), line));
        return VIEW;
    }

    @PostMapping("/quickBillingBCRemoveBill")
    public String removeBill(@RequestParam long bill, HttpServletRequest request) {
        QuickBillingQueue.of(request.getSession()).remove(bill);
        return "redirect:" + ADDRESS;
    }

    @PostMapping("/saveQuickBillingBC")
    public String save(PageMessages texts, HttpServletRequest request, HttpServletResponse response, Model model) {
        QuickBillingQueue queue = QuickBillingQueue.of(request.getSession());
        Saved result = bills.save(queue);
        if (result.unsaved().isEmpty()) {
            return "redirect:" + LocalAddress.of(ADDRESS).with("saved", result.count());
        }
        List<String> problems = new ArrayList<>(List.of(texts.text("billing.bc.quickBilling.msgSaveFailed"),
                texts.text("billing.bc.quickBilling.msgNotSaved", String.join("; ", result.unsaved()))));
        response.setStatus(HttpStatus.CONFLICT.value());
        model.addAttribute("page", pages.assemble(queue, null, problems, null));
        return VIEW;
    }
}
