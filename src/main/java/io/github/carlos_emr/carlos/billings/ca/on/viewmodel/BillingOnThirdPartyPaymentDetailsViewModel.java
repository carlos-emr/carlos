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
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import java.util.List;

/**
 * What the window with one payment of a third-party invoice ({@code billingON3rdViewPayment.jsp}) shows.
 *
 * @param items how the payment is divided among the services of the invoice
 * @since 2026-12-29
 */
public record BillingOnThirdPartyPaymentDetailsViewModel(String paymentDate, String paymentType, Amounts total,
                                                         List<ItemPayment> items) {

    public record Amounts(String paid, String discount, String credit, String refund) {
    }

    public record ItemPayment(String patientName, Integer invoiceNo, String serviceCode, Amounts amounts) {
    }
}
