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

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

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

    public record Row(String serviceCode, String dxCode, Integer demographicNo, String providerNo) { }

    /**
     * Why a row was refused: the patient record is gone, the row left the batch list, or billing it threw.
     * The action picks its message and row label from the kind.
     */
    public enum Kind { PATIENT_NOT_FOUND, REMOVED, NOT_BILLED }

    /**
     * One refused row: its place in the submission (counted from 0), the row, a message that names neither
     * patient nor fee code, and why it was refused.
     */
    public record RowFailure(int rowIndex, Row row, String message, Kind kind) {
        /** A patient-record failure, the only kind before row failures were told apart. */
        public RowFailure(int rowIndex, Row row, String message) {
            this(rowIndex, row, message, Kind.PATIENT_NOT_FOUND);
        }
    }

    public record SubmitResult(int submittedCount, List<RowFailure> failures) { }

    /**
     * A selected row was already billed on the submitted service date. Nothing in the batch is billed:
     * the exception rolls the transaction back. The message names the rows by their place in the
     * submission only, never by patient or fee code; {@link #rowNumbers()} gives the same places for
     * the page, so the user can untick those rows.
     */
    public static class AlreadyBilledException extends BillingValidationException {
        private static final long serialVersionUID = 1L;

        private final List<Integer> rowNumbers;
        private final int rowCount;

        public AlreadyBilledException(String message) {
            super(message);
            this.rowNumbers = List.of();
            this.rowCount = 0;
        }

        /**
         * @param rowNumbers the refused rows' places in the submission, counted from 1, in order
         * @param rowCount   how many rows the submission had
         */
        public AlreadyBilledException(List<Integer> rowNumbers, int rowCount) {
            super(describe(rowNumbers, rowCount));
            this.rowNumbers = List.copyOf(rowNumbers);
            this.rowCount = rowCount;
        }

        /** The refused rows' places in the submission, counted from 1; empty when not known. */
        public List<Integer> rowNumbers() {
            return rowNumbers;
        }

        /** How many rows the submission had; 0 when not known. */
        public int rowCount() {
            return rowCount;
        }

        private static String describe(List<Integer> rowNumbers, int rowCount) {
            StringBuilder rowList = new StringBuilder();
            for (Integer rowNumber : rowNumbers) {
                if (!rowList.isEmpty()) {
                    rowList.append(", ");
                }
                rowList.append(rowNumber);
            }
            return rowNumbers.size() == 1
                    ? "Batch billing row " + rowList + " of " + rowCount + " was already billed on this service date"
                    : "Batch billing rows " + rowList + " of " + rowCount + " were already billed on this service date";
        }
    }

    /**
     * Billing one row threw, so the whole batch is rolled back. The message names the row by its place in
     * the submission only, never by patient or fee code; {@link #failure()} lets the page mark and untick it.
     */
    public static class RowNotBilledException extends BillingValidationException {
        private static final long serialVersionUID = 1L;

        private final transient RowFailure failure;
        private final int rowCount;

        /**
         * @param failure  the row that could not be billed
         * @param rowCount how many rows the submission had
         * @param cause    what went wrong; kept for the log, never shown
         */
        public RowNotBilledException(RowFailure failure, int rowCount, Throwable cause) {
            super("Batch billing row " + (failure.rowIndex() + 1) + " of " + rowCount + " could not be billed", cause);
            this.failure = failure;
            this.rowCount = rowCount;
        }

        public RowFailure failure() {
            return failure;
        }

        public int rowCount() {
            return rowCount;
        }
    }

    private static final Comparator<Row> LOCK_ORDER = Comparator
            .comparing(Row::demographicNo, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(Row::serviceCode, Comparator.nullsFirst(Comparator.naturalOrder()));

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

    public SubmitResult submitAll(List<Row> rows, String clinicView, Date billingDate, String currentUser) {
        if (currentUser == null || currentUser.isBlank()) {
            throw new SecurityException("missing current user for batch billing submission");
        }
        if (billingDate == null) {
            // The same-date checks below could not refuse a repeat, and the bill would carry no service date.
            // BatchBill2Action always supplies one (today when the request has none).
            throw new BillingValidationException("missing service date for batch billing submission");
        }
        // The messages name a row by its place in the submission, not by patient and fee code: the action
        // logs them with their stack trace, and that pair joins a patient to a billed service in the log.
        Map<Row, BatchBilling> locked = new HashMap<>();
        // Rows that left the batch are found before any write, like a missing patient: the page names them.
        List<RowFailure> removed = lockSelectedRows(rows, locked);
        if (!removed.isEmpty()) {
            return new SubmitResult(0, removed);
        }
        List<RowFailure> failures = validateRows(rows);
        if (!failures.isEmpty()) {
            return new SubmitResult(0, failures);
        }
        LocalDate serviceDay = toLocalDate(billingDate);
        // Every refused row is found before anything is billed, so the refusal names all of them, not only
        // the first: the user unticks them and generates the batch once more. A batch entry selected twice is
        // billed by its first appearance, so a later appearance is refused with the rows billed before.
        List<Integer> alreadyBilled = new ArrayList<>();
        Set<BatchBilling> selected = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int index = 0; index < rows.size(); index++) {
            Row row = rows.get(index);
            if (!selected.add(locked.get(row)) || isAlreadyBilled(row, locked, serviceDay)) {
                alreadyBilled.add(index + 1);
            }
        }
        if (!alreadyBilled.isEmpty()) {
            throw new AlreadyBilledException(alreadyBilled, rows.size());
        }
        int submitted = 0;
        for (int index = 0; index < rows.size(); index++) {
            Row row = rows.get(index);
            BatchBilling batchBilling = locked.get(row);
            try {
                String total = headerCreationService.createBill(row.providerNo(), row.demographicNo(),
                        row.serviceCode(), row.dxCode(), clinicView, billingDate, currentUser);
                batchBilling.setBillingAmount(total);
                // A late entry for an earlier visit leaves the later date in place: the list shows the most recent
                // visit billed, and the same-day check keeps refusing a repeat of that visit.
                if (canAdvanceLastBilledDate(batchBilling.getLastBilledDate(), serviceDay)) {
                    batchBilling.setLastBilledDate(billingDate);
                }
                batchBillingDAO.merge(batchBilling);
            } catch (RuntimeException e) {
                // Rethrown, so the transaction still rolls back every row billed before this one; the
                // wrapper only names the row for the page.
                throw new RowNotBilledException(
                        new RowFailure(index, row, "could not be billed", Kind.NOT_BILLED), rows.size(), e);
            }
            submitted++;
        }
        return new SubmitResult(submitted, List.of());
    }

    /**
     * Locks every selected batch row, in patient-then-fee-code order, before anything else is read, filling
     * {@code locked}. A row selected twice in one submission is locked once and maps to the same entity, so its
     * second appearance is refused before anything is billed.
     *
     * @return one {@link Kind#REMOVED} failure per submitted row that is no longer in the batch, in
     *         submission order; empty when every row was locked
     */
    private List<RowFailure> lockSelectedRows(List<Row> rows, Map<Row, BatchBilling> locked) {
        List<Row> ordered = new ArrayList<>(rows);
        ordered.sort(LOCK_ORDER);
        Set<Row> missing = new java.util.HashSet<>();
        for (Row row : ordered) {
            if (locked.containsKey(row) || missing.contains(row)) {
                continue;
            }
            List<BatchBilling> batchBillingList = batchBillingDAO.findForUpdate(row.demographicNo(), row.serviceCode());
            if (batchBillingList.isEmpty()) {
                missing.add(row);
            } else {
                BatchBilling stored = batchBillingList.get(0);
                if (stored.getBillingProviderNo() != null && !stored.getBillingProviderNo().equals(row.providerNo())) {
                    throw new SecurityException("Batch provider changed");
                }
                locked.put(row, stored);
            }
        }
        List<RowFailure> removed = new ArrayList<>();
        for (int index = 0; index < rows.size(); index++) {
            if (missing.contains(rows.get(index))) {
                removed.add(new RowFailure(index, rows.get(index), "no longer in the batch", Kind.REMOVED));
            }
        }
        return removed;
    }

    /** Whether {@code row} was already billed on {@code serviceDay}: by its batch entry, or by a claim. */
    private boolean isAlreadyBilled(Row row, Map<Row, BatchBilling> locked, LocalDate serviceDay) {
        return isSameServiceDay(locked.get(row).getLastBilledDate(), serviceDay)
                || billingOnItemDao.hasActiveBillForServiceDate(row.demographicNo(), row.serviceCode(), serviceDay);
    }

    /**
     * Compares calendar days in the server's zone, the zone the action parsed the
     * service date in. {@code lastbilled_date} is a DATE column, so the stored value
     * carries no time, while a submit without a chosen date bills "now".
     */
    private static boolean isSameServiceDay(Date lastBilledDate, LocalDate serviceDay) {
        if (lastBilledDate == null) {
            return false;
        }
        return toLocalDate(lastBilledDate).equals(serviceDay);
    }

    private static boolean canAdvanceLastBilledDate(Date lastBilledDate, LocalDate serviceDay) {
        return lastBilledDate == null || !toLocalDate(lastBilledDate).isAfter(serviceDay);
    }

    private static LocalDate toLocalDate(Date date) {
        // java.sql.Date#toInstant throws, so go through the epoch milliseconds.
        return Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private List<RowFailure> validateRows(List<Row> rows) {
        List<RowFailure> failures = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            // Ask, do not catch: an exception thrown through the header service's proxy would leave the
            // shared transaction rollback-only. The message names no patient; the action shows row positions.
            if (!headerCreationService.isBillableDemographic(row.demographicNo())) {
                failures.add(new RowFailure(i, row, "patient record not found", Kind.PATIENT_NOT_FOUND));
            }
        }
        return failures;
    }
}
