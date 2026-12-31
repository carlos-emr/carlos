/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Compares {@link FormValues} with what the pages did before they moved to Spring MVC. The cases
 * in {@code mvc/form-values.tsv} were recorded from the running Struts version.
 */
@Tag("unit")
@DisplayName("Form values")
class FormValuesUnitTest {

    private static final Map<String, Class<?>> TYPES = Map.ofEntries(
            Map.entry("String", String.class), Map.entry("String[]", String[].class),
            Map.entry("boolean", boolean.class), Map.entry("Boolean", Boolean.class),
            Map.entry("int", int.class), Map.entry("long", long.class), Map.entry("int[]", int[].class),
            Map.entry("BigInteger", BigInteger.class), Map.entry("Integer", Integer.class),
            Map.entry("Long", Long.class), Map.entry("BigDecimal", BigDecimal.class));

    record Recorded(String type, String language, String texts, String expected) {
    }

    static List<Recorded> recordedCases() throws IOException {
        try (InputStream file = FormValuesUnitTest.class.getResourceAsStream("/mvc/form-values.tsv")) {
            return new String(file.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter(line -> !line.startsWith("#"))
                    .map(line -> line.split("\t", -1))
                    .map(cell -> new Recorded(cell[0], cell[1], cell[2], cell.length > 4 ? cell[4] : cell[3]))
                    .toList();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("recordedCases")
    @DisplayName("should read a text as it was read before the move to Spring MVC")
    void shouldReadText_asRecordedFromStruts(Recorded recorded) {
        Locale language = "any".equals(recorded.language())
                ? Locale.ENGLISH : Locale.forLanguageTag(recorded.language().replace('_', '-'));

        String result = read(TYPES.get(recorded.type()), split(recorded.texts()), language);

        assertThat(result).isEqualTo(unescape(recorded.expected()));
    }

    @Test
    @DisplayName("should hold every recorded case")
    void shouldCoverEveryType_inRecordedCases() throws IOException {
        assertThat(recordedCases()).hasSize(620);
        assertThat(recordedCases()).extracting(Recorded::type).containsAll(TYPES.keySet());
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "en-CA", "fr", "fr-CA", "de"})
    @DisplayName("should read a long number without separators in every language")
    void shouldReadNumber_withoutSeparators(String language) {
        Locale locale = Locale.forLanguageTag(language);

        assertThat(read(Integer.class, new String[] {"1234567"}, locale)).isEqualTo("1234567");
        assertThat(read(Long.class, new String[] {"1234567"}, locale)).isEqualTo("1234567");
        assertThat(read(BigDecimal.class, new String[] {"1234567"}, locale)).isEqualTo("1234567");
    }

    @ParameterizedTest
    @ValueSource(strings = {"128", "-129", "1.0", "x"})
    @DisplayName("should refuse a text that is no byte")
    void shouldRefuseText_whenOutsideByteRange(String text) {
        assertThat(read(byte.class, new String[] {text}, Locale.ENGLISH)).isEqualTo("refused");
        assertThat(read(byte.class, new String[] {" 1 "}, Locale.ENGLISH)).isEqualTo("1");
        assertThat(read(byte.class, new String[] {""}, Locale.ENGLISH)).isEqualTo("unchanged");
    }

    /** The number format of Java accepts these and answers with a {@code Double}. */
    @ParameterizedTest
    @ValueSource(strings = {"NaN", "\u221E", "-\u221E"})
    @DisplayName("should refuse the signs for no number and for an infinite one")
    void shouldRefuseText_whenItIsNoFiniteNumber(String text) {
        assertThat(List.of(Integer.class, Long.class, BigInteger.class, BigDecimal.class, int.class))
                .allSatisfy(type -> assertThat(read(type, new String[] {text}, Locale.ENGLISH)).isEqualTo("refused"));
    }

    /** Nine characters are enough to write a number that fills the memory once somebody writes it out. */
    @ParameterizedTest
    @CsvSource({"en, 1E3", "en, 1000E-2", "en, 0E-10", "en, 1E99999999", "en, 1E-99999999", "en, -1E99999999",
            "en-CA, 1.5E1", "fr-CA, 1E3", "fr, '1,5E1'", "sv, 1\u00D710^3"})
    @DisplayName("should refuse a number with an exponent in every language")
    void shouldRefuseNumber_withExponent(String language, String text) {
        assertThat(List.of(Integer.class, Long.class, BigInteger.class, BigDecimal.class, int.class))
                .allSatisfy(type -> assertThat(read(type, new String[] {text}, Locale.forLanguageTag(language)))
                        .isEqualTo("refused"));
    }

    @Test
    @DisplayName("should refuse a number of a million digits at once")
    void shouldRefuseNumber_whenItHasTooManyDigits() {
        String[] digits = {"7".repeat(1_000_000)};
        String[] zeros = {"0".repeat(1_000_000)};

        // To read them as a number takes far longer than a minute.
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> assertThat(List.of(Integer.class, Long.class,
                BigInteger.class, BigDecimal.class)).allSatisfy(type -> {
                    assertThat(read(type, digits, Locale.ENGLISH)).isEqualTo("refused");
                    assertThat(read(type, zeros, Locale.ENGLISH)).isEqualTo("refused");
                }));
    }

    @Test
    @DisplayName("should read a number of 64 characters and refuse one of 65")
    void shouldReadNumber_upToLongestOne() {
        String longest = "7".repeat(64);

        assertThat(List.of(BigInteger.class, BigDecimal.class)).allSatisfy(type -> {
            assertThat(read(type, new String[] {"  " + longest + "  "}, Locale.ENGLISH)).isEqualTo(longest);
            assertThat(read(type, new String[] {longest + "7"}, Locale.ENGLISH)).isEqualTo("refused");
        });
        assertThat(read(int[].class, new String[] {"0".repeat(64), "1"}, Locale.ENGLISH)).isEqualTo("0|1");
        assertThat(read(int[].class, new String[] {"1", "0".repeat(65)}, Locale.ENGLISH)).isEqualTo("refused");
    }

    @Test
    @DisplayName("should support simple values only")
    void shouldSupportType_forSimpleValuesOnly() {
        assertThat(TYPES.values()).allMatch(FormValues::supports);
        assertThat(List.of(java.io.File.class, List.class, java.util.Date.class, Object.class, Class.class))
                .noneMatch(FormValues::supports);
    }

    private static String read(Class<?> type, String[] texts, Locale language) {
        Object value;
        try {
            value = FormValues.read(type, texts, language);
        } catch (IllegalArgumentException | ArithmeticException refused) {
            return "refused";
        }
        if (value == FormValues.UNCHANGED) {
            return "unchanged";
        }
        if (value instanceof String[] several) {
            return String.join("|", several);
        }
        if (value instanceof int[] several) {
            return IntStream.of(several).mapToObj(String::valueOf).collect(Collectors.joining("|"));
        }
        return String.valueOf(value);
    }

    private static String[] split(String texts) {
        return Arrays.stream(texts.split("\\|", -1)).map(FormValuesUnitTest::unescape).toArray(String[]::new);
    }

    private static String unescape(String text) {
        return text.replace("<A0>", "\u00A0").replace("<202F>", "\u202F");
    }
}
