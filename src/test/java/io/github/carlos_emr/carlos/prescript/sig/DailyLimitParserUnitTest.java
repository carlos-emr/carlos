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

import io.github.carlos_emr.carlos.prescript.sig.DailyLimitParser.DailyLimit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link DailyLimitParser}: written daily ceilings and the check of a dose and a
 * frequency against them.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("DailyLimitParser written daily ceilings")
class DailyLimitParserUnitTest {

    private final DailyLimitParser limits = DailyLimitParser.DEFAULT;

    @Test
    void shouldReadEachCeiling_inReadingOrder() {
        String written = "Take 1-2 tabs Q4H PRN. Max 8 tablets per day. Do not exceed 4 tabs in 24 hours";

        assertThat(limits.limits(written))
                .containsExactly(new DailyLimit("8", "tablets", new TextSpan(23, 44)),
                        new DailyLimit("4", "tabs", new TextSpan(46, 78)));
        assertThat(limits.hasLimit(written)).isTrue();
    }

    @Test
    void shouldReportTheCeilingWhereItIsWritten_afterABoundSetAsideInANote() {
        // The note's "up to twice" is set aside before the ceilings are read; the span of the
        // ceiling after it still indexes the directions as written.
        String written = "Take 1 tab daily, check BP up to twice daily, max 8 tablets per day";

        assertThat(limits.limits(written)).containsExactly(new DailyLimit("8", "tablets", new TextSpan(46, 67)));
        assertThat(written.substring(46, 67)).isEqualTo("max 8 tablets per day");
    }

    @Test
    void shouldReadCeilingWithoutAmount_whenNoAmountADayIsWritten() {
        String written = "Take 1 tab up to twice daily";

        assertThat(limits.limits(written)).containsExactly(new DailyLimit(null, null, new TextSpan(11, 16)));
        assertThat(limits.hasLimit(written)).isTrue();
    }

    @Test
    void shouldIgnoreBound_whenItIsWrittenInsideANote() {
        String written = "Take 1 tab BID x 7 days, check BP up to twice daily";

        assertThat(limits.limits(written)).isEmpty();
        assertThat(limits.hasLimit(written)).isFalse();
    }

    @Test
    void shouldAcceptDose_whenTheDailyTotalStaysWithinEveryCeiling() {
        ExactAmount twoTablets = ExactAmount.parse("2");

        assertThat(limits.within("Take 2 tabs QID. Max 8 tablets per day", twoTablets, "QID")).isTrue();
        assertThat(limits.within("Take 2 tabs QID. Max eight tablets per day", twoTablets, "QID")).isTrue();
        assertThat(limits.within("Take 2 tabs QID x 7 days", twoTablets, "QID")).isTrue();
        assertThat(limits.within("Take 2 tabs QID. Max 6 tablets per day", twoTablets, "QID")).isFalse();
        assertThat(limits.within("Take 2 tabs QID. Max 8 tablets per day. Max 6 tabs a day", twoTablets, "QID"))
                .isFalse();
    }

    @Test
    void shouldRefuseDose_whenACeilingCannotBeChecked() {
        ExactAmount twoTablets = ExactAmount.parse("2");

        assertThat(limits.within("Take 2 tabs BID. Max 4 g per day", twoTablets, "BID")).isFalse();
        assertThat(limits.within("Take 2 tabs BID. Do not exceed the stated dose", twoTablets, "BID")).isFalse();
    }
}
