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

    @Test @EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
    void everyPageAndBothChildTablesPreserveImportedValuesAndMetadata() throws Exception {
        var layout = load();
        var original = new Stored("888888", Instant.EPOCH, "  exact\r\ntext  ");
        var unknown = new Key(new Coordinate(1, "t_legacyExtension"), false);
        var address = new Key(new Coordinate(0, "t_patientAddress"), false);
        var attachment = new Key(new Coordinate(6, "mt_attAdditionalInfo"), true);
        var raw = Map.of(unknown, original, address, original, attachment, original);
        var source = BcarSnapshot.project(layout, 9, 42, 45, "2020/01/01", "888888", raw, chart());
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
        assertThatThrownBy(() -> source.apply(layout, 6,
                Map.of("mt_attMedications", "ä".repeat(32_768)), "999998"))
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
        assertThatThrownBy(() -> source.apply(layout, 1, Map.of("c_presentPregnancyBleedingNo", "on"), "999998"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(source.apply(layout, 1, Map.of("c_presentPregnancyBleedingNo", "on",
                "t_presentPregnancyBleedingDetails", ""), "999998")).doesNotContainKey(detail);
        assertThat(source.apply(layout, 1, Map.of("c_presentPregnancyBleedingYes", "on",
                "t_presentPregnancyBleedingDetails", "review"), "999998").get(detail).text()).isEqualTo("review");
    }

}
