/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.commn.dao;

import java.math.BigDecimal;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.BillingOnItemPayment;

public interface BillingOnItemPaymentDao extends AbstractDao<BillingOnItemPayment> {
    BillingOnItemPayment findByPaymentIdAndItemId(int paymentId, int itemId);

    List<BillingOnItemPayment> getAllByItemId(int itemId);

    List<BillingOnItemPayment> getItemsByPaymentId(int paymentId);

    /**
     * Whether a payment links to an allocation whose invoice or actual item owner does not match.
     * An unset legacy invoice/item reference requires the other reference to confirm ownership.
     */
    boolean hasUnownedAllocationForPayment(int paymentId, int billingNo);

    int deleteByPaymentId(int paymentId);

    /**
     * Sums what was paid on one claim item, net of refunds.
     *
     * @param itemId the {@code billing_on_item} id
     * @return paid minus refund at scale 2; {@code 0.00} when the item has no payment rows
     */
    BigDecimal getNetAmountPaidByItemId(int itemId);

    List<BillingOnItemPayment> getItemPaymentByInvoiceNoItemId(Integer ch1_id, Integer item_id);

    List<BillingOnItemPayment> findByBillingNo(int billingNo);

    List<BillingOnItemPayment> findByBillingNos(List<Integer> billingNos);

    public static BigDecimal calculateItemPaymentTotal(List<BillingOnItemPayment> paymentRecords) {

        BigDecimal paidTotal = new BigDecimal("0.00");
        for (BillingOnItemPayment bPay : paymentRecords) {
            BigDecimal amtPaid = bPay.getPaid();
            paidTotal = paidTotal.add(amtPaid);
        }

        return paidTotal;
    }

    public static BigDecimal calculateItemRefundTotal(List<BillingOnItemPayment> paymentRecords) {

        BigDecimal refundTotal = new BigDecimal("0.00");
        for (BillingOnItemPayment bPay : paymentRecords) {
            BigDecimal amtRefunded = bPay.getRefund();
            refundTotal = refundTotal.add(amtRefunded);
        }

        return refundTotal;
    }
}
