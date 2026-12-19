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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Tests the staged Questionnaire and compiled routes with no Spring context, chart or database. */
@Tag("unit")
@Tag("form")
@ResourceLock(Resources.SYSTEM_PROPERTIES)
class NativeWideVisitRegistryUnitTest {
    private static final String ROOT = "carlos.forms.root";
    private static final String CATALOG = "carlos.forms.catalog";
    private static final String VIEW = "formrourke2009complete";
    private static final String DIGEST = "bce7169ba20efb66e995d2f77acbcf642f5e5addabedc46abb2d4b9c315d0da0";

    @Test
    void mountsOnlyThePinnedPilotAndProhibitsFallbackToTheOldWriter() throws IOException {
        Path base = Path.of("..").toRealPath();
        Path stage = base.resolve("stage");
        Path catalog = base.resolve("catalog.json");
        assertThat(NativeFormRegistry.preflight(stage, catalog)).isEqualTo(1);
        String oldRoot = System.getProperty(ROOT);
        String oldCatalog = System.getProperty(CATALOG);
        try {
            System.setProperty(ROOT, stage.toString());
            System.setProperty(CATALOG, catalog.toString());
            var current = NativeFormRegistry.resolve(VIEW, 555005, 734001).orElseThrow();
            assertThat(current.adapter()).isInstanceOf(NativeWideVisitAdapter.class);
            assertThat(current.digest()).isEqualTo(DIGEST);
            assertThat(current.bindings().fields()).hasSize(1217);
            assertThat(NativeFormRegistry.historical(current, Optional.of(current.release())).digest())
                    .isEqualTo(DIGEST);
            assertThat(current.adapter().childTables()).containsExactlyInAnyOrder("native_rourke2009",
                    "native_rourke2009_p1", "native_rourke2009_p2", "native_rourke2009_p3", "native_rourke2009_p4");
            for (String page : List.of("p1", "p2", "p3", "p4")) {
                String alias = "formrourke2009" + page;
                assertThat(NativeFormRegistry.supportsLegacy(alias)).isTrue();
                var resolved = NativeFormRegistry.resolve(alias, 555005, 734001).orElseThrow();
                assertThat(resolved.view()).isEqualTo(VIEW);
                assertThat(resolved.digest()).isEqualTo(DIGEST);
            }
            System.setProperty(ROOT, base.resolve("missing-stage").toString());
            for (String route : List.of(VIEW, "formrourke2009p1", "formrourke2009p2", "formrourke2009p3", "formrourke2009p4")) {
                assertThatThrownBy(() -> NativeFormRegistry.resolve(route, 555005, 734001))
                        .isInstanceOf(IOException.class);
            }
        } finally {
            restore(ROOT, oldRoot);
            restore(CATALOG, oldCatalog);
        }
    }

    private static void restore(String property, String previous) {
        if (previous == null) System.clearProperty(property);
        else System.setProperty(property, previous);
    }
}
