/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel.ItemSummary;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel.PaymentRow;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Prepares the payments window of a third-party invoice. Every balance is net of refunds, as
 * {@link BillingPaymentLedger#balance} is: a refunded payment is owed again.
 *
 * @since 2026-12-29
 */
@Service
public class BillingOnThirdPartyPaymentsViewModelAssembler {

    private final BillingONCHeader1Dao invoices;
    private final BillingONItemDao items;
    private final BillingONPaymentDao payments;
    private final BillingOnItemPaymentDao itemPayments;
    private final BillingPaymentTypeDao paymentTypes;

    public BillingOnThirdPartyPaymentsViewModelAssembler(BillingONCHeader1Dao invoices, BillingONItemDao items,
                                                         BillingONPaymentDao payments,
                                                         BillingOnItemPaymentDao itemPayments,
                                                         BillingPaymentTypeDao paymentTypes) {
        this.invoices = invoices;
        this.items = items;
        this.payments = payments;
        this.itemPayments = itemPayments;
        this.paymentTypes = paymentTypes;
    }

    /** @return empty when there is no such invoice */
    public Optional<BillingOnThirdPartyPaymentsViewModel> assemble(Integer billingNo) {
        BillingONCHeader1 invoice = invoices.find(billingNo);
        if (invoice == null) {
            return Optional.empty();
        }
        BigDecimal total = Objects.requireNonNullElse(invoice.getTotal(), BigDecimal.ZERO);
        BillingPaymentLedger ledger = BillingPaymentLedger.of(invoice,
                payments.find3rdPartyPaymentsByBillingNoWithExtItems(billingNo));
        List<BillingPaymentType> types = paymentTypes.findAll();
        return Optional.of(new BillingOnThirdPartyPaymentsViewModel(LocalDate.now(ZoneId.systemDefault()).toString(), billingNo,
                items.getActiveBillingItemByCh1Id(billingNo).stream().map(this::summary).toList(),
                rows(ledger, total, types), types, currency(total), currency(ledger.balance(total)),
                !ledger.amountsConfirmed()));
    }

    private ItemSummary summary(BillingONItem item) {
        Optional<BigDecimal> storedFee = fee(item);
        BigDecimal fee = storedFee.orElse(BigDecimal.ZERO);
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal balance = fee;
        for (BillingOnItemPayment payment : itemPayments.getAllByItemId(item.getId())) {
            paid = paid.add(payment.getPaid()).subtract(payment.getCredit());
            balance = balance.subtract(payment.getPaid()).add(payment.getRefund())
                    .subtract(payment.getDiscount()).add(payment.getCredit());
        }
        return new ItemSummary(item.getId(), item.getServiceCode(), BillingMoney.format(fee), currency(paid),
                currency(balance), storedFee.isEmpty());
    }

    /** The fee in cents. One that is not stored counts as zero, one that is not a number is empty. */
    private static Optional<BigDecimal> fee(BillingONItem item) {
        String stored = Objects.toString(item.getFee(), "").trim();
        try {
            BigDecimal fee = stored.isEmpty() ? BigDecimal.ZERO : new BigDecimal(stored);
            return Optional.of(fee.setScale(2, RoundingMode.HALF_UP));
        } catch (NumberFormatException _) {
            MiscUtils.getLogger().warn("The fee of billing item {} is not a number: {}", item.getId(),
                    LogSafe.sanitize(stored));
            return Optional.empty();
        }
    }

    /**
     * Of the payments that OSCAR 19 recorded without a readable amount only the sum is known. It is taken off at the last
     * of them, so that the last row ends with the balance of the invoice.
     */
    private static List<PaymentRow> rows(BillingPaymentLedger ledger, BigDecimal total, List<BillingPaymentType> types) {
        Map<Integer, String> typeNames = types.stream().collect(Collectors.toMap(BillingPaymentType::getId,
                type -> Objects.toString(type.getPaymentType(), "")));
        BigDecimal listed = ledger.entries().stream().map(BillingPaymentLedger.Entry::net)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BillingPaymentLedger.Entry lastOfOscar19 = ledger.entries().stream()
                .filter(BillingPaymentLedger.Entry::recordedByOscar19).reduce((earlier, later) -> later).orElse(null);
        List<PaymentRow> rows = new ArrayList<>();
        BigDecimal balance = total;
        for (BillingPaymentLedger.Entry entry : ledger.entries()) {
            balance = balance.subtract(entry.net()).subtract(entry.discount()).add(entry.credit());
            if (entry == lastOfOscar19) {
                balance = balance.subtract(ledger.netPaid().subtract(listed));
            }
            rows.add(new PaymentRow(entry.payment().getId(), entry.paid().toPlainString(),
                    typeNames.getOrDefault(entry.payment().getPaymentTypeId(), ""),
                    entry.payment().getPaymentDateFormatted(), entry.discount().toPlainString(),
                    entry.credit().toPlainString(), entry.refund().toPlainString(), currency(balance)));
        }
        return rows;
    }

    private static String currency(BigDecimal amount) {
        return NumberFormat.getCurrencyInstance(Locale.CANADA).format(amount);
    }
}
