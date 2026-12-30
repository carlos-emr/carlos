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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link BillingCorrectionService#lineTotalForChangedUnits}: the line total a
 * correction stores when it changes an item's unit count. The save path itself is covered in
 * {@code BillingCorrectionServiceIntegrationTest}.
 */
@DisplayName("BillingCorrectionService line total for a changed unit count")
@Tag("unit")
@Tag("billing")
class BillingCorrectionServiceLineTotalUnitTest {

    @ParameterizedTest(name = "{0} for {1} units, posted unchanged, at {2} units = {3}")
    @CsvSource({
            "20.00, 2, 3, 30.00",
            "10.00, 3, 2, 6.67",
            "10.01, 6, 3, 5.01",
            "10.01, 1.5, 0.75, 5.01",
            "12.91, 1, 4, 51.64",
            "45.00, 3, 1, 15.00",
    })
    void shouldScaleTheStoredUnitFee_whenThePostedAmountIsTheStoredTotal(
            String stored, String storedUnits, String newUnits, String expected) {
        assertThat(BillingCorrectionService.lineTotalForChangedUnits(stored, storedUnits, stored, newUnits))
                .isEqualTo(expected);
    }

    @Test
    void shouldTreatAnEquivalentAmountAsUnchanged_whenItIsWrittenDifferently() {
        assertThat(BillingCorrectionService.lineTotalForChangedUnits("20.00", "2", "20", "3"))
                .isEqualTo("30.00");
    }

    @Test
    void shouldKeepTheTypedAmount_whenItDiffersFromTheStoredTotal() {
        assertThat(BillingCorrectionService.lineTotalForChangedUnits("20.00", "2", "33.00", "3"))
                .isEqualTo("33.00");
    }

    @ParameterizedTest(name = "stored {0} for {1} units")
    @CsvSource({
            "20.00, 0",
            "20.00, x",
            "abc, 2",
    })
    void shouldKeepThePostedAmount_whenTheStoredTotalCannotBeDividedByItsUnits(String stored, String storedUnits) {
        assertThat(BillingCorrectionService.lineTotalForChangedUnits(stored, storedUnits, "20.00", "3"))
                .isEqualTo("20.00");
    }

    @Test
    void shouldKeepThePostedAmount_whenAValueIsMissing() {
        assertThat(BillingCorrectionService.lineTotalForChangedUnits(null, "2", "20.00", "3")).isEqualTo("20.00");
        assertThat(BillingCorrectionService.lineTotalForChangedUnits("20.00", "2", null, "3")).isNull();
    }
}
