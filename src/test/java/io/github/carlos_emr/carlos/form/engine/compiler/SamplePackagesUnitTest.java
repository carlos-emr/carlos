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
package io.github.carlos_emr.carlos.form.engine.compiler;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@DisplayName("Compiled sample packages")
class SamplePackagesUnitTest {
    private static final FormPlan VISIT = SamplePackage.plan("visit-check");
    private static final FormPlan SHAPES = SamplePackage.plan("shape-map");
    private static final FormPlan EPISODES = SamplePackage.plan("episode-note");

    @Test
    @DisplayName("should describe the package by its manifest")
    void shouldKeepIdentity_fromManifest() {
        assertThat(VISIT.id()).isEqualTo("visit-check");
        assertThat(VISIT.release()).isEqualTo("1.0.0");
        assertThat(VISIT.title()).isEqualTo("FAKE visit check");
        assertThat(VISIT.manifest()).isEqualTo("d6e37f82192b56796f688e060ca313609c71ca204ed337a9f11c6d0affd04e85");
        assertThat(SHAPES.manifest()).isEqualTo("cc5c3807dd67a4b9b240174b5097e5254f192f98dc67fafe1b4f12d84579abdc");
        assertThat(SHAPES.operations()).containsExactlyInAnyOrder("measurement.history@1", "measurement.append@1");
        assertThat(SHAPES.assets()).containsOnlyKeys("assets/grid.png");
        assertThat(VISIT.locales()).containsOnlyKeys("en", "fr");
    }

    @Test
    @DisplayName("should list questions in order with their page, group and control")
    void shouldListQuestions_inOrder() {
        assertThat(VISIT.questions().keySet()).containsExactly("patientName", "birthDate", "visitDate", "tobaccoNever", "tobaccoFormer", "tobaccoCurrent",
                "comfortScore", "mobilityScore", "totalScore", "medicineChanged", "changeNote", "medicineName", "medicineDose", "medicineStart",
                "medicineDaily", "contactMethod", "nextVisitWeeks", "comments");
        assertThat(VISIT.questions().get("patientName").page()).isEqualTo("visit");
        assertThat(VISIT.questions().get("patientName").readOnly()).isTrue();
        assertThat(VISIT.questions().get("comments").maxLength()).isEqualTo(2000);
        assertThat(VISIT.questions().get("medicineName").group()).isEqualTo("medicines");
        assertThat(VISIT.questions().get("medicineName").page()).isEqualTo("followUp");
        assertThat(VISIT.groups().get("medicines").items()).containsExactly("medicineName", "medicineDose", "medicineStart", "medicineDaily");
        assertThat(VISIT.questions().get("contactMethod").options()).extracting(Question.Option::code).containsExactly("phone", "mail", "visit");
        assertThat(VISIT.questions().get("tobaccoNever").control().control()).isEqualTo("radio");
        assertThat(VISIT.questions().get("medicineChanged").control().control()).isEqualTo("yesno");
        assertThat(VISIT.questions().get("changeNote").control().control()).isEqualTo("textarea");
        // Its field nodes carry an option, so the buttons are drawn one by one.
        assertThat(SHAPES.questions().get("shapeSize").control().control()).isEqualTo("radio");
        assertThat(SHAPES.questions().get("remark").control().control()).isEqualTo("text");
    }

    @Test
    @DisplayName("should compile rules with their defaults")
    void shouldCompileBehaviour_withDefaults() {
        var rules = VISIT.behaviour();
        assertThat(rules.derived().get("ageAtVisit").type()).isEqualTo(ValueType.DECIMAL);
        assertThat(rules.calculations().get("totalScore").locked()).isTrue();
        assertThat(rules.calculations().get("totalScore").automatic()).isTrue();
        assertThat(rules.dependencies()).extracting(Behaviour.Dependency::effect)
                .containsExactly(Behaviour.Dependency.Effects.ENABLE, Behaviour.Dependency.Effects.REQUIRE);
        assertThat(rules.dependencies()).extracting(Behaviour.Dependency::on).containsExactly(Set.of("save"), Set.of("save", "complete"));
        assertThat(rules.checks()).extracting(Behaviour.Check::editedOnly).containsExactly(true, false);
        assertThat(rules.submissions()).containsOnlyKeys("save", "saveExit");
        assertThat(rules.submissions().get("save").complete()).isFalse();
        assertThat(rules.submissions().get("saveExit").complete()).isTrue();
        assertThat(rules.lifecycle().autosave()).isEqualTo("draft");
        assertThat(rules.order()).containsExactly("totalScore", "derived:ageAtVisit");
        assertThat(SHAPES.behaviour().calculations().get("edgeSum").locked()).isFalse();
        assertThat(SHAPES.behaviour().operations().get("earlierLengths").input()).isEqualTo(Map.of("types", List.of("FAKELEN"), "instructions", List.of("in cm"), "limit", new java.math.BigDecimal(5)));
        assertThat(SHAPES.behaviour().effects()).singleElement().satisfies(effect -> {
            assertThat(effect.edited()).containsExactly("edgeTop");
            assertThat(effect.submissions()).containsExactly("saveExit");
            assertThat(effect.input().get("type")).isEqualTo("FAKELEN");
        });
    }

    /** What is entered in a window reaches the server only under these names. The episode itself is never sent by the page. */
    @Test
    @DisplayName("should know what the page may send for an operation, and the answers that take the result of a write")
    void shouldNameArguments_ofARequest() {
        var operations = EPISODES.behaviour().operations();
        assertThat(operations.get("addEntry").arguments()).containsExactlyInAnyOrder("status", "date", "provider", "never", "extension.providerName", "extension.amount");
        assertThat(operations.get("episodes").arguments()).isEmpty();
        assertThat(SHAPES.behaviour().operations().get("earlierLengths").arguments()).isEmpty();
        assertThat(EPISODES.behaviour().effects()).singleElement().satisfies(effect -> assertThat(effect.assign()).containsOnlyKeys("episode"));
        assertThat(SHAPES.behaviour().effects().getFirst().assign()).isEmpty();
        assertThat(EPISODES.behaviour().browser().at("/commands/addEntry/steps/0/do").asText()).isEqualTo("enter");
        assertThat(EPISODES.behaviour().browser().at("/operations/addEntry/writes").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("should keep prefill, effects and fixed inputs away from the browser")
    void shouldLeaveOutServerRules_forBrowser() {
        var browser = SHAPES.behaviour().browser();
        assertThat(browser.has("prefill")).isFalse();
        assertThat(browser.has("effects")).isFalse();
        assertThat(browser.at("/operations/earlierLengths")).isEqualTo(SamplePackage.parse("{'load': 'open', 'unavailable': 'Earlier lengths cannot be shown.', 'input': {}}"));
        assertThat(browser.has("calculations")).isTrue();
        assertThat(browser.has("commands")).isTrue();
        assertThat(browser.toString()).doesNotContain("FAKELEN");
    }

    @Test
    @DisplayName("should generate a page tree with one field for every question of a page without a design")
    void shouldGenerateTree_forPageWithoutItems() {
        var page = VISIT.layout().at("/pages/1/items");
        var fields = new ArrayList<String>();
        for (var node : page.findParents("kind")) {
            if (node.get("kind").textValue().equals("field")) fields.add(node.get("item").textValue() + node.path("option").asText());
        }
        assertThat(new TreeSet<>(fields)).containsExactlyInAnyOrder("medicineName", "medicineDose", "medicineStart", "medicineDaily", "contactMethod", "nextVisitWeeks", "comments");
        assertThat(fields).hasSize(7);
        assertThat(page.findValuesAsText("group")).contains("medicines");
        assertThat(VISIT.layoutExpressions().keySet()).allMatch(pointer -> !VISIT.layout().at(pointer).isMissingNode());
        assertThat(VISIT.layoutExpressions()).isNotEmpty();
    }

    @Test
    @DisplayName("should map every answer to its place in the original table")
    void shouldCompileStorage_forMappedForm() {
        var storage = SHAPES.storage();
        assertThat(storage.backend()).isEqualTo(Storage.Backend.MAPPED);
        assertThat(storage.source()).isEqualTo("fakeShapes");
        assertThat(storage.fields()).containsOnlyKeys(SHAPES.questions().keySet());
        assertThat(storage.fields().get("edgeLeft").key()).containsExactly("1", "1", "2");
        assertThat(storage.fields().get("measuredOn").codec()).isEqualTo(Storage.Codec.DATE);
        assertThat(storage.children().get("marks").kind()).isEqualTo(Storage.Child.Kind.FLAGS);
        assertThat(storage.children().get("marks").match()).isEqualTo(Map.of("form_class", "FakeShapes"));
        assertThat(storage.record().created().perRevision()).isFalse();
        assertThat(storage.record().edited().perRevision()).isTrue();
        assertThat(VISIT.storage().backend()).isEqualTo(Storage.Backend.GENERIC);
        assertThat(VISIT.storage().fields()).isEmpty();
    }

    @Test
    @DisplayName("should keep report expressions under their place in the file")
    void shouldCompileReports_withPointers() {
        assertThat(SHAPES.reports().reports()).containsOnlyKeys("map");
        assertThat(SHAPES.reports().expressions()).containsKeys("/reports/map/sheets/0/marks/1/value", "/reports/map/sheets/0/marks/2/when");
        assertThat(VISIT.reports().reports().get("summary").showsUnsaved()).isTrue();
        assertThat(VISIT.registration().attachableReport()).isEqualTo("summary");
    }

    @Test
    @DisplayName("should give history the addresses and names of the original form")
    void shouldCompileRegistration_forAliases() {
        var registration = SHAPES.registration();
        assertThat(registration.historySources()).containsExactly("fakeShapes");
        assertThat(registration.aliasPaths()).hasSize(3);
        assertThat(registration.aliasPaths().get(1).query()).isEqualTo(Map.of("preset", "large"));
        assertThat(registration.entries()).extracting(entry -> entry.menu().offerNew()).containsExactly(true, false);
    }
}
