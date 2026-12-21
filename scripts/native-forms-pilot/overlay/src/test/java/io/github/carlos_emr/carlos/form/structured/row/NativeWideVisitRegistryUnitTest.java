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

import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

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
    private static final String DIGEST = "7a66fcd1d8f9ad9ea6b2216c973c41d6ed059b2ad9648bbf82608f5e70a7c03b";
    private static final String FIRST_CHOICE = "p1_breastFeeding1wOk";
    private static final String FIRST_DEFAULT = "p1_breastFeeding1wNotDiscussed";
    private static final String SECOND_DEFAULT = "p2_breastFeeding2mNotDiscussed";
    // No topic may be inferred for these original flags from a similarly named group.
    private static final Set<String> ORIGINAL_KEYS_ONLY = Set.of(
            "p1_pkuThyroid1w", "p1_hemoScreen1w", "p1_hepatitisVaccine1w", "p1_hepatitisVaccine1m",
            "p2_tb6m", "p2_hepatitisVaccine6m", "p3_antiHB9m", "p3_hemoglobin9m", "p3_hemoglobin12m");

    private String oldRoot;
    private String oldCatalog;
    private Path base;
    private NativeFormRegistry.Definition current;

    @BeforeEach
    void loadPinnedPilot() throws IOException {
        oldRoot = System.getProperty(ROOT);
        oldCatalog = System.getProperty(CATALOG);
        base = Path.of("..").toRealPath();
        Path stage = base.resolve("stage");
        Path catalog = base.resolve("catalog.json");
        assertThat(NativeFormRegistry.preflight(stage, catalog)).isEqualTo(1);
        System.setProperty(ROOT, stage.toString());
        System.setProperty(CATALOG, catalog.toString());
        current = NativeFormRegistry.resolve(VIEW, 555005, 734001).orElseThrow();
    }

    @AfterEach
    void restoreProperties() {
        restore(ROOT, oldRoot);
        restore(CATALOG, oldCatalog);
    }

    @Test
    void mountsOnlyThePinnedPilotAndProhibitsFallbackToTheOldWriter() throws IOException {
        assertThat(current.adapter()).isInstanceOf(NativeWideVisitAdapter.class);
        assertThat(current.digest()).isEqualTo(DIGEST);
        assertThat(current.bindings().fields()).hasSize(1217);
        assertThirdGuide();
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
    }

    @Test
    void shouldSelectOnlyTheRequestedPanel_whenOpeningLegacyAliases() {
        var adapter = current.adapter();
        for (int panel = 1; panel <= 4; panel++) {
            assertThat(adapter.initialSpreadPanel("formrourke2009p" + panel)).hasValue(panel);
        }
        for (String route : List.of(VIEW, "formrourke2009p0", "formrourke2009p5", "formrourke2017p1")) {
            assertThat(adapter.initialSpreadPanel(route)).isEmpty();
        }
        assertThat(NativeWideVisitPresentation.load().physicalWrap()).containsExactly("c_birthRemarks", "p1_pConcern2w");
    }

    @Test
    void shouldPreserveSourceLineEndings_whenAppendingWrappedAnswers() {
        var raw = NativeWideVisitSnapshotUnitTest.chart();
        raw.put("ID", "5");
        raw.put("c_birthRemarks", "old\nimport");
        raw.put("p1_pConcern2w", "original\r\nvalue");
        var prior = new NativeWideVisitSnapshot(17, 5, 5, new NativePartitionedStore.Source(raw, true),
                NativeWideVisitSnapshotUnitTest.chart(), "Female");
        var opening = prior.opening(current.bindings(), new HashMap<>());
        var edited = prior.apply(current.bindings(), opening.fingerprint(), "999998",
                Map.of("c_birthRemarks", "Reviewed after \r\nimport"));
        assertThat(edited).containsEntry("c_birthRemarks", "Reviewed after \r\nimport")
                .containsEntry("p1_pConcern2w", "original\r\nvalue");
        assertThat(prior.selected().raw()).containsEntry("c_birthRemarks", "old\nimport")
                .containsEntry("p1_pConcern2w", "original\r\nvalue");
    }

    @Test
    void shouldInitializeOnlyTheOriginal347Choices_whenCreatingANewVisitWithPriorHistory() {
        // Given a fresh visit, even though the chart already has a previous revision
        var visit = freshVisit();
        var before = visit.selected().raw();
        var expected = new LinkedHashMap<>(before);
        var perPage = new int[4];
        for (var field : current.bindings().fields()) {
            if (field.key().endsWith("NotDiscussed")) {
                expected.put(field.key(), "1");
                perPage[field.page() - 1]++;
            }
        }
        expected.put("provider_no", "8");
        expected.put("c_birthRemarks", "First visit");

        // When the clinician changes only a narrative answer
        var saved = apply(visit, Map.of("c_birthRemarks", "First visit"));

        // Then the four groups without a default and every other column retain their source values
        assertThat(current.bindings().groups()).hasSize(351);
        assertThat(perPage).containsExactly(69, 79, 91, 108);
        assertThat(saved).isEqualTo(expected);
        assertThat(before).containsEntry(FIRST_DEFAULT, "0");
        assertThat(visit.opening(current.bindings(), new HashMap<>()).values().flags()).isEmpty();
    }

    @Test
    void shouldKeepReplacementsAndExplicitClears_whenCreatingAndReopeningAVisit() {
        // Given one replacement and one explicitly cleared group
        var visit = freshVisit();
        var answers = Map.of(FIRST_CHOICE, "on", FIRST_DEFAULT, "", SECOND_DEFAULT, "");

        // When the next edit touches only a narrative answer
        var first = apply(visit, answers);
        var reopened = storedVisit(first, false, NativeWideArchive.Supplement.NONE);
        var flags = reopened.opening(current.bindings(), new HashMap<>()).values().flags();
        var updated = apply(reopened, Map.of("c_birthRemarks", "Later"));

        // Then reopening neither resets the selected answer nor fills the cleared group
        assertThat(flags).containsEntry(FIRST_CHOICE, true).containsEntry(FIRST_DEFAULT, false)
                .containsEntry(SECOND_DEFAULT, false).containsEntry("p3_breastFeeding9mNotDiscussed", true);
        assertThat(updated).containsEntry(FIRST_CHOICE, "1").containsEntry(FIRST_DEFAULT, "0")
                .containsEntry(SECOND_DEFAULT, "0");
        assertThat(defaultCount(updated)).isEqualTo(345);
        assertThatThrownBy(() -> apply(visit, Map.of(FIRST_CHOICE, "on", FIRST_DEFAULT, "on")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldPreserveEveryUntouchedState_whenReopeningAnExistingVisit() {
        // Given a saved record with an empty group, a null and a historical conflict
        var original = NativeWideVisitSnapshotUnitTest.chart();
        original.put(FIRST_DEFAULT, null);
        original.put("p3_breastFeeding9mNotDiscussed", "1");
        original.put("p3_breastFeeding9mOk", "1");
        original.put("p4_breastFeeding18mNotDiscussed", "7");
        var prior = storedVisit(original, true, NativeWideArchive.Supplement.NONE);
        var expected = new LinkedHashMap<>(prior.selected().raw());
        expected.put("provider_no", "8");
        expected.put("c_birthRemarks", "Later");

        // When an unrelated note is saved
        var opening = prior.opening(current.bindings(), new HashMap<>());
        var result = apply(prior, Map.of("c_birthRemarks", "Later"));

        // Then both the original value presence and the raw flags survive
        assertThat(opening.values().flags()).containsEntry(FIRST_DEFAULT, null).containsEntry(SECOND_DEFAULT, false);
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void shouldUseTheSameInitialChoicesForPreviewAndReport_whenSavingAFreshVisit() throws IOException {
        // Given a new visit with a single replacement
        var visit = freshVisit();
        var answers = Map.of(FIRST_CHOICE, "on");

        // When preview and save each project the original draft
        var preview = apply(visit, answers);
        var reopened = storedVisit(apply(visit, answers), false, NativeWideArchive.Supplement.NONE);

        // Then both documents contain the exact remaining initial selections
        assertThat(defaultCount(preview)).isEqualTo(346);
        assertThat(printedDefaults(preview)).isEqualTo(346);
        assertThat(printedDefaults(reopened.selected().raw())).isEqualTo(346);
        assertThat(visit.selected().raw()).containsEntry(FIRST_CHOICE, "0");
    }

    private NativeWideVisitSnapshot freshVisit() {
        var chart = NativeWideVisitSnapshotUnitTest.chart();
        return new NativeWideVisitSnapshot(17, 0, 5, new NativePartitionedStore.Source(chart, false), chart, "Female");
    }

    private static NativeWideVisitSnapshot storedVisit(Map<String, String> raw, boolean imported,
                                                        NativeWideArchive.Supplement supplement) {
        var row = new LinkedHashMap<>(raw);
        row.put("ID", "6");
        return new NativeWideVisitSnapshot(17, 6, 6, new NativePartitionedStore.Source(row, imported, supplement),
                NativeWideVisitSnapshotUnitTest.chart(), "Female");
    }

    private Map<String, String> apply(NativeWideVisitSnapshot visit, Map<String, String> edits) {
        var opening = visit.opening(current.bindings(), new HashMap<>());
        return visit.apply(current.bindings(), opening.fingerprint(), "8", edits);
    }

    private static long defaultCount(Map<String, String> row) {
        return row.entrySet().stream()
                .filter(entry -> entry.getKey().endsWith("NotDiscussed") && "1".equals(entry.getValue())).count();
    }

    private long printedDefaults(Map<String, String> row) throws IOException {
        try (var report = Loader.loadPDF(NativeWideVisitPdf.render(current, row, "Female", false))) {
            var reader = new PDFTextStripper();
            reader.setStartPage(5);
            return Pattern.compile("Not\\s+discussed").matcher(reader.getText(report)).results().count();
        }
    }

    @Test
    void shouldOfferTheSamePatientShortcut_onlyWithExistingHistory() {
        var profile = NativeWideVisitPresentation.load();
        var context = new HashMap<String, Object>();
        profile.addShortcut(context, Locale.CANADA, 17, List.of());
        assertThat(context).isEmpty();
        var history = List.of(new FormGrowth0To36Dao.Version(23, 17, null, null));
        profile.addShortcut(context, Locale.CANADA, 17, history);
        assertThat(context).containsEntry("linkedChartUrl", "/form/forwardshortcutname?formname=Growth%200-36m&demographic_no=17")
                .containsEntry("linkedChartLabels", List.of("Growth Chart Available", "Growth Chart Avail",
                        "Growth Chart Avail", "Growth Chart Avail"));
        var localized = new HashMap<String, Object>();
        profile.addShortcut(localized, Locale.CANADA_FRENCH, 17, history);
        assertThat(localized).containsEntry("linkedChartLabels", List.of("Courbe de croissance disponible",
                "Growth Chart Avail", "Growth Chart Avail", "Growth Chart Avail"));
    }

    @Test
    void shouldRefuseInvalidLinkedChartHistory_beforeExposingAnyShortcut() {
        var profile = NativeWideVisitPresentation.load();
        var context = new HashMap<String, Object>();
        var valid = new FormGrowth0To36Dao.Version(15, 17, null, null);
        for (var invalid : List.of(new FormGrowth0To36Dao.Version(16, 18, null, null),
                new FormGrowth0To36Dao.Version(0, 17, null, null),
                new FormGrowth0To36Dao.Version(null, 17, null, null))) {
            var history = List.of(valid, invalid);
            assertThatThrownBy(() -> profile.addShortcut(context, Locale.CANADA, 17, history))
                    .isInstanceOf(SecurityException.class);
        }
        assertThatThrownBy(() -> profile.addShortcut(context, Locale.CANADA, 17, null))
                .isInstanceOf(StorageUnavailable.class);
        assertThat(context).isEmpty();
    }

    @Test
    void accountsForEveryScreenFieldAcrossTheFourGuidesAndContinuations() {
        var print = current.asset("assets/print.json");
        var labels = current.asset(NativeWideVisitPdf.LEGEND);
        var counts = List.of(176, 192, 214, 242);
        var remaining = new HashSet<String>();
        current.bindings().fields().forEach(field -> remaining.add(field.key()));
        assertThat(print.path("pages").size()).isEqualTo(counts.size());
        for (int index = 0; index < counts.size(); index++) {
            var placements = print.path("pages").path(index).path("placements");
            assertThat(placements.size()).isEqualTo(counts.get(index));
            placements.forEach(item -> remaining.remove(item.path("field").textValue()));
        }
        assertThat(remaining).hasSize(414).contains("p1_fontanelles1wNo");
        for (var key : print.path("withoutPlacement")) {
            assertThat(remaining.remove(key.textValue())).isTrue();
            assertThat(labels.path(key.textValue()).textValue()).isNotBlank();
        }
        assertThat(remaining).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({", No recorded value", "0, Not selected (0)", "1, Selected (1)", "7, Unrecognized stored value (7)"})
    void displaysEveryBcFlagWithoutAssigningMeaningToUnmatchedKeys(String raw, String expected) throws IOException {
        var contract = NativeWideVisitAdapter.CONTRACT;
        var physical = NativeWideArchive.OSCAR_BC.columns(contract);
        var flags = new LinkedHashMap<String, String>();
        for (String key : physical.keySet()) {
            if (!contract.columns().containsKey(key)) flags.put(key, raw);
        }
        assertThat(flags).hasSize(288);
        var labels = current.asset(NativeWideVisitPdf.LEGEND);
        var supplement = new NativeWideArchive.Supplement(17, flags);
        var entries = supplement.entries(labels);
        assertThat(entries).extracting(entry -> entry.get("key")).containsExactlyElementsOf(flags.keySet());
        for (var entry : entries) {
            String key = entry.get("key");
            assertThat(entry).containsEntry("value", expected);
            if (ORIGINAL_KEYS_ONLY.contains(key)) {
                assertThat(entry).containsEntry("topic", "");
            } else {
                assertThat(key).endsWith("No");
                String stem = key.substring(0, key.length() - 2);
                assertThat(physical).containsKey(stem + "Ok");
                assertThat(contract.columns()).containsKey(stem + "Ok");
                assertThat(entry).containsEntry("topic", labels.path(stem + "NotDiscussed").textValue());
            }
        }
        assertThat(entries).filteredOn(entry -> entry.get("topic").isBlank())
                .extracting(entry -> entry.get("key")).containsExactlyInAnyOrderElementsOf(ORIGINAL_KEYS_ONLY);
        assertNoDefaultsOnBcImport(physical.keySet(), flags);
        assertFlagsPrinted(supplement, expected);
    }

    private void assertNoDefaultsOnBcImport(Set<String> physical, Map<String, String> flags) {
        var projection = NativeWideVisitSnapshotUnitTest.chart();
        projection.replaceAll((key, value) -> physical.contains(key) ? value : null);
        var supplement = new NativeWideArchive.Supplement(6, flags);
        var prior = storedVisit(projection, true, supplement);
        var saved = apply(prior, Map.of("c_birthRemarks", "Later"));
        assertThat(prior.selected().supplement().values()).containsExactlyEntriesOf(flags);
        assertThat(saved).containsEntry(FIRST_DEFAULT, null).containsEntry(SECOND_DEFAULT, null);
        assertThat(defaultCount(saved)).isZero();
        projection.forEach((key, value) -> {
            if (!physical.contains(key)) assertThat(saved).containsEntry(key, null);
        });
    }

    private void assertFlagsPrinted(NativeWideArchive.Supplement supplement, String expected) throws IOException {
        var blank = new HashMap<String, String>();
        NativeWideVisitAdapter.CONTRACT.columns().keySet().forEach(key -> blank.put(key, null));
        blank.put("demographic_no", "555005");
        var bytes = NativeWideVisitPdf.render(current, blank, "Unknown", true, supplement);
        try (var report = Loader.loadPDF(bytes)) {
            var reader = new PDFTextStripper();
            reader.setStartPage(5);
            String text = reader.getText(report);
            for (String key : supplement.values().keySet()) {
                assertThat(text).containsOnlyOnce(key + " — " + expected);
            }
        }
    }

    /** Use the installed edition without storing a copy of its content or a patient in this test. */
    private void assertThirdGuide() throws IOException {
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
