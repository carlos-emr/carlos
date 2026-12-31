/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.model.BillingService;

@Tag("unit")
@Tag("billing")
class BcFeeImportServiceUnitTest {
    @Test
    void shouldRejectMalformedRows_whenImportingPrices() {
        var importer = new BcFeeImportService(FeeRows.with());
        for (String bad : new String[]{null, "00100", "     20.00   FAKE", "00100-1.00   FAKE"}) {
            assertThatThrownBy(() -> importer.importFees(new String[]{bad})).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void shouldKeepEarlierAndFutureFees_whenImportingAnExistingCode() {
        BillingService old = FeeRows.fee(1, "00100", "10.00", "2020-01-01");
        BillingService later = FeeRows.fee(2, "00100", "30.00", "2099-01-01");
        var dao = FeeRows.with(old, later);
        new BcFeeImportService(dao).importFees(new String[]{"0010020.00   FAKE description"});

        verify(dao).lockForDatedFeeWrite();
        var saved = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persist(saved.capture());
        BillingService next = saved.getValue();
        assertThat(next.getId()).isNull();
        assertThat(next.getDescription()).isEqualTo(old.getDescription());
        assertThat(next.getValue()).isEqualTo("20.00");
        assertThat(BcFeeResolver.dayOf(next.getBillingserviceDate())).isEqualTo(LocalDate.now());
        assertThat(old.getValue()).isEqualTo("10.00");
        assertThat(later.getValue()).isEqualTo("30.00");
    }

    @Test
    void shouldUpdateOnlyTodaysFee_whenImportingAgain() {
        BillingService current = FeeRows.fee(5, "00100", "10.00", LocalDate.now().toString());
        var dao = FeeRows.with(current);
        new BcFeeImportService(dao).importFees(new String[]{"0010015.00   FAKE description"});
        verify(dao).merge(current);
        assertThat(current.getValue()).isEqualTo("15.00");
    }

    @Test
    void shouldAddTheCode_whenOnlyALongerCodeExists() {
        var dao = FeeRows.with(FeeRows.fee(6, "001001", "80.00", "2020-01-01"));
        new BcFeeImportService(dao).importFees(new String[]{"0010015.00   FAKE description"});
        var saved = ArgumentCaptor.forClass(BillingService.class);
        verify(dao).persist(saved.capture());
        assertThat(saved.getValue().getServiceCode()).isEqualTo("00100");
        assertThat(saved.getValue().getRegion()).isEqualTo("BC");
        assertThat(saved.getValue().getDescription()).isEqualTo("FAKE description");
    }
}
