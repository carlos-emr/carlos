/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.billings.ca.bc.adjust.SelectedBillsForm.Selected;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for numeric lock-order sorting in {@link SelectedBillsForm}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("billing")
class SelectedBillsFormUnitTest {

    @Test
    void shouldSortClaimsNumerically_whenLeadingZerosOrDifferentWidthsArePresent() {
        SelectedBillsForm form = new SelectedBillsForm(List.of("10_2", "2_10", "02_3"));

        assertThat(form.claims()).containsExactly(
                new Selected(2, 3),
                new Selected(2, 10),
                new Selected(10, 2));
    }

    @Test
    void shouldProduceSameOrder_regardlessOfSubmissionOrderOrLeadingZeros() {
        SelectedBillsForm first = new SelectedBillsForm(List.of("10_2", "2_3"));
        SelectedBillsForm second = new SelectedBillsForm(List.of("02_3", "010_02"));

        assertThat(first.claims()).isEqualTo(second.claims());
    }
}
