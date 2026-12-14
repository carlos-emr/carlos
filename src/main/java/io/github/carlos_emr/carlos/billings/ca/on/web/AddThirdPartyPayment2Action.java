/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnCorrectionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionService;
import io.github.carlos_emr.carlos.integration.patientportal.payment.PortalPaymentSettlementService;
import io.github.carlos_emr.carlos.utility.MiscUtils;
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
 * dispatch on {@link BillingCorrection2Action}. Has its own URL so future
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
public class AddThirdPartyPayment2Action extends ActionSupport {
    private final SecurityInfoManager securityInfoManager;
    private final BillingOnCorrectionViewModelAssembler assembler;
    private final BillingCorrectionService service;
    private final transient PlatformTransactionManager transactionManager;
    private final transient PortalPaymentSettlementService portalSettlement;

    public AddThirdPartyPayment2Action(SecurityInfoManager securityInfoManager,
                              BillingOnCorrectionViewModelAssembler assembler,
                              BillingCorrectionService service,
                              PlatformTransactionManager transactionManager,
                              PortalPaymentSettlementService portalSettlement) {
        this.securityInfoManager = securityInfoManager;
        this.assembler = assembler;
        this.service = service;
        this.transactionManager = transactionManager;
        this.portalSettlement = portalSettlement;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String execute() {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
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
                request.setAttribute("correctionModel", assembler.assemble(request, loggedInInfo));
                return SUCCESS;
            }
            case ABSENT -> {
                // No rendering to tie the payment to, so a retry could not be told apart.
                return FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.STALE);
            }
            default -> {
                return FormSubmissionGuard.refuse(request, response, attempt.verdict());
            }
        }

        // Build the view model up front so re-render results see a populated
        // correctionModel (mirrors UpdateBillingOnCorrection2Action).
        request.setAttribute("correctionModel", assembler.assemble(request, loggedInInfo));

        // A rejected payment rolls back and frees the token for the corrected retry.
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            String result = new TransactionTemplate(transactionManager).execute(status -> {
                claim.storageStarted();
                return service.addThirdPartyPayment(loggedInInfo, request);
            });
            claim.saved(invoiceNo);
            // After the commit, as the payments screen does: a payment that clears the balance closes
            // the invoice's portal payment requests and the portal is told. Never throws.
            settlePortalPaymentRequests(invoiceNo);
            return result;
        }
    }

    private void settlePortalPaymentRequests(String invoiceNo) {
        try {
            portalSettlement.afterPaymentSaved(Integer.parseInt(invoiceNo));
        } catch (RuntimeException failed) {
            MiscUtils.getLogger().warn("Portal payment requests were not settled after a payment; exceptionClass={}",
                    failed.getClass().getSimpleName());
        }
    }
}
