/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.List;
import java.util.Objects;

/**
 * The form of the payments window. The four lists have one entry for each row, and a row belongs to a service of the
 * invoice.
 *
 * @param status  the status that the invoice gets, null to leave it as it is
 * @param sel     what the amount of the row is: {@code payment}, {@code credit} or {@code refund}
 * @param payment the amount
 * @since 2026-12-29
 */
public record ThirdPartyPaymentForm(Integer billingNo, String paymentDate, Integer paymentType, String status,
                                    List<Integer> itemId, List<String> sel, List<String> payment, List<String> discount,
                                    String carlosFormSubmission) {

    public ThirdPartyPaymentForm {
        itemId = Objects.requireNonNullElse(itemId, List.of());
        sel = Objects.requireNonNullElse(sel, List.of());
        payment = Objects.requireNonNullElse(payment, List.of());
        discount = Objects.requireNonNullElse(discount, List.of());
    }
}
