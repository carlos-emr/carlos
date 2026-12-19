/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import io.github.carlos_emr.carlos.appt.ApptStatusData;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BcBillingConstants;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BcClaimStatus;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Unbills BC claims: marks an invoice ({@code billing}) and its Teleplan lines
 * ({@code billingmaster}) deleted, refusing, with nothing changed, when any of them was already
 * sent to its payer or paid ({@link BcClaimStatus}, #6880), or when a line still carries a
 * payment received on it.
 *
 * <p>The decision is made from the statuses stored on the rows, read under a write lock that is
 * held until the change commits, never from a status the page posted. A Teleplan submission or a
 * remittance that reaches the same rows waits for the unbill, or the unbill waits for it and then
 * sees the status it wrote, so a claim cannot be sent to MSP, or paid, between the check and the
 * write. Invoices are locked before their lines, in invoice and then line order, as the Teleplan
 * writer and the correction pages lock them; an appointment's unbill locks the appointment before
 * either, as the Ontario unbill does.</p>
 *
 * <p>A private bill that is part paid keeps its bill-patient status until it is paid in full,
 * so the statuses alone would let it be deleted, and the payment report, which leaves out deleted
 * lines, would lose the money received on it. Its payments are therefore read too, with a locking
 * read after the lines are locked: a Receive Payment takes the same invoice and line locks before
 * it writes the payment, so the unbill either sees the payment or the payment finds the bill
 * deleted and records nothing ({@link BcPrivatePaymentService}).</p>
 *
 * <p>The locked rows are managed by this transaction, and their new status is written when it
 * commits. {@link BillingmasterDAO#update} must not be used here: it opens a transaction of its
 * own, which would wait for the lock this one holds.</p>
 *
 * @since 2026-12-19
 */
@Service
@Transactional
public class BcClaimUnbillService {

    /** What an unbill did. */
    public enum Outcome {
        /** Every invoice and line was marked deleted, and an appointment was reopened. */
        DELETED,
        /** Nothing changed: an invoice or a line was sent to its payer or paid. */
        REFUSED_SUBMITTED_OR_SETTLED,
        /**
         * Nothing changed: money received on a line that is not deleted is still recorded on it,
         * as on a part-paid private bill, and deleting the line would drop it from the payment
         * report. Adjustments do not count, and a payment that was refunded nets to nothing.
         */
        REFUSED_PAYMENT_RECORDED,
        /** Nothing changed: there is no such invoice, or the appointment has none. */
        NOT_FOUND
    }

    private final BillingDao billingDao;
    private final BillingmasterDAO billingmasterDao;
    private final OscarAppointmentDao appointmentDao;
    private final AppointmentArchiveDao appointmentArchiveDao;
    private final BillingHistoryDao billingHistoryDao;

    /**
     * Creates the unbill service from its DAOs.
     *
     * @param billingDao the BC invoice ({@code billing}) DAO
     * @param billingmasterDao the Teleplan line DAO; qualified because the XML context also
     *        declares one under another name
     * @param appointmentDao the appointment DAO, for the appointment's lock and its status
     * @param appointmentArchiveDao the appointment archive, written before the status changes
     * @param billingHistoryDao the payment history, read for the payments still on each line
     */
    public BcClaimUnbillService(BillingDao billingDao,
                                @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDao,
                                OscarAppointmentDao appointmentDao,
                                AppointmentArchiveDao appointmentArchiveDao,
                                BillingHistoryDao billingHistoryDao) {
        this.billingDao = billingDao;
        this.billingmasterDao = billingmasterDao;
        this.appointmentDao = appointmentDao;
        this.appointmentArchiveDao = appointmentArchiveDao;
        this.billingHistoryDao = billingHistoryDao;
    }

    /**
     * Unbills one invoice by number, as the BC billing reports' unbill link does. The
     * appointment the invoice was billed from, if any, keeps its status, as it did in OSCAR 19.
     *
     * @param billingNo the invoice number ({@code billing_no})
     * @return {@link Outcome#DELETED} when the invoice and its lines are now deleted,
     *         {@link Outcome#REFUSED_SUBMITTED_OR_SETTLED} when the invoice or a line was sent or
     *         paid, {@link Outcome#REFUSED_PAYMENT_RECORDED} when a line still carries a payment,
     *         {@link Outcome#NOT_FOUND} when there is neither an invoice nor a line with that
     *         number, or the number is not positive
     */
    public Outcome unbillInvoice(int billingNo) {
        if (billingNo <= 0) {
            // No invoice has such a number, and a line left with 0 for want of one is not a claim
            // this link can name: nothing is locked or changed.
            return Outcome.NOT_FOUND;
        }
        Billing invoice = billingDao.findForUpdate(billingNo);
        List<Billingmaster> lines = billingmasterDao.lockClaimLines(billingNo);
        if (invoice == null && lines.isEmpty()) {
            return Outcome.NOT_FOUND;
        }
        List<Billing> invoices = invoice == null ? List.of() : List.of(invoice);
        Outcome refused = refusal(invoices, lines);
        if (refused != null) {
            return refused;
        }
        markDeleted(invoices, lines);
        return Outcome.DELETED;
    }

    /**
     * Unbills every invoice of one appointment, as the schedule's and the day sheet's unbill
     * links do, and reopens the appointment for billing.
     *
     * <p>Every invoice of the appointment that is not deleted yet is checked with all its lines:
     * one that was sent or paid keeps them all. An invoice deleted before is left as it is, lines
     * and all, and never keeps the appointment's current bill: it is no longer the appointment's
     * bill, and a line of it that MSP went on to hold or pay, or that still carries a payment,
     * keeps that record, which marking it deleted again would drop. In OSCAR 19 a deleted invoice
     * never stopped the unbill either. The appointment is reopened from the status it has now,
     * read under its lock, even when every invoice was already deleted, as OSCAR 19 reopened it;
     * the status the page posted is used only when none is stored, as the Ontario unbill
     * does.</p>
     *
     * @param appointmentNo the appointment number
     * @param postedStatus the appointment status the page showed, or null
     * @param providerNo the provider making the change, recorded on the appointment
     * @return {@link Outcome#DELETED} when the invoices are deleted and the appointment, if it
     *         still exists, reopened; {@link Outcome#REFUSED_SUBMITTED_OR_SETTLED} when an invoice
     *         not deleted yet, or one of its lines, was sent or paid;
     *         {@link Outcome#REFUSED_PAYMENT_RECORDED} when one of those lines still carries a
     *         payment; {@link Outcome#NOT_FOUND} when the appointment has no invoice, or the
     *         number is not positive
     */
    public Outcome unbillAppointment(int appointmentNo, String postedStatus, String providerNo) {
        if (appointmentNo <= 0) {
            // A bill made without an appointment is stored with appointment number 0: read as an
            // appointment, 0 would lock, and could delete, every such bill of the clinic.
            return Outcome.NOT_FOUND;
        }
        // Locked first, before any invoice is read, as the Ontario unbill does. Null when the
        // appointment is gone; its invoices are still unbilled, as before.
        Appointment appointment = appointmentDao.findForUpdate(appointmentNo);

        // Every invoice is locked, deleted ones too, so that none can be reopened meanwhile.
        List<Billing> invoices = billingDao.findForUpdateByAppointmentNo(appointmentNo);
        if (invoices.isEmpty()) {
            return Outcome.NOT_FOUND;
        }
        List<Billing> live = new ArrayList<>();
        List<Billingmaster> lines = new ArrayList<>();
        for (Billing invoice : invoices) {
            if (!BcClaimStatus.isDeleted(invoice.getStatus())) {
                live.add(invoice);
                lines.addAll(billingmasterDao.lockClaimLines(invoice.getId()));
            }
        }
        Outcome refused = refusal(live, lines);
        if (refused != null) {
            return refused;
        }
        markDeleted(live, lines);

        if (appointment != null) {
            String stored = appointment.getStatus();
            String current = stored != null && !stored.isBlank() ? stored : postedStatus;
            // ApptStatusData reads the second character of a status it is given, so a blank one
            // goes in as null, which reopens with no status, as OSCAR 19 did with none posted.
            String reopened = new ApptStatusData().unbillStatus(
                    current == null || current.isBlank() ? null : current.trim());
            appointmentArchiveDao.archiveAppointment(appointment);
            appointment.setStatus(reopened);
            appointment.setLastUpdateUser(providerNo);
            appointmentDao.merge(appointment);
        }
        return Outcome.DELETED;
    }

    /**
     * Why these locked rows may not be deleted, or null when they may: a claim sent or paid is
     * refused first, then a line that still carries a payment.
     */
    private Outcome refusal(List<Billing> invoices, List<Billingmaster> lines) {
        if (anySubmittedOrSettled(invoices, lines)) {
            return Outcome.REFUSED_SUBMITTED_OR_SETTLED;
        }
        if (anyPaymentRecorded(lines)) {
            return Outcome.REFUSED_PAYMENT_RECORDED;
        }
        return null;
    }

    /**
     * Whether money received on a line that is not deleted yet is still recorded on it. A line
     * deleted before is left out: deleting it again changes nothing, and a line deleted with its
     * payments before this check existed must not keep the rest of its bill. A total that cannot
     * be read counts as a payment, since money may have been received.
     */
    private boolean anyPaymentRecorded(List<Billingmaster> lines) {
        List<Integer> live = new ArrayList<>();
        for (Billingmaster line : lines) {
            if (!BcClaimStatus.isDeleted(line.getBillingstatus())) {
                live.add(line.getBillingmasterNo());
            }
        }
        if (live.isEmpty()) {
            return false;
        }
        for (BillingHistoryDao.PaymentTotals totals : billingHistoryDao.lockPaymentTotalsByBillingMasterNos(live).values()) {
            // Payments without the internal adjustments, as the payment report and the Bill
            // Status PAID column count them; NaN, an amount that cannot be read, is not zero.
            if (!(totals.excludingAdjustments() == 0)) {
                return true;
            }
        }
        return false;
    }

    private static boolean anySubmittedOrSettled(List<Billing> invoices, List<Billingmaster> lines) {
        for (Billing invoice : invoices) {
            if (BcClaimStatus.isSubmittedOrSettled(invoice.getStatus())) {
                return true;
            }
        }
        for (Billingmaster line : lines) {
            if (BcClaimStatus.isSubmittedOrSettled(line.getBillingstatus())) {
                return true;
            }
        }
        return false;
    }

    /** Sets the deleted status on the locked, managed rows; the commit writes it. */
    private static void markDeleted(List<Billing> invoices, List<Billingmaster> lines) {
        for (Billing invoice : invoices) {
            invoice.setStatus(BcBillingConstants.DELETED);
        }
        for (Billingmaster line : lines) {
            line.setBillingstatus(BcBillingConstants.DELETED);
        }
    }
}
