/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link DispenseCountParser}: written dispensing counts and their conflicts with a
 * proposed quantity.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("DispenseCountParser written dispensing counts")
class DispenseCountParserUnitTest {

    private final DispenseCountParser counts = DispenseCountParser.DEFAULT;

    @Test
    void shouldReportConflict_whenTheProposedQuantityDiffersFromTheWrittenCount() {
        String written = "Take 1 tablet BID x 7 days. Dispense 14 tablets.";

        assertThat(counts.conflicts(written, BigDecimal.valueOf(14), null)).isFalse();
        assertThat(counts.conflicts(written, new BigDecimal("14.0"), "tablets")).isFalse();
        assertThat(counts.conflicts(written, BigDecimal.valueOf(28), null)).isTrue();
        assertThat(counts.conflicts(written, BigDecimal.valueOf(28), "tabs")).isTrue();
    }

    @Test
    void shouldReportNoConflict_whenNothingCountedCanBeCompared() {
        String written = "Take 1 tablet BID x 7 days. Dispense 14 tablets.";

        assertThat(counts.conflicts(written, BigDecimal.valueOf(28), "mL")).isFalse();
        assertThat(counts.conflicts(written, null, null)).isFalse();
        assertThat(counts.conflicts(null, BigDecimal.valueOf(28), null)).isFalse();
        assertThat(counts.conflicts("Take 1 tablet BID x 7 days", BigDecimal.valueOf(28), null)).isFalse();
    }

    @Test
    void shouldReportConflict_whenAnyOfSeveralWrittenCountsDiffers() {
        String written = "Dispense 14 tablets. Take 1 tablet BID x 7 days. Dispense 28 tablets.";

        assertThat(counts.conflicts(written, BigDecimal.valueOf(14), null)).isTrue();
    }

    @Test
    void shouldFindWrittenCount_onlyWhenACountedFormIsDispensed() {
        assertThat(counts.hasWrittenCount("Take 1 cap daily x 30 days. Dispense 30 caps.")).isTrue();
        assertThat(counts.hasWrittenCount("Take 1 tab daily. Dispense 30 tablets for 30 days")).isTrue();
        assertThat(counts.hasWrittenCount("Take 1 tab daily. Dispense as directed.")).isFalse();
        assertThat(counts.hasWrittenCount("Apply BID. Dispense 30 g.")).isFalse();
        assertThat(counts.hasWrittenCount(null)).isFalse();
    }

    @Test
    void shouldReportNoDispenseConflict_whenDirectionsExceedTheBound() {
        String under = "Take 1 tablet BID. Dispense 7 tablets.";
        String over = under + " Counsel.".repeat(1_000);

        assertThat(counts.conflicts(under, BigDecimal.valueOf(14), null)).isTrue();
        assertThat(counts.conflicts(over, BigDecimal.valueOf(14), null)).isFalse();
    }
}
