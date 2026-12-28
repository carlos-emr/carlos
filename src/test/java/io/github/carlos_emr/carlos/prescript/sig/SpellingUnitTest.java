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

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link Spelling}: which misspellings are close enough to a dosing word to stop the reader from
 * passing over them.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Spelling: words that are nearly a dosing word")
class SpellingUnitTest {

    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource({"daily, daily, 0", "dialy, daily, 1", "dayly, daily, 1", "tabelt, tablet, 1", "tablts, tablets, 1",
        "tabllet, tablet, 1", "weekly, daily, 4", "'', abc, 3"})
    void shouldCountOneMistake_forALetterMissingAddedChangedOrSwapped(String written, String word, int mistakes) {
        assertThat(Spelling.distance(written, word)).isEqualTo(mistakes);
        assertThat(Spelling.distance(word, written)).isEqualTo(mistakes);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"dialy", "dayly", "daly", "tabelts", "tablest", "wekly"})
    void shouldRecogniseAMisspelling_ofALongerWord(String written) {
        assertThat(Spelling.isNearly(written, Set.of("daily", "tablets", "weekly"))).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"dairy-free", "bad", "tab", "metformin", "x", ""})
    void shouldLeaveOtherWordsAlone_whenTheyAreShortOrFarFromAnyWord(String written) {
        assertThat(Spelling.isNearly(written, Set.of("daily", "tablets", "weekly", "bid"))).isFalse();
    }
}
