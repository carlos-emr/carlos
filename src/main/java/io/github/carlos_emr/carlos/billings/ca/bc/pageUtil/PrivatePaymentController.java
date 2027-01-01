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
 * Modifications by CARLOS Contributors, 2026: rewritten from ReceivePayment2Action.java and
 * ViewReceivePayment2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.text.NumberFormat;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcPrivatePaymentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * "Receive Payment", which the receipt of a private bill opens for one of its lines.
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
public class PrivatePaymentController {

    private static final String PAGE = "billing/CA/BC/receivePayment";

    private final BcPrivatePaymentService payments;

    public PrivatePaymentController(BcPrivatePaymentService payments) {
        this.payments = payments;
    }

    /** @param received the amount as money when it was stored, otherwise {@code null} */
    public record PaymentViewModel(String billNo, String billingmasterNo, String received) {
    }

    @GetMapping("/billing/CA/BC/viewReceivePaymentAction")
    @RequiresPrivilege("_billing")
    public String open(@RequestParam(required = false) String billNo, @RequestParam(required = false) String lineNo,
            HttpServletRequest request, Model model) {
        String token = FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.BILLING_BC_PAYMENT,
                billNo + ":" + lineNo);
        return show(new PaymentViewModel(billNo, lineNo, null), token, model);
    }

    /**
     * Records the payment once for each window that was opened. A form that is sent again shows what the first one stored,
     * whatever it holds now.
     */
    @PostMapping("/billing/CA/BC/receivePaymentAction")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String receive(@Valid @ModelAttribute PrivatePaymentForm form, BindingResult problems, PageMessages messages,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        String token = request.getParameter(FormSubmissionGuard.PARAMETER);
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(), token,
                FormSubmissionGuard.Scope.BILLING_BC_PAYMENT, form.billNo() + ":" + form.billingmasterNo(),
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        return switch (attempt.verdict()) {
            case ALREADY_SAVED -> confirm(form, attempt.result(), model);
            case PROCEED -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    String problem = problemOf(form, problems);
                    if (problem == null) problem = record(form, claim);
                    if (problem == null) yield confirm(form, String.valueOf(form.amount()), model);
                    messages.addErrorText(problem);
                    yield show(new PaymentViewModel(form.billNo(), form.billingmasterNo(), null), token, model);
                }
            }
            default -> {
                FormSubmissionGuard.refuse(request, response, attempt.verdict());
                yield "common/formSubmissionRefused";
            }
        };
    }

    private String problemOf(PrivatePaymentForm form, BindingResult problems) {
        if (problems.hasFieldErrors()) {
            return "Enter an amount such as 25.00 and choose a payment method.";
        }
        if (problems.hasGlobalErrors()) {
            return "Enter a payment between 0.01 and 9999.99 (a refund up to 999.99).";
        }
        if (payments.paymentMethods().stream().noneMatch(offered -> offered.getId().toString().equals(form.paymentMethod()))) {
            return "Choose one of the listed payment methods.";
        }
        return null;
    }

    /** @return why nothing was stored, or {@code null} for a stored payment */
    private String record(PrivatePaymentForm form, FormSubmissionGuard.Claim claim) {
        BcPrivatePaymentService.Outcome outcome = payments.receive(Integer.parseInt(form.billNo()),
                Integer.parseInt(form.billingmasterNo()), form.amount(), form.paymentMethod(), claim::storageStarted);
        return switch (outcome) {
            case RECORDED -> {
                claim.saved(String.valueOf(form.amount()));
                yield null;
            }
            case NOT_FOUND -> "That billing line was not found.";
            case LINE_OF_ANOTHER_BILL -> "That billing line does not belong to the invoice.";
            case NOT_PRIVATE -> "Payments are received here for private bills only.";
            case BILL_DELETED -> "That bill was deleted, so no payment can be received for it.";
        };
    }

    private String confirm(PrivatePaymentForm form, String amount, Model model) {
        String received = NumberFormat.getCurrencyInstance(Locale.CANADA).format(Double.parseDouble(amount));
        model.addAttribute("receivePaymentForm", new PaymentViewModel(form.billNo(), form.billingmasterNo(), received));
        return PAGE;
    }

    private String show(PaymentViewModel window, String token, Model model) {
        model.addAttribute("receivePaymentForm", window);
        model.addAttribute("formSubmissionToken", token);
        model.addAttribute("paymentMethodList", payments.paymentMethods());
        return PAGE;
    }
}
