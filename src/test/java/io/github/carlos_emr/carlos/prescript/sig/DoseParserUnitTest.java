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

import io.github.carlos_emr.carlos.prescript.sig.DoseParser.DoseResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the spans {@link DoseParser} reports: each is taken from the match that decided
 * the reading (the product strength, a time before the dose, the dose itself), as offsets in the
 * instructions the parser was given.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("DoseParser spans")
class DoseParserUnitTest {

    private final DoseParser doses = DoseParser.DEFAULT;

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "Take 2 tabs BID x 7 days                         | BID   | ''       | 2      | 2 | 2",
        "Take 1-2 tabs BID                                | BID   | ''       | 1-2    | 1 | 2",
        "Take one tablet BID                              | BID   | ''       | one    | 1 | 1",
        "Take 500 mg PO BID                               | BID   | 500.0mg  | 500 mg | 1 | 1",
        "Take 30 min before breakfast 1 tablet PO daily   | daily | ''       | 30 min;1 | 1 | 1"
    })
    void shouldReportTheSpansTheDoseWasReadFrom_forEachWayADoseIsWritten(String text, String frequency,
            String strength, String written, String minimum, String maximum) {
        int frequencyStart = text.indexOf(frequency);
        ProductContext tablet = new ProductContext("TABLET", strength, "", "", "", "", false);

        DoseResult dose = doses.parse(text, text, "", frequencyStart, frequencyStart + frequency.length(), false,
                tablet);

        assertThat(dose.minDose()).isEqualTo(ExactAmount.parse(minimum));
        assertThat(dose.maxDose()).isEqualTo(ExactAmount.parse(maximum));
        assertThat(dose.spans()).extracting(span -> text.substring(span.start(), span.end()))
                .containsExactlyElementsOf(List.of(written.split(";")));
    }
}
