/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog.Installed;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageCompiler;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.SourceInventory;
import io.github.carlos_emr.carlos.form.engine.store.WriterBindings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.apache.commons.io.function.IOConsumer;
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

    /** A second form. Only one form of a site can be attachable. */
    private static SamplePackage named(String sample, String id) {
        return SamplePackage.of(sample).edit("assets/registration.json", registration -> registration.remove("attachable")).edit("manifest.json", manifest -> manifest.put("id", id))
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
    @DisplayName("a foreground report reader checks the site inventory without applying it")
    void shouldVerifyOnly_whenRunningReadOnly() {
        var generation = SampleGeneration.ofSamples(root);
        when(sources.verify(any(JsonNode.class), eq("BC"))).thenReturn(List.of(new SourceInventory.Problem("fakeShapes", "not installed")));
        var reader = InstalledForms.readOnly(SamplePackage.compiler(), sources, root.toString(), " bc ");
        assertThat(reader.generation()).isEqualTo(generation.name());
        assertThat(reader.active()).containsOnlyKeys("visit-check", "shape-map");
        assertThat(reader.problems()).extracting(HandlerProblem::state, HandlerProblem::label)
                .containsExactly(tuple(HandlerState.STORAGE_MISMATCH, "fakeShapes"));
        verify(sources, never()).apply(any(), any());
    }

    @Test
    @DisplayName("a foreground reader recovers when the site applies the same generation's inventory")
    void shouldRetryUnappliedInventory_withoutRecompilingOrWriting() {
        var generation = SampleGeneration.ofSamples(root);
        var pending = List.of(new SourceInventory.Problem("fakeShapes", "not installed"));
        when(sources.verify(any(JsonNode.class), eq("ON"))).thenReturn(pending).thenReturn(List.of()).thenReturn(pending).thenReturn(List.of());
        var reader = InstalledForms.readOnly(counting(SamplePackage.compiler()), sources, root, "ON", () -> now);
        var plan = reader.active("shape-map").orElseThrow();
        now = now.plusSeconds(4);
        assertThat(reader.problems()).extracting(HandlerProblem::state).containsExactly(HandlerState.STORAGE_MISMATCH);
        verify(sources).verify(any(JsonNode.class), eq("ON"));

        now = now.plusSeconds(1);
        assertThat(reader.problems()).isEmpty();
        assertThat(reader.active("shape-map").orElseThrow()).isSameAs(plan);
        assertThat(compiled).hasSize(2);
        now = now.plusSeconds(5);
        assertThat(reader.generation()).isEqualTo(generation.name());
        verify(sources, times(2)).verify(any(JsonNode.class), eq("ON"));

        // The hourly integrity check also verifies the database, even with unchanged inventory bytes.
        now = now.plusSeconds(3600);
        assertThat(reader.problems()).extracting(HandlerProblem::label).containsExactly("fakeShapes");
        now = now.plusSeconds(3600);
        assertThat(reader.problems()).isEmpty();
        verify(sources, times(4)).verify(any(JsonNode.class), eq("ON"));
        verify(sources, never()).apply(any(), any());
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
                .containsExactly(tuple("visit-check", "active", null), tuple("shape-map", "active", null));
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
    @DisplayName("should refuse a package whose digest, operations, sources, addresses or names the site has not approved")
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
        generation.line(1).putArray("sources").add("fakeShapes");
        generation.line(1).putArray("addresses").add("/form/fakeshapes");
        generation.write();
        // The address could be one of CARLOS itself, so the message names it.
        assertThat(later(3601).problem("shape-map").orElseThrow().detail()).isEqualTo("NOT_APPROVED policy.json#/packages/1: The site has not granted the addresses /form/fakeshapesprint");
        assertThat(forms().route("/form/fakeshapes", Map.of())).isEmpty();
        generation.line(1).withArray("addresses").add("/form/fakeshapesprint");
        generation.write();
        assertThat(later(3601).problem("shape-map").orElseThrow().detail()).endsWith("The site has not granted the names FakeShapes");
        generation.line(1).putArray("names").add("FakeShapes");
        generation.write();
        assertThat(later(3601).problem("shape-map")).isEmpty();
        assertThat(forms().route("/form/fakeshapes", Map.of())).isPresent();
    }

    @Test
    @DisplayName("should not need the grant of an address for a release that is only kept for its records")
    void shouldOpenRelease_withoutAddressGrant() {
        var generation = new SampleGeneration(root, 1);
        String manifest = generation.add(SamplePackage.of("shape-map"), "history", line -> {
            SampleGeneration.grantShapes(line);
            line.remove(List.of("addresses", "names"));
        });
        generation.use();
        assertThat(forms().release(manifest)).isPresent();
        assertThat(forms().route("/form/fakeshapes", Map.of())).isEmpty();
    }

    /** The original page would save beside the engine, and one such record makes the whole source unusable. */
    @Test
    @DisplayName("should keep the addresses and names of a package that is damaged, missing or not approved")
    void shouldKeepClaims_withFault() throws IOException {
        var damages = List.<IOConsumer<SampleGeneration>>of(
                generation -> Files.writeString(generation.directory(1).resolve("assets/registration.json"), "{}"),
                generation -> Files.move(generation.directory(1), root.resolve("elsewhere")),
                generation -> {
                    generation.line(1).putArray("operations");
                    generation.write();
                });
        for (int i = 0; i < damages.size(); i++) {
            var generation = new SampleGeneration(root, i + 1);
            generation.add(SamplePackage.of("visit-check"), "active", _ -> { });
            generation.add(SamplePackage.of("shape-map"), "active", SampleGeneration::grantShapes);
            damages.get(i).accept(generation.use());
            var forms = later(10);
            var problem = forms.problem("shape-map").orElseThrow();
            assertThat(forms.route("/form/fakeshapes", Map.of())).isEmpty();
            assertThat(forms.routeProblem("/form/fakeshapes")).contains(problem);
            assertThat(forms.byName("FakeShapes")).isEmpty();
            assertThat(forms.nameProblem("FakeShapes")).contains(problem);
            assertThat(forms.nameProblem("formFakeShapes")).contains(problem);
            assertThat(forms.routeProblem("/form/unknown")).isEmpty();
            assertThat(forms.nameProblem("FAKE visit check")).isEmpty();
        }
    }

    @Test
    @DisplayName("should keep an address that several packages claim from the page of the earlier program")
    void shouldKeepAddress_whenContested() {
        contested();
        assertThat(forms().route("/form/fakeshapes", Map.of())).isEmpty();
        assertThat(forms().routeProblem("/form/fakeshapes")).get().extracting(HandlerProblem::formId).isEqualTo("shape-map");
    }

    /** A policy from before names were granted still names the sources, and the site knows these by name and table. */
    @Test
    @DisplayName("should keep the names of the granted sources when the policy grants no names")
    void shouldKeepNames_ofGrantedSources() {
        var generation = new SampleGeneration(root, 1);
        generation.add(SamplePackage.of("shape-map"), "active", line -> {
            SampleGeneration.grantShapes(line);
            line.remove("names");
        });
        generation.use();
        assertThat(forms().problem("shape-map").orElseThrow().detail()).endsWith("The site has not granted the names FakeShapes");
        assertThat(forms().nameProblem("FakeShapes")).isPresent();
        assertThat(forms().nameProblem("formFakeShapes")).isPresent();
        assertThat(forms().nameProblem("formFakeShapeMarks")).isEmpty();
    }

    @Test
    @DisplayName("should not keep an address that the site has not granted")
    void shouldNotKeepAddress_withoutGrant() {
        var generation = new SampleGeneration(root, 1);
        generation.add(named("visit-check", "visit-copy").set("registration", "/aliases", "{'names': ['Sign out'], 'paths': [{'path': '/logout'}]}"), "active", _ -> { });
        generation.use();
        assertThat(forms().problem("visit-copy").orElseThrow().detail()).contains("not granted the addresses /logout");
        assertThat(forms().routeProblem("/logout")).isEmpty();
        assertThat(forms().nameProblem("Sign out")).isEmpty();
    }

    @Test
    @DisplayName("should refuse a package that reads a site setting without approval")
    void shouldRefusePackage_withUnapprovedSetting() {
        var generation = new SampleGeneration(root, 1);
        generation.add(SamplePackage.of("visit-check").set("behaviour", "/prefill/0", "{'item': 'patientName', 'value': {'fact': 'site.setting.FAKE_ward'}, 'overflow': 'blank'}")
                .set("manifest.json", "/requires/settings", "['site.setting.FAKE_ward']"), "active", _ -> { });
        generation.use();
        var refused = forms().problem("visit-check").orElseThrow();
        assertThat(refused.state()).isEqualTo(HandlerState.NOT_APPROVED);
        assertThat(refused.detail()).contains("has not approved the settings site.setting.FAKE_ward");
        generation.line(0).putArray("settings").add("site.setting.FAKE_ward");
        generation.write();
        assertThat(later(3601).active()).containsOnlyKeys("visit-check");
    }

    /** A generation that the installer would refuse: a copy of the first form claims a name, an address and nothing else of the second. */
    private SampleGeneration contested() {
        var generation = new SampleGeneration(root, 1);
        generation.add(SamplePackage.of("visit-check"), "active", _ -> { });
        generation.add(SamplePackage.of("shape-map"), "active", SampleGeneration::grantShapes);
        generation.add(named("visit-check", "visit-copy").set("registration", "/aliases", "{'names': ['FakeShapes'], 'paths': [{'path': '/form/fakeshapes'}]}"), "active",
                line -> {
                    line.putArray("addresses").add("/form/fakeshapes");
                    line.putArray("names").add("FakeShapes");
                });
        return generation.use();
    }

    @Test
    @DisplayName("should refuse new records of both forms that claim the same name and leave the rest")
    void shouldRefuseNewRecords_withContestedName() {
        contested();
        assertThat(forms().active()).containsOnlyKeys("visit-check");
        for (var problems : List.of(forms().problems(), forms().installed().stream().map(Installed::problem).filter(Objects::nonNull).toList())) {
            assertThat(problems).extracting(HandlerProblem::formId).containsExactly("shape-map", "visit-copy");
            assertThat(problems).allSatisfy(problem -> {
                assertThat(problem.state()).isEqualTo(HandlerState.INVALID);
                assertThat(problem.detail()).contains("The name \"FakeShapes\" belongs to several packages: shape-map 2.1.0, visit-copy 1.0.0");
            });
        }
        assertThat(forms().problem("shape-map")).isPresent();
        assertThat(forms().problem("visit-check")).isEmpty();
    }

    @Test
    @DisplayName("should refuse a second form whose records can be attached")
    void shouldRefuseSecondForm_withAttachableRecords() {
        var generation = new SampleGeneration(root, 1);
        generation.add(SamplePackage.of("visit-check"), "active", _ -> { });
        generation.add(named("visit-check", "visit-copy").set("registration", "/attachable", "'summary'"), "active", _ -> { });
        generation.use();
        assertThat(forms().problems()).extracting(HandlerProblem::detail).hasSize(2)
                .allMatch(detail -> detail.endsWith("The right to attach records belongs to several packages: visit-check 1.0.0, visit-copy 1.0.0"));
    }

    @Test
    @DisplayName("should still open saved records of contested forms through their exact release")
    void shouldOpenSavedRecords_withContestedName() {
        var generation = contested();
        for (int line : new int[] {1, 2}) {
            String manifest = generation.line(line).get("manifest").textValue();
            assertThat(forms().release(manifest)).get().extracting(FormPlan::manifest).isEqualTo(manifest);
            assertThat(forms().presenter(manifest)).get().extracting(FormPlan::manifest).isEqualTo(manifest);
            // The lifecycle opens it for reading only because of this.
            assertThat(forms().releaseProblem(manifest)).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.INVALID);
        }
        assertThat(forms().current("shape-map")).isPresent();
        assertThat(forms().reader("fakeShapes")).get().extracting(FormPlan::id).isEqualTo("shape-map");
    }

    @Test
    @DisplayName("should refuse only the contested address and name of contested forms")
    void shouldKeepOtherAddresses_withContestedName() {
        contested();
        assertThat(forms().byName("FakeShapes")).isEmpty();
        assertThat(forms().route("/form/fakeshapes", Map.of())).isEmpty();
        assertThat(forms().route("/form/fakeshapesprint", Map.of())).isPresent();
        assertThat(forms().route("/form/fakeshapes", Map.of("preset", new String[] {"large"}))).get().extracting(FormCatalog.Route::entry).isEqualTo("shape-map-large");
    }

    @Test
    @DisplayName("should let nobody open records of a source that two forms claim, except through their release")
    void shouldRefuseSource_whenContested() {
        var generation = new SampleGeneration(root, 1);
        String first = generation.add(SamplePackage.of("shape-map"), "active", SampleGeneration::grantShapes);
        String second = generation.add(named("shape-map", "shape-copy").set("registration", "/aliases", "{}"), "active", SampleGeneration::grantShapes);
        generation.use();
        assertThat(forms().active()).isEmpty();
        assertThat(forms().reader("fakeShapes")).isEmpty();
        assertThat(forms().sourceProblem("fakeShapes")).get().extracting(HandlerProblem::detail).asString()
                .contains("The source fakeShapes belongs to several packages: shape-map 2.1.0, shape-copy 2.1.0");
        assertThat(forms().release(first)).isPresent();
        assertThat(forms().release(second)).isPresent();
    }

    @Test
    @DisplayName("should not let a package without the grant contest a source")
    void shouldKeepSource_fromUnapprovedClaim() {
        var generation = new SampleGeneration(root, 1);
        generation.add(SamplePackage.of("shape-map"), "active", SampleGeneration::grantShapes);
        generation.add(named("shape-map", "shape-copy").set("registration", "/aliases", "{}"), "active", line -> {
            SampleGeneration.grantShapes(line);
            line.remove("sources");
        });
        generation.use();
        assertThat(forms().active()).containsOnlyKeys("shape-map");
        assertThat(forms().problem("shape-copy")).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.NOT_APPROVED);
        assertThat(forms().reader("fakeShapes")).get().extracting(FormPlan::id).isEqualTo("shape-map");
    }

    @Test
    @DisplayName("should refuse new records with two active releases of one form and still open both releases")
    void shouldRefuseNewRecords_withTwoActiveReleases() {
        var generation = new SampleGeneration(root, 1);
        String first = generation.add(SamplePackage.of("visit-check"), "active", _ -> { });
        String second = generation.add(release("visit-check", "1.1.0"), "active", _ -> { });
        generation.use();
        assertThat(forms().active()).isEmpty();
        assertThat(forms().current("visit-check")).isEmpty();
        assertThat(forms().problems()).hasSize(2).allSatisfy(problem -> assertThat(problem.detail()).contains("The form visit-check belongs to several packages"));
        assertThat(forms().release(first).orElseThrow().release()).isEqualTo("1.0.0");
        assertThat(forms().release(second).orElseThrow().release()).isEqualTo("1.1.0");
    }

    @Test
    @DisplayName("should keep a release revoked that the policy also lists as active")
    void shouldKeepRevoked_withRepeatedRelease() {
        var generation = new SampleGeneration(root, 1);
        String manifest = generation.add(SamplePackage.of("visit-check"), "active", _ -> { });
        var again = generation.line(0).deepCopy().put("state", "revoked");
        ((ArrayNode) generation.policy().get("packages")).add(again);
        generation.use();
        assertThat(forms().active()).isEmpty();
        assertThat(forms().release(manifest)).isEmpty();
        assertThat(forms().releaseProblem(manifest)).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.REVOKED);
    }

    @Test
    @DisplayName("should say that an approved release is not there")
    void shouldReportMissing_forAbsentDirectory() {
        var generation = SampleGeneration.ofSamples(root);
        for (String state : List.of("active", "history")) {
            ((ArrayNode) generation.policy().get("packages")).addObject().put("id", "absent-" + state).put("release", "1.0.0").put("manifest", state.equals("active") ? "1".repeat(64) : "2".repeat(64))
                    .put("path", "packages/absent-" + state + "/1.0.0-111111111111").put("state", state);
        }
        generation.write();
        assertThat(forms().active()).containsOnlyKeys("visit-check", "shape-map");
        assertThat(forms().problem("absent-active")).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.MISSING);
        assertThat(forms().releaseProblem("2".repeat(64))).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.RELEASE_MISSING);
        assertThat(forms().installed().get(3).problem().detail()).isEqualTo("RELEASE_MISSING policy.json#/packages/3: The package directory does not exist");
    }

    @Test
    @DisplayName("should offer 59 forms when 1 of 60 is damaged")
    void shouldKeepOtherForms_withOneDamagedOfSixty() throws IOException {
        var generation = new SampleGeneration(root, 1);
        for (int i = 0; i < 60; i++) generation.add(named("visit-check", "visit-" + i), "active", _ -> { });
        generation.use();
        Files.write(generation.directory(17).resolve("assets/reports.json"), new byte[] {'{'});
        assertThat(forms().active()).hasSize(59).doesNotContainKey("visit-17");
        assertThat(forms().problems()).singleElement().extracting(HandlerProblem::formId).isEqualTo("visit-17");
        assertThat(forms().active().keySet().stream().limit(2)).containsExactly("visit-0", "visit-1");
    }

    @Test
    @DisplayName("should answer from the old generation while the new one is compiled, and leave a running request its plan")
    void shouldAnswerFromOld_whileNewIsCompiled() throws Exception {
        var generation = SampleGeneration.ofSamples(root);
        var compiling = new CountDownLatch(1);
        var proceed = new CountDownLatch(1);
        var started = new AtomicBoolean();
        PackageCompiler slow = directory -> {
            if (started.get()) {
                compiling.countDown();
                Awaits.await(proceed);
            }
            return SamplePackage.compiler().compile(directory);
        };
        var workers = new ArrayList<Thread>();
        forms = new InstalledForms(slow, sources, root, () -> "ON", () -> now, task -> workers.add(Thread.ofVirtual().start(task)));
        FormPlan opened = forms.active("shape-map").orElseThrow();
        started.set(true);
        var next = new SampleGeneration(root, 2);
        next.add(release("visit-check", "1.1.0"), "active", _ -> { });
        next.use();
        now = now.plusSeconds(6);
        assertThat(forms.generation()).isEqualTo(generation.name());
        Awaits.await(compiling);
        assertThat(forms.generation()).isEqualTo(generation.name());
        assertThat(forms.active()).containsOnlyKeys("visit-check", "shape-map");
        proceed.countDown();
        assertThat(workers).hasSize(1);
        workers.getFirst().join();
        assertThat(forms.generation()).isEqualTo(next.name());
        assertThat(forms.active()).containsOnlyKeys("visit-check");
        // The plan of the running request is still complete, including its media.
        assertThat(opened.questions()).containsKey("edgeSum");
        assertThat(Files.size(opened.assets().get("assets/grid.png").file())).isPositive();
        assertThat(forms.releaseProblem(opened.manifest())).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.RELEASE_MISSING);
    }

    /** Waiting without an endless test. */
    private static final class Awaits {
        static void await(CountDownLatch latch) {
            try {
                if (!latch.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("Nothing happened");
            } catch (InterruptedException interrupted) {
                throw new IllegalStateException(interrupted);
            }
        }
    }

    @Test
    @DisplayName("should never mix two generations when CURRENT changes under many requests")
    void shouldStayConsistent_underConcurrentSwitches() throws Exception {
        var one = SampleGeneration.ofSamples(root);
        var two = new SampleGeneration(root, 2);
        two.add(release("visit-check", "1.1.0"), "active", _ -> { });
        two.write();
        var clock = new AtomicLong();
        forms = new InstalledForms(SamplePackage.compiler(), sources, root, () -> "ON", () -> Instant.EPOCH.plusSeconds(clock.incrementAndGet()),
                task -> Thread.ofVirtual().start(task));
        var seen = new ConcurrentHashMap<String, Boolean>();
        try (var requests = Executors.newVirtualThreadPerTaskExecutor()) {
            var results = new ArrayList<Future<?>>();
            for (int i = 0; i < 300; i++) {
                SampleGeneration.use(root, i % 2 == 0 ? two.name() : one.name());
                results.add(requests.submit(() -> {
                    var active = forms.active();
                    String release = active.get("visit-check").release();
                    seen.put(release, true);
                    assertThat(active.containsKey("shape-map")).isEqualTo(release.equals("1.0.0"));
                }));
                if (i % 25 == 0) Thread.sleep(20);
            }
            for (var result : results) result.get();
        }
        assertThat(seen).containsOnlyKeys("1.0.0", "1.1.0");
        assertThat(forms.problems()).isEmpty();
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
    void shouldOfferAnApprovedCorrection_withoutChangingThePresenter() {
        var generation = new SampleGeneration(root, 1);
        String old = generation.add(SamplePackage.of("visit-check"), "history", _ -> { });
        String next = generation.add(release("visit-check", "1.0.1"), "active", line -> line.putArray("printCorrections").add(old));
        generation.use();

        assertThat(forms().printCorrection(old).orElseThrow().manifest()).isEqualTo(next);
        assertThat(forms().presenter(old)).isEmpty();
        assertThat(forms().release(old).orElseThrow().release()).isEqualTo("1.0.0");
        assertThat(forms().printCorrection(next)).isEmpty();
    }

    @Test
    void shouldRefuseChangesToContent_whenApprovedOnlyForCorrectedPrinting() {
        var generation = new SampleGeneration(root, 1);
        String old = generation.add(SamplePackage.of("visit-check"), "history", _ -> { });
        var changed = release("visit-check", "1.0.1").set("reports", "/reports/summary/title", "'FAKE relabelled'");
        generation.add(changed, "active", line -> line.putArray("printCorrections").add(old));
        generation.use();

        assertThat(forms().active("visit-check")).isEmpty();
        assertThat(forms().printCorrection(old)).isEmpty();
        assertThat(forms().release(old)).isPresent();
    }

    @Test
    void shouldRefuseTwoDifferentUsesOfTheSameApproval() {
        var generation = new SampleGeneration(root, 1);
        String old = generation.add(SamplePackage.of("visit-check"), "history", _ -> { });
        generation.add(release("visit-check", "1.0.1"), "active", line -> {
            line.putArray("printCorrections").add(old);
            line.putArray("opens").add(old);
        });
        generation.use();

        assertThat(forms().active("visit-check")).isEmpty();
        assertThat(forms().printCorrection(old)).isEmpty();
        assertThat(forms().presenter(old)).isEmpty();
        assertThat(forms().release(old)).isPresent();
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
    @DisplayName("should refuse active package whose opens list cites a revoked release")
    void shouldRefuseActivePackage_whenOpensReferencesRevokedRelease() {
        var generation = new SampleGeneration(root, 1);
        String revoked = generation.add(release("visit-check", "1.0.0"), "revoked", _ -> { });
        generation.add(release("visit-check", "1.1.0"), "active", line -> line.putArray("opens").add(revoked));
        generation.use();

        assertThat(forms().active("visit-check")).isEmpty();
        assertThat(forms().presenter(revoked)).isEmpty();
        assertThat(forms().problem("visit-check")).get().extracting(HandlerProblem::state).isEqualTo(HandlerState.INVALID);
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
    @DisplayName("should retry a refused writer at the next poll and retain the reader until recovery")
    void shouldRetryWriter_whenSourceAccessRecoversWithoutAFileChange() {
        SampleGeneration.ofSamples(root);
        var problem = new SourceInventory.Problem("fakeShapes", "temporarily unavailable");
        when(sources.apply(any(), eq("ON"))).thenReturn(List.of(problem)).thenReturn(List.of());
        when(sources.writers(any(), any(), eq(List.of("fakeShapes")), eq(false)))
                .thenReturn(Map.of("shape-map", new WriterBindings.Decision(true, "cannot inspect fakeShapes")));
        when(sources.writers(any(), any(), eq(List.of()), eq(false)))
                .thenReturn(Map.of("shape-map", new WriterBindings.Decision(true, null)));

        assertThat(forms().active()).containsOnlyKeys("visit-check");
        assertThat(forms().problem("shape-map").orElseThrow().state()).isEqualTo(HandlerState.STORAGE_MISMATCH);
        assertThat(forms().reader("fakeShapes")).isPresent();
        assertThat(later(4).active("shape-map")).isEmpty();
        assertThat(later(1).active("shape-map").orElseThrow().numbering()).isEqualTo("shape-map");
        assertThat(forms().problems()).isEmpty();
        assertThat(later(5).active()).hasSize(2);
        verify(sources, times(2)).apply(any(), eq("ON"));
        assertThat(compiled).hasSize(4);
    }

    @Test
    @DisplayName("should show a source that the site inventory could not take over")
    void shouldReportSource_whenRefused() {
        when(sources.apply(any(), any())).thenReturn(List.of(new SourceInventory.Problem("fakeShapes", "A frozen source cannot be written again")));
        SampleGeneration.ofSamples(root);
        assertThat(forms().active()).hasSize(2);
        assertThat(forms().problems()).singleElement().extracting(HandlerProblem::detail).isEqualTo("inventory.json fakeShapes: A frozen source cannot be written again");
        assertThat(later(5).problems()).hasSize(1);
        assertThat(later(3600).problems()).hasSize(1);
        verify(sources).apply(any(), any());
        verify(sources, never()).verify(any(), any());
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
