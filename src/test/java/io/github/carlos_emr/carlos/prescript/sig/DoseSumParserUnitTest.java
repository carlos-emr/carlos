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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link DoseSumParser}: what stands beside a dose to show how it is made up. It has to add up, and it
 * never adds a second dose.
 *
 * @since 2026-12-23
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("DoseSumParser: sums, totals and other tablets beside a dose")
class DoseSumParserUnitTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 2 tabs (250 mg x 2 = 500 mg) BID x 7 days",
        "Take 2 tabs (2 x 250 mg = 500 mg) BID x 7 days",
        "Take 2 tabs (2 x 250 mg) BID x 7 days",
        "Take 2 tabs = 500 mg BID x 7 days",
        "Take 2 tabs of 250 mg (500 mg) BID x 7 days",
        "Take 2 tabs (500 mg total) BID x 7 days",
        "Take 2 tabs (each tablet contains 250 mg) BID x 7 days",
        "Take 2 tabs (1 tab = 250 mg) BID x 7 days",
        "Take 2 tabs BID (250 mg x 2 = 500 mg) x 7 days",
        "Take 2 (500 mg) BID x 7 days",
        "Take 2 for a total of 500 mg BID x 7 days",
        "Take 500 mg (2 tabs) BID x 7 days",
        "Take 500 mg (2 x 250 mg) BID x 7 days",
        "Take 500 mg (using 250 mg tabs) BID x 7 days",
        "Take 250 mg x 2 = 500 mg BID x 7 days",
        "Take 500 mg = 2 tabs BID x 7 days"})
    void shouldCountTheUnits_whenTheSumAddsUp(String written) {
        assertThat(quantity(written, "250mg")).isEqualTo(28);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 2 tabs (250 mg x 2 = 750 mg) BID x 7 days",
        "Take 2 tabs (3 x 250 mg) BID x 7 days",
        "Take 2 tabs = 750 mg BID x 7 days",
        "Take 2 tabs BID (2 x 250 mg = 750 mg) x 7 days",
        "Take 2 tabs (total 250 mg) BID x 7 days",
        "Take 500 mg (3 tabs) BID x 7 days",
        "Take 500 mg (3 x 250 mg) BID x 7 days",
        "Take 250 mg x 2 = 750 mg BID x 7 days"})
    void shouldNotCount_whenTheSumDoesNotAddUp(String written) {
        assertThat(quantity(written, "250mg")).isZero();
    }

    /** {@code x 1} says one tablet each time, never how long. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 250 mg x 1 po BID x 7 days",
        "Take 250 mg x 1 = 250 mg BID x 7 days",
        "Take 1 tab (250 mg x 1 = 250 mg) BID x 7 days"})
    void shouldNotAddADose_forTimesOne(String written) {
        assertThat(quantity(written, "250mg")).isEqualTo(14);
    }

    /** A larger total may include tablets of another strength. A smaller one, or one for the day, has to agree. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab (total dose 75 mg) daily x 30 days                  | 30",
        "Take 1 tab daily x 30 days for a total of 75 mg                | 30",
        "Take 1 tab daily, total daily dose 75 mg, x 30 days            | 30",
        "Take 2 tabs for a total of 100 mg daily x 30 days              | 60",
        "Take 1 tab for a total of 75 mg daily x 30 days                | 0",
        "Take 1 tab (total dose 25 mg) daily x 30 days                  | 0",
        "Take 2 tabs BID (200 mg/day) x 30 days                         | 120",
        "Take 2 tabs BID = 200 mg daily x 30 days                       | 120",
        "Take 2 tabs BID = 300 mg daily x 30 days                       | 0",
        "Take 2 tabs qam and 1 tab qhs = 150 mg/day x 30 days           | 90"})
    void shouldCompareATotal_withWhatTheTabletsHold(String written, int quantity) {
        assertThat(quantity(written, "50mg")).isEqualTo(quantity);
    }

    /** Only this product's tablets are counted, and what the other one leaves of the total has to fit them. */
    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab with 25 mg tab daily x 30 days                      | 50mg | 30",
        "Take 1 tab along with a 25 mg tab to equal 75 mg daily x 30 days | 50mg | 30",
        "Take 1 tab with 25 mg tab for a total dose of 75 mg daily x 30 days | 50mg | 30",
        "Take 1 tab (50 mg) + 25 mg tab = 75 mg daily x 30 days         | 50mg | 30",
        "Take one 50 mg tablet with one 25 mg tablet daily x 30 days    | 50mg | 30",
        "Take 1 tab with 25 mg tab to equal 75 mg daily x 30 days       | 25mg | 0",
        "Take 1 tab with 25 mg tab to equal 100 mg daily x 30 days      | 50mg | 0",
        "Take 100 mcg with 25 mcg tab daily x 30 days                   | 25mcg | 0",
        "Take 2 tabs with 25 mg tab daily x 30 days                     | 25mg | 0",
        "Take 1 tab + 25 mg daily x 30 days                             | 50mg | 0",
        "Take 50 mg + 25 mg daily x 30 days                             | 50mg | 0"})
    void shouldCountOneProduct_whenAnotherIsTakenWithIt(String written, String strength, int quantity) {
        assertThat(quantity(written, strength)).isEqualTo(quantity);
    }

    /** The other drug's amount may stand on either side of its name. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 1 tab with acetaminophen 1000 mg TID x 5 days",
        "Take 1 tab with 1000 mg acetaminophen TID x 5 days",
        "Take 400 mg with 1000 mg of acetaminophen TID x 5 days"})
    void shouldLeaveOutAnotherDrug_whereverItsNameStands(String written) {
        assertThat(quantity(written, "400mg")).isEqualTo(15);
    }

    private static int quantity(String written, String strength) {
        return SigParser.parse(written, new ProductContext("TABLET", strength, "", "", false, "")).suggestedQuantity();
    }
}
