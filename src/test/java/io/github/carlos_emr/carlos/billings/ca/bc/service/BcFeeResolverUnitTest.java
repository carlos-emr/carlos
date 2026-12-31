/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static io.github.carlos_emr.carlos.billings.ca.bc.service.FeeRows.fee;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.model.BillingService;

@DisplayName("The fee of a service in British Columbia")
@Tag("unit")
@Tag("billing")
class BcFeeResolverUnitTest {

    private final BcFeeResolver fees = new BcFeeResolver(FeeRows.schedule());

    @ParameterizedTest(name = "{0} on {1}: {2}")
    @CsvSource({"00100,2024-12-31,10.00", "00100,2025-01-01,10.00", "00100,2026-05-31,10.00", "00100,2026-06-01,12.00",
            "00100,2026-12-31,12.00", "00100,2027-01-01,14.00", "00101,2026-06-01,15.00"})
    void shouldTakeTheFeeThatHadBegunLast_onTheDayOfTheService(String code, LocalDate day, String amount) {
        assertThat(fees.feeOn(code, day)).map(BillingService::getValue).contains(amount);
        assertThat(fees.feeOfBill(code, false, day)).map(BillingService::getValue).contains(amount);
    }

    @ParameterizedTest(name = "{0} on {1}: {2}")
    @CsvSource({"00100,2023-01-01,20.00", "00100,2026-02-28,20.00", "00100,2026-03-01,25.00", "00100,2026-12-31,25.00",
            "00100,2027-06-01,25.00", "00101,2026-06-01,15.00"})
    void shouldTakeThePrivateFee_wheneverThereIsOne(String code, LocalDate day, String amount) {
        assertThat(fees.feeOfBill(code, true, day)).map(BillingService::getValue).contains(amount);
    }

    @Test
    void shouldIgnoreAnotherProvince_whenItHasTheSameCode() {
        var other = fee(1, "00100", "95.00", "2026-06-01");
        other.setRegion("ON");
        var local = fee(2, "00100", "10.00", "2025-01-01");
        var schedule = new BcFeeResolver(FeeRows.with(other, local));
        assertThat(schedule.feeOn("00100", LocalDate.of(2026, 6, 1))).contains(local);
    }

    @Test
    void shouldFindNoFee_forACodeThatOnlyBeginsLikeIt() {
        LocalDate day = LocalDate.of(2026, 12, 1);

        assertThat(fees.feeOn("0010", day)).isEmpty();
        assertThat(fees.feeOfBill("0010", true, day)).isEmpty();
        assertThat(fees.privateFeeOn("00101", day)).isEmpty();
    }

    @Test
    void shouldTakeTheOneThatWasAddedLast_whenTwoFeesBeginOnOneDay() {
        List<BillingService> rows = List.of(fee(7, "FAKE1", "1.00", "2026-01-01"), fee(9, "FAKE1", "3.00", "2026-01-01"),
                fee(8, "FAKE1", "2.00", "2026-01-01"));

        assertThat(BcFeeResolver.onDay(rows, LocalDate.of(2026, 1, 1))).map(BillingService::getValue).contains("3.00");
        assertThat(BcFeeResolver.onDay(rows, LocalDate.of(2025, 1, 1))).map(BillingService::getValue).contains("3.00");
    }

    @Test
    void shouldTakeAFeeWithoutADay_asTheOldest() {
        List<BillingService> rows = List.of(fee(1, "FAKE1", "1.00", null), fee(2, "FAKE1", "2.00", "2026-01-01"));

        assertThat(BcFeeResolver.onDay(rows, LocalDate.of(2025, 12, 31))).map(BillingService::getValue).contains("1.00");
        assertThat(BcFeeResolver.onDay(rows, LocalDate.of(2026, 1, 1))).map(BillingService::getValue).contains("2.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-06-01", "20260601", "2026/06/01"})
    void shouldReadTheDay_asABillHoldsIt(String typed) {
        assertThat(BcFeeResolver.dayOf(typed)).isEqualTo(LocalDate.of(2026, 6, 1));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"soon"})
    void shouldTakeToday_whenTheBillHoldsNoDay(String typed) {
        LocalDate before = LocalDate.now();

        assertThat(BcFeeResolver.dayOf(typed)).isBetween(before, LocalDate.now());
    }
}
