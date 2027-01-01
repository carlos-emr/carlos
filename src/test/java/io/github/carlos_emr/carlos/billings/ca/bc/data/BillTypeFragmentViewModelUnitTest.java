/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingStatusTypes;

/**
 * Unit tests for {@link BillTypeFragmentViewModel}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("billing")
class BillTypeFragmentViewModelUnitTest {

    @Test
    void shouldPrependEmptyOptionAndResolveCurrentLabel_fromAllowedStatusCodes() {
        BillingStatusTypesDao dao = mock(BillingStatusTypesDao.class);
        BillingStatusTypes open = new BillingStatusTypes('O', "Open", "Bill MSP - Not Submitted", 1);
        BillingStatusTypes rejected = new BillingStatusTypes('R', "Rejected", "Rejected", 2);
        when(dao.findAll()).thenReturn(List.of(open, rejected));
        when(dao.findByCodes(List.of("O"))).thenReturn(List.of(open));

        BillTypeFragmentViewModel vm = BillTypeFragmentViewModel.from(dao, "R", new String[] {"O"});

        assertThat(vm.currentLabel()).isEqualTo("Rejected");
        assertThat(vm.billType()).isEqualTo("R");
        assertThat(vm.options()).containsExactly(
                new BillTypeFragmentViewModel.StatusOption("", ""),
                new BillTypeFragmentViewModel.StatusOption("O", "Bill MSP - Not Submitted"));
    }

    @Test
    void shouldReturnEmptyLabelAndDefaultOption_whenEmptyFactoryUsed() {
        BillTypeFragmentViewModel vm = BillTypeFragmentViewModel.empty(null);

        assertThat(vm.currentLabel()).isEmpty();
        assertThat(vm.billType()).isEmpty();
        assertThat(vm.options()).containsExactly(new BillTypeFragmentViewModel.StatusOption("", ""));
    }
}
