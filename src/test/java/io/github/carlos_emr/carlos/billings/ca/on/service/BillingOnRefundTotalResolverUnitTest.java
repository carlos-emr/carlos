/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BillingOnRefundTotalResolver}: the invoice-level {@code refund} row when
 * there is one, the ledger's confirmed refunds on an OSCAR 19 invoice with one linked
 * {@code refund} row per refund, and the newest linked row when the ledger cannot confirm them.
 */
@DisplayName("BillingOnRefundTotalResolver")
@Tag("unit")
@Tag("billing")
class BillingOnRefundTotalResolverUnitTest {

    private static final int BILLING_NO = 42;

    private BillingONExtDao extDao;
    private BillingONPaymentDao paymentDao;
    private int nextExtId;

    @BeforeEach
    void setUp() {
        extDao = mock(BillingONExtDao.class);
        paymentDao = mock(BillingONPaymentDao.class);
        nextExtId = 1000;
    }

    private static BillingONCHeader1 invoice(String paid) {
        BillingONCHeader1 invoice = new BillingONCHeader1();
        invoice.setPaid(new BigDecimal(paid));
        return invoice;
    }

    /** A zero-total payment as OSCAR 19's correction page stored it, amount on a linked row. */
    private BillingONPayment oscar19(int id, String key, String value) {
        BillingONPayment row = new BillingONPayment();
        row.setId(id);
        row.setBillingNo(BILLING_NO);
        BillingONExt linked = new BillingONExt();
        linked.setId(nextExtId++);
        linked.setBillingNo(BILLING_NO);
        linked.setPaymentId(id);
        linked.setKeyVal(key);
        linked.setValue(value);
        row.getBillingONExtItems().add(linked);
        return row;
    }

    private static BillingONExt invoiceRow(String value) {
        BillingONExt row = new BillingONExt();
        row.setBillingNo(BILLING_NO);
        row.setKeyVal(BillingONExtDao.KEY_REFUND);
        row.setValue(value);
        return row;
    }

    @Test
    void shouldReadInvoiceLevelRow_whenInvoiceHasOne() {
        BillingONCHeader1 invoice = invoice("70.00");
        when(extDao.findInvoiceRows(BILLING_NO, BillingONExtDao.KEY_REFUND)).thenReturn(List.of(invoiceRow("10.00")));
        when(extDao.getAccountVal(BILLING_NO, BillingONExtDao.KEY_REFUND)).thenReturn(new BigDecimal("10.00"));

        assertThat(BillingOnRefundTotalResolver.resolve(BILLING_NO, invoice, extDao, paymentDao)).isEqualByComparingTo("10.00");
        assertThat(BillingOnRefundTotalResolver.fromLinkedRefunds(BILLING_NO, invoice, extDao, paymentDao)).isEmpty();
        verify(paymentDao, never()).find3rdPartyPaymentsByBillingNoWithExtItems(BILLING_NO);
    }

    @Test
    void shouldSumConfirmedOscar19Refunds_whenInvoiceHasOnlyLinkedRows() {
        // 100 paid, then refunds of 5 and 15 on the correction page: header 80.00.
        BillingONCHeader1 invoice = invoice("80.00");
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(BILLING_NO)).thenReturn(List.of(
                oscar19(1, BillingONExtDao.KEY_PAYMENT, "100.00"),
                oscar19(2, BillingONExtDao.KEY_REFUND, "5.00"),
                oscar19(3, BillingONExtDao.KEY_REFUND, "15.00")));
        // getAccountVal reads the newest linked row: the last refund alone.
        when(extDao.getAccountVal(BILLING_NO, BillingONExtDao.KEY_REFUND)).thenReturn(new BigDecimal("15.00"));

        assertThat(BillingOnRefundTotalResolver.resolve(BILLING_NO, invoice, extDao, paymentDao)).isEqualByComparingTo("20.00");
        assertThat(BillingOnRefundTotalResolver.fromLinkedRefunds(BILLING_NO, invoice, extDao, paymentDao))
                .hasValueSatisfying(value -> assertThat(value).isEqualByComparingTo("20.00"));
    }

    @Test
    void shouldReadNewestLinkedRow_whenLedgerCannotConfirmAmounts() {
        // OSCAR 19 rewrote every linked row with running totals: they no longer add up to the header.
        BillingONCHeader1 invoice = invoice("80.00");
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(BILLING_NO)).thenReturn(List.of(
                oscar19(1, BillingONExtDao.KEY_PAYMENT, "100.00"),
                oscar19(2, BillingONExtDao.KEY_REFUND, "20.00"),
                oscar19(3, BillingONExtDao.KEY_REFUND, "20.00")));
        when(extDao.getAccountVal(BILLING_NO, BillingONExtDao.KEY_REFUND)).thenReturn(new BigDecimal("20.00"));

        assertThat(BillingOnRefundTotalResolver.resolve(BILLING_NO, invoice, extDao, paymentDao)).isEqualByComparingTo("20.00");
        assertThat(BillingOnRefundTotalResolver.fromLinkedRefunds(BILLING_NO, invoice, extDao, paymentDao)).isEmpty();
    }

    @Test
    void shouldReturnRecordedRefunds_whenInvoiceHasNoRefundRows() {
        BillingONCHeader1 invoice = invoice("100.00");
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(BILLING_NO)).thenReturn(List.of());

        assertThat(BillingOnRefundTotalResolver.resolve(BILLING_NO, invoice, extDao, paymentDao)).isEqualByComparingTo("0.00");
    }
}
