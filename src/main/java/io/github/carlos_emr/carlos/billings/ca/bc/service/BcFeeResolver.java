/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingDates;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;

/**
 * Which fee of the schedule a service of British Columbia is billed with. Every page and every bill that needs a price
 * asks here, so that a bill costs what the form has shown.
 *
 * <p>A code has a row for each fee that it had, has or will have. The day of the service decides: the fee that began
 * last on or before that day counts, or the earliest one if none had begun yet.</p>
 *
 * @since 2026-12-31
 */
public final class BcFeeResolver {

    /** The private code of a service is its code of MSP with this letter in front. */
    private static final String PRIVATE = "A";

    private final Function<String, List<BillingService>> lookup;

    public BcFeeResolver(BillingServiceDao fees) {
        this(fees::findByServiceCode);
    }

    private BcFeeResolver(Function<String, List<BillingService>> lookup) {
        this.lookup = lookup;
    }

    /** Load all fee histories for a form group in one query, including any private overrides. */
    public static BcFeeResolver forGroup(BillingServiceDao dao, Collection<String> codes, boolean privateBill) {
        List<String> requested = new ArrayList<>(codes);
        if (privateBill) {
            codes.forEach(code -> requested.add(PRIVATE + code));
        }
        Map<String, List<BillingService>> rows = dao.findByServiceCodes(requested).stream()
                .collect(Collectors.groupingBy(BillingService::getServiceCode));
        return new BcFeeResolver(code -> rows.getOrDefault(code, List.of()));
    }

    /** @return the fee of exactly this code for a service of that day, if the clinic has the code */
    public Optional<BillingService> feeOn(String code, LocalDate day) {
        return onDay(lookup.apply(code).stream()
                .filter(row -> BillingServiceDao.BC.equals(row.getRegion())).toList(), day);
    }

    /** @return the fee of the private code that belongs to this code, if the clinic has a private one */
    public Optional<BillingService> privateFeeOn(String code, LocalDate day) {
        return feeOn(PRIVATE + code, day);
    }

    /**
     * @param privateBill whether the patient pays: then the private fee counts whenever there is one, however old it is,
     *                    and the fee of the code itself only if there is none
     */
    public Optional<BillingService> feeOfBill(String code, boolean privateBill, LocalDate day) {
        Optional<BillingService> fee = privateBill ? privateFeeOn(code, day) : Optional.empty();
        return fee.or(() -> feeOn(code, day));
    }

    /** Chooses from the fees of one code. Of two fees that begin on the same day, the one that was added last counts. */
    static Optional<BillingService> onDay(Collection<BillingService> feesOfOneCode, LocalDate day) {
        Comparator<BillingService> byNumber = Comparator.comparing(BillingService::getId,
                Comparator.nullsFirst(Comparator.naturalOrder()));
        List<BillingService> begun = feesOfOneCode.stream().filter(fee -> !firstDay(fee).isAfter(day)).toList();
        return begun.isEmpty()
                ? feesOfOneCode.stream().min(Comparator.comparing(BcFeeResolver::firstDay).thenComparing(byNumber.reversed()))
                : begun.stream().max(Comparator.comparing(BcFeeResolver::firstDay).thenComparing(byNumber));
    }

    private static LocalDate firstDay(BillingService fee) {
        return fee.getBillingserviceDate() == null ? LocalDate.MIN : dayOf(fee.getBillingserviceDate());
    }

    /** @return the day of a service as a bill holds it, or today if it holds none that can be read */
    public static LocalDate dayOf(String typed) {
        return dayOf(BcBillingDates.dateOrNull(BcBillingDates.typedOrNull(typed)));
    }

    /** @return the day of a service, or today if there is none */
    public static LocalDate dayOf(Date date) {
        // Not Date.toInstant(): the date of a database column refuses it.
        Instant start = date == null ? Instant.now() : Instant.ofEpochMilli(date.getTime());
        return LocalDate.ofInstant(start, ZoneId.systemDefault());
    }
}
