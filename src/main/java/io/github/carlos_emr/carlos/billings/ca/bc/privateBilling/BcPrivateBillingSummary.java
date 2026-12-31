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
 * Immutable summary row for an unpaid BC private billing statement grouped by patient and recipient.
 *
 * @param demographicNo patient demographic number
 * @param demographicName patient display name
 * @param providerNo billing provider number
 * @param providerName resolved billing provider full name
 * @param recipientId third-party recipient identifier, or {@code ""} when billed to patient
 * @param recipientName third-party recipient name, or {@code ""} when billed to patient
 * @param billingStatus primary billing status code ({@code B}, {@code O}, {@code D}, etc.)
 * @param itemCount count of unpaid private billing items in this group
 * @param balance aggregated unpaid balance across items
 * @param latestBillingDate most recent billing date string in {@code yyyy-MM-dd} format
 * @since 2026-12-19
 */
public record BcPrivateBillingSummary(
        int demographicNo,
        String demographicName,
        String providerNo,
        String providerName,
        String recipientId,
        String recipientName,
        String billingStatus,
        int itemCount,
        BigDecimal balance,
        String latestBillingDate) {

    BcPrivateBillingSummary withProviderName(String name) {
        return new BcPrivateBillingSummary(demographicNo, demographicName, providerNo, name, recipientId, recipientName,
                billingStatus, itemCount, balance, latestBillingDate);
    }
}
