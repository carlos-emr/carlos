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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentDetailsViewModel.Amounts;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentDetailsViewModel.ItemPayment;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;

import static io.github.carlos_emr.carlos.billings.ca.on.assembler.ThirdPartyPaymentRows.invoice;
import static io.github.carlos_emr.carlos.billings.ca.on.assembler.ThirdPartyPaymentRows.oscar19;
import static io.github.carlos_emr.carlos.billings.ca.on.assembler.ThirdPartyPaymentRows.payment;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The amounts of one payment and how they are divided among the services. */
@Tag("unit")
@Tag("billing")
class BillingOnThirdPartyPaymentDetailsViewModelAssemblerUnitTest {

    private static final Integer INVOICE = 42;
    private static final Integer PAYMENT = 9;

    private final BillingONCHeader1Dao invoices = mock(BillingONCHeader1Dao.class);
    private final BillingONItemDao items = mock(BillingONItemDao.class);
    private final BillingONPaymentDao payments = mock(BillingONPaymentDao.class);
    private final BillingOnItemPaymentDao itemPayments = mock(BillingOnItemPaymentDao.class);
    private final BillingPaymentTypeDao paymentTypes = mock(BillingPaymentTypeDao.class);
    private final BillingOnThirdPartyPaymentDetailsViewModelAssembler assembler =
            new BillingOnThirdPartyPaymentDetailsViewModelAssembler(invoices, items, payments, itemPayments, paymentTypes);

    @Test
    void shouldShowNothing_forAnUnknownPayment() {
        assertThat(assembler.assemble(PAYMENT)).isEmpty();
    }

    @Test
    void shouldShowTheRefund_thatOscar19HasRecorded() {
        BillingONPayment refund = oscar19(9, BillingONExtDao.KEY_REFUND, "12.50");
        when(payments.find(PAYMENT)).thenReturn(refund);
        when(payments.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(refund, payment(10, "32.50")));
        when(invoices.find(INVOICE)).thenReturn(invoice("100.00", "20.00"));

        assertThat(total()).isEqualTo(new Amounts("0.00", "0.00", "0.00", "12.50"));
    }

    @Test
    void shouldShowTheStoredTotals_whenTheInvoiceDoesNotListThePayment() {
        BillingONPayment stored = payment(9, "20.00");
        stored.setTotal_discount(new BigDecimal("2.00"));
        stored.setTotal_credit(new BigDecimal("3.00"));
        stored.setTotal_refund(new BigDecimal("4.00"));
        when(payments.find(PAYMENT)).thenReturn(stored);
        Amounts storedTotals = new Amounts("20.00", "2.00", "3.00", "4.00");

        assertThat(total()).as("the invoice does not exist").isEqualTo(storedTotals);
        when(invoices.find(INVOICE)).thenReturn(new BillingONCHeader1());
        assertThat(total()).as("the invoice has no such payment").isEqualTo(storedTotals);
        stored.setBillingNo(null);
        assertThat(total()).as("the payment names no invoice").isEqualTo(storedTotals);
    }

    @Test
    void shouldLeaveOutAShare_whoseServiceIsGone() {
        BillingPaymentType cheque = new BillingPaymentType();
        cheque.setPaymentType("FAKE cheque");
        when(paymentTypes.find(3)).thenReturn(cheque);
        BillingONPayment stored = payment(9, "20.00");
        stored.setPaymentTypeId(3);
        when(payments.find(PAYMENT)).thenReturn(stored);
        BillingONCHeader1 invoice = invoice("100.00", "20.00");
        invoice.setDemographicName("FAKE-Patient,FAKE");
        when(invoices.find(42)).thenReturn(invoice);
        BillingONItem service = new BillingONItem();
        service.setServiceCode("A001A");
        when(items.find(7)).thenReturn(service);
        when(itemPayments.getItemsByPaymentId(PAYMENT)).thenReturn(List.of(share(7, "15"), share(8, "5")));

        var window = assembler.assemble(PAYMENT).orElseThrow();

        assertThat(window.paymentType()).isEqualTo("FAKE cheque");
        assertThat(window.items()).containsExactly(new ItemPayment("FAKE-Patient,FAKE", 42, "A001A",
                new Amounts("15.00", "0.00", "0.00", "0.00")));
    }

    private Amounts total() {
        return assembler.assemble(PAYMENT).orElseThrow().total();
    }

    private static BillingOnItemPayment share(int item, String paid) {
        BillingOnItemPayment share = new BillingOnItemPayment();
        share.setCh1Id(42);
        share.setBillingOnItemId(item);
        share.setPaid(new BigDecimal(paid));
        return share;
    }
}
