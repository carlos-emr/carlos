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
package io.github.carlos_emr.carlos.form.structured.service;

import static io.github.carlos_emr.carlos.form.structured.WalkFixture.definition;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

@Tag("unit")
@Tag("form")
class NativeFormRequirementsUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static ObjectNode contract(String... features) {
        var data = JSON.createObjectNode().put("format", 1).put("form", "2minwalk")
                .put("edition", "legacy").put("scope", "candidate");
        var required = data.putArray("requires");
        for (String feature : features) required.add(feature);
        data.putArray("checks").addObject().put("feature", features[0]).put("event", "change")
                .put("when", "Edit distance").put("expect", "Retain the entered value.")
                .putArray("fields").add("distance");
        data.putArray("gaps");
        return data;
    }

    private static ObjectNode workflow() {
        var workflow = JSON.createObjectNode().put("format", 1);
        workflow.putArray("pendingHostCapabilities");
        return workflow;
    }

    private static Definition packageWith(ObjectNode contract, ObjectNode workflow, Map<String, String> extra) {
        var form = definition();
        var assets = new HashMap<>(extra);
        if (contract != null) assets.put(NativeFormRequirements.ASSET, contract.toString());
        if (workflow != null) assets.put("assets/workflow.json", workflow.toString());
        return new Definition(form.family(), form.view(), form.formClass(), form.table(), form.bindings(),
                form.digest(), form.title(), form.json(), assets, null, form.views());
    }

    private static void rejected(Consumer<ObjectNode> mutate) {
        var contract = contract("shared-grid");
        mutate.accept(contract);
        assertThatThrownBy(() -> NativeFormRequirements.read(contract, definition().bindings()))
                .isInstanceOf(IOException.class);
    }

    @Test
    void rejectsInvalidIdentityShapeAndVocabulary() {
        rejected(c -> c.put("format", 2));
        rejected(c -> c.put("format", "1"));
        rejected(c -> c.put("form", "other"));
        rejected(c -> c.put("edition", "other"));
        rejected(c -> c.put("scope", "live"));
        rejected(c -> c.put("approved", true));
        rejected(c -> c.remove("gaps"));
        rejected(c -> c.putArray("requires"));
        rejected(c -> c.putArray("requires").add("shared-grid").add("shared-grid"));
        rejected(c -> c.putArray("requires").add("shared-grid").add("Invalid_feature"));
        rejected(c -> c.putArray("requires").add("shared-grid").add("a".repeat(65)));
        rejected(c -> c.putArray("gaps").add("unknown\nissue"));
        rejected(c -> c.putArray("gaps").add("unknown").add("unknown"));
    }

    @Test
    void validatesEveryScenarioAgainstTheDeclaredFeatureAndBoundFields() {
        rejected(c -> c.putArray("checks"));
        rejected(c -> c.withObject("/checks/0").put("event", "run"));
        rejected(c -> c.withObject("/checks/0").put("feature", "browser-print"));
        rejected(c -> c.withObject("/checks/0").put("when", " "));
        rejected(c -> c.withObject("/checks/0").put("expect", "x".repeat(1025)));
        rejected(c -> c.withObject("/checks/0").put("script", "test"));
        rejected(c -> c.withObject("/checks/0").putArray("fields").add("unknown"));
        rejected(c -> c.withObject("/checks/0").putArray("fields").add("distance").add("distance"));
        rejected(c -> c.withObject("/checks/0").remove("fields"));
        rejected(c -> {
            var check = c.at("/checks/0");
            var checks = c.putArray("checks");
            for (int i = 0; i < 129; i++) checks.add(check);
        });
    }

    @Test
    void inventoryCanDescribeFutureRequirementsWithoutAuthorizingInstallation() throws IOException {
        var review = contract("future-feature").put("scope", "review");
        assertThat(NativeFormRequirements.read(review, definition().bindings())).containsExactly("future-feature");
        var reviewed = packageWith(review, workflow(), Map.of());
        assertThatThrownBy(() -> NativeFormRequirements.verify(reviewed, false))
                .isInstanceOf(IOException.class).hasMessageContaining("Review-only");
        var future = packageWith(review.put("scope", "candidate"), workflow(), Map.of());
        assertThatThrownBy(() -> NativeFormRequirements.verify(future, true))
                .isInstanceOf(IOException.class).hasMessageContaining("unavailable");
    }

    @Test
    void requiresAContractForPinnedActiveReleasesAndValidatesLegacyContractsWhenPresent() throws IOException {
        NativeFormRequirements.verify(definition(), false);
        assertThatThrownBy(() -> NativeFormRequirements.verify(definition(), true))
                .isInstanceOf(IOException.class).hasMessageContaining("lacks");
        var contract = contract("shared-grid");
        NativeFormRequirements.verify(packageWith(contract, workflow(), Map.of()), true);
        assertThatThrownBy(() -> NativeFormRequirements.verify(packageWith(contract, null, Map.of()), true))
                .isInstanceOf(IOException.class).hasMessageContaining("workflow");
        var pending = workflow();
        pending.putArray("pages").addObject().putArray("pendingHostCapabilities").add("calculation");
        assertThatThrownBy(() -> NativeFormRequirements.verify(packageWith(contract, pending, Map.of()), false))
                .isInstanceOf(IOException.class).hasMessageContaining("Unresolved");
        pending.putObject("pages");
        assertThatThrownBy(() -> NativeFormRequirements.verify(packageWith(contract, pending, Map.of()), true))
                .isInstanceOf(IOException.class).hasMessageContaining("page list");
    }

    @Test
    void rejectsMissingOrUndeclaredScoringRulesAndHistoricalSelection() {
        var contract = contract("shared-grid");
        for (String path : List.of("assets/scoring.json", "assets/rules.json")) {
            var form = packageWith(contract, workflow(), Map.of(path, "{}"));
            assertThatThrownBy(() -> NativeFormRequirements.verify(form, true)).isInstanceOf(IOException.class);
        }
        var action = workflow();
        action.putArray("completionActions").add("saveExit");
        var undeclaredAction = packageWith(contract, action, Map.of());
        assertThatThrownBy(() -> NativeFormRequirements.verify(undeclaredAction, true))
                .isInstanceOf(IOException.class).hasMessageContaining("completion");
        var missing = packageWith(contract("weighted-sum"), workflow(), Map.of());
        assertThatThrownBy(() -> NativeFormRequirements.verify(missing, true))
                .isInstanceOf(IOException.class).hasMessageContaining("Score");
        var undeclared = packageWith(contract, historyWorkflow(), Map.of());
        assertThatThrownBy(() -> NativeFormRequirements.verify(undeclared, true))
                .isInstanceOf(IOException.class).hasMessageContaining("historical");
    }

    /** Synthetic data only. This test exercises policy checks independently of the clinical schema. */
    private static Definition visitPackage(ObjectNode contract, boolean counter) {
        var assets = new HashMap<>(packageWith(contract, workflow(), Map.of()).assets());
        if (counter) assets.put("assets/screen.json", """
                {"format":1,"accessibleNames":{},"textCounters":{"note":{"characters":84,"lines":3}}}
                """);
        String view = "formrourke2017complete";
        return new Definition("native-row-and-flags", view, "Rourke2017", "formRourke2017",
                definition().bindings(), "test-digest", "Sample", """
                {"fields":{"note":{"type":"textarea"}},"pages":[{"items":["Notes"]}]}
                """, assets, null, List.of(view));
    }

    @Test
    void autosaveAndReferenceDocumentDependenciesCannotBeSilentlyIgnored() {
        var missingAutosave = visitPackage(contract("visit-grid"), false);
        assertThatThrownBy(() -> NativeFormRequirements.verify(missingAutosave, true))
                .isInstanceOf(IOException.class).hasMessageContaining("autosave");
        var missingDocument = visitPackage(contract("autosave", "reference-document"), false);
        assertThatThrownBy(() -> NativeFormRequirements.verify(missingDocument, true))
                .isInstanceOf(IOException.class).hasMessageContaining("reference document");
    }

    @Test
    void countersMustBeDeclaredAndMountedTogether() throws IOException {
        var contract = contract("autosave", "character-count");
        NativeFormRequirements.verify(visitPackage(contract, true), true);
        assertThatThrownBy(() -> NativeFormRequirements.verify(visitPackage(contract, false), true))
                .isInstanceOf(IOException.class).hasMessageContaining("Counter");
        assertThatThrownBy(() -> NativeFormRequirements.verify(visitPackage(contract("autosave"), true), true))
                .isInstanceOf(IOException.class).hasMessageContaining("Counter");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ranges", "calculations", "pendingHostCapabilities"})
    void rejectsUnsupportedAndMalformedRehabilitationBehaviorsEvenBeforeExplicitContracts(String key)
            throws IOException {
        var workflow = workflow();
        workflow.putArray(key);
        for (boolean current : List.of(true, false)) {
            ObjectNode contract = current ? contract("shared-grid") : null;
            var allowed = packageWith(contract, workflow, Map.of());
            allowed.adapter().verify(allowed);
            for (String value : List.of("{}", "null", "false", "[\"average-precision\"]",
                    "[{\"operation\":\"average\",\"output\":\"distance\"}]")) {
                var invalid = workflow.deepCopy();
                invalid.set(key, JSON.readTree(value));
                var form = packageWith(contract, invalid, Map.of());
                assertThatThrownBy(() -> form.adapter().verify(form)).isInstanceOf(IOException.class);
            }
        }
    }

    @Test
    void rejectsUnrecognizedWorkflowKeysAndEditionOrPageSubstitutions() {
        for (var invalid : List.of(workflow().put("format", 2), workflow().put("onSave", "script"),
                workflow().put("edition", "other").put("form", "2minwalk"),
                workflow().put("pages", "Page 1"))) {
            var form = packageWith(null, invalid, Map.of());
            assertThatThrownBy(() -> form.adapter().verify(form)).isInstanceOf(IOException.class);
        }
    }

    private static ObjectNode historyWorkflow() {
        var result = workflow().put("current", "form.json").put("selection", "verified-origin-only");
        result.putObject("sourceSpecificHistory").put("OSCAR-19.5036", "assets/history-5036.json");
        return result;
    }

    private static ObjectNode historicalLayout() {
        var layout = JSON.createObjectNode().put("schema", 1).put("profile", "simple")
                .put("id", "2minwalk-o19").put("edition", "5036").put("locale", "en")
                .put("title", "Historical layout").put("license", "Test");
        var fields = layout.putObject("fields");
        var items = layout.putArray("pages").addObject().put("label", "Page 1").putArray("items");
        for (var field : definition().bindings().fields()) {
            String type = field.kind() == FormBindings.Kind.CHECKBOX ? "checkbox" : "text";
            fields.putObject(field.key()).put("type", type).put("page", 1);
            items.addObject().put("kind", "field").put("key", field.key());
        }
        return layout;
    }

    @Test
    void selectsGeometryAndPresentationForTheSameHistoricalLayoutAndKeepsCurrentAssets() throws IOException {
        var layout = "assets/history-old-history-v1.json";
        var current = packageWith(null, workflow(), Map.of(
                layout, historicalLayout().toString(),
                "assets/presentation.json", "current labels",
                "assets/presentation-old-history-v1.json", "earlier labels",
                "assets/geometry.json", "current geometry",
                "assets/geometry-old-history-v1.json", "earlier geometry"));
        var selected = current.alternateLayout(layout, current.views());
        assertThat(selected.title()).isEqualTo("Historical layout");
        assertThat(selected.bindings().id()).isEqualTo("2minwalk-o19");
        assertThat(selected.assets()).containsEntry("assets/geometry.json", "earlier geometry")
                .containsEntry("assets/presentation.json", "earlier labels");
        assertThat(current.assets()).containsEntry("assets/geometry.json", "current geometry")
                .containsEntry("assets/presentation.json", "current labels");
        assertThat(selected.digest()).isEqualTo(current.digest());
        assertThat(selected.table()).isEqualTo(current.table());
    }

    @Test
    void sharesOnlyVerifiedGeometryAndDoesNotInheritLabelsFromAnotherEdition() throws IOException {
        var layout = "assets/history-5036.json";
        var current = packageWith(null, historyWorkflow(), Map.of(
                layout, historicalLayout().toString(),
                "assets/presentation.json", "current labels", "assets/geometry.json", "shared geometry"));
        var selected = current.alternateLayout(layout, current.views());
        assertThat(selected.assets()).containsEntry("assets/geometry.json", "shared geometry")
                .doesNotContainKey("assets/presentation.json");
    }

    @Test
    void bindsTheNumericGuideTitleAndDisplayToTheAlternateRoutes() throws IOException {
        var current = packageWith(null, workflow(), Map.of(
                "assets/numeric-pages.json", historicalLayout().toString(),
                "assets/presentation.json", "current labels", "assets/geometry.json", "current geometry",
                "assets/geometry-numeric.json", "guide geometry"));
        var target = List.of("guide1", "guide2", "guide3");
        var numeric = current.alternateLayout("assets/numeric-pages.json", target);
        assertThat(numeric.views()).isEqualTo(target);
        assertThat(numeric.title()).isEqualTo("Historical layout");
        assertThat(numeric.assets()).containsEntry("assets/geometry.json", "guide geometry")
                .doesNotContainKey("assets/presentation.json");
    }

    private static Definition unmarkedWalk(String path, Map<String, String> assets) {
        var workflow = historyWorkflow();
        workflow.putObject("sourceSpecificHistory").put("unmarked", path);
        var current = packageWith(null, workflow, assets);
        return new Definition(current.family(), current.view(), current.formClass(), current.table(),
                current.bindings(), "5".repeat(64), current.title(), current.json(), current.assets(),
                "unmarked", current.views());
    }

    @Test
    void unmarkedRowPinsTheDeclaredHistoryWithoutChangingAnExplicitlyCurrentRevision() throws IOException {
        String path = "assets/history-unmarked.json";
        var current = unmarkedWalk(path, Map.of(path, historicalLayout().toString()));
        var history = NativeFormRegistry.historical(current, Optional.empty());
        assertThat(history.title()).isEqualTo("Historical layout");
        assertThat(history.bindings().edition()).isEqualTo("5036");
        assertThat(history.digest()).isEqualTo(current.digest());
        assertThat(history.unmarked()).isNull();
        assertThat(NativeFormRegistry.pinned(history.key())).isEqualTo(history);
        assertThat(NativeFormRegistry.historical(current, Optional.of(current.release()))).isSameAs(current);
    }

    @Test
    void unmarkedRowRejectsMissingAndInvalidHistoricalLayouts() {
        var missing = unmarkedWalk("assets/history-unmarked.json", Map.of());
        var invalid = unmarkedWalk("assets/numeric-pages.json", Map.of());
        assertThatThrownBy(() -> NativeFormRegistry.historical(missing, Optional.empty()))
                .isInstanceOf(IOException.class).hasMessage("Missing alternate layout");
        assertThatThrownBy(() -> NativeFormRegistry.historical(invalid, Optional.empty()))
                .isInstanceOf(IOException.class).hasMessage("Invalid historical release");
    }

    @Test
    void acceptsLegacySourceSpecificHistoryOnlyWhenTheAdapterCanResolveIt() throws IOException {
        var workflow = historyWorkflow();
        workflow.putArray("pendingHostCapabilities").add("source-specific-history");
        var assets = Map.of("assets/history-5036.json", historicalLayout().toString());
        var legacy = packageWith(null, workflow, assets);
        legacy.adapter().verify(legacy);
        NativeFormRequirements.verify(legacy, false);
        var installed = packageWith(contract("historical-provenance"), historyWorkflow(), assets);
        installed.adapter().verify(installed);
        NativeFormRequirements.verify(installed, true);

        var other = workflow.deepCopy();
        other.withArray("pendingHostCapabilities").add("calculation");
        var mismatched = historicalLayout();
        mismatched.withObject("/fields/distance").put("type", "checkbox");
        for (var invalid : List.of(packageWith(null, workflow, Map.of()),
                packageWith(null, workflow, Map.of("assets/history-5036.json", mismatched.toString())),
                packageWith(null, workflow.deepCopy().put("selection", "latest"), assets),
                packageWith(null, other, assets),
                packageWith(contract("historical-provenance"), workflow, assets))) {
            assertThatThrownBy(() -> invalid.adapter().verify(invalid)).isInstanceOf(IOException.class);
        }
    }
}
