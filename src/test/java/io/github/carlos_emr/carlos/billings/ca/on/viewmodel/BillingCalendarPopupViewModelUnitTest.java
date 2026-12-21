/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit coverage for {@code BillingCalendarPopupViewModel} popup-row presentation values. */
@DisplayName("BillingCalendarPopupViewModel")
@Tag("unit")
@Tag("billing")
class BillingCalendarPopupViewModelUnitTest {

    @Test
    void shouldTreatNullWeekCells_asEmptyImmutableList() {
        BillingCalendarPopupViewModel.WeekRow row =
                new BillingCalendarPopupViewModel.WeekRow(null);

        assertThat(row.cells()).isEmpty();
        assertThatThrownBy(() -> row.cells().add(new BillingCalendarPopupViewModel.DayCell(1)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldRejectMonthOutsideCalendarRange_whenBuildingModel() {
        assertThatThrownBy(() -> BillingCalendarPopupViewModel.builder()
                .year(2026)
                .month(13)
                .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("month");
    }

    @Test
    void shouldRejectYearOutsideSupportedRange_whenBuildingModel() {
        assertThatThrownBy(() -> BillingCalendarPopupViewModel.builder()
                .year(1899)
                .month(1)
                .build())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("year");
    }
}
