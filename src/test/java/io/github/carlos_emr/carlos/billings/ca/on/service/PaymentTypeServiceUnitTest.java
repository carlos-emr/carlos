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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("Changing the ways to pay a private bill")
class PaymentTypeServiceUnitTest {

    private final BillingPaymentTypeDao paymentTypes = mock(BillingPaymentTypeDao.class);
    private final BillingONPaymentDao payments = mock(BillingONPaymentDao.class);
    private final BillingONExtDao billDetails = mock(BillingONExtDao.class);
    private final PaymentTypeService service = new PaymentTypeService(paymentTypes, payments, billDetails);

    private BillingPaymentType stored(String name) {
        BillingPaymentType type = new BillingPaymentType();
        type.setPaymentType(name);
        when(paymentTypes.getPaymentTypeByName(name)).thenReturn(type);
        return type;
    }

    @Test
    void shouldCreateTheType_whenItsNameIsNew() {
        assertThat(service.create("CRYPTO")).isNull();

        ArgumentCaptor<BillingPaymentType> created = ArgumentCaptor.forClass(BillingPaymentType.class);
        verify(paymentTypes).persist(created.capture());
        assertThat(created.getValue().getPaymentType()).isEqualTo("CRYPTO");
    }

    @Test
    void shouldCreateNothing_whenTheNameExists() {
        stored("CASH");

        assertThat(service.create("CASH")).isEqualTo("Payment type: CASH already exists!");

        verify(paymentTypes, never()).persist(any());
    }

    @Test
    void shouldGiveTheTypeItsNewName_whenNoOtherTypeHasIt() {
        BillingPaymentType cheque = stored("CHEQUE");

        assertThat(service.rename("CHEQUE", "BANK_TRANSFER")).isNull();

        verify(paymentTypes).merge(cheque);
        assertThat(cheque.getPaymentType()).isEqualTo("BANK_TRANSFER");
    }

    @ParameterizedTest
    @CsvSource({"GHOST,NEW,Old payment type: GHOST doesn't exist!", "CHEQUE,CASH,Payment type: CASH already exists!"})
    void shouldKeepTheName_whenTheTypeIsGoneOrTheNewNameIsTaken(String oldName, String name, String reason) {
        stored("CHEQUE");
        stored("CASH");

        assertThat(service.rename(oldName, name)).isEqualTo(reason);

        verify(paymentTypes, never()).merge(any());
    }

    @Test
    void shouldRemoveTheType_whenNothingUsesIt() {
        assertThat(service.remove(5)).isNull();

        verify(paymentTypes).remove(5);
    }

    @Test
    void shouldKeepTheType_whenAPaymentUsesIt() {
        when(payments.getCountOfPaymentByPaymentTypeId(5)).thenReturn(3);

        assertThat(service.remove(5)).isEqualTo("This payment type has been used in some payment!");

        verifyNoInteractions(paymentTypes);
    }

    @Test
    void shouldKeepTheType_whenABillNamesIt() {
        when(billDetails.existsByKeyAndValue("payMethod", "5")).thenReturn(true);

        assertThat(service.remove(5)).isEqualTo("This payment type is recorded on some bills!");

        verifyNoInteractions(paymentTypes);
    }
}
