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

import java.sql.Timestamp;
import java.text.MessageFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.SortedSet;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InrBillingServiceDateValidator;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * Bills the chosen rows of the INR page, all or none (#7154 A8). What a bill consists of depends on where it goes and is
 * left to a {@link BillWriter}: {@link InrBillPersister} or {@link InrClaimPersister}.
 *
 * <p>One transaction locks the rows ({@link BillingInrDao#findForUpdate}), refuses the batch if the date is invalid, a
 * row or a chart is gone or a row was already billed on that date, stores for each row that it was billed on the date,
 * and writes the bills.</p>
 *
 * @since 2026-12-10
 */
@Service
public final class InrBatchBillingService {

    /** A locked billing row and the chart that still exists for it. */
    public record SelectedRow(BillingInr billing, Demographic demographic) {}

    /** Writes the bill of one row. Anything it throws rolls back the whole batch. */
    @FunctionalInterface
    public interface BillWriter {
        void bill(SelectedRow row, LocalDate serviceDate);
    }

    private final BillingInrDao billingInrDao;
    private final PlatformTransactionManager transactionManager;

    public InrBatchBillingService(BillingInrDao billingInrDao, PlatformTransactionManager transactionManager) {
        this.billingInrDao = billingInrDao;
        this.transactionManager = transactionManager;
    }

    /**
     * @param ids         the numbers of the chosen rows. They are locked in ascending order, so that two batches never
     *                    wait for each other.
     * @param serviceDate the date of the bills, as it was typed
     * @param language    the language of a refusal
     * @param claim       the submission of the page; it learns whether anything was written
     * @return why nothing was billed, or {@code null} if every row is billed
     */
    public String bill(SortedSet<Integer> ids, String serviceDate, Locale language, FormSubmissionGuard.Claim claim,
                       BillWriter writer) {
        TransactionTemplate batch = new TransactionTemplate(transactionManager);
        // A waiting batch must see the dates that the batch before it has recorded for the rows.
        batch.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return batch.execute(status -> {
            claim.storageStarted();
            String refusal = ids.isEmpty() ? null
                    : bill(ids, serviceDate, ResourceBundle.getBundle("oscarResources", language), writer);
            if (refusal != null) {
                // The rollback also frees the submission for a corrected one.
                status.setRollbackOnly();
            }
            return refusal;
        });
    }

    private String bill(SortedSet<Integer> ids, String serviceDate, ResourceBundle texts, BillWriter writer) {
        LocalDate serviceDay = InrBillingServiceDateValidator.parse(serviceDate);
        if (serviceDay == null) {
            return texts.getString("billing.inr.serviceDateMissing");
        }
        List<Integer> unavailable = new ArrayList<>();
        List<BillingInr> locked = lock(ids, unavailable);
        if (!unavailable.isEmpty()) {
            return rowsUnavailable(texts, unavailable);
        }
        long billed = locked.stream().filter(row -> isBilledOn(serviceDay, row)).count();
        if (billed > 0) {
            return MessageFormat.format(texts.getString("billing.inr.alreadyBilledRows"), String.valueOf(billed),
                    String.valueOf(ids.size()));
        }
        List<SelectedRow> rows = withCharts(locked, unavailable);
        if (!unavailable.isEmpty()) {
            return rowsUnavailable(texts, unavailable);
        }
        for (SelectedRow row : rows) {
            recordBilledDates(row.billing(), serviceDay);
            writer.bill(row, serviceDay);
            row.billing().setStatus("A");
            row.billing().setCreateDateTime(Timestamp.valueOf(serviceDay.atStartOfDay()));
            billingInrDao.merge(row.billing());
        }
        return null;
    }

    private List<BillingInr> lock(SortedSet<Integer> ids, List<Integer> unavailable) {
        List<BillingInr> locked = new ArrayList<>(ids.size());
        for (Integer id : ids) {
            BillingInr row = billingInrDao.findForUpdate(id);
            if (row == null || "D".equals(row.getStatus())) {
                unavailable.add(id);
            } else {
                locked.add(row);
            }
        }
        return locked;
    }

    private boolean isBilledOn(LocalDate serviceDay, BillingInr row) {
        return serviceDay.equals(InrBillingServiceDateValidator.lastBilledDay(row))
                || billingInrDao.hasBilledDate(row.getId(), serviceDay);
    }

    private List<SelectedRow> withCharts(List<BillingInr> locked, List<Integer> unavailable) {
        List<SelectedRow> rows = new ArrayList<>(locked.size());
        for (BillingInr row : locked) {
            List<Object[]> matches = billingInrDao.search_inrbilling_dt_billno(row.getId());
            if (matches.size() == 1 && matches.getFirst()[1] instanceof Demographic demographic) {
                rows.add(new SelectedRow(row, demographic));
            } else {
                unavailable.add(row.getId());
            }
        }
        return rows;
    }

    /**
     * Older installations can prove only the date still stamped on the row, so that date is stored before the new bill
     * overwrites the stamp.
     */
    private void recordBilledDates(BillingInr row, LocalDate serviceDay) {
        LocalDate previous = InrBillingServiceDateValidator.lastBilledDay(row);
        if (previous != null && !billingInrDao.hasBilledDate(row.getId(), previous)) {
            billingInrDao.recordBilledDate(row.getId(), previous);
        }
        billingInrDao.recordBilledDate(row.getId(), serviceDay);
    }

    private static String rowsUnavailable(ResourceBundle texts, List<Integer> ids) {
        return MessageFormat.format(texts.getString("billing.inr.rowsUnavailable"),
                String.join(", ", ids.stream().map(String::valueOf).toList()));
    }
}
