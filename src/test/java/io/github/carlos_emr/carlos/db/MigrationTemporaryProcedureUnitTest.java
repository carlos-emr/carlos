/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A migration drops its temporary procedure with IF EXISTS before it creates it, and MariaDB answers
 * with a warning that the procedure is absent. The packaged migration runner counts these warnings
 * instead of printing them, but only for the procedures it knows by name, and the check of the
 * installed package refuses an install log that holds one.
 */
@Tag("unit")
@Tag("migration")
@DisplayName("Temporary procedures of the migrations")
class MigrationTemporaryProcedureUnitTest {

    private static final Path MIGRATIONS = Path.of("database/mysql/migration");
    private static final Path RUNNER = Path.of("debian/assets/flyway-runner/src/main/java",
            "io/github/carlos_emr/carlos/deb/FlywayRunner.java");
    private static final Pattern DROPPED = Pattern.compile(
            "(?im)^\\s*DROP\\s+PROCEDURE\\s+IF\\s+EXISTS\\s+`?(\\w+)`?");
    private static final Pattern KNOWN = Pattern.compile("(?s)Pattern PROCEDURE = Pattern\\.compile\\((.*?)\\) does not exist");

    @Test
    @DisplayName("should all be known to the migration runner of the package")
    void shouldBeKnownToTheRunner_forEveryMigration() throws IOException {
        Matcher known = KNOWN.matcher(Files.readString(RUNNER));
        assertThat(known.find()).isTrue();

        assertThat(namesIn(Pattern.compile("(carlos_\\w+)"), known.group(1)))
                .containsExactlyInAnyOrderElementsOf(droppedByMigrations());
    }

    private static Set<String> droppedByMigrations() throws IOException {
        Set<String> names = new TreeSet<>();
        try (Stream<Path> files = Files.walk(MIGRATIONS)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".sql")).toList()) {
                names.addAll(namesIn(DROPPED, Files.readString(file)));
            }
        }
        assertThat(names).isNotEmpty();
        return names;
    }

    private static List<String> namesIn(Pattern pattern, String text) {
        return pattern.matcher(text).results().map(match -> match.group(1)).distinct().toList();
    }
}
