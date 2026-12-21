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

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit coverage for {@code BillingReportCenterViewModel} tab/filter presentation contracts. */
@DisplayName("BillingReportCenterViewModel")
@Tag("unit")
@Tag("billing")
class BillingReportCenterViewModelUnitTest {

    @Test
    void shouldDefensivelyCopyProviderRows_forImmutableModel() {
        List<BillingReportCenterViewModel.ProviderRow> rows = new ArrayList<>();
        rows.add(new BillingReportCenterViewModel.ProviderRow("ohip", "First", "Last"));

        BillingReportCenterViewModel model = BillingReportCenterViewModel.builder()
                .providerRows(rows)
                .build();

        rows.clear();

        assertThat(model.getProviderRows()).hasSize(1);
        assertThatThrownBy(() -> model.getProviderRows()
                .add(new BillingReportCenterViewModel.ProviderRow("x", "y", "z")))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
