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
package io.github.carlos_emr.carlos.billings.ca.on.validator;

import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The refusal of payment writes on invoices holding unconverted OSCAR 19 payment history. */
@Tag("unit")
@Tag("billing")
class BillingPaymentHistoryValidatorUnitTest {

    private final BillingONExtDao extDao = mock(BillingONExtDao.class);

    @Test
    void shouldAllowWrite_forInvoiceInCarlosShape() {
        assertThatCode(() -> BillingPaymentHistoryValidator.requireCarlosPaymentHistory(extDao, 42))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldAllowWrite_whenZeroTotalPaymentsCarryOnlyZeroOrBlankAmounts() {
        // OSCAR 19's invoice save linked a payment of nothing to a zero-total row: nothing is lost.
        when(extDao.findAmountsOnZeroTotalPayments(42)).thenReturn(Arrays.asList("0.00", "", null, "0"));

        assertThatCode(() -> BillingPaymentHistoryValidator.requireCarlosPaymentHistory(extDao, 42))
                .doesNotThrowAnyException();
    }

    @Test
    void shouldRefuseWrite_whenAnAccountKeyIsHeldMoreThanOnce() {
        when(extDao.findAccountKeysHeldMoreThanOnce(42)).thenReturn(List.of("payDate", "payment"));

        assertThatThrownBy(() -> BillingPaymentHistoryValidator.requireCarlosPaymentHistory(extDao, 42))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("Invoice 42")
                .hasMessageContaining("OSCAR 19");
    }

    @Test
    void shouldRefuseWrite_whenAZeroTotalPaymentCarriesAnAmount() {
        when(extDao.findAmountsOnZeroTotalPayments(42)).thenReturn(List.of("0.00", "-5.00"));

        assertThatThrownBy(() -> BillingPaymentHistoryValidator.requireCarlosPaymentHistory(extDao, 42))
                .isInstanceOf(BillingValidationException.class);
        assertThat(BillingPaymentHistoryValidator.holdsUnconvertedPaymentHistory(extDao, 42)).isTrue();
        assertThat(BillingPaymentHistoryValidator.holdsUnconvertedPaymentHistory(extDao, 43)).isFalse();
    }

    @Test
    void shouldRefuseWrite_whenALinkedAmountIsNotANumber() {
        when(extDao.findAmountsOnZeroTotalPayments(42)).thenReturn(List.of("$12.50"));

        assertThatThrownBy(() -> BillingPaymentHistoryValidator.requireCarlosPaymentHistory(extDao, 42))
                .isInstanceOf(BillingValidationException.class);
    }
}
