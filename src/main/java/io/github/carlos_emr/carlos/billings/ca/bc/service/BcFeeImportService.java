/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingCodeData;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;

/** Import selected MSP prices without changing the fee history of earlier services. */
@Service
public class BcFeeImportService {
    private final BillingServiceDao fees;

    public BcFeeImportService(BillingServiceDao fees) {
        this.fees = fees;
    }

    /** The Teleplan selection holds a five-character code, an eight-character price and a description. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void importFees(String[] selected) {
        fees.lockForDatedFeeWrite();
        Date now = new Date();
        LocalDate today = BcFeeResolver.dayOf(now);
        for (String row : selected) {
            if (row == null || row.length() < 13) {
                throw new IllegalArgumentException("Incomplete MSP fee");
            }
            String code = row.substring(0, 5).trim();
            String price = row.substring(5, 13).trim();
            if (code.isEmpty() || !BillingCodeData.isPrice(price)) {
                throw new IllegalArgumentException("Invalid MSP fee");
            }
            // Read directly under the write lock, bypassing cached service lists.
            BillingService current = BcFeeResolver.forGroup(fees, List.of(code), false).feeOn(code, today).orElse(null);
            if (current == null) {
                fees.persist(BillingCodeData.newCode(code, row.substring(13).trim(), price, now));
            } else if (current.getBillingserviceDate() != null && today.equals(BcFeeResolver.dayOf(current.getBillingserviceDate()))) {
                current.setValue(price);
                fees.merge(current);
            } else {
                fees.persist(current.nextFee(price, now));
            }
        }
    }
}
