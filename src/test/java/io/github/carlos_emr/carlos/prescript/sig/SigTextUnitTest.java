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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Unit tests for {@link SigText}, the normal form of written directions, and for the answer the parser gives when
 * they are too long to read.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigText whitespace normal form and length bound")
class SigTextUnitTest {

    @Test
    void shouldCollapseWhitespaceRuns_toOneSeparator() {
        assertThat(SigText.of("Take 1 tab\r\n\r\n \n  BID  x 7\t\tdays").text()).isEqualTo("Take 1 tab\nBID x 7\tdays");
    }

    static Stream<Arguments> runs() {
        return Stream.of(
                Arguments.of("Take 1 tab\rBID", "Take 1 tab\nBID"),
                Arguments.of("Take 1 tab \t BID", "Take 1 tab BID"),
                Arguments.of("Take 1 tab\t BID", "Take 1 tab\tBID"),
                Arguments.of("  Take 1 tab BID  ", " Take 1 tab BID "),
                Arguments.of("Take 1 tab BID\n", "Take 1 tab BID\n"),
                Arguments.of("Take 1 tab\tBID", "Take 1 tab\tBID"),
                Arguments.of("Take 1 tab BID", "Take 1 tab BID"));
    }

    @ParameterizedTest(name = "{index}")
    @MethodSource("runs")
    void shouldKeepOneSeparatorPerRun_forEachKindOfRun(String raw, String expected) {
        assertThat(SigText.of(raw).text()).isEqualTo(expected);
    }

    @Test
    void shouldReadNullAsEmpty_forMissingDirections() {
        SigText sig = SigText.of(null);

        assertThat(sig.text()).isEmpty();
        assertThat(sig.tooLong()).isFalse();
    }

    @Test
    void shouldReportTooLong_aboveTheBound() {
        assertThat(SigText.of("a".repeat(8_000)).tooLong()).isFalse();
        assertThat(SigText.of("a".repeat(8_001)).tooLong()).isTrue();
    }

    @Test
    void shouldMeasureTheBound_onTheNormalForm() {
        assertThat(SigText.of("a" + " ".repeat(20_000) + "b").tooLong()).isFalse();
    }

    @Test
    void shouldNormaliseInLinearTime_forLongLineBreakRuns() {
        String raw = "Take 1 tab" + "\r\n \t".repeat(7_900) + "BID";
        SigText sig = assertTimeoutPreemptively(Duration.ofMillis(500), () -> SigText.of(raw));

        assertThat(sig.text()).isEqualTo("Take 1 tab\nBID");
    }

    @Test
    void shouldKeepRawTextWithoutParsing_whenWhitespaceExceedsTheInputBudget() {
        String raw = "Take 1 tab" + "\r\n \t".repeat(250_000) + "BID";
        SigText sig = assertTimeoutPreemptively(Duration.ofMillis(500), () -> SigText.of(raw));

        assertThat(sig.text()).isSameAs(raw);
        assertThat(sig.tooLong()).isTrue();
        assertThat(SigParser.parse(raw, ProductContext.ofForm("TABLET")).noQuantityReason())
                .isEqualTo(NoQuantityReason.TOO_LONG);
    }

    @Test
    void shouldReadNothing_whenDirectionsExceedTheBound() {
        String written = "Take 1 tab PO BID x 7 days. " + "Counsel. ".repeat(1_000);
        ParsedSig parsed = SigParser.parse(written, ProductContext.ofForm("TABLET"));

        assertThat(parsed.maxDose().isZero()).isTrue();
        assertThat(parsed.route()).isEmpty();
        assertThat(parsed.frequencyCode()).isEmpty();
        assertThat(parsed.durationSpecifiedByUser()).isFalse();
        assertThat(parsed.suggestedQuantity()).isZero();
        assertThat(parsed.noQuantityReason()).isEqualTo(NoQuantityReason.TOO_LONG);
        assertThat(parsed.clarifications()).isEmpty();
        assertThat(parsed.saveBlocker()).isNull();
        assertThat(parsed.suggestionSites()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Take 1 tab  PO\r\nBID x 7 days", "Take\t1 tab\tPO BID\n\n\nx 7 days",
            "Take 1 tab\u00a0PO BID x\u00a07 days"})
    void shouldReadTheSameDose_howeverTheWordsAreSpaced(String written) {
        ParsedSig parsed = SigParser.parse(written, ProductContext.ofForm("TABLET"));

        assertThat(parsed.frequencyCode()).isEqualTo("BID");
        assertThat(parsed.suggestedQuantity()).isEqualTo(14);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u2019", "\u2018", "\u02BC", "\u2032"})
    void shouldNormaliseTypographicApostrophes_toAscii(String mark) {
        assertThat(SigText.of("Don" + mark + "t crush, 30 days" + mark + " supply").text())
                .isEqualTo("Don't crush, 30 days' supply");
        ParsedSig parsed = SigParser.parse("1 tab BID x 7 days. Don" + mark + "t take with dairy",
                ProductContext.ofForm("TABLET"));
        assertThat(parsed.suggestedQuantity()).isEqualTo(14);
    }

    @Test
    void shouldComposeLatinAccents_withoutFoldingKelvinOrMicroSigns() {
        assertThat(SigText.composeLatinAccents("comprime\u0301s")).isEqualTo("comprim\u00E9s");
        assertThat(SigText.composeLatinAccents("E\u0301cole")).isEqualTo("\u00C9cole");
        assertThat(SigText.composeLatinAccents("plain")).isSameAs("plain");
        assertThat(SigText.composeLatinAccents("\u212Ag")).isEqualTo("\u212Ag");
        assertThat(SigText.composeLatinAccents("\u00B5g \u03BCg")).isEqualTo("\u00B5g \u03BCg");
        assertThat(SigText.of("Prendre 1 comprime\u0301 par jour pendant 7 jours").text())
                .isEqualTo("Prendre 1 comprim\u00E9 par jour pendant 7 jours");
        assertThat(SigParser.parse("Prendre 1 comprime\u0301 par jour pendant 7 jours",
                ProductContext.ofForm("TABLET")).suggestedQuantity()).isEqualTo(7);
    }
}
