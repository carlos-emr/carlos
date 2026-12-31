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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Optional;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billing.CA.ON.util.InvoiceLetterheadResolver;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnCorrectionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnThirdPartyInvoiceViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * An invoice to somebody else than OHIP: the page to print with its letterhead, and a payment for it.
 *
 * @since 2026-12-29
 */
@Controller
public class ThirdPartyInvoiceController {

    private final BillingOnThirdPartyInvoiceViewModelAssembler invoice;
    private final BillingOnCorrectionViewModelAssembler correction;
    private final BillingCorrectionService bills;
    private final InvoiceLetterheadResolver letterhead;
    private final TransactionTemplate transaction;

    public ThirdPartyInvoiceController(BillingOnThirdPartyInvoiceViewModelAssembler invoice,
                                       BillingOnCorrectionViewModelAssembler correction,
                                       BillingCorrectionService bills, InvoiceLetterheadResolver letterhead,
                                       PlatformTransactionManager transactions) {
        this.invoice = invoice;
        this.correction = correction;
        this.bills = bills;
        this.letterhead = letterhead;
        this.transaction = new TransactionTemplate(transactions);
    }

    @GetMapping("/billing/CA/ON/ViewBillingON3rdInv")
    @RequiresPrivilege("_billing")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("invoiceModel", invoice.assemble(request, user));
        return "billing/CA/ON/billingON3rdInv";
    }

    /** The picture at the head of the invoice. A page that finds no letterhead shows the details of the clinic instead. */
    @GetMapping("/billing/ca/on/DisplayInvoiceLogo")
    @RequiresPrivilege("_billing")
    public void showLogo(HttpServletResponse response) throws IOException {
        Optional<File> logo = letterhead.servableLogo();
        if (logo.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String name = logo.get().getName();
        byte[] picture = Files.readAllBytes(logo.get().toPath());
        response.setContentType(InvoiceLetterheadResolver.imageContentType(name));
        response.setContentLength(picture.length);
        response.setHeader("Content-Disposition", "inline; filename=\"" + name.replaceAll("[^A-Za-z0-9._-]", "_") + "\"");
        response.getOutputStream().write(picture);
    }

    /**
     * Records a payment or a refund and shows the bill.
     *
     * <p>The form has to carry a token of {@link FormSubmissionGuard.Scope#BILLING_ON_THIRD_PARTY_PAYMENT} for its
     * invoice, so that each rendering records one payment. A post without a token is refused: sent twice, it would
     * raise the paid total of the invoice twice (#7028).</p>
     */
    @PostMapping("/billing/CA/ON/Add3rdPartyPayment")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String addPayment(@RequestParam(name = "billing_no", required = false) String invoiceNo,
                             HttpServletRequest request, HttpServletResponse response, LoggedInInfo user) {
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER),
                FormSubmissionGuard.Scope.BILLING_ON_THIRD_PARTY_PAYMENT, invoiceNo,
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED -> savePayment(attempt, invoiceNo, request, user);
            case ALREADY_SAVED -> {
                // The same page once more, with nothing written.
            }
            default -> {
                FormSubmissionGuard.refuse(request, response, attempt.verdict() == FormSubmissionGuard.Verdict.ABSENT
                        ? FormSubmissionGuard.Verdict.STALE : attempt.verdict());
                return "common/formSubmissionRefused";
            }
        }
        return CommittedBillingView.render(correction, request, response, user, invoiceNo,
                "billing/CA/ON/billingONCorrection");
    }

    /** A payment that the service refuses is rolled back, which frees the token for the corrected form. */
    private void savePayment(FormSubmissionGuard.Attempt attempt, String invoiceNo, HttpServletRequest request,
                             LoggedInInfo user) {
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            transaction.executeWithoutResult(status -> {
                claim.storageStarted();
                bills.addThirdPartyPayment(user, request);
            });
            claim.saved(invoiceNo);
        }
    }
}
