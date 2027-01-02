/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.prescript.util.DrugPriceEstimate;

/**
 * Immutable page model for {@code WEB-INF/jsp/{rx,carlosrx}/DrugPrice.jsp}.
 *
 * @param available boolean {@code true} when a drug price estimate could be computed
 * @param perUnit boolean {@code true} when no dispense quantity was supplied and the amount is per unit
 * @param amount String formatted dollar amount for display
 * @param quantity String formatted dispense quantity when not per unit, otherwise {@code null}
 * @param combined String formatted {@code amount/quantity} display string when quantity is present
 * @since 2027-01-01
 */
public record DrugPriceViewModel(
        boolean available,
        boolean perUnit,
        String amount,
        String quantity,
        String combined) {

    /**
     * Builds a view model from a calculated {@link DrugPriceEstimate}.
     *
     * @param estimate DrugPriceEstimate calculated estimate, or {@code null} when unavailable
     * @return DrugPriceViewModel ready for JSTL rendering
     */
    public static DrugPriceViewModel from(DrugPriceEstimate estimate) {
        if (estimate == null) {
            return new DrugPriceViewModel(false, false, "", null, "");
        }
        boolean isPerUnit = estimate.quantity() == null;
        String combinedText = isPerUnit ? "" : estimate.amount() + "/" + estimate.quantity();
        return new DrugPriceViewModel(true, isPerUnit, estimate.amount(), estimate.quantity(), combinedText);
    }
}
