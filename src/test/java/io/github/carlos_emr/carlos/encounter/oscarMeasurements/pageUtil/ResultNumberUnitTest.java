/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Which stored results are a number that a graph can show, and which number that is.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("measurement")
@DisplayName("ResultNumber")
class ResultNumberUnitTest {

    @ParameterizedTest
    @CsvSource({"<0.1,0.1", ">100,100", "<=5,5", ">=10,10", "≤5,5", "≥10,10",
            "5 mmol/L,5", "5%,5", "'1,234',1234", "+5.2,5.2", "H 7.4,7.4", "2+,2",
            "l  3.1,3.1", "< 5,5", "H >= 60 mL/min,60", "5 µmol/L,5", "'12,345,678',12345678",
            "'1,234.5 g/L',1234.5", "3 +,3", "-.5,-.5", "5.,5.", "5 𐐀/L,5"})
    @DisplayName("should plot the number in a qualified result, as OSCAR 19 does")
    void shouldPlotTheNumberOfAQualifiedResult_inNumericSeries(String value, String plotted) {
        assertThat(ResultNumber.of(value)).isEqualTo(plotted);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Negative", "Pending", "NaN", "Infinity", "+", "-", ".", "+.", "5..2", "3-5",
            "1:160", "1:40", "12abc34", "2026/10/09", "1e3", "1e-3", "120/80", "0,500", "01,234", "1,23",
            "h5", "H", "H <", "<<5", "= 5", "1,2345", "1234,567", "1,234,", "5 /L", "5++", "5 mg (repeat)",
            "4.5 (repeat)", "5 mg 2", "\u20035", "\u0661 mg", "5 mg\tL"})
    @NullAndEmptySource
    @DisplayName("should leave out a result that holds no single number")
    void shouldExcludeResultsWithoutOneNumber_fromNumericSeries(String value) {
        assertThat(ResultNumber.of(value)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.1", "-5.2", ".5", "137", "5.7"})
    void shouldPreservePlainNumbers_inNumericSeries(String value) {
        assertThat(ResultNumber.of("  " + value + "  ")).isEqualTo(value);
    }

    @Test
    void shouldExcludeLongMalformedAndOverflowValues_fromNumericSeries() {
        assertThat(ResultNumber.of("1".repeat(1000000) + "x")).isNull();
        assertThat(ResultNumber.of("1".repeat(10000))).isNull();
        assertThat(ResultNumber.of("9".repeat(400))).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ".0", "H", "5 mg"})
    @DisplayName("should read a value padded to the length limit in one pass")
    void shouldRejectPaddedValuesWithTrailingText_atTheLengthLimit(String prefix) {
        String padded = prefix + " ".repeat(1023 - prefix.length());

        assertThat(ResultNumber.of(padded + "!")).isNull();
        assertThat(ResultNumber.of(padded + " "))
                .isEqualTo(ResultNumber.of(prefix));
    }

    @Test
    void shouldHandleNearLimitWhitespace_withoutBacktrackingOrChangingQualifiedValues() {
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            String spaces = " ".repeat(1000);
            assertThat(ResultNumber.of(spaces + "!")).isNull();
            assertThat(ResultNumber.of(".0" + spaces + "!")).isNull();
            assertThat(ResultNumber.of(".0 mmol" + spaces + "!")).isNull();
            assertThat(ResultNumber.of(spaces + "5")).isEqualTo("5");
            assertThat(ResultNumber.of("5 mmol" + spaces)).isEqualTo("5");
            assertThat(ResultNumber.of(" \tH \t<= \t+1,234.5 \tmmol/L \n"))
                    .isEqualTo("1234.5");
        });
    }
}
