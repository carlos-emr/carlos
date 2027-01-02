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
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel.ItemSummary;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel.PaymentRow;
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

/** What the payments window shows is still owed, for the invoice, for each payment and for each service. */
@Tag("unit")
@Tag("billing")
class BillingOnThirdPartyPaymentsViewModelAssemblerUnitTest {

    private static final Integer INVOICE = 42;

    private final BillingONCHeader1Dao invoices = mock(BillingONCHeader1Dao.class);
    private final BillingONItemDao items = mock(BillingONItemDao.class);
    private final BillingONPaymentDao payments = mock(BillingONPaymentDao.class);
    private final BillingOnItemPaymentDao itemPayments = mock(BillingOnItemPaymentDao.class);
    private final BillingPaymentTypeDao paymentTypes = mock(BillingPaymentTypeDao.class);
    private final BillingOnThirdPartyPaymentsViewModelAssembler assembler =
            new BillingOnThirdPartyPaymentsViewModelAssembler(invoices, items, payments, itemPayments, paymentTypes);

    @Test
    void shouldShowNothing_forAnUnknownInvoice() {
        assertThat(assembler.assemble(INVOICE)).isEmpty();
    }

    @Test
    void shouldOfferTodayAndTheWholeAmount_whenNothingIsPaid() {
        BillingOnThirdPartyPaymentsViewModel window = window(invoice("100.00", "0.00"));

        assertThat(window.today()).isEqualTo(LocalDate.now().toString());
        assertThat(window.billingNo()).isEqualTo(42);
        assertThat(window.totalDisplay()).isEqualTo("$100.00");
        assertThat(window.balanceDisplay()).isEqualTo("$100.00");
        assertThat(window.payments()).isEmpty();
        assertThat(window.amountsUnconfirmed()).isFalse();
    }

    @Test
    void shouldAddARefundToWhatIsOwed_afterADiscountedPayment() {
        BillingPaymentType cheque = new BillingPaymentType();
        cheque.setId(3);
        cheque.setPaymentType("FAKE cheque");
        when(paymentTypes.findAll()).thenReturn(List.of(cheque));
        BillingONPayment paid = payment(1, "60.00");
        paid.setTotal_discount(new BigDecimal("5.0"));
        paid.setPaymentTypeId(3);
        BillingONPayment refunded = payment(2, "0.00");
        refunded.setTotal_refund(new BigDecimal("10"));

        BillingOnThirdPartyPaymentsViewModel window = window(invoice("100", "50.00"), paid, refunded);

        assertThat(window.balanceDisplay()).isEqualTo("$45.00");
        assertThat(window.payments()).extracting(PaymentRow::balanceDisplay).containsExactly("$35.00", "$45.00");
        assertThat(window.payments()).extracting(PaymentRow::paymentType).containsExactly("FAKE cheque", "");
        assertThat(window.payments().getFirst().discount()).isEqualTo("5.00");
        assertThat(window.payments().getLast().refund()).isEqualTo("10.00");
    }

    /** OSCAR 19 rewrote the linked amounts with running totals, so the two payments of 70 cannot both be right. */
    @Test
    void shouldEndAtTheBalanceOfTheInvoice_whenAmountsAreUnconfirmed() {
        BillingOnThirdPartyPaymentsViewModel window = window(invoice("100.00", "90.00"),
                oscar19(1, BillingONExtDao.KEY_PAYMENT, "70.00"), oscar19(2, BillingONExtDao.KEY_PAYMENT, "70.00"),
                payment(3, "20.00"));

        assertThat(window.amountsUnconfirmed()).isTrue();
        assertThat(window.balanceDisplay()).isEqualTo("$10.00");
        assertThat(window.payments()).extracting(PaymentRow::balanceDisplay)
                .containsExactly("$100.00", "$30.00", "$10.00");
        assertThat(window.payments()).extracting(PaymentRow::paid).containsExactly("0.00", "0.00", "20.00");
    }

    @Test
    void shouldAddNothing_whenTheOtherPaymentsExplainTheWholePaidAmount() {
        BillingOnThirdPartyPaymentsViewModel window = window(invoice("100.00", "20.00"),
                oscar19(1, BillingONExtDao.KEY_PAYMENT, "70.00"), payment(2, "20.00"));

        assertThat(window.amountsUnconfirmed()).isTrue();
        assertThat(window.payments()).extracting(PaymentRow::balanceDisplay).containsExactly("$100.00", "$80.00");
    }

    @Test
    void shouldShowTheAmounts_whenThoseOfOscar19AddUp() {
        BillingOnThirdPartyPaymentsViewModel window = window(invoice("100.00", "70.00"),
                oscar19(1, BillingONExtDao.KEY_PAYMENT, "50.00"), payment(2, "20.00"));

        assertThat(window.amountsUnconfirmed()).isFalse();
        assertThat(window.payments()).extracting(PaymentRow::paid).containsExactly("50.00", "20.00");
        assertThat(window.payments()).extracting(PaymentRow::balanceDisplay).containsExactly("$50.00", "$30.00");
    }

    @Test
    void shouldCountRefundsAndCredits_inTheBalanceOfAService() {
        storedItem(7, "A001A", " 100 ");
        when(itemPayments.getAllByItemId(7)).thenReturn(List.of(share("60.00", "5.0", "0", "10"), share("0", "0", "2.50", "0")));

        assertThat(window(invoice("100.00", "50.00")).items())
                .containsExactly(new ItemSummary(7, "A001A", "100.00", "$57.50", "$47.50", false));
    }

    @Test
    void shouldRoundTheFeeBeforeTheBalance_forAFeeWithATenthOfACent() {
        storedItem(7, "A001A", "12.345");

        assertThat(window(invoice("12.35", "0.00")).items())
                .containsExactly(new ItemSummary(7, "A001A", "12.35", "$0.00", "$12.35", false));
    }

    @ParameterizedTest
    @CsvSource({"not-money, true", "'', false", ", false"})
    void shouldCountTheFeeAsZeroAndMarkIt_whenItIsNotANumber(String fee, boolean unreadable) {
        storedItem(7, "A001A", fee);
        when(itemPayments.getAllByItemId(7)).thenReturn(List.of(share("5.00", "0", "0", "0")));

        assertThat(window(invoice("100.00", "0.00")).items())
                .containsExactly(new ItemSummary(7, "A001A", "0.00", "$5.00", "-$5.00", unreadable));
    }

    @Test
    void shouldShowDollars_whateverTheLanguageOfTheServer() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.ENGLISH);
            assertThat(window(invoice("1234.50", "0.00")).totalDisplay()).isEqualTo("$1,234.50");
        } finally {
            Locale.setDefault(before);
        }
    }

    private BillingOnThirdPartyPaymentsViewModel window(BillingONCHeader1 invoice, BillingONPayment... recorded) {
        when(invoices.find(INVOICE)).thenReturn(invoice);
        when(payments.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(recorded));
        return assembler.assemble(INVOICE).orElseThrow();
    }

    private void storedItem(int id, String serviceCode, String fee) {
        BillingONItem item = mock(BillingONItem.class);
        when(item.getId()).thenReturn(id);
        when(item.getServiceCode()).thenReturn(serviceCode);
        when(item.getFee()).thenReturn(fee);
        when(items.getActiveBillingItemByCh1Id(42)).thenReturn(List.of(item));
    }

    private static BillingOnItemPayment share(String paid, String discount, String credit, String refund) {
        BillingOnItemPayment share = new BillingOnItemPayment();
        share.setPaid(new BigDecimal(paid));
        share.setDiscount(new BigDecimal(discount));
        share.setCredit(new BigDecimal(credit));
        share.setRefund(new BigDecimal(refund));
        return share;
    }
}
