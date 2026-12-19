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
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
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
            assertThirdGuide(current);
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

    /** Use the installed edition without storing a copy of its content or a patient in this test. */
    private static void assertThirdGuide(NativeFormRegistry.Definition current) throws IOException {
        var decoder = Base64.getDecoder();
        var raw = new HashMap<String, String>();
        NativeWideVisitAdapter.CONTRACT.columns().keySet().forEach(key -> raw.put(key, null));
        try (var archived = Loader.loadPDF(decoder.decode(current.assets().get("assets/oscar19-page3.pdf")));
             var guide = Loader.loadPDF(decoder.decode(current.assets().get("assets/page3.pdf")));
             var combined = Loader.loadPDF(decoder.decode(current.assets().get("assets/all.pdf")));
             var report = Loader.loadPDF(NativeWideVisitPdf.render(current, raw, "Unknown", true))) {
            try (var old = archived.getPage(0).getContents();
                 var repaired = guide.getPage(0).getContents();
                 var third = combined.getPage(2).getContents()) {
                var commands = repaired.readAllBytes();
                assertThat(Arrays.equals(commands, old.readAllBytes())).as("archived drawing operations").isTrue();
                assertThat(Arrays.equals(commands, third.readAllBytes())).as("combined drawing operations").isTrue();
            }
            var reference = new PDFRenderer(guide).renderImage(0);
            var printed = new PDFRenderer(report).renderImage(2);
            int width = reference.getWidth();
            int height = reference.getHeight();
            assertThat(printed.getWidth()).isEqualTo(width);
            assertThat(printed.getHeight()).isEqualTo(height);
            assertThat(Arrays.equals(reference.getRGB(0, 0, width, height, null, 0, width),
                    printed.getRGB(0, 0, width, height, null, 0, width))).as("printed guide labels").isTrue();
            var text = new PDFTextStripper();
            text.setStartPage(3);
            text.setEndPage(3);
            assertThat(text.getText(report).equals(new PDFTextStripper().getText(guide)))
                    .as("extracted guide labels").isTrue();
        }
    }

    private static void restore(String property, String previous) {
        if (previous == null) System.clearProperty(property);
        else System.setProperty(property, previous);
    }
}
