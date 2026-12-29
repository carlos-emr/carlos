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
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;


import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BcClaimStatus;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcPrivatePaymentService;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;


import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Receives a payment, or a refund, that a patient makes on one line of a private BC bill (Receive
 * Payment, opened from the bill's receipt). The payment is added to the line's payment history,
 * and the line is settled as paid private when nothing is owed on it, in one commit made by
 * {@link BcPrivatePaymentService}, which refuses a bill that was deleted.
 */
@PageController
public class ReceivePaymentController
        extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    /** Request attribute under which receivePayment.jsp finds this action. */
    static final String FORM_ATTRIBUTE = "receivePaymentActionForm";

    private static final Pattern DIGITS = Pattern.compile("\\d{1,9}");
    private static final Pattern AMOUNT = Pattern.compile("\\d{1,4}(\\.\\d{1,2})?");
    /** Characters of a payment, a refund's minus sign included: 9999.99 is the largest payment, 999.99 the largest refund. */
    private static final int AMOUNT_WIDTH = 7;

    private static final String LINE_NOT_FOUND = "That billing line was not found.";
    private static final String BILL_DELETED = "That bill was deleted, so no payment can be received for it.";
    private static final String NOT_PRIVATE = "Payments are received here for private bills only.";

    private final BillingDao billingDao;
    private final BcPrivatePaymentService payments;
    private final PlatformTransactionManager transactionManager;

    /**
     * Creates the controller with its collaborators.
     *
     * @param payments records the payment under the bill's locks
     * @param transactionManager runs the transaction the payment commits in, which the once-only
     *        submission claim observes
     * @param securityInfoManager the right to record a payment
     * @param billingDao the bill that is paid
     */
    ReceivePaymentController(BcPrivatePaymentService payments, PlatformTransactionManager transactionManager,
            SecurityInfoManager securityInfoManager, @Qualifier("billingBCDaoImpl") BillingDao billingDao) {
        this.payments = payments;
        this.transactionManager = transactionManager;
        this.securityInfoManager = securityInfoManager;
        this.billingDao = billingDao;
    }

    /**
     * Records a private payment against one billing line. POST only: a GET or HEAD is refused
     * before anything is read or written. A malformed submission re-renders the form with the
     * payment methods rather than saving.
     */
    @RequestMapping(path = "/billing/CA/BC/receivePaymentAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/receivePayment.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        // HTTP method names are case-sensitive (RFC 9110), so only an exact POST may save.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        request.setAttribute(FORM_ATTRIBUTE, this);
        // paymentReceived is bindable from the request; a forged true would send an error
        // re-render into the confirmation branch, which formats the (possibly malformed) amount.
        this.setPaymentReceived(false);
        // Check the form before validation. A confirmed payment remains confirmed
        // even when the posted fields or the available payment methods have changed.
        String token = request.getParameter(FormSubmissionGuard.PARAMETER);
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(), token,
                FormSubmissionGuard.Scope.BILLING_BC_PAYMENT, getBillNo() + ":" + getBillingmasterNo(),
                FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        return switch (attempt.verdict()) {
            case ALREADY_SAVED -> confirm(attempt.result());
            case PROCEED -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    yield recordPayment(request, messages, claim, token);
                }
            }
            default -> FormSubmissionGuard.refuse(request, response, attempt.verdict());
        };
    }

    private String recordPayment(HttpServletRequest request, PageMessages messages,
            FormSubmissionGuard.Claim claim, String token) {
        double amount = 0;
        String problem = isWellFormed() ? null : "Enter an amount such as 25.00 and choose a payment method.";
        if (problem == null) {
            amount = Double.parseDouble(getAmountReceived());
            if ("true".equals(getIsRefund())) {
                amount = -amount;
            }
            problem = rejection(amount);
        }
        if (problem != null) {
            return showProblem(request, messages, token, problem);
        }

        // The payment history and the settled status commit together or not at all, and the claim
        // learns which, so a payment that wrote nothing leaves this rendering free for a retry.
        double received = amount;
        BcPrivatePaymentService.Outcome outcome = new TransactionTemplate(transactionManager).execute(status -> {
            claim.storageStarted();
            BcPrivatePaymentService.Outcome done = payments.receive(Integer.parseInt(getBillNo()),
                    Integer.parseInt(getBillingmasterNo()), received, getPaymentMethod());
            if (done != BcPrivatePaymentService.Outcome.RECORDED) {
                status.setRollbackOnly();
            }
            return done;
        });
        if (outcome == BcPrivatePaymentService.Outcome.BILL_DELETED) {
            // Unbilled after the checks above, while waiting for the bill's locks.
            return showProblem(request, messages, token, BILL_DELETED);
        }
        if (outcome == BcPrivatePaymentService.Outcome.NOT_PRIVATE) {
            // Made an MSP claim by an Adjust Bill save after the checks above.
            return showProblem(request, messages, token, NOT_PRIVATE);
        }
        if (outcome != BcPrivatePaymentService.Outcome.RECORDED) {
            return showProblem(request, messages, token, LINE_NOT_FOUND);
        }
        String receipt = received + ":" + getPaymentMethod();
        claim.saved(receipt);
        return confirm(receipt);
    }

    /** Shows the form again with the problem, for a submission that saved nothing. */
    private String showProblem(HttpServletRequest request, PageMessages messages, String token, String problem) {
        // The claim is closed with nothing saved, which releases this rendering for correction.
        request.setAttribute("formSubmissionToken", token);
        setPaymentMethodList(ViewReceivePaymentController.manualPaymentTypes());
        messages.addErrorText(problem);
        return SUCCESS;
    }

    private String confirm(String receipt) {
        // Only the server creates receipts, from a signed amount and numeric method.
        int separator = receipt.indexOf(':');
        setAmountReceived(receipt.substring(0, separator));
        setPaymentMethod(receipt.substring(separator + 1));
        setIsRefund(getAmountReceived().startsWith("-") ? "true" : "false");
        setPaymentReceived(true);
        return SUCCESS;
    }

    /**
     * Checks what the form shape cannot: that the amount is a real payment within this page's
     * limits, that the method is one the form offers, that the submitted invoice owns the
     * billing line and is a private bill (the history this writes is only read back for those),
     * and that the bill was not deleted. {@link BcPrivatePaymentService} checks the bill type and
     * the deletion again under the bill's locks.
     *
     * @return the message to show, or null when the payment may be recorded
     */
    private String rejection(double amount) {
        if (amount == 0 || String.valueOf(amount).length() > AMOUNT_WIDTH) {
            return "Enter a payment between 0.01 and 9999.99 (a refund up to 999.99).";
        }
        boolean offered = ViewReceivePaymentController.manualPaymentTypes().stream()
                .anyMatch(type -> type.getId().equals(getPaymentMethod()));
        if (!offered) {
            return "Choose one of the listed payment methods.";
        }
        List<Object[]> rows = billingDao.findByBillingMasterNo(Integer.valueOf(getBillingmasterNo()));
        if (rows.isEmpty()) {
            return LINE_NOT_FOUND;
        }
        Billingmaster line = (Billingmaster) rows.get(0)[0];
        Billing bill = (Billing) rows.get(0)[1];
        if (!String.valueOf(line.getBillingNo()).equals(getBillNo())) {
            return "That billing line does not belong to the invoice.";
        }
        if (!MSPReconcile.BILLTYPE_PRI.equals(bill.getBillingtype())) {
            return NOT_PRIVATE;
        }
        if (BcClaimStatus.isDeleted(line.getBillingstatus()) || BcClaimStatus.isDeleted(bill.getStatus())) {
            // A window opened before the bill was unbilled would otherwise mark the deleted line paid.
            return BILL_DELETED;
        }
        return null;
    }

    private boolean isWellFormed() {
        return matches(DIGITS, getBillingmasterNo())
                && matches(DIGITS, getBillNo())
                && matches(DIGITS, getPaymentMethod())
                && matches(AMOUNT, getAmountReceived());
    }

    private static boolean matches(Pattern pattern, String value) {
        return value != null && pattern.matcher(value).matches();
    }

    @FormField
    private String amountReceived;
    @FormField
    private String payment;
    @FormField
    private String paymentMethod;
    private List paymentMethodList;
    @FormField
    private String billingmasterNo;
    @FormField
    private String billNo;
    @FormField
    private boolean paymentReceived;
    @FormField
    private String isRefund;
    @FormField
    private String payeeProviderNo;

    public String getAmountReceived() {
        return amountReceived;
    }

    public void setAmountReceived(String amountReceived) {
        this.amountReceived = amountReceived;
    }

    public String getPayment() {
        return payment;
    }

    public void setPayment(String payment) {
        this.payment = payment;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public List getPaymentMethodList() {
        return paymentMethodList;
    }

    public void setPaymentMethodList(List paymentMethodList) {
        this.paymentMethodList = paymentMethodList;
    }

    public String getBillingmasterNo() {
        return billingmasterNo;
    }

    public void setBillingmasterNo(String billingmasterNo) {
        this.billingmasterNo = billingmasterNo;
    }

    public String getBillNo() {
        return billNo;
    }

    public void setBillNo(String billNo) {
        this.billNo = billNo;
    }

    public boolean isPaymentReceived() {
        return paymentReceived;
    }

    public void setPaymentReceived(boolean paymentReceived) {
        this.paymentReceived = paymentReceived;
    }

    public String getIsRefund() {
        return isRefund;
    }

    public void setIsRefund(String isRefund) {
        this.isRefund = isRefund;
    }

    public String getPayeeProviderNo() {
        return payeeProviderNo;
    }

    public void setPayeeProviderNo(String payeeProviderNo) {
        this.payeeProviderNo = payeeProviderNo;
    }
}
