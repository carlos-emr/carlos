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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentDetailsViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentDetailsViewModel.Amounts;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentDetailsViewModel.ItemPayment;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingOnItemPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;

/**
 * Prepares the window with one payment of a third-party invoice.
 *
 * @since 2026-12-29
 */
@Service
public class BillingOnThirdPartyPaymentDetailsViewModelAssembler {

    private final BillingONCHeader1Dao invoices;
    private final BillingONItemDao items;
    private final BillingONPaymentDao payments;
    private final BillingOnItemPaymentDao itemPayments;
    private final BillingPaymentTypeDao paymentTypes;

    public BillingOnThirdPartyPaymentDetailsViewModelAssembler(BillingONCHeader1Dao invoices, BillingONItemDao items,
                                                               BillingONPaymentDao payments,
                                                               BillingOnItemPaymentDao itemPayments,
                                                               BillingPaymentTypeDao paymentTypes) {
        this.invoices = invoices;
        this.items = items;
        this.payments = payments;
        this.itemPayments = itemPayments;
        this.paymentTypes = paymentTypes;
    }

    /** @return empty when there is no such payment */
    public Optional<BillingOnThirdPartyPaymentDetailsViewModel> assemble(Integer paymentId) {
        BillingONPayment payment = payments.find(paymentId);
        if (payment == null) {
            return Optional.empty();
        }
        BillingPaymentType type = paymentTypes.find(payment.getPaymentTypeId());
        List<ItemPayment> shares = new ArrayList<>();
        for (BillingOnItemPayment share : itemPayments.getItemsByPaymentId(paymentId)) {
            BillingONItem item = items.find(share.getBillingOnItemId());
            if (item != null) {
                BillingONCHeader1 invoice = invoices.find(share.getCh1Id());
                shares.add(new ItemPayment(invoice == null ? "" : invoice.getDemographicName(), share.getCh1Id(),
                        item.getServiceCode(),
                        amounts(share.getPaid(), share.getDiscount(), share.getCredit(), share.getRefund())));
            }
        }
        return Optional.of(new BillingOnThirdPartyPaymentDetailsViewModel(payment.getPaymentDateFormatted(),
                type == null ? "" : Objects.toString(type.getPaymentType(), ""), total(payment), shares));
    }

    /**
     * A payment that OSCAR 19's correction page recorded has zero totals and its amount on a linked row, so the amounts
     * come from the ledger of the invoice.
     */
    private Amounts total(BillingONPayment payment) {
        Integer billingNo = payment.getBillingNo();
        BillingONCHeader1 invoice = billingNo == null ? null : invoices.find(billingNo);
        BillingPaymentLedger.Entry entry = invoice == null ? null : BillingPaymentLedger.of(invoice,
                payments.find3rdPartyPaymentsByBillingNoWithExtItems(billingNo)).entry(payment.getId());
        return entry == null
                ? amounts(payment.getTotal_payment(), payment.getTotal_discount(), payment.getTotal_credit(),
                        payment.getTotal_refund())
                : amounts(entry.paid(), entry.discount(), entry.credit(), entry.refund());
    }

    private static Amounts amounts(BigDecimal paid, BigDecimal discount, BigDecimal credit, BigDecimal refund) {
        return new Amounts(BillingMoney.format(paid), BillingMoney.format(discount), BillingMoney.format(credit),
                BillingMoney.format(refund));
    }
}
