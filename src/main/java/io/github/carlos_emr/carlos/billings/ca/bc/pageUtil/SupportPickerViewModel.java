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
 * Shared immutable view model for the BC billing support lookup popups
 * ({@code billingcodes.jsp}, {@code billingfeeitem.jsp}, {@code bodypart.jsp},
 * {@code icd9.jsp}, and {@code natureinjury.jsp}).
 *
 * @param formName        String validated opener form name ({@code [A-Za-z_][A-Za-z0-9_]*} or empty)
 * @param fieldName       String validated opener field name ({@code [A-Za-z_][A-Za-z0-9_]*} or empty)
 * @param feeFieldName    String validated opener fee field name for fee-item corrections mode
 * @param correctionsMode boolean whether {@code billingfeeitem.jsp} should update fee fields as well as the code
 * @param rows            List of {@link SupportRow} entries matching the lookup query
 * @since 2027-01-01
 */
public record SupportPickerViewModel(
        String formName,
        String fieldName,
        String feeFieldName,
        boolean correctionsMode,
        List<SupportRow> rows) {

    /**
     * Normalizes nullable values and copies the result list for immutability.
     */
    public SupportPickerViewModel {
        formName = formName == null ? "" : formName;
        fieldName = fieldName == null ? "" : fieldName;
        feeFieldName = feeFieldName == null ? "" : feeFieldName;
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * Returns whether both target form and target field names are valid and present.
     *
     * @return boolean {@code true} when a picked code can be written back to the opener form
     */
    public boolean isConfigured() {
        return !formName.isEmpty() && !fieldName.isEmpty();
    }

    /**
     * Single code row displayed by a BC billing support lookup popup.
     *
     * @param code        String selectable code value
     * @param description String code description (service/fee/ICD-9 pickers)
     * @param feeValue    String fee amount string (fee-item picker)
     * @param level1      String hierarchy level 1 (body part / nature of injury pickers)
     * @param level2      String hierarchy level 2 (body part / nature of injury pickers)
     * @param level3      String hierarchy level 3 (body part / nature of injury pickers)
     * @param usageNote   String optional usage note text (body part / nature of injury pickers)
     */
    public record SupportRow(
            String code,
            String description,
            String feeValue,
            String level1,
            String level2,
            String level3,
            String usageNote) {
    }
}
