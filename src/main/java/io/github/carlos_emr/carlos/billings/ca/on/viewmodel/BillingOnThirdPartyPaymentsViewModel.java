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
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;

/**
 * What the payments window of a third-party invoice ({@code billingON3rdPayments.jsp}) shows. The amounts are complete
 * texts with sign and currency.
 *
 * @param today              the payment date that the form offers
 * @param items              the services of the invoice, each with a row in the form
 * @param amountsUnconfirmed whether some payments are listed without an amount, because the stored records do not
 *                           confirm it. The balances count what these payments add up to
 * @since 2026-04-25
 */
public record BillingOnThirdPartyPaymentsViewModel(String today, int billingNo, List<ItemSummary> items,
                                                   List<PaymentRow> payments, List<BillingPaymentType> paymentTypes,
                                                   String totalDisplay, String balanceDisplay,
                                                   boolean amountsUnconfirmed) {

    /**
     * @param feeUnreadable whether the stored fee is not a number; it then counts as zero
     */
    public record ItemSummary(int id, String serviceCode, String fee, String paidDisplay, String balanceDisplay,
                              boolean feeUnreadable) {
    }

    /**
     * @param balanceDisplay what is still owed after this payment
     */
    public record PaymentRow(int id, String paid, String paymentType, String paymentDate, String discount, String credit,
                             String refund, String balanceDisplay) {
    }
}
