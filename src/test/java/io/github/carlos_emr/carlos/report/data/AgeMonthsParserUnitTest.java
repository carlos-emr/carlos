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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.data;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Age-month parser and save-time validation contracts. */
@Tag("unit")
class AgeMonthsParserUnitTest {

    @ParameterizedTest
    @CsvSource({"18m,18", "6M,6", "0m,0", "9999m,9999"})
    void shouldReturnWholeMonths_forDigitsFollowedByM(String value, int months) {
        assertThat(AgeMonthsParser.parseMonths(value)).isEqualTo(months);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"m", "18", "18 m", " 18m", "-1m", "1.5m", "12345m", "١٢m", "18\nm"})
    void shouldRefuse_whenValueIsNotDigitsFollowedByM(String value) {
        assertThatThrownBy(() -> AgeMonthsParser.parseMonths(value))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid age criterion");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "65", "18m", "18M"})
    void shouldAcceptAgeBound_forBlankYearsOrMonths(String value) {
        assertThatCode(() -> AgeMonthsParser.requireAgeBound(value)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "18 month", "2147483648", "1.0"})
    void shouldRefuseAgeBound_whenNeitherYearsNorMonths(String value) {
        assertThatThrownBy(() -> AgeMonthsParser.requireAgeBound(value))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid age criterion");
    }
}
