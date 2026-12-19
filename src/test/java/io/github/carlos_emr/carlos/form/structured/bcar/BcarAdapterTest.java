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
package io.github.carlos_emr.carlos.form.structured.bcar;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarLayout.Coordinate;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarSnapshot.Key;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarSnapshot.Stored;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.MAP;

@Tag("form")
@Tag("unit")
class BcarAdapterTest {
    @Test void exactRoutesOnlyAndNeverSaveOutsideHostTransaction() {
        var adapter = new BcarAdapter();
        for (int page = 1; page <= 6; page++) {
            String view = page == 6 ? "formBCAR2020Attachments" : "formBCAR2020pg" + page;
            assertThat(adapter.supports(view, "BCAR2020", "formBCAR2020")).isTrue();
            assertThat(adapter.supports(view, "BCAR2020", "formBCAR2012")).isFalse();
        }
        assertThat(adapter.supports("formBCAR2020pg6", "BCAR2020", "formBCAR2020")).isFalse();
        assertThatThrownBy(() -> adapter.save(null, null, 9, 0, "", Map.of()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test void rejectsArbitraryOperationsAndCrossScreenTargetsBeforeRendering() throws Exception {
        var first = new Field("first", Kind.TEXT, 1, false, null, List.of());
        var second = new Field("second", Kind.TEXT, 2, false, null, List.of());
        var actions = new BcarInteractions(Map.of(
                "first", new BcarLayout.Binding(first, new Coordinate(1, first.key())),
                "second", new BcarLayout.Binding(second, new Coordinate(2, second.key()))), 1);
        var mapper = new ObjectMapper();
        for (String rule : List.of(
                """
                {"calculations":[{"operation":"run","inputs":[],"target":"first"}]}
                """,
                """
                {"calculations":[{"operation":"bmi","inputs":["first","second"],"target":"first"}]}
                """,
                """
                {"calculations":[{"operation":"addDays","inputs":["first"],"target":"second","days":280}]}
                """,
                """
                {"bulkChoices":[{"label":"All","before":"first","keys":["first"]}]}
                """)) {
            var declaration = mapper.readTree(rule);
            assertThatThrownBy(() -> actions.project(declaration, new HashMap<>())).isInstanceOf(IOException.class);
        }
    }

    @Test @EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
    void routeOrderCannotSwapIndependentChecklists() throws Exception {
        var dir = Path.of(System.getProperty("carlos.forms.test.root"), "bc-ar-2020");
        try (var input = Files.newInputStream(dir.resolve("form.json"))) {
            var form = new FormBindingParser().load(input);
            var workflow = Map.of("assets/workflow.json", Files.readString(dir.resolve("assets/workflow.json")));
            var swapped = List.of("formBCAR2020pg1", "formBCAR2020pg2", "formBCAR2020pg3",
                    "formBCAR2020pg5", "formBCAR2020pg4", "formBCAR2020Attachments");
            var release = new Definition("page-value-service", swapped.getFirst(), "BCAR2020", "formBCAR2020",
                    form, "test", "BC-AR 2020", Files.readString(dir.resolve("form.json")), workflow, null, swapped);
            assertThatThrownBy(() -> new BcarAdapter().verify(release)).isInstanceOf(IOException.class)
                    .hasMessage("Incorrect BC-AR page order");
        }
    }

    private static BcarLayout load() throws Exception {
        var dir = Path.of(System.getProperty("carlos.forms.test.root"), "bc-ar-2020");
        try (var form = Files.newInputStream(dir.resolve("form.json"));
             var workflow = Files.newInputStream(dir.resolve("assets/workflow.json"))) {
            return BcarLayout.read(new FormBindingParser().load(form), new ObjectMapper().readTree(workflow));
        }
    }

    private static Properties chart() {
        var chart = new Properties();
        chart.setProperty("demographic_no", "9");
        chart.setProperty("t_patientSurname", "Synthetic");
        chart.setProperty("t_patientAddress", "Demo");
        chart.setProperty("t_patientDOB", "03/02/1984");
        return chart;
    }

    @Test void preservesUndatedImportedOriginsAndRejectsAmbiguousMetadata() {
        var existing = Stored.imported(42, "999998", null, "Synthetic");
        assertThat(existing.undatedSource()).isEqualTo(42);
        assertThat(existing).hasToString("Stored[redacted]");
        assertThat(Stored.imported(42, "999998", java.util.Date.from(Instant.EPOCH), "Synthetic").edited())
                .isEqualTo(Instant.EPOCH);
        assertThatThrownBy(() -> new Stored("999998", null, "Synthetic", -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Stored("999998", Instant.EPOCH, "Synthetic", 42))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test @EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
    void flagsBothConflictingImportedChoicesWithoutRepairingOrDiscardingEither() throws Exception {
        var layout = load();
        var positive = "c_pregnancyPlannedYes";
        var negative = "c_pregnancyPlannedNo";
        var old = Stored.imported(42, "888888", null, "X");
        var raw = Map.of(new Key(layout.bindings().get(positive).coordinate(), false), old,
                new Key(layout.bindings().get(negative).coordinate(), false), old);
        var source = BcarSnapshot.project(layout, 9, 42, 42, "", "888888", raw, chart());
        assertThat(source.issues()).containsEntry(positive, "conflict").containsEntry(negative, "conflict");
        assertThat(source.apply(layout, 1, Map.of("t_comments", "unrelated"), "999998")).containsAllEntriesOf(raw);
        assertThat(source.apply(layout, 1, Map.of(positive, ""), "999998")).hasSize(1).containsValue(old);
        assertThat(source.raw()).isEqualTo(raw);
    }

    @Test @EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
    void everyPageAndBothChildTablesPreserveImportedValuesAndMetadata() throws Exception {
        var layout = load();
        var original = new Stored("888888", Instant.EPOCH, "  exact\r\ntext  ");
        var unknown = new Key(new Coordinate(1, "t_legacyExtension"), false);
        var address = new Key(new Coordinate(0, "t_patientAddress"), false);
        var attachment = new Key(new Coordinate(6, "mt_attAdditionalInfo"), true);
        var raw = Map.of(unknown, original, address, original, attachment, original);
        var source = BcarSnapshot.project(layout, 9, 42, 45, "2020/01/01", "888888", raw, chart());
        assertThat(source).hasToString("BcarSnapshot[redacted]");
        var patientChart = chart();
        assertThatThrownBy(() -> BcarSnapshot.project(layout, 99, 42, 45, "", "888888", raw, patientChart))
                .isInstanceOf(SecurityException.class);
        assertThat(layout.bindings()).hasSize(1144);
        assertThat(source.values().columns()).containsEntry("t_patientAddress_6", original.text())
                .containsEntry("t_patientSurname_2", "Synthetic")
                .containsEntry("mt_attAdditionalInfo", original.text());
        assertThat(source.fingerprint(1)).isNotEqualTo(source.fingerprint(2));
        var next = source.apply(layout, 1, Map.of("t_comments", "on"), "999998");
        assertThat(next).containsAllEntriesOf(raw);
        assertThat(next.get(new Key(new Coordinate(1, "t_comments"), false)).text()).isEqualTo("on");
        var last = source.apply(layout, 3, Map.of("t_prenatalVisitComments42", " final "), "999998");
        assertThat(last.get(new Key(new Coordinate(3, "t_prenatalVisitComments42"), false)).text())
                .isEqualTo(" final ");
        assertThat(source.apply(layout, 6, Map.of("mt_attAdditionalInfo", ""), "999998"))
                .doesNotContainKey(attachment).containsEntry(address, original);
        assertThat(source.apply(layout, 5, Map.of("c_1st3rdTrimesterNutrition_2", "on"), "999998")
                .get(new Key(new Coordinate(5, "c_1st3rdTrimesterNutrition"), false)).text()).isEqualTo("X");
        assertThat(source.raw()).isEqualTo(raw);
    }

    @Test void copyChoiceUsesSameScreenStorageNamesEvenWithSuffixedDisplayKeys() throws Exception {
        var fields = new HashMap<String, BcarLayout.Binding>();
        for (String name : List.of("t_partnerName", "t_biologicalFatherName", BcarLayout.COPY)) {
            var kind = BcarLayout.COPY.equals(name) ? Kind.CHECKBOX : Kind.TEXT;
            var field = new Field(name + "_2", kind, 1, false, null, List.of());
            fields.put(field.key(), new BcarLayout.Binding(field, new Coordinate(1, name)));
        }
        var otherPage = new Field("t_partnerName", Kind.TEXT, 2, false, null, List.of());
        fields.put(otherPage.key(), new BcarLayout.Binding(otherPage, new Coordinate(2, "t_partnerName")));
        var mapper = new ObjectMapper();
        var rules = mapper.readTree("""
                {"pageLabels":["1","2","3","4","5","6"],
                 "printDialog":{"title":"Print","reminder":"Choose","selectAll":"All"},
                 "pages":[{"copyFields":{"biologicalFatherSameCheck_2":{"t_partnerName_2":"t_biologicalFatherName_2"}}}]}
                """);
        var layout = new BcarLayout(fields, Map.of(1, List.of()), BcarWorkflow.read(rules, fields));
        var same = new Stored("888888", Instant.EPOCH, "Same");
        var original = Map.of(
                new Key(new Coordinate(1, "t_partnerName"), false), same,
                new Key(new Coordinate(1, "t_biologicalFatherName"), false), same,
                new Key(new Coordinate(2, "t_partnerName"), false), new Stored("888888", Instant.EPOCH, "Other page"));
        var snapshot = BcarSnapshot.project(layout, 9, 8, 8, "", "888888", original, chart());
        assertThat(snapshot.values().flags()).containsEntry(BcarLayout.COPY + "_2", true);
        var invalid = mapper.readTree(rules.toString().replace("t_biologicalFatherName_2", "t_partnerName_2"));
        assertThatThrownBy(() -> BcarWorkflow.read(invalid, fields)).isInstanceOf(IOException.class);
    }

    @Test void globalWidgetKindsShareStorageAndAnImportedSplitRemainsFlagged() {
        var at = new Coordinate(0, "t_patientAddress");
        var first = new Field("t_patientAddress", Kind.TEXT, 1, false, null, List.of());
        var next = new Field("t_patientAddress_2", Kind.TEXTAREA, 2, false, null, List.of());
        var layout = new BcarLayout(Map.of(first.key(), new BcarLayout.Binding(first, at),
                next.key(), new BcarLayout.Binding(next, at)), Map.of(1, List.of(), 2, List.of()),
                new BcarWorkflow(List.of(), Map.of(), Map.of(), Map.of(1, Map.of(), 2, Map.of()), Map.of()));
        var absent = BcarSnapshot.project(layout, 9, 8, 8, "", "888888", Map.of(), chart());
        var shortKey = new Key(at, false);
        var longKey = new Key(at, true);
        assertThat(absent.apply(layout, 1, Map.of(first.key(), "A"), "999998")).containsOnlyKeys(shortKey);
        assertThat(absent.apply(layout, 2, Map.of(next.key(), "B"), "999998")).containsOnlyKeys(shortKey);
        var old = new Stored("888888", Instant.EPOCH, "Earlier");
        var alternate = BcarSnapshot.project(layout, 9, 8, 8, "", "888888", Map.of(longKey, old), chart());
        assertThat(alternate.apply(layout, 1, Map.of(first.key(), "A"), "999998")).containsOnlyKeys(longKey);
        var split = BcarSnapshot.project(layout, 9, 8, 8, "", "888888", Map.of(shortKey, old, longKey, old), chart());
        assertThat(split.issues()).containsEntry(first.key(), "conflict").containsEntry(next.key(), "conflict");
        var splitEdit = Map.of(next.key(), "B");
        assertThatThrownBy(() -> split.apply(layout, 2, splitEdit, "999998"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(split.apply(layout, 1, Map.of(), "999998")).isEqualTo(split.raw());
    }

    @Test void multiSelectRejectsTokensThatCannotRoundTrip() throws Exception {
        var field = new Field("t_choice", Kind.TEXTAREA, 1, false, null, List.of());
        var actions = new BcarInteractions(Map.of(field.key(),
                new BcarLayout.Binding(field, new Coordinate(1, field.key()))), 1);
        var mapper = new ObjectMapper();
        var valid = """
                {"multiSelect":{"key":"t_choice","label":"Choose","options":[{"value":"A B","label":"A","hint":""}]}}
                """;
        actions.project(mapper.readTree(valid), new HashMap<>());
        for (String bad : List.of(" A", "A ", "A,B", "A ", "﻿A")) {
            var screen = mapper.readTree(valid.replace("A B", bad));
            assertThatThrownBy(() -> actions.project(screen, new HashMap<>())).isInstanceOf(IOException.class);
        }
    }

    @Test void ageUsesThePageOneDisplayKeyForTheStoredBirthDate() {
        var field = new Field("t_patientDOB_2", Kind.TEXT, 1, true, null, List.of());
        var binding = new BcarLayout.Binding(field, new Coordinate(0, "t_patientDOB"));
        var layout = new BcarLayout(Map.of(field.key(), binding), Map.of(1, List.of()),
                new BcarWorkflow(List.of(), Map.of(), Map.of(), Map.of(1, Map.of()), Map.of()));
        var opened = BcarSnapshot.project(layout, 9, 42, 42, "", "888888", Map.of(), chart()).opening(layout, 1);
        assertThat(opened.context()).containsEntry("birthDate", "1984-02-03");
    }

    @Test void ambiguousBirthDatesRemainVisibleWithoutAnAgeCalculation() {
        var field = new Field("t_patientDOB", Kind.TEXT, 1, true, null, List.of());
        var layout = new BcarLayout(Map.of(field.key(), new BcarLayout.Binding(field, new Coordinate(0, field.key()))),
                Map.of(1, List.of()), new BcarWorkflow(List.of(), Map.of(), Map.of(), Map.of(1, Map.of()), Map.of()));
        var props = chart();
        var valid = BcarSnapshot.project(layout, 9, 42, 42, "", "888888", Map.of(), props).opening(layout, 1);
        assertThat(valid.context()).containsEntry("birthDate", "1984-02-03");
        for (String date : List.of("31/02/1984", "00/00/0000", "01/01/0000", "invalid", "/02/1984", "01/01/9999", "")) {
            props.setProperty(field.key(), date);
            var opening = BcarSnapshot.project(layout, 9, 42, 42, "", "888888", Map.of(), props).opening(layout, 1);
            assertThat(opening.values().columns()).containsEntry(field.key(), date);
            assertThat(opening.context()).doesNotContainKey("birthDate");
            if (date.isEmpty()) assertThat(opening.issues()).isEmpty();
            else assertThat(opening.issues()).containsEntry(field.key(), "unrecognized");
        }
    }

    @Test void clearingAnExistingSharedAnswerRetainsTheNativeEmptyRow() {
        var shared = new Coordinate(0, "t_patientAddress");
        var local = new Coordinate(2, "t_signOffsName1");
        var sharedField = new Field("t_patientAddress_2", Kind.TEXT, 2, false, null, List.of());
        var localField = new Field(local.name(), Kind.TEXT, 2, false, null, List.of());
        var layout = new BcarLayout(Map.of(
                sharedField.key(), new BcarLayout.Binding(sharedField, shared),
                localField.key(), new BcarLayout.Binding(localField, local)), Map.of(2, List.of()),
                new BcarWorkflow(List.of(), Map.of(), Map.of(), Map.of(2, Map.of()), Map.of()));
        var original = new Stored("888888", Instant.EPOCH, "  imported  ");
        var blank = new Stored("888888", Instant.EPOCH, "");
        var sharedRow = new Key(shared, false);
        var localRow = new Key(local, false);
        var clear = Map.of(sharedField.key(), "", localField.key(), "");
        var raw = Map.of(sharedRow, original, localRow, original);
        var source = BcarSnapshot.project(layout, 9, 8, 8, "", "888888", raw, chart());
        assertThat(source.apply(layout, 2, Map.of(), "999998")).isEqualTo(raw);
        assertThat(source.apply(layout, 2, clear, "999998"))
                .containsOnlyKeys(sharedRow).containsEntry(sharedRow, new Stored("999998", null, ""));
        assertThat(source.raw()).isEqualTo(raw);
        var empty = BcarSnapshot.project(layout, 9, 8, 8, "", "888888", Map.of(sharedRow, blank), chart());
        var absent = BcarSnapshot.project(layout, 9, 8, 8, "", "888888", Map.of(), chart());
        assertThat(empty.fingerprint(2)).isNotEqualTo(absent.fingerprint(2));
        assertThat(empty.apply(layout, 2, clear, "999998")).containsEntry(sharedRow, blank);
        assertThat(absent.apply(layout, 2, clear, "999998")).isEmpty();
        var invalid = new HashMap<String, String>();
        invalid.put(sharedField.key(), null);
        assertThatThrownBy(() -> source.apply(layout, 2, invalid, "999998"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test @EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
    void importedPagesShareTheDueDateButKeepVisitSignaturesAndEducationSeparate() throws Exception {
        var layout = load();
        var due = new Key(new Coordinate(0, "d_confirmedEDD"), false);
        var signature2 = new Key(new Coordinate(2, "t_signOffsName1"), false);
        var signature3 = new Key(new Coordinate(3, "t_signOffsName1"), false);
        var education4 = new Key(new Coordinate(4, "c_1st3rdTrimesterNutrition"), false);
        var education5 = new Key(new Coordinate(5, "c_1st3rdTrimesterNutrition"), false);
        var original = Map.of(due, new Stored("888888", Instant.EPOCH, "29/02/2024"),
                signature2, new Stored("888888", Instant.EPOCH, "Page two"),
                signature3, new Stored("888889", Instant.EPOCH, "Page three"),
                education4, new Stored("888888", Instant.EPOCH, "X"),
                education5, new Stored("888889", Instant.EPOCH, "X"));
        var snapshot = BcarSnapshot.project(layout, 9, 12, 12, "", "888889", original, chart());
        assertThat(snapshot.values().columns()).containsEntry("d_confirmedEDD", "29/02/2024")
                .containsEntry("d_confirmedEDD_2", "29/02/2024")
                .containsEntry("t_signOffsName1", "Page two").containsEntry("t_signOffsName1_2", "Page three");
        var revised = snapshot.apply(layout, 3,
                Map.of("d_confirmedEDD_2", "01/03/2024", "t_signOffsName1_2", "Amended"), "999998");
        assertThat(revised).hasSameSizeAs(original)
                .containsEntry(due, new Stored("999998", null, "01/03/2024"))
                .containsEntry(signature2, original.get(signature2))
                .containsEntry(signature3, new Stored("999998", null, "Amended"));
        var cleared = snapshot.apply(layout, 5, Map.of("c_1st3rdTrimesterNutrition_2", ""), "999998");
        assertThat(cleared).containsEntry(education4, original.get(education4)).doesNotContainKey(education5);
        assertThat(snapshot.raw()).isEqualTo(original);
    }

    @Test @EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
    void importedContradictionsAndUnmappedChildrenSurviveUnrelatedEdits() throws Exception {
        var layout = load();
        var duplicate = new Coordinate(1, "c_pregnancyPlannedNo");
        var original = Map.of(
                new Key(duplicate, false), new Stored("888888", Instant.EPOCH, "X"),
                new Key(duplicate, true), new Stored("888889", Instant.EPOCH, "unknown"),
                new Key(new Coordinate(1, "d_LMP"), false), new Stored("888888", Instant.EPOCH, "31/02/2018"),
                new Key(new Coordinate(1, "s_relationshipStatus"), false), new Stored("888888", Instant.EPOCH, "old"),
                new Key(new Coordinate(0, "t_patientSurname"), false), new Stored("888888", Instant.EPOCH, "Former"),
                new Key(new Coordinate(1, "t_extra"), false), new Stored("", Instant.EPOCH, ""),
                new Key(new Coordinate(1, "mt_extra"), true), new Stored("888889", Instant.EPOCH, "  É\r\ntext  "));
        var snapshot = BcarSnapshot.project(layout, 9, 10, 10, "", "888888", original, chart());
        assertThat(snapshot.issues()).containsEntry("c_pregnancyPlannedNo", "conflict");
        assertThat(snapshot.values().columns()).containsEntry("d_LMP", "31/02/2018")
                .containsEntry("s_relationshipStatus", "old").containsEntry("t_patientSurname", "Synthetic");
        assertThat(snapshot.apply(layout, 1, Map.of("t_comments", "unrelated"), "999998"))
                .hasSize(original.size() + 1).containsAllEntriesOf(original);
        var conflictingAnswer = Map.of("c_pregnancyPlannedNo", "on");
        assertThatThrownBy(() -> snapshot.apply(layout, 1, conflictingAnswer, "999998"))
                .isInstanceOf(IllegalStateException.class).hasMessage("BC-AR field is stored twice");
        var invalidDate = Map.of("d_LMP", "31/02/2018");
        assertThatThrownBy(() -> snapshot.apply(layout, 1, invalidDate, "999998"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(snapshot.raw()).isEqualTo(original);
    }

    @Test @EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
    void onlyActivePageCanBeEditedAndUnrepresentableChangesFailBeforeAppend() throws Exception {
        var layout = load();
        var source = BcarSnapshot.project(layout, 9, 0, 0, "", "", Map.of(), chart());
        for (var bad : List.of(Map.of("d_confirmedEDD", "01/01/2025"), Map.of("t_patientSurname", "x"),
                Map.of("c_pregnancyPlannedNo", "checked"), Map.of("t_fake", "x"),
                Map.of("d_LMP", "29/02/2025"), Map.of("s_relationshipStatus", "bad"),
                Map.of("c_pregnancyPlannedYes", "on", "c_pregnancyPlannedNo", "on"))) {
            assertThatThrownBy(() -> source.apply(layout, 1, bad, "999998"))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        var tooManyBytes = Map.of("mt_attMedications", "ä".repeat(32_768));
        assertThatThrownBy(() -> source.apply(layout, 6, tooManyBytes, "999998"))
                .isInstanceOf(IllegalArgumentException.class);
        var key = "mt_attMedications";
        var limit = (Map<?, ?>) source.opening(layout, 6).context().get("textLimits");
        assertThat(limit).asInstanceOf(MAP).containsEntry(key, Map.of("bytes", 65_535));
        var boundary = "ä".repeat(32_767) + "!";
        var at = new Coordinate(6, key);
        assertThat(source.apply(layout, 6, Map.of(key, boundary), "999998").get(new Key(at, true)).text())
                .isEqualTo(boundary);
        var shortKey = new Key(at, false);
        var imported = BcarSnapshot.project(layout, 9, 42, 42, "", "888888",
                Map.of(shortKey, new Stored("888888", null, "Old")), chart());
        var shortLimit = (Map<?, ?>) imported.opening(layout, 6).context().get("textLimits");
        assertThat(shortLimit).asInstanceOf(MAP).containsEntry(key, Map.of("characters", 255));
        assertThat(imported.apply(layout, 6, Map.of(key, "ä".repeat(255)), "999998")).containsOnlyKeys(shortKey);
        var tooManyCharacters = Map.of(key, "ä".repeat(256));
        assertThatThrownBy(() -> imported.apply(layout, 6, tooManyCharacters, "999998"))
                .isInstanceOf(IllegalArgumentException.class);
        var accepted = source.apply(layout, 1, Map.of("d_LMP", "29/02/2024"), "999998");
        assertThat(accepted.get(new Key(new Coordinate(0, "t_patientSurname"), false)).text())
                .isEqualTo("Synthetic");
        assertThat(accepted.get(new Key(new Coordinate(1, "s_relationshipStatus"), false)).text())
                .isEqualTo("UN");
    }

    @Test @EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
    void validateInteractionTargetsAndLeaveUntouchedInconsistentHistoryIntact() throws Exception {
        var layout = load();
        var settings = layout.workflow().screens();
        var rules = (JsonNode) settings.get(1).get("dependencies");
        assertThat(rules.size()).isEqualTo(110);
        var detail = new Key(new Coordinate(1, "t_presentPregnancyBleedingDetails"), false);
        var original = new Stored("888888", Instant.EPOCH, "Imported detail");
        var source = BcarSnapshot.project(layout, 9, 42, 42, "2020/01/01", "888888",
                Map.of(detail, original), chart());
        assertThat(source.apply(layout, 1, Map.of("t_comments", "review"), "999998")).containsEntry(detail, original);
        var conflictingAnswer = Map.of("c_presentPregnancyBleedingNo", "on");
        assertThatThrownBy(() -> source.apply(layout, 1, conflictingAnswer, "999998"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(source.apply(layout, 1, Map.of("c_presentPregnancyBleedingNo", "on",
                "t_presentPregnancyBleedingDetails", ""), "999998")).doesNotContainKey(detail);
        assertThat(source.apply(layout, 1, Map.of("c_presentPregnancyBleedingYes", "on",
                "t_presentPregnancyBleedingDetails", "review"), "999998").get(detail).text()).isEqualTo("review");
    }

}
