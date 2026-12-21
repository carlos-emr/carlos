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

import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyChar;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BillingPaymentDeletionService} — the service that
 * wraps the four-write payment-deletion sequence under
 * {@code @Transactional}.
 *
 * <p>The @Transactional rollback semantics themselves are Spring-AOP-driven
 * and can't be exercised by a plain unit test (no proxy on `new …()`). What
 * we DO verify here:
 * <ul>
 *   <li>happy path: all 4 writes happen with the right arguments</li>
 *   <li>not-found path: typed exception, no writes attempted</li>
 *   <li>format contract: ext-key values are plain decimal, not locale currency</li>
 *   <li>arg-propagation: a DAO that throws mid-sequence does NOT swallow
 *       the exception (Spring will see it and roll back)</li>
 * </ul>
 *
 * @since 2026-04-30
 */
@DisplayName("BillingPaymentDeletionService")
@Tag("unit")
@Tag("billing")
class BillingPaymentDeletionServiceUnitTest {

    private BillingONPaymentDao paymentDao;
    private BillingONCHeader1Dao headerDao;
    private BillingONExtDao extDao;
    private BillingOnItemPaymentDao itemPaymentDao;
    private BillingPaymentDeletionService service;

    @BeforeEach
    void setUp() {
        paymentDao = mock(BillingONPaymentDao.class);
        headerDao = mock(BillingONCHeader1Dao.class);
        extDao = mock(BillingONExtDao.class);
        itemPaymentDao = mock(BillingOnItemPaymentDao.class);
        service = new BillingPaymentDeletionService(paymentDao, headerDao, extDao, itemPaymentDao);
    }

    private BillingONPayment paymentWithHeader(int billingNo, int demoNo) {
        BillingONPayment p = new BillingONPayment();
        p.setId(101);
        BillingONCHeader1 ch1 = new BillingONCHeader1();
        // BillingONCHeader1 has no public setId; use reflection to mimic
        // a persisted header with a generated PK.
        try {
            java.lang.reflect.Field f = BillingONCHeader1.class.getDeclaredField("id");
            f.setAccessible(true);
            f.set(ch1, billingNo);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("BillingONCHeader1.id field structure changed?", e);
        }
        ch1.setDemographicNo(demoNo);
        ch1.setPayProgram("PAT");
        p.setBillingOnCheader1(ch1);
        p.setBillingNo(billingNo);
        return p;
    }

    /**
     * The invoice's payments as the ledger reads them: the one being deleted (no amounts) and
     * one other row holding the remaining payment and refund totals.
     */
    private void stubOtherPayments(BillingONPayment deleted, String paid, String refund) {
        BillingONPayment other = new BillingONPayment();
        other.setId(500);
        other.setBillingNo(deleted.getBillingNo());
        other.setTotal_payment(new BigDecimal(paid));
        other.setTotal_refund(new BigDecimal(refund));
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(deleted.getBillingNo()))
                .thenReturn(List.of(deleted, other));
    }

    /** A payment row as OSCAR 19's correction page left it: zero totals, amount on a linked ext row. */
    private static BillingONPayment oscar19Payment(BillingONPayment row, int id, String key, String amount) {
        row.setId(id);
        BillingONExt linked = new BillingONExt();
        linked.setId(id * 10);
        linked.setBillingNo(row.getBillingNo());
        linked.setPaymentId(id);
        linked.setKeyVal(key);
        linked.setValue(amount);
        row.getBillingONExtItems().add(linked);
        return row;
    }

    @Test
    void shouldSubtractLinkedAmount_whenDeletingConfirmedOscar19Payment() {
        BillingONPayment payment = oscar19Payment(paymentWithHeader(42, 7), 101, BillingONExtDao.KEY_PAYMENT, "25.00");
        BillingONCHeader1 ch1 = payment.getBillingONCheader1();
        ch1.setPaid(new BigDecimal("65.00"));
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(ch1);
        BillingONPayment other = new BillingONPayment();
        other.setId(500);
        other.setBillingNo(42);
        other.setTotal_payment(new BigDecimal("40.00"));
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(payment, other));

        service.deletePayment(101);

        assertThat(ch1.getPaid()).isEqualByComparingTo("40.00");
        verify(paymentDao).remove(101);
        verify(extDao).setExtItem(eq(42), eq(7), eq(BillingONExtDao.KEY_PAYMENT), eq("40.00"),
                any(Date.class), eq('1'));
    }

    @Test
    void shouldRefuseDeletion_whenOscar19PaymentAmountCannotBeConfirmed() {
        // The header says 90.00 was received; the linked amounts add up to 65.00, so OSCAR 19
        // overwrote them and this payment's amount is not known.
        BillingONPayment payment = oscar19Payment(paymentWithHeader(42, 7), 101, BillingONExtDao.KEY_PAYMENT, "25.00");
        BillingONCHeader1 ch1 = payment.getBillingONCheader1();
        ch1.setPaid(new BigDecimal("90.00"));
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(ch1);
        BillingONPayment other = new BillingONPayment();
        other.setId(500);
        other.setBillingNo(42);
        other.setTotal_payment(new BigDecimal("40.00"));
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(payment, other));

        assertThatThrownBy(() -> service.deletePayment(101))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("cannot be confirmed")
                .hasMessageNotContaining("OSCAR");

        verify(paymentDao, never()).remove(anyInt());
        verify(itemPaymentDao, never()).deleteByPaymentId(anyInt());
        verify(headerDao, never()).merge(any());
        verify(extDao, never()).setExtItem(anyInt(), anyInt(), any(), any(), any(), anyChar());
        assertThat(ch1.getPaid()).isEqualByComparingTo("90.00");
    }

    @Test
    void shouldKeepOscar19Refunds_whenDeletingCarlosPaymentFromUnconfirmedInvoice() {
        // OSCAR 19 overwrote its linked amount (70.00), so the payments (70 + 30 + 10 - 2 = 108)
        // do not add up to the header's 90.00. The invoice's refund value (15.00) includes
        // OSCAR 19 refunds the ledger cannot list; only this payment's 2.00 refund comes off it.
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        payment.setTotal_payment(new BigDecimal("10.00"));
        payment.setTotal_refund(new BigDecimal("2.00"));
        BillingONCHeader1 ch1 = payment.getBillingONCheader1();
        ch1.setPaid(new BigDecimal("90.00"));
        BillingONPayment legacy = new BillingONPayment();
        legacy.setBillingNo(42);
        oscar19Payment(legacy, 300, BillingONExtDao.KEY_PAYMENT, "70.00");
        BillingONPayment other = new BillingONPayment();
        other.setId(500);
        other.setBillingNo(42);
        other.setTotal_payment(new BigDecimal("30.00"));
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(ch1);
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(legacy, other, payment));
        when(extDao.getAccountVal(42, BillingONExtDao.KEY_REFUND)).thenReturn(new BigDecimal("15.00"));

        service.deletePayment(101);

        verify(paymentDao).remove(101);
        assertThat(ch1.getPaid()).isEqualByComparingTo("82.00");
        verify(extDao).setExtItem(eq(42), eq(7),
                eq(BillingONExtDao.KEY_PAYMENT), eq("82.00"), any(Date.class), eq('1'));
        verify(extDao).setExtItem(eq(42), eq(7),
                eq(BillingONExtDao.KEY_REFUND), eq("13.00"), any(Date.class), eq('1'));
    }

    @Test
    void shouldWriteInvoiceRefund_whenCreationRowsHoldRunningTotalsMatchingHeader() {
        // Invoice created unpaid, then paid 100.00 and refunded 50.00. The creation payment's
        // linked rows were rewritten with the running totals (payment 50.00, refund 50.00), which
        // add up to the header. Deleting the refund leaves 100.00 received and no refund, not the
        // 50.00 refund that reading those rows as amounts would write.
        BillingONPayment refundRow = paymentWithHeader(42, 7);
        refundRow.setId(103);
        refundRow.setTotal_refund(new BigDecimal("50.00"));
        BillingONCHeader1 ch1 = refundRow.getBillingONCheader1();
        ch1.setPaid(new BigDecimal("50.00"));
        BillingONPayment creation = new BillingONPayment();
        creation.setBillingNo(42);
        oscar19Payment(creation, 101, BillingONExtDao.KEY_PAYMENT, "50.00");
        BillingONExt linkedRefund = new BillingONExt();
        linkedRefund.setId(1011);
        linkedRefund.setBillingNo(42);
        linkedRefund.setPaymentId(101);
        linkedRefund.setKeyVal(BillingONExtDao.KEY_REFUND);
        linkedRefund.setValue("50.00");
        creation.getBillingONExtItems().add(linkedRefund);
        BillingONPayment paid = new BillingONPayment();
        paid.setId(102);
        paid.setBillingNo(42);
        paid.setTotal_payment(new BigDecimal("100.00"));
        when(paymentDao.find(103)).thenReturn(refundRow);
        when(headerDao.findForUpdate(42)).thenReturn(ch1);
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42))
                .thenReturn(List.of(creation, paid, refundRow));
        when(extDao.getAccountVal(42, BillingONExtDao.KEY_REFUND)).thenReturn(new BigDecimal("50.00"));

        service.deletePayment(103);

        assertThat(ch1.getPaid()).isEqualByComparingTo("100.00");
        verify(extDao).setExtItem(eq(42), eq(7),
                eq(BillingONExtDao.KEY_PAYMENT), eq("100.00"), any(Date.class), eq('1'));
        verify(extDao).setExtItem(eq(42), eq(7),
                eq(BillingONExtDao.KEY_REFUND), eq("0.00"), any(Date.class), eq('1'));
    }

    @Test
    void shouldNotWriteNegativeRefund_whenStoredRefundIsBelowDeletedPaymentsRefund() {
        // Unconfirmed invoice (the linked 70.00 is a running total) whose stored refund (1.00)
        // already disagrees with the payment being deleted (2.00 refunded).
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        payment.setTotal_payment(new BigDecimal("10.00"));
        payment.setTotal_refund(new BigDecimal("2.00"));
        BillingONCHeader1 ch1 = payment.getBillingONCheader1();
        ch1.setPaid(new BigDecimal("90.00"));
        BillingONPayment legacy = new BillingONPayment();
        legacy.setBillingNo(42);
        oscar19Payment(legacy, 300, BillingONExtDao.KEY_PAYMENT, "70.00");
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(ch1);
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(legacy, payment));
        when(extDao.getAccountVal(42, BillingONExtDao.KEY_REFUND)).thenReturn(new BigDecimal("1.00"));

        service.deletePayment(101);

        verify(extDao).setExtItem(eq(42), eq(7),
                eq(BillingONExtDao.KEY_REFUND), eq("0.00"), any(Date.class), eq('1'));
    }

    @Test
    void shouldRefuseBeforeWriting_whenPaymentDisappearedWhileAwaitingTheInvoiceLock() {
        BillingONPayment original = paymentWithHeader(42, 7);
        when(paymentDao.find(101)).thenReturn(original);
        when(headerDao.findForUpdate(42)).thenReturn(original.getBillingONCheader1());
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of());

        assertThatThrownBy(() -> service.deletePayment(101))
                .isInstanceOf(BillingPaymentDeletionService.PaymentNotFoundException.class);

        verify(paymentDao, never()).remove(anyInt());
        verify(itemPaymentDao, never()).deleteByPaymentId(anyInt());
        verify(headerDao, never()).merge(any());
    }

    @Test
    void shouldReturnBillAndPatient_whenPaymentDeleted() {
        BillingONPayment payment = paymentWithHeader(42, 7);
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "80.00", "10.00");

        BillingPaymentDeletionService.DeletedPayment deleted = service.deletePayment(101);

        assertThat(deleted).isEqualTo(new BillingPaymentDeletionService.DeletedPayment(42, 7));
    }

    @Test
    void shouldRebalanceHeaderAndUpdateExtKeys_onHappyPath() {
        BillingONPayment payment = paymentWithHeader(42, 7);
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "80.00", "10.00");

        service.deletePayment(101);

        // 1. child item-payment rows removed before the parent payment row.
        verify(itemPaymentDao).deleteByPaymentId(101);
        // 2. payment removed
        verify(paymentDao).remove(101);
        InOrder lockThenDelete = inOrder(headerDao, itemPaymentDao, paymentDao);
        lockThenDelete.verify(headerDao).findForUpdate(42);
        lockThenDelete.verify(itemPaymentDao).deleteByPaymentId(101);
        lockThenDelete.verify(paymentDao).remove(101);
        // 3. header rebalanced — net paid is payments (80) minus refunds (10).
        BillingONCHeader1 ch1 = payment.getBillingONCheader1();
        assertThat(ch1.getPaid()).isEqualByComparingTo("70.00");
        verify(headerDao).merge(ch1);
        // 4. ext payment-key stores the same net paid total as the header.
        verify(extDao).setExtItem(eq(42), eq(7),
                eq(BillingONExtDao.KEY_PAYMENT), eq("70.00"),
                any(Date.class), eq('1'));
        // 5. ext refund-key stores the positive refund total for audit/display.
        verify(extDao).setExtItem(eq(42), eq(7),
                eq(BillingONExtDao.KEY_REFUND), eq("10.00"),
                any(Date.class), eq('1'));
    }

    @Test
    void shouldReduceDiscountExt_whenDiscountedPaymentDeleted() {
        // The deleted payment wrote 5.00 off; the invoice's discount comes down with it, so the
        // PDF balance_owing does not keep a discount for a payment that is gone (#7154 C1).
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        payment.setTotal_payment(new BigDecimal("40.00"));
        payment.setTotal_discount(new BigDecimal("5.00"));
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "20.00", "0.00");
        when(extDao.getAccountVal(42, BillingONExtDao.KEY_DISCOUNT)).thenReturn(new BigDecimal("5.00"));

        service.deletePayment(101);

        assertThat(payment.getBillingONCheader1().getPaid()).isEqualByComparingTo("20.00");
        verify(extDao).setExtItem(eq(42), eq(7), eq(BillingONExtDao.KEY_DISCOUNT), eq("0.00"),
                any(Date.class), eq('1'));
        verify(extDao, never()).setExtItem(anyInt(), anyInt(), eq(BillingONExtDao.KEY_CREDIT), any(), any(), anyChar());
    }

    @Test
    void shouldReduceCreditExt_whenCreditedPaymentDeleted() {
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        payment.setTotal_payment(new BigDecimal("40.00"));
        payment.setTotal_credit(new BigDecimal("2.00"));
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "20.00", "0.00");
        when(extDao.getAccountVal(42, BillingONExtDao.KEY_CREDIT)).thenReturn(new BigDecimal("3.00"));

        service.deletePayment(101);

        verify(extDao).setExtItem(eq(42), eq(7), eq(BillingONExtDao.KEY_CREDIT), eq("1.00"),
                any(Date.class), eq('1'));
        verify(extDao, never()).setExtItem(anyInt(), anyInt(), eq(BillingONExtDao.KEY_DISCOUNT), any(), any(), anyChar());
    }

    @Test
    void shouldNotWriteNegativeDiscount_whenStoredDiscountIsBelowDeletedPaymentsDiscount() {
        // The stored value already disagrees with the payment rows: it floors at zero, because
        // getAccountVal refuses a negative stored amount.
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        payment.setTotal_payment(new BigDecimal("40.00"));
        payment.setTotal_discount(new BigDecimal("5.00"));
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "20.00", "0.00");
        when(extDao.getAccountVal(42, BillingONExtDao.KEY_DISCOUNT)).thenReturn(new BigDecimal("1.00"));

        service.deletePayment(101);

        verify(extDao).setExtItem(eq(42), eq(7), eq(BillingONExtDao.KEY_DISCOUNT), eq("0.00"),
                any(Date.class), eq('1'));
    }

    @Test
    void shouldLeaveDiscountAndCreditExt_whenDeletedPaymentHasNone() {
        BillingONPayment payment = paymentWithHeader(42, 7);
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "80.00", "10.00");

        service.deletePayment(101);

        verify(extDao, never()).setExtItem(anyInt(), anyInt(), eq(BillingONExtDao.KEY_DISCOUNT), any(), any(), anyChar());
        verify(extDao, never()).setExtItem(anyInt(), anyInt(), eq(BillingONExtDao.KEY_CREDIT), any(), any(), anyChar());
        verify(extDao, never()).getAccountVal(anyInt(), eq(BillingONExtDao.KEY_DISCOUNT));
        verify(extDao, never()).getAccountVal(anyInt(), eq(BillingONExtDao.KEY_CREDIT));
    }

    @Test
    void shouldRefuseBeforeDeleting_whenPaymentLinksADifferentInvoicesExtension() {
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        when(extDao.hasUnownedExtensionForPayment(101, 42)).thenReturn(true);

        assertThatThrownBy(() -> service.deletePayment(101)).isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("extension records that cannot be matched");
        verify(paymentDao, never()).remove(anyInt());
        verify(itemPaymentDao, never()).deleteByPaymentId(anyInt());
        verify(extDao, never()).setExtItem(anyInt(), anyInt(), any(), any(), any(), anyChar());
    }

    @Test
    void shouldRefuseDelete_whenBillIsOhip() {
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        payment.getBillingONCheader1().setPayProgram("HCP");
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());

        assertThatThrownBy(() -> service.deletePayment(101))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("Ministry or deleted");

        verifyNothingWritten();
    }

    @Test
    void shouldRefuseDelete_whenBillIsDeleted() {
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        payment.getBillingONCheader1().setStatus("D");
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());

        assertThatThrownBy(() -> service.deletePayment(101))
                .isInstanceOf(BillingValidationException.class)
                .hasMessageContaining("Ministry or deleted");

        verifyNothingWritten();
    }

    @Test
    void shouldDeleteRefundRow_afterBillMovedBackToThirdParty() {
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        payment.setTotal_refund(new BigDecimal("30.00"));
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "50.00", "0.00");

        service.deletePayment(101);

        assertThat(payment.getBillingONCheader1().getPaid()).isEqualByComparingTo("50.00");
        verify(extDao).setExtItem(eq(42), eq(7), eq(BillingONExtDao.KEY_REFUND), eq("0.00"),
                any(Date.class), eq('1'));
    }

    private void verifyNothingWritten() {
        verify(paymentDao, never()).remove(anyInt());
        verify(itemPaymentDao, never()).deleteByPaymentId(anyInt());
        verify(headerDao, never()).merge(any());
        verify(extDao, never()).setExtItem(anyInt(), anyInt(), any(), any(), any(), anyChar());
    }

    @Test
    void shouldRefuseDelete_whenNetPaidWouldFallBelowZero() {
        // 60.00 paid, then 10.00 refunded on another row: deleting the payment would leave -10.00
        // received, which getAccountVal could never read back.
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        payment.setTotal_payment(new BigDecimal("60.00"));
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "0.00", "10.00");

        assertThatThrownBy(() -> service.deletePayment(101))
                .isInstanceOf(BillingValidationException.class)
                .hasMessage("Delete the refunds recorded after this payment first.");

        verify(paymentDao, never()).remove(anyInt());
        verify(itemPaymentDao, never()).deleteByPaymentId(anyInt());
        verify(headerDao, never()).merge(any());
        verify(extDao, never()).setExtItem(anyInt(), anyInt(), any(), any(), any(), anyChar());
        assertThat(payment.getBillingONCheader1().getPaid()).isNull();
    }

    @Test
    void shouldDeletePayment_whenNetPaidWouldBeExactlyZero() {
        // The boundary: another row paid 10.00 and refunded 10.00, so deleting this 10.00 payment
        // leaves 0.00 received, which is allowed.
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(101);
        payment.setTotal_payment(new BigDecimal("10.00"));
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "10.00", "10.00");

        service.deletePayment(101);

        verify(paymentDao).remove(101);
        assertThat(payment.getBillingONCheader1().getPaid()).isEqualByComparingTo("0.00");
        verify(extDao).setExtItem(eq(42), eq(7), eq(BillingONExtDao.KEY_PAYMENT), eq("0.00"),
                any(Date.class), eq('1'));
    }

    @Test
    void shouldThrowPaymentNotFoundException_andNotWriteWhenPaymentMissing() {
        when(paymentDao.find(99)).thenReturn(null);

        assertThatThrownBy(() -> service.deletePayment(99))
                .isInstanceOf(BillingPaymentDeletionService.PaymentNotFoundException.class)
                .hasMessageContaining("99");

        verify(paymentDao, never()).remove(anyInt());
        verify(itemPaymentDao, never()).deleteByPaymentId(anyInt());
        verify(headerDao, never()).merge(any());
        verify(extDao, never()).setExtItem(anyInt(), anyInt(), any(), any(), any(), anyChar());
    }

    @Test
    void shouldPropagateException_whenHeaderMergeFails() {
        // A mid-sequence failure must propagate so the surrounding @Transactional
        // can roll back. Pre-fix the action's plain catch(Exception) absorbed
        // this; the service itself doesn't catch.
        BillingONPayment payment = paymentWithHeader(42, 7);
        when(paymentDao.find(101)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "80.00", "0.00");
        doThrow(new RuntimeException("simulated DAO failure")).when(headerDao).merge(any());

        assertThatThrownBy(() -> service.deletePayment(101))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("simulated DAO failure");

        // Row deletes DID happen (the rollback is Spring's job, not ours).
        verify(itemPaymentDao, times(1)).deleteByPaymentId(101);
        verify(paymentDao, times(1)).remove(101);
        // Ext writes did NOT happen — exception aborted the sequence.
        verify(extDao, never()).setExtItem(anyInt(), anyInt(), any(), any(), any(), anyChar());
    }

    @Test
    void shouldFormatLargeAmount_asPlainDecimalWithoutGroupingSeparators() {
        // Pre-fix used NumberFormat.getCurrencyInstance() which adds locale-
        // dependent grouping separators ("1,234.56" or "1.234,56"). The fix
        // uses BigDecimal.toPlainString() which is guaranteed locale-neutral.
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(1);
        when(paymentDao.find(1)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "12345.67", "0.00");

        service.deletePayment(1);

        verify(extDao).setExtItem(eq(42), eq(7),
                eq(BillingONExtDao.KEY_PAYMENT), eq("12345.67"),
                any(Date.class), eq('1'));
    }

    @Test
    void shouldHandleZeroPaidAndZeroRefund_byWritingZeroFormatted() {
        BillingONPayment payment = paymentWithHeader(42, 7);
        payment.setId(1);
        when(paymentDao.find(1)).thenReturn(payment);
        when(headerDao.findForUpdate(42)).thenReturn(payment.getBillingONCheader1());
        stubOtherPayments(payment, "0.00", "0.00");

        service.deletePayment(1);

        verify(extDao).setExtItem(eq(42), eq(7),
                eq(BillingONExtDao.KEY_PAYMENT), eq("0.00"),
                any(Date.class), eq('1'));
        verify(extDao).setExtItem(eq(42), eq(7),
                eq(BillingONExtDao.KEY_REFUND), eq("0.00"),
                any(Date.class), eq('1'));
    }
}
