/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;

/**
 * Changes and removes the rows of the INR report. A row is written back as a whole, so it is locked first and read then:
 * a batch that bills the row at the same time stamps the date of the bill into it.
 *
 * @since 2026-04-05
 */
@Service
public class InrBillingRecordService {

    private static final int CODE_LENGTH = 5;
    private static final int DIAGNOSIS_LENGTH = 3;

    private final BillingInrDao rows;
    private final BillingServiceDao fees;

    public InrBillingRecordService(BillingInrDao rows, BillingServiceDao fees) {
        this.rows = rows;
        this.fees = fees;
    }

    /**
     * What a row bills. Of the code and of the diagnosis only the first five and three characters count.
     *
     * @param hin the health card number and the birth date of the patient, as the bill will show them
     */
    public record Change(String hin, String dob, String serviceCode, String diagnosis) {

        /** Names no value: it carries the health number of a patient. */
        @Override
        public String toString() {
            return "Change";
        }
    }

    /** @return what is wrong, or an empty list if the row is changed. The amount is the fee of today. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<String> update(int rowNo, Change change) {
        List<String> problems = new ArrayList<>();
        String typedCode = StringUtils.trimToEmpty(change.serviceCode());
        BillingService fee = typedCode.isEmpty() ? null : feeOfToday(StringUtils.left(typedCode, CODE_LENGTH));
        if (typedCode.isEmpty()) {
            problems.add("Please input a service code.");
        } else if (fee == null) {
            problems.add("Service code not found in current fee schedule.");
        }
        String diagnosis = StringUtils.left(StringUtils.trimToEmpty(change.diagnosis()), DIAGNOSIS_LENGTH);
        if (!diagnosis.matches("\\d{3}")) {
            problems.add("Please input a diagnostic code.");
        }
        if (!problems.isEmpty()) {
            return problems;
        }
        return change(rowNo, row -> {
            row.setHin(StringUtils.trim(change.hin()));
            row.setDob(StringUtils.trim(change.dob()));
            row.setServiceCode(fee.getServiceCode());
            row.setServiceDesc(fee.getDescription());
            row.setBillingAmount(fee.getValue());
            row.setDiagnosticCode(diagnosis);
        });
    }

    /** @return what is wrong, or an empty list if the row is gone from the report. It stays in the database. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<String> delete(int rowNo) {
        return change(rowNo, row -> {
            row.setStatus("D");
            row.setCreateDateTime(new Date());
        });
    }

    private List<String> change(int rowNo, Consumer<BillingInr> change) {
        BillingInr row = rows.findForUpdate(rowNo);
        if (row == null) {
            return List.of("Billing INR record was not found.");
        }
        if ("D".equals(row.getStatus())) {
            return List.of("Billing INR record has already been deleted.");
        }
        change.accept(row);
        rows.merge(row);
        return List.of();
    }

    /** @return {@code null} if the code has no fee today */
    private BillingService feeOfToday(String code) {
        List<BillingService> found =
                fees.findGst(code, Date.from(LocalDate.now(ZoneId.systemDefault()).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        return found.isEmpty() || StringUtils.isEmpty(found.getLast().getValue()) ? null : found.getLast();
    }
}
