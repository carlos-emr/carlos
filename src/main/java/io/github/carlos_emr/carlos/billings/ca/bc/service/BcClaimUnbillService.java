/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import io.github.carlos_emr.carlos.appt.ApptStatusData;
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
 * sent to its payer or paid ({@link BcClaimStatus}, #6880).
 *
 * <p>The decision is made from the statuses stored on the rows, read under a write lock that is
 * held until the change commits, never from a status the page posted. A Teleplan submission or a
 * remittance that reaches the same rows waits for the unbill, or the unbill waits for it and then
 * sees the status it wrote, so a claim cannot be sent to MSP, or paid, between the check and the
 * write. Invoices are locked before their lines, in invoice and then line order, as the Teleplan
 * writer and the correction pages lock them; an appointment's unbill locks the appointment before
 * either, as the Ontario unbill does.</p>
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
        /** Nothing changed: there is no such invoice, or the appointment has none. */
        NOT_FOUND
    }

    private final BillingDao billingDao;
    private final BillingmasterDAO billingmasterDao;
    private final OscarAppointmentDao appointmentDao;
    private final AppointmentArchiveDao appointmentArchiveDao;

    /**
     * Creates the unbill service from its DAOs.
     *
     * @param billingDao the BC invoice ({@code billing}) DAO
     * @param billingmasterDao the Teleplan line DAO; qualified because the XML context also
     *        declares one under another name
     * @param appointmentDao the appointment DAO, for the appointment's lock and its status
     * @param appointmentArchiveDao the appointment archive, written before the status changes
     */
    public BcClaimUnbillService(BillingDao billingDao,
                                @Qualifier("billingmasterDAO") BillingmasterDAO billingmasterDao,
                                OscarAppointmentDao appointmentDao,
                                AppointmentArchiveDao appointmentArchiveDao) {
        this.billingDao = billingDao;
        this.billingmasterDao = billingmasterDao;
        this.appointmentDao = appointmentDao;
        this.appointmentArchiveDao = appointmentArchiveDao;
    }

    /**
     * Unbills one invoice by number, as the BC billing reports' unbill link does. The
     * appointment the invoice was billed from, if any, keeps its status, as it did in OSCAR 19.
     *
     * @param billingNo the invoice number ({@code billing_no})
     * @return {@link Outcome#DELETED} when the invoice and its lines are now deleted,
     *         {@link Outcome#REFUSED_SUBMITTED_OR_SETTLED} when the invoice or a line was sent or
     *         paid, {@link Outcome#NOT_FOUND} when there is neither an invoice nor a line with
     *         that number, or the number is not positive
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
        if (anySubmittedOrSettled(invoices, lines)) {
            return Outcome.REFUSED_SUBMITTED_OR_SETTLED;
        }
        markDeleted(invoices, lines);
        return Outcome.DELETED;
    }

    /**
     * Unbills every invoice of one appointment, as the schedule's and the day sheet's unbill
     * links do, and reopens the appointment for billing.
     *
     * <p>Every invoice of the appointment is checked, deleted ones included, with all their
     * lines: one invoice that was sent or paid keeps them all. The appointment is reopened from
     * the status it has now, read under its lock; the status the page posted is used only when
     * none is stored, as the Ontario unbill does.</p>
     *
     * @param appointmentNo the appointment number
     * @param postedStatus the appointment status the page showed, or null
     * @param providerNo the provider making the change, recorded on the appointment
     * @return {@link Outcome#DELETED} when the invoices are deleted and the appointment, if it
     *         still exists, reopened; {@link Outcome#REFUSED_SUBMITTED_OR_SETTLED} when any
     *         invoice or line was sent or paid; {@link Outcome#NOT_FOUND} when the appointment
     *         has no invoice, or the number is not positive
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

        List<Billing> invoices = billingDao.findForUpdateByAppointmentNo(appointmentNo);
        if (invoices.isEmpty()) {
            return Outcome.NOT_FOUND;
        }
        List<Billingmaster> lines = new ArrayList<>();
        for (Billing invoice : invoices) {
            lines.addAll(billingmasterDao.lockClaimLines(invoice.getId()));
        }
        if (anySubmittedOrSettled(invoices, lines)) {
            return Outcome.REFUSED_SUBMITTED_OR_SETTLED;
        }
        markDeleted(invoices, lines);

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
