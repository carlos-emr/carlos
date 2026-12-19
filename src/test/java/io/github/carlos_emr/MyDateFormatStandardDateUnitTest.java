/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The compact date the BC billing correction and adjust pages show for a patient's date of
 * birth: a patient with no date of birth on record gives an empty date, not an exception (the
 * pages failed with HTTP 500 before).
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("MyDateFormat compact date from stored text")
class MyDateFormatStandardDateUnitTest {

    @Test
    void shouldFormatTheCompactDate_forAStoredDateOfBirth() {
        assertThat(MyDateFormat.getStandardDateOrEmpty("2001", "2", "02")).isEqualTo("20010202");
        assertThat(MyDateFormat.getStandardDateOrEmpty(" 1985", "11 ", "7")).isEqualTo("19851107");
        assertThat(MyDateFormat.getStandardDateOrEmpty("2001", "2", "02"))
                .isEqualTo(MyDateFormat.getStandardDate(2001, 2, 2));
    }

    @ParameterizedTest(name = "[{0}] [{1}] [{2}]")
    @CsvSource(nullValues = "NULL", value = {
            "'', '', ''",
            "NULL, NULL, NULL",
            "2001, '', 02",
            "2001, NULL, 02",
            "2001, 02, NULL",
            "FAKE, 02, 02",
            "2001, 2a, 02"})
    void shouldGiveAnEmptyDate_whenAPartIsMissingOrNotANumber(String year, String month, String day) {
        assertThat(MyDateFormat.getStandardDateOrEmpty(year, month, day)).isEmpty();
    }
}
