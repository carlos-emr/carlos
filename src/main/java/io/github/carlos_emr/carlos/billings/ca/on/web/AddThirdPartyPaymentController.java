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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnCorrectionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionService;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Thin Struts2 gate for the Ontario billing-correction <em>3rd-party
 * payment</em> workflow. Mapped at {@code billing/CA/ON/Add3rdPartyPayment}.
 *
 * <p>POST-only endpoint: records a single payment or refund against an
 * existing bill. Validates {@code billing_no}, {@code amtPaid},
 * {@code payMethod}, {@code payType} via
 * {@link BillingCorrectionService#addThirdPartyPayment(LoggedInInfo,
 * HttpServletRequest)}; throws {@link BillingValidationException} on any
 * rejection, which the package-level {@code <global-exception-mappings>}
 * routes to {@code billingValidationError.jsp}.</p>
 *
 * <p>Replaces the {@code method=add3rdPartyPayment} branch of the legacy
 * dispatch on {@link BillingCorrectionController}. Has its own URL so future
 * AJAX callers can post directly without the hidden-method-input legacy
 * convention.</p>
 *
 * <p>No page posts here yet. A caller must render a
 * {@link FormSubmissionGuard.Scope#BILLING_ON_THIRD_PARTY_PAYMENT} token, bound to the
 * invoice, into its form: each rendering then records its payment once, and a resend, a
 * double click or a reload of the result writes nothing more. A post without a token is
 * refused (HTTP 409), because a retried request would otherwise record the payment and raise
 * the invoice's paid total a second time (issue #7028).</p>
 *
 * @since 2026-04-25
 */
@PageController
public class AddThirdPartyPaymentController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final BillingOnCorrectionViewModelAssembler assembler;
    private final BillingCorrectionService service;
    private final transient PlatformTransactionManager transactionManager;

    public AddThirdPartyPaymentController(SecurityInfoManager securityInfoManager,
                              BillingOnCorrectionViewModelAssembler assembler,
                              BillingCorrectionService service,
                              PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.assembler = assembler;
        this.service = service;
        this.transactionManager = transactionManager;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/billing/CA/ON/Add3rdPartyPayment", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingONCorrection.jsp")
    @Outcome(name = "correctionSaved", view = "/WEB-INF/jsp/billing/CA/ON/billingCorrectionSaved.jsp")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        // POST-only — recording a payment is a state mutation.
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            try {
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            } catch (java.io.IOException ignore) {
                // Container is shutting down or response already committed.
            }
            return NONE;
        }

        String invoiceNo = request.getParameter("billing_no");
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER),
                FormSubmissionGuard.Scope.BILLING_ON_THIRD_PARTY_PAYMENT, invoiceNo,
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED -> {
                // First submission of this rendering: record the payment below.
            }
            case ALREADY_SAVED -> {
                // This rendering's payment is recorded: end on the same page, writing nothing.
                return CommittedBillingView.render(assembler, request, response, loggedInInfo, invoiceNo, SUCCESS);
            }
            case ABSENT -> {
                // No rendering to tie the payment to, so a retry could not be told apart.
                return FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.STALE);
            }
            default -> {
                return FormSubmissionGuard.refuse(request, response, attempt.verdict());
            }
        }

        // A rejected payment rolls back and frees the token for the corrected retry.
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            String result = new TransactionTemplate(transactionManager).execute(status -> {
                claim.storageStarted();
                return service.addThirdPartyPayment(loggedInInfo, request);
            });
            claim.saved(invoiceNo);
            return CommittedBillingView.render(assembler, request, response, loggedInInfo, invoiceNo, result);
        }
    }
}
