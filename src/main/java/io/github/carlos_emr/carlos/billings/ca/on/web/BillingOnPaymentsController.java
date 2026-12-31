/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

import java.io.IOException;
import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnThirdPartyPaymentDetailsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnThirdPartyPaymentsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentDeletionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentDeletionService.DeletedPayment;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentDeletionService.PaymentNotFoundException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentSaveService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentDetailsViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The payments of a third-party invoice: the window that lists them and records a new one, and the window with one of
 * them.
 *
 * @since 2026-04-13
 */
@Controller
public class BillingOnPaymentsController {

    private final BillingOnThirdPartyPaymentsViewModelAssembler payments;
    private final BillingOnThirdPartyPaymentDetailsViewModelAssembler details;
    private final BillingPaymentSaveService recording;
    private final BillingPaymentDeletionService deletion;
    private final PlatformTransactionManager transactions;

    public BillingOnPaymentsController(BillingOnThirdPartyPaymentsViewModelAssembler payments,
                                       BillingOnThirdPartyPaymentDetailsViewModelAssembler details,
                                       BillingPaymentSaveService recording, BillingPaymentDeletionService deletion,
                                       PlatformTransactionManager transactions) {
        this.payments = payments;
        this.details = details;
        this.recording = recording;
        this.deletion = deletion;
        this.transactions = transactions;
    }

    @GetMapping(value = "/billing/CA/ON/billingON3rdPayments", params = "!method")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String list(@RequestParam int billingNo, HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        BillingOnThirdPartyPaymentsViewModel window = payments.assemble(billingNo).orElse(null);
        if (window == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        model.addAttribute("paymentsViewModel", window);
        model.addAttribute("formSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_PAYMENT, String.valueOf(billingNo)));
        return "billing/CA/ON/billingON3rdPayments";
    }

    @GetMapping("/billing/CA/ON/billingON3rdPaymentsView")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String view(@RequestParam int billPaymentId, HttpServletResponse response, Model model) throws IOException {
        BillingOnThirdPartyPaymentDetailsViewModel payment = details.assemble(billPaymentId).orElse(null);
        if (payment == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        model.addAttribute("payment", payment);
        return "billing/CA/ON/billingON3rdViewPayment";
    }

    /** Records a payment once for each time that the window was opened, and answers a repeat like the first save. */
    @PostMapping("/billing/CA/ON/billingON3rdPaymentsSave")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public void save(@ModelAttribute ThirdPartyPaymentForm form, LoggedInInfo user, Locale language,
                     HttpServletRequest request, HttpServletResponse response) throws IOException {
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                form.carlosFormSubmission(), FormSubmissionGuard.Scope.BILLING_ON_PAYMENT,
                String.valueOf(form.billingNo()), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        JsonResponseWriter.write(response, switch (attempt.verdict()) {
            case PROCEED, ABSENT -> store(form, user.getLoggedInProviderNo(), attempt.claim());
            case ALREADY_SAVED -> SaveAnswer.SAVED;
            default -> SaveAnswer.refused(LocaleUtils.getMessage(language,
                    FormSubmissionGuard.messageKey(attempt.verdict())));
        });
    }

    private SaveAnswer store(ThirdPartyPaymentForm form, String providerNo, FormSubmissionGuard.Claim claim) {
        try (claim) {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                if (claim != null) {
                    claim.storageStarted();
                }
                recording.save(form, providerNo);
            });
            if (claim != null) {
                claim.saved(String.valueOf(form.billingNo()));
            }
            return SaveAnswer.SAVED;
        } catch (BillingValidationException refused) {
            MiscUtils.getLogger().warn("A third-party payment was refused: {}", LogSafe.exceptionTrace(refused));
            return SaveAnswer.refused(refused.getMessage());
        }
    }

    @PostMapping("/billing/CA/ON/billingON3rdPaymentsDelete")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam("id") int paymentId, @RequestParam int billingNo, LoggedInInfo user,
                         PageMessages messages, HttpServletRequest request, HttpServletResponse response, Model model)
            throws IOException {
        try {
            audit(user, paymentId, deletion.deletePayment(paymentId));
        } catch (BillingValidationException refused) {
            messages.addErrorText(refused.getMessage());
            return list(billingNo, request, response, model);
        } catch (PaymentNotFoundException _) {
            MiscUtils.getLogger().warn("Payment {} is deleted already", paymentId);
        }
        return "redirect:" + LocalAddress.of("/billing/CA/ON/billingON3rdPayments").with("billingNo", billingNo);
    }

    private static void audit(LoggedInInfo user, int paymentId, DeletedPayment deleted) {
        Integer patient = deleted.demographicNo();
        LogAction.addLogSynchronous(user, LogConst.DELETE, LogConst.CON_BILLING, String.valueOf(deleted.billingNo()),
                patient == null || patient <= 0 ? null : patient.toString(), "paymentId=" + paymentId);
    }

    /** What the script of the window reads. {@code ret} is 0 when the payment is recorded. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SaveAnswer(int ret, String reason) {

        private static final SaveAnswer SAVED = new SaveAnswer(0, null);

        private static SaveAnswer refused(String reason) {
            return new SaveAnswer(1, reason);
        }
    }
}
