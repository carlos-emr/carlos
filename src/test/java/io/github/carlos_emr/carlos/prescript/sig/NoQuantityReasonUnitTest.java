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

import io.github.carlos_emr.carlos.prescript.util.SigOutputFormat;
import io.github.carlos_emr.carlos.prescript.util.SigPinnedInputs;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ParsedSig#noQuantityReason()}: a missing quantity always has a reason.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Reason for a missing quantity")
class NoQuantityReasonUnitTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Use as discussed                                        | NO_DOSE",
            "Take 1 tablet for 7 days                                | NO_FREQUENCY",
            "Take 1 tablet BID                                       | NO_LENGTH",
            "Take 1 tablet BID x 7 days. Do not take more than 1 tablet per day. | UNCLEAR",
            "Take 1 tablet BID x 7 days                              |",
            "''                                                      |",
            "'  '                                                    |"})
    void shouldNameTheFirstMissingPart_whenNoQuantityIsSuggested(String directions, NoQuantityReason reason) {
        assertThat(SigParser.DEFAULT.parse(directions, ProductContext.ofForm("tablet")).noQuantityReason()).isEqualTo(reason);
    }

    @Test
    void shouldSayTheDirectionsAreTooLong_whenTheyWereNotRead() {
        assertThat(ParsedSig.unparsed("1 tab BID x 7 days ".repeat(500), false).noQuantityReason())
                .isEqualTo(NoQuantityReason.TOO_LONG);
    }

    @Test
    void shouldHaveNoReason_forACustomNote() {
        assertThat(ParsedSig.unparsed("FAKE note", true).noQuantityReason()).isNull();
    }

    @Test
    void shouldGiveEitherAQuantityOrAReason_forEveryPinnedInput() {
        List<String> found = new ArrayList<>();
        for (SigOutputFormat.Case c : SigPinnedInputs.all()) {
            ParsedSig parsed = SigParser.DEFAULT.parse(c.sig(), ProductContext.ofForm(c.form()));
            boolean quantity = parsed.suggestedQuantity() != null && parsed.suggestedQuantity() > 0;
            if (quantity == (parsed.noQuantityReason() != null) && !c.sig().isBlank()) {
                found.add(c.sig() + " | " + c.form());
            }
        }

        assertThat(found).isEmpty();
    }
}
