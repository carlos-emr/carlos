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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BatchBillingRow;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;

/**
 * Transactional write side for expanding selected batch-billing rows into
 * concrete Ontario bills.
 *
 * <p>A batch-billing row is a standing entry that is billed again on each
 * visit, so a row with an earlier last-billed date is billed and its date
 * moved forward, as OSCAR 19's batch billing did. A row is refused, and the
 * whole batch rolls back, when it was already billed on this service date:
 * either its last-billed date is that day (a double click or a reloaded
 * submit), or the patient already has a bill, not deleted, carrying the row's
 * fee code on that day (a submit for an earlier date sent again after a later
 * one, from the browser's history or a second tab). A late entry for an
 * earlier visit is billed, and never moves the last-billed date backwards.</p>
 *
 * <p>Every selected batch row is locked ({@code SELECT ... FOR UPDATE}) before
 * this transaction reads anything else. Two submits naming the same row
 * therefore run one after the other, and the second one's first plain read,
 * which fixes what InnoDB's REPEATABLE READ snapshot shows it, comes after the
 * first one committed: the existing-bill check sees the bill the first one
 * wrote. Locks are taken in one order (patient, then fee code) so two batches
 * that share rows cannot deadlock on them.</p>
 *
 * @since 2026-05-01
 */
@Service
@Transactional
public class BatchBillingSubmissionService {

    /** Why nothing in a batch was billed. */
    public enum Reason {
        /** The service date is no date. No single row is to blame. */
        UNREADABLE_DATE,
        /** The patient record is gone. */
        PATIENT_NOT_FOUND,
        /** The entry left the batch list after the page was shown. */
        REMOVED,
        /** The patient has a bill for the fee code on the service date. */
        ALREADY_BILLED,
        /** Billing the row failed. */
        NOT_BILLED
    }

    /**
     * Nothing in the batch was billed, because of some of its rows. The message names them by their place only: it goes
     * into the log, where a patient does not belong beside a fee code.
     */
    public static final class BatchRefusedException extends BillingValidationException {
        private static final long serialVersionUID = 1L;

        private final Reason reason;
        private final List<Integer> rowNumbers;
        private final int rowCount;

        /**
         * @param rowNumbers the places of the rows in the batch, counted from 1, in order
         * @param rowCount   how many rows the batch had
         * @param cause      what went wrong, null when the rows were refused before anything was billed
         */
        public BatchRefusedException(Reason reason, List<Integer> rowNumbers, int rowCount, Throwable cause) {
            super("Batch billing refused, " + reason + ": rows " + rowNumbers + " of " + rowCount, cause);
            this.reason = reason;
            this.rowNumbers = List.copyOf(rowNumbers);
            this.rowCount = rowCount;
        }

        public Reason reason() {
            return reason;
        }

        public List<Integer> rowNumbers() {
            return rowNumbers;
        }

        public int rowCount() {
            return rowCount;
        }
    }

    private static final Comparator<BatchBillingRow> LOCK_ORDER = Comparator
            .comparingInt(BatchBillingRow::demographicNo)
            .thenComparing(BatchBillingRow::serviceCode);

    private final BillingOnHeaderCreationService headerCreationService;
    private final BatchBillingDAO batchBillingDAO;
    private final BillingONItemDao billingOnItemDao;

    public BatchBillingSubmissionService(BillingOnHeaderCreationService headerCreationService,
                                         BatchBillingDAO batchBillingDAO,
                                         BillingONItemDao billingOnItemDao) {
        this.headerCreationService = headerCreationService;
        this.batchBillingDAO = batchBillingDAO;
        this.billingOnItemDao = billingOnItemDao;
    }

    /**
     * Bills every row for one service date, or none.
     *
     * @throws BatchRefusedException when nothing was billed because of some of the rows
     */
    public void submitAll(List<BatchBillingRow> rows, String clinicView, Date billingDate, String currentUser) {
        if (currentUser == null || currentUser.isBlank()) {
            throw new SecurityException("missing current user for batch billing submission");
        }
        if (billingDate == null) {
            // The same-date checks below could not refuse a repeat, and the bill would carry no service date.
            throw new BillingValidationException("missing service date for batch billing submission");
        }
        Map<BatchBillingRow, BatchBilling> entries = lockEntries(rows);
        refuse(Reason.REMOVED, rows, row -> !entries.containsKey(row));
        refuse(Reason.PATIENT_NOT_FOUND, rows, row -> !headerCreationService.isBillableDemographic(row.demographicNo()));
        LocalDate serviceDay = toLocalDate(billingDate);
        // An entry selected twice is billed by its first appearance, so a later one repeats it.
        Set<BatchBilling> selected = Collections.newSetFromMap(new IdentityHashMap<>());
        refuse(Reason.ALREADY_BILLED, rows, row -> !selected.add(entries.get(row))
                || isAlreadyBilled(row, entries.get(row), serviceDay));
        for (int index = 0; index < rows.size(); index++) {
            BatchBillingRow row = rows.get(index);
            try {
                bill(row, entries.get(row), clinicView, billingDate, currentUser);
            } catch (RuntimeException e) {
                throw new BatchRefusedException(Reason.NOT_BILLED, List.of(index + 1), rows.size(), e);
            }
        }
    }

    /**
     * Locks the entry of every selected row, in patient-then-fee-code order, before anything else is read. An entry
     * selected twice is locked once. A row whose entry left the batch list has none in the result.
     */
    private Map<BatchBillingRow, BatchBilling> lockEntries(List<BatchBillingRow> rows) {
        Map<BatchBillingRow, BatchBilling> entries = new HashMap<>();
        for (BatchBillingRow row : rows.stream().distinct().sorted(LOCK_ORDER).toList()) {
            batchBillingDAO.findForUpdate(row.demographicNo(), row.serviceCode()).stream().findFirst()
                    .ifPresent(entry -> entries.put(row, entry));
        }
        return entries;
    }

    /** Refuses the batch for every row that the check finds, so the user can untick all of them at once. */
    private static void refuse(Reason reason, List<BatchBillingRow> rows, Predicate<BatchBillingRow> check) {
        List<Integer> refused = new ArrayList<>();
        for (int index = 0; index < rows.size(); index++) {
            if (check.test(rows.get(index))) {
                refused.add(index + 1);
            }
        }
        if (!refused.isEmpty()) {
            throw new BatchRefusedException(reason, refused, rows.size(), null);
        }
    }

    private void bill(BatchBillingRow row, BatchBilling entry, String clinicView, Date billingDate, String currentUser) {
        entry.setBillingAmount(headerCreationService.createBill(row.providerNo(), row.demographicNo(),
                row.serviceCode(), row.dxCode(), clinicView, billingDate, currentUser));
        // A late entry for an earlier visit leaves the later date in place: the list shows the most recent
        // visit billed, and the same-day check keeps refusing a repeat of that visit.
        if (canAdvanceLastBilledDate(entry.getLastBilledDate(), toLocalDate(billingDate))) {
            entry.setLastBilledDate(billingDate);
        }
        batchBillingDAO.merge(entry);
    }

    /** Whether the row was already billed on {@code serviceDay}: by its batch entry, or by a claim. */
    private boolean isAlreadyBilled(BatchBillingRow row, BatchBilling entry, LocalDate serviceDay) {
        return isSameServiceDay(entry.getLastBilledDate(), serviceDay)
                || billingOnItemDao.hasActiveBillForServiceDate(row.demographicNo(), row.serviceCode(), serviceDay);
    }

    private static boolean isSameServiceDay(Date lastBilledDate, LocalDate serviceDay) {
        return lastBilledDate != null && toLocalDate(lastBilledDate).equals(serviceDay);
    }

    private static boolean canAdvanceLastBilledDate(Date lastBilledDate, LocalDate serviceDay) {
        return lastBilledDate == null || !toLocalDate(lastBilledDate).isAfter(serviceDay);
    }

    /** The calendar day in the zone of the server, in which the service date was read and DATE columns are. */
    private static LocalDate toLocalDate(Date date) {
        // java.sql.Date#toInstant throws, so go through the epoch milliseconds.
        return Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
