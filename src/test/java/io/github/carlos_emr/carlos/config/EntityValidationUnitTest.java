/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Hibernate ORM uses the library that checks the rules on forms as soon as it finds it, unless it is told not to. It
 * would then look for rules on every entity that is stored, and leave out its own check for a missing value.
 */
@Tag("unit")
@DisplayName("Validation of entities")
class EntityValidationUnitTest {

    @Test
    @DisplayName("should be switched off wherever the application sets up Hibernate")
    void shouldBeOff_inEveryEntityManagerFactory() throws Exception {
        List<Path> found;
        try (Stream<Path> files = Files.walk(Path.of("src/main"))) {
            found = files.filter(file -> file.toString().endsWith(".java") || file.toString().endsWith(".xml"))
                    .filter(file -> text(file).matches("(?s).*(new LocalContainerEntityManagerFactoryBean\\(|"
                            + "class=\"[\\w.]*LocalContainerEntityManagerFactoryBean\"|createEntityManagerFactory\\().*"))
                    .toList();
        }
        assertThat(found).extracting(file -> file.getFileName().toString())
                .contains("spring_jpa.xml", "CdsProcessPersistence.java");
        assertThat(found).allSatisfy(file -> assertThat(text(file)).containsAnyOf(
                "<property name=\"validationMode\" value=\"NONE\" />", ".setValidationMode(ValidationMode.NONE);"));
    }

    private static String text(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
