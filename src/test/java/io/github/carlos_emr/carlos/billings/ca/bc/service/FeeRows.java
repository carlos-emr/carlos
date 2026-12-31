/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;

/** A fee schedule with FAKE amounts for tests of what a bill costs. */
public final class FeeRows {

    private FeeRows() {
    }

    /**
     * MSP pays 10.00 for 00100 in 2025, 12.00 since June 2026 and 14.00 from 2027. The clinic's private fee is older than
     * the latest one of MSP: 20.00 and, since March 2026, 25.00, each plus tax. 00101 has no private fee.
     */
    public static BillingServiceDao schedule() {
        return with(fee(1, "00100", "10.00", "2025-01-01"), fee(2, "00100", "12.00", "2026-06-01"),
                fee(3, "00100", "14.00", "2027-01-01"),
                taxed(fee(4, "A00100", "20.00", "2024-01-01")), taxed(fee(5, "A00100", "25.00", "2026-03-01")),
                fee(6, "00101", "15.00", "2020-01-01"));
    }

    /** Answers as the database does: the rows of exactly this code, the latest first. */
    public static BillingServiceDao with(BillingService... rows) {
        BillingServiceDao fees = mock(BillingServiceDao.class);
        when(fees.findByServiceCode(anyString())).thenAnswer(call -> Stream.of(rows)
                .filter(row -> row.getServiceCode().equals(call.getArgument(0)))
                .sorted(Comparator.comparing(BillingService::getBillingserviceDate,
                        Comparator.nullsFirst(Comparator.naturalOrder())).reversed()).toList());
        when(fees.findByServiceCodes(org.mockito.ArgumentMatchers.anyList())).thenAnswer(call -> {
            List<String> codes = call.getArgument(0);
            return Stream.of(rows).filter(row -> codes.contains(row.getServiceCode())).toList();
        });
        when(fees.findByServiceCodeOrDescription(anyString())).thenAnswer(call -> {
            String pattern = call.getArgument(0);
            return Stream.of(rows).filter(row -> row.getServiceCode().contains(pattern.replace("%", ""))).toList();
        });
        return fees;
    }

    /** @param from the first day of the fee, or null if the row has none */
    public static BillingService fee(int id, String code, String amount, String from) {
        BillingService fee = new BillingService();
        fee.setBillingserviceNo(id);
        fee.setRegion("BC");
        fee.setServiceCode(code);
        fee.setDescription("FAKE service " + code);
        fee.setValue(amount);
        fee.setPercentage("");
        fee.setGstFlag(false);
        fee.setBillingserviceDate(from == null ? null : Date.valueOf(from));
        return fee;
    }

    private static BillingService taxed(BillingService fee) {
        fee.setGstFlag(true);
        return fee;
    }
}
