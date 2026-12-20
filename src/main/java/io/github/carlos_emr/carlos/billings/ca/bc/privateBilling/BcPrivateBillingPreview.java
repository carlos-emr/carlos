/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import java.util.List;

/**
 * Immutable print-preview payload representing a single patient/recipient BC private billing statement.
 *
 * @param demographicNo patient demographic number
 * @param patientName patient display name
 * @param patientAddress patient street address
 * @param patientCity patient city
 * @param patientProvince patient province
 * @param patientPostal patient postal code
 * @param patientDob formatted patient date of birth
 * @param recipient resolved billing recipient details
 * @param clinic resolved clinic header/footer display block
 * @param payeeInfo resolved payee text for payment instructions
 * @param displayClinicInfo whether clinic details should be printed beneath the payee text
 * @param items immutable list of invoice line items
 * @param totals exact {@link BigDecimal}-backed financial summary
 * @since 2026-12-19
 */
public record BcPrivateBillingPreview(
        int demographicNo,
        String patientName,
        String patientAddress,
        String patientCity,
        String patientProvince,
        String patientPostal,
        String patientDob,
        BcPrivateBillingRecipient recipient,
        BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock clinic,
        String payeeInfo,
        boolean displayClinicInfo,
        List<BcPrivateBillingLineItem> items,
        BcPrivateBillingTotals totals) {

    /**
     * Compact constructor defensively copying the line item list.
     */
    public BcPrivateBillingPreview {
        items = items != null ? List.copyOf(items) : List.of();
    }
}
