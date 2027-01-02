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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * View model for the BC bill creation review page ({@code billing/CA/BC/billingCreated.jsp}).
 *
 * @param billingProviderName     String formatted name of the billing provider
 * @param appointmentProviderName String formatted name of the appointment provider
 * @param creatorName             String formatted name of the bill creator
 * @param afterHoursLabel         String display label for the after-hours flag
 * @param referral1Label          String label for referral slot 1 ({@code Referred To:}, {@code Referred By:}, or empty)
 * @param referral1Name           String formatted name of referral doctor 1
 * @param referral1Bracketed      String referral doctor 1 number wrapped in parentheses, or empty
 * @param referral2Label          String label for referral slot 2
 * @param referral2Name           String formatted name of referral doctor 2
 * @param referral2Bracketed      String referral doctor 2 number wrapped in parentheses, or empty
 * @param privateBill             boolean true when the bill type is private ({@code Pri})
 * @param items                   List of bill line items
 * @param dxRows                  List of non-empty diagnostic code rows with descriptions
 * @since 2027-01-01
 */
public record BillingCreatedViewModel(
        String billingProviderName,
        String appointmentProviderName,
        String creatorName,
        String afterHoursLabel,
        String referral1Label,
        String referral1Name,
        String referral1Bracketed,
        String referral2Label,
        String referral2Name,
        String referral2Bracketed,
        boolean privateBill,
        List<BillItemRow> items,
        List<DxRow> dxRows) {

    /**
     * Copies lists so the view model remains immutable.
     */
    public BillingCreatedViewModel {
        items = items == null ? List.of() : List.copyOf(items);
        dxRows = dxRows == null ? List.of() : List.copyOf(dxRows);
    }

    /**
     * Single service line displayed on the bill review page.
     *
     * @param serviceCode   String service code
     * @param description   String service description
     * @param unit          String billed unit count
     * @param dispPrice     String editable displayed unit price
     * @param dispLineTotal String displayed line total (including GST for taxable private lines)
     */
    public record BillItemRow(
            String serviceCode,
            String description,
            String unit,
            String dispPrice,
            String dispLineTotal) {
    }

    /**
     * Diagnostic code and description row.
     *
     * @param code        String diagnostic code
     * @param description String diagnostic code description
     */
    public record DxRow(String code, String description) {
    }
}
