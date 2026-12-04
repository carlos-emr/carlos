/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.test.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Keeps tests from static-mocking the classes that hand out loggers ({@code MiscUtils} and Log4j's {@code LogManager}).
 *
 * <p>Most CARLOS classes hold {@code private static final Logger logger = MiscUtils.getLogger();}. A class whose static
 * initializer first runs inside such a mock window keeps the mock's logger (a Mockito mock, or {@code null}) for the rest
 * of the Surefire fork, so later {@link LogCapture} tests of that class capture nothing and fail depending only on which
 * classes share a fork and in which order. That was the red in {@code PathValidationUtilsUnitTest$LogContentTests} and
 * {@code EDocUtilTempPathLogUnitTest}. Assert on log output with {@link LogCapture}; for MiscUtils' other static state
 * (such as the shutdown flag), save and restore the field instead.
 *
 * @since 2026-12-03
 */
@Tag("unit")
class LoggerStaticMockGuardUnitTest {

    private static final Path TEST_SOURCES = Path.of("src/test/java");
    /** Matched against the file with all whitespace removed, so a call split over lines or fully qualified still counts. */
    private static final Pattern LOGGER_SOURCE_STATIC_MOCK =
            Pattern.compile("mockStatic\\((?:[\\w.]+\\.)?(?:MiscUtils|LogManager)\\.class");

    @Test
    @DisplayName("should not static-mock MiscUtils or LogManager in any test")
    void shouldNotStaticMockLoggerSources_inAnyTest() throws IOException {
        List<String> offenders;
        try (Stream<Path> files = Files.walk(TEST_SOURCES)) {
            offenders = files.filter(file -> file.toString().endsWith(".java"))
                    .filter(LoggerStaticMockGuardUnitTest::staticMocksALoggerSource)
                    .map(file -> TEST_SOURCES.relativize(file).toString())
                    .sorted()
                    .toList();
        }
        assertThat(offenders)
                .as("Tests that static-mock MiscUtils or LogManager; use LogCapture, or save and restore the static field")
                .isEmpty();
    }

    @Test
    @DisplayName("should recognize a static mock of a logger source however it is written")
    void shouldRecognizeStaticMocks_writtenAnyWay() {
        // Split literals, so this file does not match its own scan.
        assertThat(matches("try (var m = mockStatic(" + "MiscUtils.class)) {")).isTrue();
        assertThat(matches("Mockito.mockStatic(" + "\n    io.github.carlos_emr.carlos.utility.\n    MiscUtils.class)")).isTrue();
        assertThat(matches("mockStatic(" + "LogManager.class, CALLS_REAL_METHODS)")).isTrue();
        assertThat(matches("mockStatic(LegacyJdbcQuery.class)")).isFalse();
        assertThat(matches("MiscUtils.getLogger()")).isFalse();
    }

    private static boolean staticMocksALoggerSource(Path file) {
        try {
            return matches(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static boolean matches(String source) {
        return LOGGER_SOURCE_STATIC_MOCK.matcher(source.replaceAll("\\s+", "")).find();
    }
}
