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
package io.github.carlos_emr.carlos.form.structured.rourke;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Release;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;

@Tag("unit")
class RourkeReprintUnitTest {
    private static final String REPORT = "assets/print.json";
    private static final String PLACEMENTS = "placements";
    private static final String EXTRA = "extra";
    private static final String ANSWER = "answer";
    private static final String CONCERN = "concern";
    private static final String FIRST = "p3_immunization";
    private static final String LAST = "p4_immunization";
    private static final String VISIT = "p1_pNutrition1w";
    private static final String OLD_2017 = "444ef275cb2059b693a7b64632dec67ad474a59824873d040869d06c936e737d";
    private static final String LABELS = "unplacedLabels";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String FIXED_2017 = "e460c687322c9d80c339816719e5a0c2adbe6db0cc55cb650743fc06bd6ebfd2";
    private static final String FIXED_2020 = "debc931ffd6be991187a0353a9dd36306b6fbe06ccd37a2fac744b775e4bc707";
    private static final String OLD_2020 = "43f7b3c6a80732aea7b50eb7ed0b702e7d68727f771429a746c2dbb9171d1fa2";

    private record Example(String edition, String before, String repair) {}

    private static Stream<Example> editions() {
        return Stream.of(
                new Example("2017", "f103eec9cab21a6076ba3f0cf9bacdf5cf9937dbfddb7534e013ca327a3a0df7", FIXED_2017),
                new Example("2017", "d006832ebdc966fb29c3737cb08126af6cebd6dba5510c9bdba82ebb50850137", FIXED_2017),
                new Example("2017", OLD_2017, FIXED_2017),
                new Example("2020", OLD_2020, FIXED_2020));
    }

    @ParameterizedTest
    @MethodSource("editions")
    void shouldUseOnlyThePinnedPrintLayoutAndIdentifyBothManifests(Example example) throws Exception {
        var original = fixture(example.edition(), example.before(), false);
        var correction = fixture(example.edition(), example.repair(), true);
        var recorded = original.release();
        var source = original.asset(REPORT);
        var expected = correction.release();
        var values = new Properties();
        values.setProperty(ANSWER, "checked='checked'");
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.captured(original.view(), expected)).thenReturn(correction);
            var display = RourkeReprint.forDisplay(original);
            assertFalse(display.unavailable());
            assertEquals(correction.asset(REPORT), display.layout());
            assertNotEquals(source, display.layout());
            var bytes = new ByteArrayOutputStream();
            RourkeReport.write(bytes, original, values, List.of(1));
            try (var pdf = Loader.loadPDF(bytes.toByteArray())) {
                var metadata = pdf.getDocumentInformation();
                assertEquals(example.before(), metadata.getCustomMetadataValue("CARLOS-Source-Manifest-SHA256"));
                assertEquals(example.repair(), metadata.getCustomMetadataValue("CARLOS-Print-Manifest-SHA256"));
            }
            registry.verify(() -> NativeFormRegistry.captured(original.view(), expected), times(2));
            registry.verifyNoMoreInteractions();
        }
        assertEquals(recorded, original.release());
        assertEquals(source, original.asset(REPORT));
        assertEquals(Map.of(ANSWER, "checked='checked'"), values);
    }

    @Test
    void shouldAppendOnlyTheSelectedGuidesPreviouslyDisclosedNotes() throws Exception {
        var recorded = fixture("2017", OLD_2017, false);
        var repair = fixture("2017", FIXED_2017, true);
        var values = new Properties();
        values.setProperty(VISIT, "Synthetic feeding note");
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.captured(recorded.view(), repair.release())).thenReturn(repair);
            var guide = new ByteArrayOutputStream();
            RourkeReport.write(guide, recorded, values, List.of(1));
            try (var pdf = Loader.loadPDF(guide.toByteArray())) {
                assertEquals(2, pdf.getNumberOfPages());
                String text = new PDFTextStripper().getText(pdf);
                assertTrue(text.contains("Page I notes"));
                assertTrue(text.contains(values.getProperty(VISIT)));
            }
            var other = new ByteArrayOutputStream();
            RourkeReport.write(other, recorded, values, List.of(2));
            try (var pdf = Loader.loadPDF(other.toByteArray())) {
                assertEquals(1, pdf.getNumberOfPages());
                assertFalse(new PDFTextStripper().getText(pdf).contains(values.getProperty(VISIT)));
            }
        }
    }

    @Test
    void shouldRefuseAnAddedSheetWhenTheSourceDidNotDiscloseTheField() throws Exception {
        var before = fixture("2017", OLD_2017, true);
        var assets = new HashMap<>(before.assets());
        var layout = (ObjectNode) before.asset(REPORT);
        layout.remove(LABELS);
        ((ArrayNode) layout.required("supplemental")).remove(0);
        assets.put(REPORT, layout.toString());
        var source = new Definition(before.family(), before.view(), before.formClass(), before.table(),
                before.bindings(), before.digest(), before.title(), before.json(), assets, null, before.views());
        var repair = fixture("2017", FIXED_2017, true);
        var bytes = new ByteArrayOutputStream();
        var values = new Properties();
        var pages = List.of(1);
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.captured(source.view(), repair.release())).thenReturn(repair);
            assertThrows(IOException.class, () -> RourkeReport.write(bytes, source, values, pages));
            assertEquals(0, bytes.size());
        }
    }

    @Test
    void shouldKeepUnlistedReleasesIndependentOfTheCurrentInstallation() throws Exception {
        var later = fixture("2020", "c".repeat(64), true);
        var current = fixture("2017", FIXED_2017, true);
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            for (var form : List.of(later, current)) {
                var display = RourkeReprint.forDisplay(form);
                assertFalse(display.unavailable());
                assertNull(display.correction());
                assertEquals(form.asset(REPORT), display.layout());
            }
            registry.verifyNoInteractions();
        }
    }

    @Test
    void shouldRetainOriginalDisclosuresAndRefuseOutputWhenTheRepairIsMissing() throws Exception {
        var original = fixture("2020", OLD_2020, false);
        var pin = new Release("rourke-2020", "2020", FIXED_2020);
        var selected = new LegacyFormValues(Map.of(), Map.of(EXTRA, true), Map.of());
        var bytes = new ByteArrayOutputStream();
        var pages = List.of(1);
        var values = new Properties();
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.captured(original.view(), pin))
                    .thenThrow(new IOException("Missing correction"));
            var display = RourkeReprint.forDisplay(original);
            assertTrue(display.unavailable());
            assertEquals(original.asset(REPORT), display.layout());
            assertEquals(List.of("Page 1 – Additional selection"), RourkeReport.omissions(original, selected));
            assertThrows(IOException.class, () -> RourkeReport.write(bytes, original, values, pages));
            assertEquals(0, bytes.size());
        }
    }

    private enum Defect { DIGEST, BINDINGS, IMAGE, TEXT, REMOVED, DUPLICATE, UNDISCLOSED, NOTES }

    @ParameterizedTest
    @EnumSource(Defect.class)
    void shouldRejectMismatchedTargetsBeforeAnyPageIsWritten(Defect defect) throws Exception {
        var source = fixture("2020", OLD_2020, false);
        var approved = fixture("2020", FIXED_2020, true);
        var wrong = damaged(defect, approved);
        var bytes = new ByteArrayOutputStream();
        var pages = List.of(1);
        var values = new Properties();
        try (var registry = mockStatic(NativeFormRegistry.class)) {
            registry.when(() -> NativeFormRegistry.captured(source.view(), approved.release())).thenReturn(wrong);
            assertThrows(IOException.class, () -> RourkeReport.write(bytes, source, values, pages));
            assertEquals(0, bytes.size());
        }
    }

    private static Definition damaged(Defect defect, Definition original) {
        var assets = new HashMap<>(original.assets());
        var layout = (ObjectNode) original.asset(REPORT);
        var firstPage = (ArrayNode) layout.at("/pages/0/placements");
        var digest = original.digest();
        var bindings = original.bindings();
        switch (defect) {
            case DIGEST -> digest = "1".repeat(64);
            case BINDINGS -> bindings = new FormBindings(bindings.id(), bindings.edition(),
                    bindings.fields(), List.of());
            case IMAGE -> assets.put("assets/page3.png", "data:image/png;base64,AQ==");
            case TEXT -> ((ObjectNode) firstPage.get(0)).put("x", 400);
            case REMOVED -> {
                firstPage.remove(1);
                layout.remove(LABELS);
            }
            case DUPLICATE -> firstPage.add(firstPage.get(1).deepCopy());
            case UNDISCLOSED -> {
                var mark = ((ObjectNode) firstPage.get(1)).deepCopy();
                firstPage.add(mark.put("width", 21).put("x", 500));
            }
            case NOTES -> ((ObjectNode) layout.at("/supplemental/0/items/0")).put("field", LAST);
        }
        assets.put(REPORT, layout.toString());
        return new Definition(original.family(), original.view(), original.formClass(), original.table(), bindings,
                digest, original.title(), original.json(), assets, null, original.views());
    }

    private static Definition fixture(String edition, String digest, boolean corrected) throws IOException {
        var bindings = new FormBindings("rourke-" + edition, edition,
                List.of(flag(ANSWER), flag(CONCERN), flag(EXTRA), flag("extraConcern"),
                        new FormBindings.Field(VISIT, FormBindings.Kind.TEXTAREA, 1, false, null, List.of()),
                        new FormBindings.Field(FIRST, FormBindings.Kind.TEXTAREA, 3, false, null, List.of()),
                        new FormBindings.Field(LAST, FormBindings.Kind.TEXTAREA, 4, false, null, List.of())),
                List.of(Set.of(ANSWER, CONCERN), Set.of(EXTRA, "extraConcern")));
        var layout = JSON.createObjectNode().put("format", 1).put("font", "DejaVu Sans").put("minimumFontSize", 8);
        layout.putArray("demographicMetadata").add("c_fsa");
        layout.putObject("unsetValues").put("c_APGAR1min", "-1").put("c_APGAR5min", "-1");
        var labels = layout.putObject(LABELS);
        if (!corrected) labels.put(EXTRA, "Additional selection").put("extraConcern", "Additional concern");
        var pages = layout.putArray("pages");
        var notes = layout.putArray("supplemental");
        if ("2017".equals(edition) && corrected) {
            notes.addObject().put("page", 1).put("title", "Page I notes").putArray("items")
                    .addObject().put("field", VISIT).put("label", "Nutrition");
        } else {
            labels.put(VISIT, "Nutrition");
        }
        var blank = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", blank));
        String png = "data:image/png;base64," + Base64.getEncoder().encodeToString(blank.toByteArray());
        var assets = new HashMap<>(Map.of("assets/check.png", png, "assets/cross.png", png));
        for (int i = 1; i <= 4; ++i) {
            String name = "page" + i + ".png";
            assets.put("assets/" + name, png);
            var placements = pages.addObject().put("page", i).put("width", 1700).put("height", 2200)
                    .put("background", name).putArray(PLACEMENTS);
            placements.addObject().put("kind", "text").put("field", "c_male").put("fontSize", 12)
                    .put("x", 10).put("y", 10).put("width", 20).put("height", 24);
            if (i == 1) {
                symbol(placements, corrected ? 80 : 30, ANSWER, CONCERN);
                if (corrected) symbol(placements, 150, EXTRA, "extraConcern");
            }
            if (i >= 3) {
                notes.addObject().put("page", i).put("title", "Notes").putArray("items")
                        .addObject().put("field", i == 3 ? FIRST : LAST).put("label", "Visit");
            }
        }
        assets.put(REPORT, layout.toString());
        String view = "formrourke" + edition + "complete";
        return new Definition("native-row-and-flags", view, "Rourke" + edition, "formRourke" + edition, bindings,
                digest, "Synthetic", "{}", assets, null, List.of(view));
    }

    private static void symbol(ArrayNode fields, int x, String yes, String no) {
        var mark = fields.addObject().put("kind", "mark").put("x", x).put("y", 100)
                .put("width", 20).put("height", 24);
        mark.putArray("check").add(yes);
        mark.putArray("cross").add(no);
    }

    private static FormBindings.Field flag(String name) {
        return new FormBindings.Field(name, FormBindings.Kind.RADIO, 1, false,
                name.startsWith(EXTRA) ? EXTRA : ANSWER, List.of());
    }
}
