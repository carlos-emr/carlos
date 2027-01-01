/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/billingCalendarPopup.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * Immutable view model for {@code billing/CA/BC/billingCalendarPopup.jsp}.
 *
 * @param year       int resolved calendar year after applying month delta
 * @param month      int resolved calendar month (1-12) after applying month delta
 * @param type       String popup mode ({@code "admission"}, {@code "service"}, or empty/multi-field)
 * @param returnForm String target form name in opener window for multi-field mode
 * @param returnItem String target field name in opener window for multi-field mode
 * @param weeks      List of 7-cell week rows; day value {@code 0} represents a blank cell
 * @since 2027-01-01
 */
public record BcBillingCalendarPopupViewModel(
        int year,
        int month,
        String type,
        String returnForm,
        String returnItem,
        List<List<Integer>> weeks) {

    public BcBillingCalendarPopupViewModel {
        type = type == null ? "" : type;
        returnForm = returnForm == null ? "anyThing" : returnForm;
        returnItem = returnItem == null ? "anyname" : returnItem;
        weeks = weeks == null ? List.of() : weeks.stream().map(List::copyOf).toList();
    }

    /**
     * Returns the click mode consumed by {@code billingCalendarPopup.js}.
     *
     * @return String one of {@code "admission"}, {@code "service"}, or {@code "multi"}
     */
    public String mode() {
        if ("admission".equals(type)) {
            return "admission";
        }
        if ("service".equals(type)) {
            return "service";
        }
        return "multi";
    }
}
