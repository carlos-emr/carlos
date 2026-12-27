/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.medication;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class CarlosRxArchitectureUnitTest {
    @Test
    void shouldKeepSharedMedicationRulesIndependentOfLegacyRx() throws IOException {
        Path source = Path.of("src/main/java/io/github/carlos_emr/carlos/medication");
        try (var files = Files.walk(source)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                assertThat(Files.readString(file)).as(file.toString())
                        .doesNotContain("carlos.prescript.", "carlos.rx.", "RxSessionBean", "/rx/");
            }
        }
    }
}
