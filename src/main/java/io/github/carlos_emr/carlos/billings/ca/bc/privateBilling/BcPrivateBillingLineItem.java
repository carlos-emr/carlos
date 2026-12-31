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

/**
 * Immutable invoice line item displayed on a BC private billing statement printout.
 *
 * @param billingNo invoice number ({@code billing.billing_no})
 * @param billingmasterNo detail record identifier ({@code billingmaster.billingmaster_no})
 * @param billingDate billing date string
 * @param providerNo billing provider number
 * @param practitionerName resolved practitioner display name
 * @param gstNo practitioner GST registration number, if configured
 * @param serviceCode BC billing service code
 * @param description service description
 * @param gstAmount GST component of the line amount
 * @param amount total billed line amount
 * @param received total payment amount received for this line, without the clinic's own adjustments
 * @param adjustments what the clinic wrote off (positive) or added (negative) itself on this line
 * @since 2026-12-19
 */
public record BcPrivateBillingLineItem(
        int billingNo,
        int billingmasterNo,
        String billingDate,
        String providerNo,
        String practitionerName,
        String gstNo,
        String serviceCode,
        String description,
        BigDecimal gstAmount,
        BigDecimal amount,
        BigDecimal received,
        BigDecimal adjustments) {

    BcPrivateBillingLineItem withPractitionerName(String name) {
        return new BcPrivateBillingLineItem(billingNo, billingmasterNo, billingDate, providerNo, name, gstNo, serviceCode,
                description, gstAmount, amount, received, adjustments);
    }
}
