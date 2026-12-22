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
package io.github.carlos_emr.carlos.form.engine.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.availability.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.availability.HandlerState;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog.Installed;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageCompiler;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.SourceInventory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
@DisplayName("Catalogue of installed forms")
class InstalledFormsUnitTest {
    @TempDir
    private Path root;
    private final SourceInventory sources = mock(SourceInventory.class);
    private final List<Path> compiled = new ArrayList<>();
    private Instant now = Instant.parse("2026-01-02T03:04:05Z");
    private InstalledForms forms;

    private InstalledForms forms() {
        if (forms == null) forms = new InstalledForms(counting(SamplePackage.compiler()), sources, root, () -> "ON", () -> now, Runnable::run);
        return forms;
    }

    private PackageCompiler counting(PackageCompiler compiler) {
        return directory -> {
            synchronized (compiled) {
                compiled.add(directory);
            }
            return compiler.compile(directory);
        };
    }

    /** The next question makes the catalogue look at the disk. */
    private InstalledForms later(long seconds) {
        now = now.plusSeconds(seconds);
        forms().generation();
        return forms();
    }

    private static SamplePackage named(String sample, String id) {
        return SamplePackage.of(sample).edit("manifest.json", manifest -> manifest.put("id", id))
                .edit(SamplePackage.QUESTIONNAIRE, form -> form.put("url", "https://carlos-emr.github.io/native-forms/Questionnaire/" + id));
    }

    private static SamplePackage release(String sample, String release) {
        return SamplePackage.of(sample).edit("manifest.json", manifest -> manifest.put("release", release))
                .edit(SamplePackage.QUESTIONNAIRE, form -> form.put("version", release));
    }

    @Test
    @DisplayName("should be empty without a root directory or a current generation")
    void shouldBeEmpty_withoutInstallation() {
        assertThat(forms().generation()).isEmpty();
        assertThat(forms().active()).isEmpty();
        assertThat(forms().problems()).isEmpty();
        assertThat(forms().installed()).isEmpty();
        assertThat(forms().problem("visit-check")).get().extracting(HandlerProblem::state, HandlerProblem::formId).containsExactly(HandlerState.MISSING, "visit-check");
        assertThat(forms().releaseProblem("0".repeat(64))).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.RELEASE_MISSING);
        // The relations of the site are registered as history also when no form is installed.
        verify(sources, times(1)).apply(null, "ON");
    }

    @Test
    @DisplayName("should load both samples end to end")
    void shouldLoadSamples_fromGeneration() {
        var generation = SampleGeneration.ofSamples(root);
        assertThat(forms().generation()).isEqualTo(generation.name());
        assertThat(forms().active()).containsOnlyKeys("visit-check", "shape-map");
        assertThat(forms().problems()).isEmpty();
        String shapes = forms().active("shape-map").orElseThrow().manifest();
        assertThat(forms().release(shapes)).get().isSameAs(forms().active("shape-map").orElseThrow());
        assertThat(forms().releaseProblem(shapes)).isEmpty();
        assertThat(forms().problem("shape-map")).isEmpty();
        assertThat(forms().grantedSources(shapes)).containsExactly("fakeShapes");
        assertThat(forms().presenter(shapes)).isPresent();
        assertThat(forms().installed()).extracting(Installed::formId, Installed::state, Installed::problem)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("visit-check", "active", null), org.assertj.core.groups.Tuple.tuple("shape-map", "active", null));
        verify(sources).apply(any(JsonNode.class), eq("ON"));
    }

    @Test
    @DisplayName("should find the form and entry of an original address by its path and most exact query")
    void shouldRoute_byPathAndQuery() {
        SampleGeneration.ofSamples(root);
        var route = forms().route("/form/fakeshapes", Map.of("demographic_no", new String[] {"1"})).orElseThrow();
        assertThat(route.plan().id()).isEqualTo("shape-map");
        assertThat(route.entry()).isNull();
        assertThat(route.patient()).isEqualTo("demographic_no");
        assertThat(route.record()).isEqualTo("formId");
        assertThat(forms().route("/form/fakeshapes", Map.of("preset", new String[] {"large"})).orElseThrow().entry()).isEqualTo("shape-map-large");
        assertThat(forms().route("/form/fakeshapes", Map.of("preset", new String[] {"large", "large"})).orElseThrow().entry()).isNull();
        assertThat(forms().route("/form/fakeshapesprint", Map.of()).orElseThrow().view()).isEqualTo("print");
        assertThat(forms().route("/form/fakeshapes/", Map.of())).isEmpty();
        assertThat(forms().route("/form/FakeShapes", Map.of())).isEmpty();
    }

    @Test
    @DisplayName("should find a form by its registered name, class or unique title")
    void shouldFindForm_byName() {
        SampleGeneration.ofSamples(root);
        assertThat(forms().byName("FakeShapes")).get().extracting(FormPlan::id).isEqualTo("shape-map");
        assertThat(forms().byName("Bilan de visite FICTIF")).get().extracting(FormPlan::id).isEqualTo("visit-check");
        assertThat(forms().byName("FAKE shape map, large")).get().extracting(FormPlan::id).isEqualTo("shape-map");
        assertThat(forms().byName("fakeshapes")).isEmpty();
    }

    @Test
    @DisplayName("should not choose between two forms with the same title")
    void shouldFindNothing_byAmbiguousTitle() {
        var generation = new SampleGeneration(root, 1);
        generation.add(SamplePackage.of("visit-check"), "active", _ -> { });
        generation.add(named("visit-check", "visit-copy"), "active", _ -> { });
        generation.use();
        assertThat(forms().active()).hasSize(2);
        assertThat(forms().byName("FAKE visit check")).isEmpty();
    }

    @Test
    @DisplayName("should keep every other form when one package is damaged")
    void shouldKeepOtherForms_withDamagedPackage() throws IOException {
        var generation = SampleGeneration.ofSamples(root);
        Files.writeString(generation.directory(0).resolve("assets/behaviour.json"), "{}");
        assertThat(forms().active()).containsOnlyKeys("shape-map");
        assertThat(forms().problems()).singleElement().satisfies(problem -> {
            assertThat(problem.state()).isEqualTo(HandlerState.INVALID);
            assertThat(problem.formId()).isEqualTo("visit-check");
            assertThat(problem.label()).isEqualTo("FAKE visit check");
            assertThat(problem.detail()).isEqualTo("DIGEST assets/behaviour.json: does not have the digest of the manifest");
            assertThat(problem.clinical()).doesNotContain("behaviour");
        });
        assertThat(forms().problem("visit-check")).contains(forms().problems().getFirst());
    }

    @Test
    @DisplayName("should refuse a package whose digest, operations or sources the site has not approved")
    void shouldRefusePackage_withoutApproval() {
        var generation = new SampleGeneration(root, 1);
        generation.add(SamplePackage.of("visit-check"), "active", line -> line.put("manifest", "0".repeat(64)));
        generation.add(SamplePackage.of("shape-map"), "active", _ -> { });
        generation.use();
        assertThat(forms().active()).isEmpty();
        assertThat(forms().problems()).extracting(HandlerProblem::state).containsExactly(HandlerState.NOT_APPROVED, HandlerState.NOT_APPROVED);
        assertThat(forms().problem("shape-map").orElseThrow().detail()).contains("measurement.append@1, measurement.history@1").contains("policy.json#/packages/1");
        generation.line(1).putArray("operations").add("measurement.append@1").add("measurement.history@1");
        generation.write();
        assertThat(later(3601).problem("shape-map").orElseThrow().detail()).contains("not granted the sources fakeShapes");
    }

    @Test
    @DisplayName("should refuse both forms that claim the same name and leave the rest")
    void shouldRefuseBoth_withSameAlias() {
        var generation = new SampleGeneration(root, 1);
        generation.add(SamplePackage.of("visit-check"), "active", _ -> { });
        generation.add(SamplePackage.of("shape-map"), "active", SampleGeneration::grantShapes);
        generation.add(named("visit-check", "visit-copy").set("registration", "/aliases", "{'names': ['FakeShapes']}"), "active", _ -> { });
        generation.use();
        assertThat(forms().active()).containsOnlyKeys("visit-check");
        assertThat(forms().problems()).extracting(HandlerProblem::formId).containsExactly("shape-map", "visit-copy");
        assertThat(forms().problems()).allSatisfy(problem -> {
            assertThat(problem.state()).isEqualTo(HandlerState.INVALID);
            assertThat(problem.detail()).contains("The name \"FakeShapes\" belongs to several packages: shape-map 2.1.0, visit-copy 1.0.0");
        });
        assertThat(forms().sourceProblem("fakeShapes")).get().extracting(HandlerProblem::formId).isEqualTo("shape-map");
    }

    @Test
    @DisplayName("should refuse two active releases of one form")
    void shouldRefuseBoth_withTwoActiveReleases() {
        var generation = new SampleGeneration(root, 1);
        generation.add(SamplePackage.of("visit-check"), "active", _ -> { });
        generation.add(release("visit-check", "1.1.0"), "active", _ -> { });
        generation.use();
        assertThat(forms().active()).isEmpty();
        assertThat(forms().problems()).hasSize(2).allSatisfy(problem -> assertThat(problem.detail()).contains("The form visit-check belongs to several packages"));
    }

    @Test
    @DisplayName("should compile a release for earlier records only when a record needs it")
    void shouldCompileHistory_whenNeeded() {
        var generation = new SampleGeneration(root, 1);
        String old = generation.add(SamplePackage.of("visit-check"), "history", _ -> { });
        generation.add(release("visit-check", "1.1.0"), "active", line -> line.putArray("opens").add(old));
        generation.use();
        assertThat(forms().active("visit-check").orElseThrow().release()).isEqualTo("1.1.0");
        assertThat(forms().presenter(old).orElseThrow().release()).isEqualTo("1.1.0");
        assertThat(compiled).hasSize(1);
        assertThat(forms().release(old).orElseThrow().release()).isEqualTo("1.0.0");
        assertThat(forms().release(old)).isPresent();
        assertThat(compiled).hasSize(2);
    }

    @Test
    @DisplayName("should never open a revoked release and say so")
    void shouldRefuseRelease_whenRevoked() {
        var generation = new SampleGeneration(root, 1);
        String withdrawn = generation.add(SamplePackage.of("shape-map"), "revoked", SampleGeneration::grantShapes);
        generation.use();
        assertThat(forms().release(withdrawn)).isEmpty();
        assertThat(compiled).isEmpty();
        assertThat(forms().releaseProblem(withdrawn)).get().extracting(HandlerProblem::state, HandlerProblem::label).containsExactly(HandlerState.REVOKED, "FAKE shape map");
        assertThat(forms().problem("shape-map")).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.REVOKED);
        assertThat(forms().sourceProblem("fakeShapes")).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.REVOKED);
    }

    @Test
    @DisplayName("should take over a new generation after five seconds and compile nothing before")
    void shouldTakeOver_newGeneration() {
        var generation = SampleGeneration.ofSamples(root);
        assertThat(forms().generation()).isEqualTo(generation.name());
        var next = new SampleGeneration(root, 2);
        next.add(SamplePackage.of("visit-check"), "active", _ -> { });
        next.use();
        assertThat(later(4).generation()).isEqualTo(generation.name());
        assertThat(compiled).hasSize(2);
        assertThat(later(1).generation()).isEqualTo(next.name());
        assertThat(forms().active()).containsOnlyKeys("visit-check");
        assertThat(later(6).active()).hasSize(1);
        assertThat(compiled).hasSize(3);
    }

    @Test
    @DisplayName("should keep the old generation when the new one cannot be read, and recover")
    void shouldKeepGeneration_withUnreadablePolicy() throws IOException {
        var generation = SampleGeneration.ofSamples(root);
        assertThat(forms().active()).hasSize(2);
        var next = new SampleGeneration(root, 2);
        next.add(SamplePackage.of("visit-check"), "active", _ -> { });
        next.use();
        Files.writeString(next.directory().resolve("policy.json"), "{\"format\": 1, \"format\": 1}");
        assertThat(later(6).active()).hasSize(2);
        assertThat(forms().generation()).isEqualTo(generation.name());
        assertThat(forms().problems()).singleElement().satisfies(problem -> {
            assertThat(problem.state()).isEqualTo(HandlerState.UNREADABLE);
            assertThat(problem.detail()).startsWith("SCHEMA policy.json#/format");
        });
        next.write();
        assertThat(later(6).generation()).isEqualTo(next.name());
        assertThat(forms().problems()).isEmpty();
    }

    @Test
    @DisplayName("should refuse a current name that is not a generation, a link and a foreign policy")
    void shouldRefuseGeneration_withUnsafeName() throws IOException {
        SampleGeneration.ofSamples(root);
        for (String name : List.of("../../etc", "", "20260101000001-00000000000A")) {
            SampleGeneration.use(root, name);
            assertThat(later(6).problems()).as(name).singleElement().extracting(HandlerProblem::detail).asString().startsWith("SCHEMA CURRENT");
        }
        Path elsewhere = Files.createDirectory(root.resolve("elsewhere"));
        Files.createSymbolicLink(root.resolve("generations/20260101000009-000000000009"), Files.createTempDirectory(elsewhere, "x"));
        SampleGeneration.use(root, "20260101000009-000000000009");
        assertThat(later(6).problems()).singleElement().extracting(HandlerProblem::detail).asString().contains("policy.json");
        var other = new SampleGeneration(root, 3);
        other.policy().put("generation", "20260101000001-000000000001");
        other.use();
        assertThat(later(6).problems()).singleElement().extracting(HandlerProblem::detail).asString().contains("is not the name of the directory");
        assertThat(forms().active()).isEmpty();
    }

    @Test
    @DisplayName("should notice a deleted package directory and a changed manifest")
    void shouldNoticeChange_inPackageDirectory() throws IOException {
        var generation = SampleGeneration.ofSamples(root);
        assertThat(forms().active()).hasSize(2);
        try (Stream<Path> files = Files.walk(generation.directory(0))) {
            for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(file);
        }
        assertThat(later(6).active()).containsOnlyKeys("shape-map");
        assertThat(forms().problem("visit-check")).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.MISSING);
        Path manifest = generation.directory(1).resolve("manifest.json");
        Files.writeString(manifest, Files.readString(manifest) + " ");
        assertThat(later(6).active()).isEmpty();
        assertThat(forms().problem("shape-map")).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.NOT_APPROVED);
    }

    @Test
    @DisplayName("should notice damage with the old time and size within an hour")
    void shouldNoticeSilentDamage_whenReadAgain() throws IOException {
        var generation = SampleGeneration.ofSamples(root);
        assertThat(forms().active()).hasSize(2);
        Path reports = generation.directory(0).resolve("assets/reports.json");
        FileTime time = Files.getLastModifiedTime(reports);
        byte[] bytes = Files.readAllBytes(reports);
        bytes[bytes.length / 2] ^= 1;
        Files.write(reports, bytes);
        Files.setLastModifiedTime(reports, time);
        assertThat(later(6).active()).hasSize(2);
        assertThat(later(3600).active()).containsOnlyKeys("shape-map");
    }

    @Test
    @DisplayName("should keep the old generation while the database refuses the inventory")
    void shouldKeepGeneration_whenDatabaseFails() {
        var generation = SampleGeneration.ofSamples(root);
        assertThat(forms().active()).hasSize(2);
        when(sources.apply(any(), any())).thenThrow(new IllegalStateException("SELECT 'private'"));
        var next = new SampleGeneration(root, 2);
        next.use();
        assertThat(later(6).generation()).isEqualTo(generation.name());
        assertThat(forms().problems()).singleElement().satisfies(problem -> {
            assertThat(problem.state()).isEqualTo(HandlerState.STORAGE_UNAVAILABLE);
            assertThat(problem.detail()).doesNotContain("private");
        });
    }

    @Test
    @DisplayName("should show a source that the site inventory could not take over")
    void shouldReportSource_whenRefused() {
        when(sources.apply(any(), any())).thenReturn(List.of(new SourceInventory.Problem("fakeShapes", "A frozen source cannot be written again")));
        SampleGeneration.ofSamples(root);
        assertThat(forms().active()).hasSize(2);
        assertThat(forms().problems()).singleElement().extracting(HandlerProblem::detail).isEqualTo("inventory.json fakeShapes: A frozen source cannot be written again");
    }

    @Test
    @DisplayName("should answer an unknown release while the generation is unreadable with that fault")
    void shouldExplainFault_withoutAnyGeneration() {
        SampleGeneration.use(root, "20260101000001-000000000001");
        assertThat(forms().problem("visit-check")).get().extracting(HandlerProblem::state, HandlerProblem::formId).containsExactly(HandlerState.UNREADABLE, "visit-check");
        assertThat(forms().releaseProblem("0".repeat(64))).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.UNREADABLE);
        assertThat(forms().active("visit-check")).isEqualTo(Optional.empty());
    }
}
