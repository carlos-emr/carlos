/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.Set;

import jakarta.validation.ConstraintViolation;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Which texts are a whole number within bounds. */
@DisplayName("Whole number in a text")
@Tag("unit")
class WholeNumberUnitTest {

    private static final FormValidator VALIDATOR = new FormValidator();

    record Form(@WholeNumber String any, @WholeNumber(min = 1, max = 31) String day,
                @WholeNumber(min = Long.MIN_VALUE, max = Long.MAX_VALUE) String big) {
        // Only what it declares is looked at.
    }

    @AfterAll
    static void close() {
        VALIDATOR.close();
    }

    private static boolean keepsRule(String field, String text) {
        Set<ConstraintViolation<Form>> broken = VALIDATOR.validateValue(Form.class, field, text);
        return broken.isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "7", "+7", "-7", "007", "2147483647", "2147483648", "-2147483648", "-2147483649",
            "9223372036854775808", "\u0661\u0662", "", " ", " 7", "7 ", "7.0", "1,000", "0x7", "7L", "+", "-", "--7", "\u22127", "FAKE"})
    @DisplayName("should accept exactly what the program can read afterwards")
    void shouldAgreeWithParseInt_forEveryText(String text) {
        boolean readable;
        try {
            Integer.parseInt(text);
            readable = true;
        } catch (NumberFormatException _) {
            readable = false;
        }

        assertThat(keepsRule("any", text)).isEqualTo(readable);
    }

    @ParameterizedTest
    @CsvSource({"day, 0, false", "day, 1, true", "day, 31, true", "day, 32, false", "day, -1, false",
            "big, 9223372036854775807, true", "big, -9223372036854775808, true", "big, 9223372036854775808, false"})
    @DisplayName("should include both bounds")
    void shouldCompareWithTheBounds_forNumbers(String field, String text, boolean kept) {
        assertThat(keepsRule(field, text)).isEqualTo(kept);
    }

    @ParameterizedTest
    @NullSource
    @DisplayName("should leave a missing text to the rule for missing texts")
    void shouldAccept_forNoText(String text) {
        assertThat(keepsRule("day", text)).isTrue();
    }

    @Test
    @DisplayName("should refuse millions of digits at once")
    void shouldRefuseLongText_withoutCalculating() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            assertThat(keepsRule("any", "9".repeat(5_000_000))).isFalse();
            assertThat(keepsRule("any", "0".repeat(5_000_000) + "7")).isTrue();
        });
    }
}
