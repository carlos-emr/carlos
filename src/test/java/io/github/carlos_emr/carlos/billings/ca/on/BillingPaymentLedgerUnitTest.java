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
package io.github.carlos_emr.carlos.billings.ca.on;

import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link BillingPaymentLedger}: payments CARLOS recorded are read from their
 * totals, and OSCAR 19 correction-page payments from their linked ext rows when those agree with
 * the invoice header.
 */
@DisplayName("BillingPaymentLedger")
@Tag("unit")
@Tag("billing")
class BillingPaymentLedgerUnitTest {

    private static int nextExtId = 1000;

    private static BillingONCHeader1 header(String paid) {
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setPaid(paid == null ? null : new BigDecimal(paid));
        return header;
    }

    private static BillingONPayment recorded(int id, String paid, String refund) {
        BillingONPayment row = new BillingONPayment();
        row.setId(id);
        row.setBillingNo(42);
        row.setTotal_payment(new BigDecimal(paid));
        row.setTotal_refund(new BigDecimal(refund));
        return row;
    }

    private static BillingONPayment oscar19(int id, String key, String... values) {
        BillingONPayment row = new BillingONPayment();
        row.setId(id);
        row.setBillingNo(42);
        for (String value : values) {
            BillingONExt linked = new BillingONExt();
            linked.setId(nextExtId++);
            linked.setBillingNo(42);
            linked.setPaymentId(id);
            linked.setKeyVal(key);
            linked.setValue(value);
            row.getBillingONExtItems().add(linked);
        }
        return row;
    }

    @Test
    void shouldReadTotals_forPaymentsCarlosRecorded() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("70.00"),
                List.of(recorded(1, "80.00", "0.00"), recorded(2, "0.00", "10.00")));

        assertThat(ledger.amountsConfirmed()).isTrue();
        assertThat(ledger.netPaid()).isEqualByComparingTo("70.00");
        assertThat(ledger.paid()).isEqualByComparingTo("80.00");
        assertThat(ledger.refunds()).isEqualByComparingTo("10.00");
        assertThat(ledger.entries()).noneMatch(BillingPaymentLedger.Entry::recordedByOscar19);
    }

    @Test
    void shouldReadLedgerFromTotals_evenWhenHeaderDisagrees() {
        // Only OSCAR 19 rows make the header matter; CARLOS rows keep today's arithmetic.
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("99.00"),
                List.of(recorded(1, "80.00", "10.00")));

        assertThat(ledger.amountsConfirmed()).isTrue();
        assertThat(ledger.netPaid()).isEqualByComparingTo("70.00");
    }

    @Test
    void shouldReadLinkedAmounts_whenOscar19PaymentsMatchHeader() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("45.00"), List.of(
                oscar19(1, BillingONExtDao.KEY_PAYMENT, "50.00"),
                oscar19(2, BillingONExtDao.KEY_REFUND, "5.00"),
                recorded(3, "0.00", "0.00")));

        assertThat(ledger.amountsConfirmed()).isTrue();
        assertThat(ledger.netPaid()).isEqualByComparingTo("45.00");
        assertThat(ledger.entry(1).paid()).isEqualByComparingTo("50.00");
        assertThat(ledger.entry(1).recordedByOscar19()).isTrue();
        assertThat(ledger.entry(2).refund()).isEqualByComparingTo("5.00");
        assertThat(ledger.entry(3).recordedByOscar19()).isFalse();
        assertThat(ledger.paid()).isEqualByComparingTo("50.00");
    }

    @Test
    void shouldFallBackToHeaderPaid_whenOscar19AmountsWereOverwritten() {
        // OSCAR 19's payments window rewrote both linked rows with its running total (70.00).
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("100.00"), List.of(
                oscar19(1, BillingONExtDao.KEY_PAYMENT, "70.00"),
                oscar19(2, BillingONExtDao.KEY_PAYMENT, "70.00"),
                recorded(3, "30.00", "0.00")));

        assertThat(ledger.amountsConfirmed()).isFalse();
        assertThat(ledger.netPaid()).isEqualByComparingTo("100.00");
        assertThat(ledger.entry(1).paid()).isEqualByComparingTo("0.00");
        assertThat(ledger.entry(1).recordedByOscar19()).isTrue();
        assertThat(ledger.entry(3).paid()).isEqualByComparingTo("30.00");
        // The invoice totals still count the 70.00 the unconfirmed payments add up to.
        assertThat(ledger.paid()).isEqualByComparingTo("100.00");
        assertThat(ledger.refunds()).isEqualByComparingTo("0.00");
    }

    @Test
    void shouldCountUnconfirmedNetAsRefund_whenOscar19RefundsExceedPayments() {
        // Header paid 10.00, yet the CARLOS payment alone is 30.00: the unconfirmed OSCAR 19
        // entries add up to a 20.00 refund, which the invoice totals keep.
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("10.00"), List.of(
                oscar19(1, BillingONExtDao.KEY_REFUND, "5.00"),
                recorded(2, "30.00", "0.00")));

        assertThat(ledger.amountsConfirmed()).isFalse();
        assertThat(ledger.paid()).isEqualByComparingTo("30.00");
        assertThat(ledger.refunds()).isEqualByComparingTo("20.00");
        assertThat(ledger.netPaid()).isEqualByComparingTo("10.00");
    }

    @Test
    void shouldFallBackToHeaderPaid_whenLinkedAmountIsNotANumber() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("25.00"),
                List.of(oscar19(1, BillingONExtDao.KEY_PAYMENT, "$25.00")));

        assertThat(ledger.amountsConfirmed()).isFalse();
        assertThat(ledger.netPaid()).isEqualByComparingTo("25.00");
    }

    @Test
    void shouldReadNewestLinkedRow_whenPaymentHasSeveral() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("30.00"),
                List.of(oscar19(1, BillingONExtDao.KEY_PAYMENT, "10.00", "30.00")));

        assertThat(ledger.amountsConfirmed()).isTrue();
        assertThat(ledger.entry(1).paid()).isEqualByComparingTo("30.00");
    }

    @Test
    void shouldTreatZeroOrBlankLinkedAmount_asNoOscar19Payment() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("12.00"), List.of(
                oscar19(1, BillingONExtDao.KEY_PAYMENT, "0.00"),
                oscar19(2, BillingONExtDao.KEY_REFUND, " "),
                recorded(3, "12.00", "0.00")));

        assertThat(ledger.amountsConfirmed()).isTrue();
        assertThat(ledger.entries()).noneMatch(BillingPaymentLedger.Entry::recordedByOscar19);
        assertThat(ledger.netPaid()).isEqualByComparingTo("12.00");
    }

    @Test
    void shouldKeepInvoiceTotals_whenCarlosCreationPaymentCarriesRunningTotal() {
        // An invoice CARLOS created unpaid: the creation payment has zero totals and its linked
        // payment row was updated in place with the running total (50.00) until this release, the
        // same overwrite OSCAR 19 made, so the linked amount cannot be confirmed. The totals still
        // come from the header and the recorded payment.
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("50.00"), List.of(
                oscar19(1, BillingONExtDao.KEY_PAYMENT, "50.00"),
                recorded(2, "50.00", "0.00")));

        assertThat(ledger.amountsConfirmed()).isFalse();
        assertThat(ledger.netPaid()).isEqualByComparingTo("50.00");
        assertThat(ledger.paid()).isEqualByComparingTo("50.00");
        assertThat(ledger.refunds()).isEqualByComparingTo("0.00");
        assertThat(ledger.entry(1).recordedByOscar19()).isTrue();
        assertThat(ledger.entry(1).paid()).isEqualByComparingTo("0.00");
    }

    /** A zero-total creation payment whose linked payment and refund rows hold running totals. */
    private static BillingONPayment creationWithRunningTotals(int id, String payment, String refund) {
        BillingONPayment row = oscar19(id, BillingONExtDao.KEY_PAYMENT, payment);
        row.getBillingONExtItems().addAll(oscar19(id, BillingONExtDao.KEY_REFUND, refund).getBillingONExtItems());
        return row;
    }

    @Test
    void shouldFallBackToHeaderPaid_whenRunningTotalsHappenToMatchHeader() {
        // Invoice 100.00 created unpaid, then paid 100.00 and refunded 50.00 in the payments
        // window, which rewrote the creation payment's linked rows with the running totals
        // (payment 50.00, refund 50.00). 50 + 100 - 50 = 50 equals the header, yet the creation
        // payment holds no money.
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("50.00"), List.of(
                creationWithRunningTotals(1, "50.00", "50.00"),
                recorded(2, "100.00", "0.00"),
                recorded(3, "0.00", "50.00")));

        assertThat(ledger.amountsConfirmed()).isFalse();
        assertThat(ledger.netPaid()).isEqualByComparingTo("50.00");
        assertThat(ledger.paid()).isEqualByComparingTo("100.00");
        assertThat(ledger.refunds()).isEqualByComparingTo("50.00");
        assertThat(ledger.entry(1).paid()).isEqualByComparingTo("0.00");
        assertThat(ledger.entry(1).refund()).isEqualByComparingTo("0.00");
    }

    @Test
    void shouldFallBackToHeaderPaid_whenPaymentsAreTwiceRefunds() {
        // Paid 80.00, refunded 40.00: running totals 40.00 / 40.00 again add up to the header.
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("40.00"), List.of(
                creationWithRunningTotals(1, "40.00", "40.00"),
                recorded(2, "80.00", "0.00"),
                recorded(3, "0.00", "40.00")));

        assertThat(ledger.amountsConfirmed()).isFalse();
        assertThat(ledger.paid()).isEqualByComparingTo("80.00");
        assertThat(ledger.refunds()).isEqualByComparingTo("40.00");
    }

    @Test
    void shouldReadLinkedAmounts_whenPaymentAndRefundAreSeparateOscar19Rows() {
        // Two correction-page saves: a 60.00 payment and a later 20.00 refund, one key each.
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("40.00"), List.of(
                oscar19(1, BillingONExtDao.KEY_PAYMENT, "60.00"),
                oscar19(2, BillingONExtDao.KEY_REFUND, "20.00")));

        assertThat(ledger.amountsConfirmed()).isTrue();
        assertThat(ledger.paid()).isEqualByComparingTo("60.00");
        assertThat(ledger.refunds()).isEqualByComparingTo("20.00");
    }

    @Test
    void shouldReturnEmptyLedger_forNoPayments() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("0.00"), null);

        assertThat(ledger.entries()).isEmpty();
        assertThat(ledger.netPaid()).isEqualByComparingTo("0.00");
        assertThat(ledger.entry(1)).isNull();
    }

    // -- balance(total): the one balance rule, total - net paid - discounts + credits (#7154 C1).

    private static BillingONPayment withDiscountAndCredit(BillingONPayment row, String discount, String credit) {
        row.setTotal_discount(discount == null ? null : new BigDecimal(discount));
        row.setTotal_credit(credit == null ? null : new BigDecimal(credit));
        return row;
    }

    @Test
    void shouldSubtractPaymentsAndDiscounts_thenAddCredits() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("50.00"), List.of(
                withDiscountAndCredit(recorded(1, "50.00", "0.00"), "25.00", "10.00")));

        assertThat(ledger.balance(new BigDecimal("200.00"))).isEqualTo(new BigDecimal("135.00"));
    }

    @Test
    void shouldTreatNullInputs_asZero() {
        BillingONPayment credit = withDiscountAndCredit(new BillingONPayment(), null, "5.00");
        credit.setTotal_payment(null);
        credit.setTotal_refund(null);
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header(null), List.of(credit));

        assertThat(ledger.balance(null)).isEqualTo(new BigDecimal("5.00"));
    }

    @Test
    void shouldNormalizeBalanceToScaleTwo_withHalfUpRounding() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("0.00"), List.of());

        BigDecimal balance = ledger.balance(new BigDecimal("10.005"));

        assertThat(balance).isEqualByComparingTo("10.01");
        assertThat(balance.scale()).isEqualTo(2);
    }

    @Test
    void shouldReturnNegativeBalance_whenPaymentsExceedTotal() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("30.00"), List.of(recorded(1, "30.00", "0.00")));

        BigDecimal balance = ledger.balance(new BigDecimal("25.00"));

        assertThat(balance).isEqualByComparingTo("-5.00");
        assertThat(balance.scale()).isEqualTo(2);
    }

    @Test
    void shouldSubtractNetPaidAndDiscounts_whenRefundRecorded() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header(null), List.of(
                withDiscountAndCredit(recorded(1, "60.00", "0.00"), "5.00", null),
                recorded(2, "0.00", "10.00")));

        // 100 - (60 - 10) - 5: the refunded 10.00 is owed again.
        assertThat(ledger.balance(new BigDecimal("100.00"))).isEqualTo(new BigDecimal("45.00"));
    }

    @Test
    void shouldAddCredits_toBalance() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header(null), List.of(
                withDiscountAndCredit(recorded(1, "60.00", "0.00"), "5.00", "3.00"),
                recorded(2, "0.00", "10.00")));

        assertThat(ledger.balance(new BigDecimal("100.00"))).isEqualTo(new BigDecimal("48.00"));
    }

    @Test
    void shouldCountUnconfirmedOscar19Refund_inBalance() {
        // The unconfirmed OSCAR 19 entries add up to a 20.00 refund: net paid is the header's 10.00.
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("10.00"), List.of(
                oscar19(1, BillingONExtDao.KEY_REFUND, "5.00"),
                recorded(2, "30.00", "0.00")));

        assertThat(ledger.amountsConfirmed()).isFalse();
        assertThat(ledger.balance(new BigDecimal("50.00"))).isEqualTo(new BigDecimal("40.00"));
    }

    @Test
    void shouldKeepTwoDecimals_whenAmountsHaveMixedScale() {
        BillingONPayment discounted = recorded(1, "60.00", "0");
        discounted.setTotal_discount(new BigDecimal("5.0"));
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header(null), List.of(
                discounted, recorded(2, "0", "10")));

        BigDecimal balance = ledger.balance(new BigDecimal("100"));

        assertThat(balance).isEqualTo(new BigDecimal("45.00"));
        assertThat(balance.toPlainString()).isEqualTo("45.00");
    }

    @Test
    void shouldTreatNullTotal_asZero() {
        BillingPaymentLedger ledger = BillingPaymentLedger.of(header("0.00"), List.of());

        assertThat(ledger.balance(null)).isEqualTo(new BigDecimal("0.00"));
    }
}
