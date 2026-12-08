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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

/**
 * Transactional write side for expanding selected batch-billing rows into
 * concrete Ontario bills.
 *
 * <p>A batch-billing row is a standing entry that is billed again on each
 * visit, so a row with an earlier last-billed date is billed and its date
 * moved forward, as OSCAR 19's batch billing did. Only a row already billed
 * on the same service date is refused: that is the repeat a reloaded or
 * double-clicked submit would produce, and the whole batch rolls back.</p>
 *
 * @since 2026-05-01
 */
@Service
@Transactional
public class BatchBillingSubmissionService {

    public record Row(String serviceCode, String dxCode, Integer demographicNo, String providerNo) { }
    public record RowFailure(int rowIndex, Row row, String message) { }
    public record SubmitResult(int submittedCount, List<RowFailure> failures) { }

    private final BillingOnHeaderCreationService headerCreationService;
    private final BatchBillingDAO batchBillingDAO;

    public BatchBillingSubmissionService(BillingOnHeaderCreationService headerCreationService,
                                         BatchBillingDAO batchBillingDAO) {
        this.headerCreationService = headerCreationService;
        this.batchBillingDAO = batchBillingDAO;
    }

    public SubmitResult submitAll(List<Row> rows, String clinicView, Date billingDate, String currentUser) {
        if (currentUser == null || currentUser.isBlank()) {
            throw new SecurityException("missing current user for batch billing submission");
        }
        if (billingDate == null) {
            // The same-date check below could not refuse a repeat, and the bill would carry no service date.
            // BatchBill2Action always supplies one (today when the request has none).
            throw new BillingValidationException("missing service date for batch billing submission");
        }
        List<RowFailure> failures = validateRows(rows);
        if (!failures.isEmpty()) {
            return new SubmitResult(0, failures);
        }
        int submitted = 0;
        for (int index = 0; index < rows.size(); index++) {
            Row row = rows.get(index);
            // The messages name the row by its place in the submission, not by patient and fee code: the action
            // logs them with their stack trace, and that pair joins a patient to a billed service in the log.
            List<BatchBilling> batchBillingList = batchBillingDAO.findForUpdate(row.demographicNo(), row.serviceCode());
            if (batchBillingList.isEmpty()) {
                throw new BillingValidationException(
                        "Batch billing row " + (index + 1) + " of " + rows.size() + " disappeared after validation");
            }
            BatchBilling batchBilling = batchBillingList.get(0);
            if (isSameServiceDay(batchBilling.getLastBilledDate(), billingDate)) {
                throw new BillingValidationException("Batch billing row " + (index + 1) + " of " + rows.size()
                        + " was already billed on this service date");
            }
            String total = headerCreationService.createBill(row.providerNo(), row.demographicNo(),
                    row.serviceCode(), row.dxCode(), clinicView, billingDate, currentUser);
            batchBilling.setBillingAmount(total);
            batchBilling.setLastBilledDate(billingDate);
            batchBillingDAO.merge(batchBilling);
            submitted++;
        }
        return new SubmitResult(submitted, List.of());
    }

    /**
     * Compares calendar days in the server's zone, the zone the action parsed the
     * service date in. {@code lastbilled_date} is a DATE column, so the stored value
     * carries no time, while a submit without a chosen date bills "now".
     */
    private static boolean isSameServiceDay(Date lastBilledDate, Date billingDate) {
        if (lastBilledDate == null) {
            return false;
        }
        return toLocalDate(lastBilledDate).equals(toLocalDate(billingDate));
    }

    private static LocalDate toLocalDate(Date date) {
        // java.sql.Date#toInstant throws, so go through the epoch milliseconds.
        return Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private List<RowFailure> validateRows(List<Row> rows) {
        List<RowFailure> failures = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            try {
                headerCreationService.validateBillableDemographic(row.demographicNo());
            } catch (BillingValidationException e) {
                failures.add(new RowFailure(i, row, e.getMessage()));
            }
        }
        return failures;
    }
}
