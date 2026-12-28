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
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Immutable financial summary computed with exact {@link BigDecimal} arithmetic
 * for a BC private billing statement printout.
 *
 * @param subtotal sum of {@code (lineAmount - lineGst)} across line items
 * @param totalGst sum of {@code lineGst} across line items
 * @param grandTotal sum of {@code lineAmount} across line items
 * @param totalPayments sum of {@code lineReceived} across line items
 * @param refunds total refunds applied (currently zero)
 * @param adjustments sum of what the clinic wrote off (positive) or added (negative) itself
 * @param balance remaining balance ({@code grandTotal - totalPayments - adjustments})
 * @since 2026-12-19
 */
public record BcPrivateBillingTotals(
        BigDecimal subtotal,
        BigDecimal totalGst,
        BigDecimal grandTotal,
        BigDecimal totalPayments,
        BigDecimal refunds,
        BigDecimal adjustments,
        BigDecimal balance) {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    /**
     * Computes financial totals from a list of private billing line items.
     *
     * @param items statement line items (may be null or empty)
     * @return computed {@link BcPrivateBillingTotals} scaled to two decimal places
     */
    public static BcPrivateBillingTotals fromLineItems(List<BcPrivateBillingLineItem> items) {
        BigDecimal subtotal = ZERO;
        BigDecimal totalGst = ZERO;
        BigDecimal grandTotal = ZERO;
        BigDecimal totalPayments = ZERO;
        BigDecimal adjustments = ZERO;

        if (items != null) {
            for (BcPrivateBillingLineItem item : items) {
                if (item == null) {
                    continue;
                }
                BigDecimal amount = item.amount() != null ? item.amount() : ZERO;
                BigDecimal gst = item.gstAmount() != null ? item.gstAmount() : ZERO;
                BigDecimal received = item.received() != null ? item.received() : ZERO;
                subtotal = subtotal.add(amount.subtract(gst));
                totalGst = totalGst.add(gst);
                grandTotal = grandTotal.add(amount);
                totalPayments = totalPayments.add(received);
                adjustments = adjustments.add(item.adjustments() != null ? item.adjustments() : ZERO);
            }
        }

        BigDecimal balance = grandTotal.subtract(totalPayments).subtract(adjustments);
        return new BcPrivateBillingTotals(
                subtotal.setScale(2, RoundingMode.HALF_UP),
                totalGst.setScale(2, RoundingMode.HALF_UP),
                grandTotal.setScale(2, RoundingMode.HALF_UP),
                totalPayments.setScale(2, RoundingMode.HALF_UP),
                ZERO,
                adjustments.setScale(2, RoundingMode.HALF_UP),
                balance.setScale(2, RoundingMode.HALF_UP));
    }
}
