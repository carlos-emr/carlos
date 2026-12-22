/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.compiler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.operation.DeclaredOperations;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Packages that a released engine accepted, byte for byte, each in a directory with the SHA-256 of its manifest as its name. Saved records
 * are pinned to such packages. When one is refused here, the engine has to change and not the package.
 */
@Tag("unit")
@DisplayName("Packages that an earlier released engine accepted")
class AcceptedPackagesUnitTest {
    private static final Path ACCEPTED = Path.of("src/test/resources/native-forms/accepted");

    @Test
    @DisplayName("should still open every one of them")
    void shouldCompileEveryPackage_thatAnEarlierEngineAccepted() throws IOException {
        assumeTrue(Files.isDirectory(ACCEPTED), "The first packages come with the first released engine");
        var compiler = new DefaultPackageCompiler(new DefaultExpressionCompiler(), DeclaredOperations.facts(), DeclaredOperations.catalogue());
        var problems = new TreeMap<String, String>();
        try (var packages = Files.list(ACCEPTED)) {
            for (var directory : packages.toList()) {
                String digest = directory.getFileName().toString();
                try {
                    var plan = compiler.compile(directory);
                    if (!plan.manifest().equals(digest)) problems.put(digest, "was changed: its manifest is " + plan.manifest() + " now");
                } catch (SpecException refusal) {
                    problems.put(digest, refusal.toString());
                }
            }
        }
        assertThat(problems).isEmpty();
    }
}
