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

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;

import io.github.carlos_emr.DateInMonthTable;

/**
 * Builds {@link BcBillingCalendarPopupViewModel} from request parameters for the BC billing date picker popup.
 *
 * @since 2027-01-01
 */
public final class BcBillingCalendarPopupViewModelAssembler {

    private BcBillingCalendarPopupViewModelAssembler() {
    }

    /**
     * Resolves the requested month (applying {@code delta}) and constructs the 7-column week grid.
     * Falls back to the current month when {@code year} or {@code month} is outside valid calendar bounds.
     *
     * @param year       int requested year (0 or negative defaults to current year)
     * @param month      int requested 1-based month (outside 1..12 defaults to current month)
     * @param delta      int month offset to apply
     * @param type       String popup mode ({@code "admission"}, {@code "service"}, or blank)
     * @param returnForm String target form name in opener window
     * @param returnItem String target field name in opener window
     * @return BcBillingCalendarPopupViewModel immutable view model for the popup JSP
     */
    public static BcBillingCalendarPopupViewModel assemble(int year, int month, int delta,
            String type, String returnForm, String returnItem) {
        GregorianCalendar now;
        if (year <= 0 || month <= 0 || month > 12) {
            now = new GregorianCalendar();
            now.set(Calendar.DAY_OF_MONTH, 1);
        } else {
            now = new GregorianCalendar(year, month - 1, 1);
        }
        now.add(Calendar.MONTH, delta);
        int resolvedYear = now.get(Calendar.YEAR);
        int resolvedMonth = now.get(Calendar.MONTH) + 1;

        DateInMonthTable monthTable = new DateInMonthTable(resolvedYear, resolvedMonth - 1, 1);
        int[][] dateGrid = monthTable.getMonthDateGrid();
        List<List<Integer>> weeks = new ArrayList<>(dateGrid.length);
        for (int[] row : dateGrid) {
            List<Integer> cells = new ArrayList<>(7);
            for (int day = 0; day < 7; day++) {
                cells.add(row[day]);
            }
            weeks.add(cells);
        }

        return new BcBillingCalendarPopupViewModel(resolvedYear, resolvedMonth, type, returnForm, returnItem, weeks);
    }
}
