/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import io.github.carlos_emr.carlos.billing.CA.BC.model.BcClaimStatus;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Records a payment or a refund on one line of a private BC bill (Receive Payment), and settles
 * the line when nothing is owed on it, or makes it owed again when a refund leaves money owing on
 * a line settled as paid, in one commit.
 *
 * <p>The invoice and then the line are locked first, in the order in which the unbill
 * ({@link BcClaimUnbillService}), the Adjust Bill save and the Teleplan writer lock them. A bill
 * found deleted under those locks gets no payment: a Receive Payment window left open while its
 * bill was unbilled, or a payment that raced the unbill, would otherwise mark the deleted line
 * paid and bring it back into the clinic's books. Nor does a bill that is no longer private: an
 * Adjust Bill save can make it an MSP claim after the window was opened, and a payment that
 * settled it would mark the claim settled, so Teleplan would never send it. Before, the payment
 * history and the settled status were two commits, and the settle wrote back a copy of the line
 * read before it.</p>
 *
 * <p>The locked line is managed by this transaction, and its new status is written when it
 * commits. {@link BillingmasterDAO#update} must not be used here: it opens a transaction of its
 * own, which would wait for the lock this one holds.</p>
 *
 * @since 2026-12-19
 */
@Service
@Transactional
public class BcPrivatePaymentService {

    /** What a payment did. */
    public enum Outcome {
        /** The payment is recorded, and the line is settled if nothing is owed on it now. */
        RECORDED,
        /** Nothing was written: the line or its invoice is deleted. */
        BILL_DELETED,
        /** Nothing was written: the invoice is not a private bill. */
        NOT_PRIVATE,
        /** Nothing was written: there is no such line. */
        NOT_FOUND,
        /** Nothing was written: the line is on another invoice. */
        LINE_OF_ANOTHER_BILL
    }

    private final BillingDao billingDao;
    private final BillingmasterDAO billingmasterDao;
    private final BillingPaymentTypeDao paymentTypes;

    /**
     * Creates the payment service from its DAOs.
     *
     * @param billingDao the BC invoice ({@code billing}) DAO
     * @param billingmasterDao the Teleplan line DAO; qualified because the XML context also
     *        declares one under another name
     * @param paymentTypes the ways to pay
     */
    public BcPrivatePaymentService(BillingDao billingDao,
                                   @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDao,
                                   BillingPaymentTypeDao paymentTypes) {
        this.billingDao = billingDao;
        this.billingmasterDao = billingmasterDao;
        this.paymentTypes = paymentTypes;
    }

    /** The ways to pay that a user can record. Only the import of a remittance writes the electronic one. */
    @Transactional(readOnly = true)
    public List<BillingPaymentType> paymentMethods() {
        return paymentTypes.findAll().stream().filter(type -> !"ELECTRONIC".equals(type.getPaymentType())).toList();
    }

    /**
     * Records a payment, or a refund as a negative amount, on one line of an invoice, and settles
     * the line as paid private when nothing is owed on it. A refund that leaves money owing on a
     * line settled as paid private (A) makes it owed again, as Bill Patient (P), the status a
     * private bill is saved with.
     *
     * <p>The amount and the payment type are written as given: the caller checks them first, as
     * Receive Payment does (a finite amount within its limits, and a payment type it offers).</p>
     *
     * @param invoiceNo the invoice ({@code billing_no}) that the line must belong to
     * @param lineNo the line ({@code billingmaster_no})
     * @param amount the amount received, already checked to be finite and within the caller's
     *        limits; negative for a refund
     * @param paymentType the id of a payment type the caller offers, already checked
     * @param beforeWriting runs in the transaction when the payment is about to be written, so that the caller can
     *        learn whether it was committed; it does not run when the payment is refused
     * @return {@link Outcome#RECORDED} when the payment is written; otherwise nothing was written
     */
    public Outcome receive(int invoiceNo, int lineNo, double amount, String paymentType, Runnable beforeWriting) {
        Billing invoice = billingDao.findForUpdate(invoiceNo);
        Billingmaster line = billingmasterDao.lockForRemittance(lineNo);
        if (line == null) {
            return Outcome.NOT_FOUND;
        }
        if (invoice == null || line.getBillingNo() != invoiceNo) {
            return Outcome.LINE_OF_ANOTHER_BILL;
        }
        if (!MSPReconcile.BILLTYPE_PRI.equals(invoice.getBillingtype())) {
            return Outcome.NOT_PRIVATE;
        }
        if (BcClaimStatus.isDeleted(invoice.getStatus()) || BcClaimStatus.isDeleted(line.getBillingstatus())) {
            return Outcome.BILL_DELETED;
        }
        beforeWriting.run();
        String number = String.valueOf(lineNo);
        new BillingHistoryDAO().createBillingHistoryArchive(number, amount, paymentType);
        // The settle reads the history written above, in this transaction, and sets the status on
        // the locked line, so that the commit writes both.
        AtomicBoolean settled = new AtomicBoolean();
        new MSPReconcile().settleIfBalanced(number, status -> {
            settled.set(true);
            line.setBillingstatus(status);
        });
        if (amount < 0 && !settled.get() && isPaidPrivate(line.getBillingstatus())) {
            // The settle only ever marks a line paid. Without this, a line refunded in full read
            // paid private with nothing paid on it, and so could no longer be unbilled.
            line.setBillingstatus(MSPReconcile.BILLPATIENT);
        }
        return Outcome.RECORDED;
    }

    private static boolean isPaidPrivate(String status) {
        return MSPReconcile.PAIDPRIVATE.equals(StringUtils.trim(status));
    }
}
