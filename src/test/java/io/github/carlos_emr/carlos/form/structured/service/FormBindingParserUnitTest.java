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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.structured.model.FieldValueRules;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

/** The same synthetic layout is tested in Chromium and the server-side loader. */
@Tag("unit")
class FormBindingParserUnitTest {
    private static final FormBindingParser PARSER = new FormBindingParser();
    private static final String RESOURCE = "/io/github/carlos_emr/carlos/form/structured/layout-features.json";

    static FormBindings bindings() throws IOException {
        try (var stream = FormBindingParserUnitTest.class.getResourceAsStream(RESOURCE)) {
            assertThat(stream).isNotNull();
            return PARSER.load(stream);
        }
    }

    private ObjectNode sample() throws IOException {
        try (var stream = getClass().getResourceAsStream(RESOURCE)) {
            assertThat(stream).isNotNull();
            return (ObjectNode) new ObjectMapper().readTree(stream);
        }
    }

    private static void reject(ObjectNode sample, Consumer<ObjectNode> mutate) {
        var copy = sample.deepCopy();
        mutate.accept(copy);
        assertThatIllegalArgumentException().isThrownBy(() -> PARSER.project(copy));
    }

    private static ObjectNode item(ObjectNode root, int page, int index) {
        return (ObjectNode) root.get("pages").get(page - 1).get("items").get(index);
    }

    @Test
    void shouldBindOnlyCanonicalFields_whenMoreThanOnePageDisplaysTheSameValue() throws IOException {
        var form = bindings();
        assertThat(form.fields()).hasSize(10);
        assertThat(form.mirrors()).containsExactly(new FormBindings.Mirror(2, "note", 3, 0, 0),
                new FormBindings.Mirror(2, "name", 0, 0, 16));
        assertThat(form.resets()).containsExactly(new FormBindings.Reset(1, List.of("a", "b", "c", "d"), "Del"));
        assertThat(form.pageCompletion()).containsOnlyKeys(1, 2);
        assertThat(form.imageKeys()).containsExactly("assets/scale.png");
    }

    @Test
    void shouldDistinguishSetTodayFromToggleTodayOnDates() throws IOException {
        var input = sample();
        ((ObjectNode) input.at("/fields/date")).put("doubleClick", "set-today");
        var dates = PARSER.project(input).fields().stream()
                .filter(field -> field.semantics().valueType() == FormBindings.ValueType.DATE)
                .map(field -> field.semantics().doubleClick()).toList();
        assertThat(dates).containsExactlyInAnyOrder(FormBindings.DoubleClick.SET_TODAY, FormBindings.DoubleClick.TOGGLE_TODAY);
        reject(input, d -> ((ObjectNode) d.at("/fields/note")).put("doubleClick", "set-today"));
        reject(input, d -> ((ObjectNode) d.at("/fields/date")).put("doubleClick", "unknown"));
    }

    @Test
    void shouldRejectFieldsThatWouldCollideWithSubmissionMetadata() throws IOException {
        var names = new java.util.HashSet<>(FormBindingParser.SUBMISSION_HEADERS);
        names.addAll(List.of("nextPage", "appointmentNo", "nativePatch", "nativeSelection",
                "nativeChartRefresh", "confirmedRanges", "CSRF-TOKEN"));
        assertThat(names).contains("submit");
        var json = sample().toString();
        for (var name : names) {
            var modified = json.replace("\"other\"", "\"" + name + "\"");
            var input = new java.io.ByteArrayInputStream(modified.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            assertThatIllegalArgumentException().isThrownBy(() -> PARSER.load(input)).withMessage("Reserved form metadata");
        }
    }

    @Test
    void shouldRejectAmbiguousOrOutOfScopeLayoutActions() throws IOException {
        ObjectNode sample = sample();
        reject(sample, d -> item(d, 2, 0).put("key", "a"));
        reject(sample, d -> item(d, 2, 0).put("key", "other"));
        reject(sample, d -> item(d, 2, 0).put("readOnly", false));
        reject(sample, d -> item(d, 2, 0).put("rows", 0));
        reject(sample, d -> item(d, 2, 0).put("size", 10));
        reject(sample, d -> item(d, 2, 1).put("key", "note").remove("size"));
        reject(sample, d -> item(d, 1, 10).putArray("keys").add("a").add("c"));
        reject(sample, d -> item(d, 1, 10).putArray("keys").add("a").add("b").add("a"));
        reject(sample, d -> item(d, 1, 10).putArray("keys").add("other"));
        reject(sample, d -> item(d, 1, 10).putArray("keys").add("bad"));
        reject(sample, d -> item(d, 1, 10).put("value", " "));
        reject(sample, d -> item(d, 1, 10).put("target", "date"));
        reject(sample, d -> item(d, 3, 0).put("asset", "assets/../other.png"));
        reject(sample, d -> item(d, 3, 0).put("asset", "assets/scale.svg"));
        reject(sample, d -> item(d, 3, 0).put("asset", "https://example.invalid/scale.png"));
        reject(sample, d -> item(d, 3, 0).remove("alt"));
        reject(sample, d -> ((ObjectNode) d.at("/fields/date")).put("dateFormat", "MM/dd/yyyy"));
        reject(sample, d -> ((ObjectNode) d.at("/fields/date")).put("maxYear", 1899));
        reject(sample, d -> ((ObjectNode) d.at("/fields/date")).remove("minYear"));
        reject(sample, d -> ((ObjectNode) d.at("/fields/today")).remove("doubleClick"));
        reject(sample, d -> ((ObjectNode) d.at("/pages/1/completion")).put("minimumTexts", 1));
        reject(sample, d -> ((ObjectNode) d.at("/pages/1/completion")).put("minimumChecks", 2));
        reject(sample, d -> ((ObjectNode) d.at("/pages/1/completion")).putArray("expectedTextKeys").add("note"));
    }

    @Test
    void shouldRejectDuplicatePropertiesAndTrailingObjects() throws IOException {
        String original = sample().toString();
        for (String text : List.of(original + "{}", "{\"schema\":2," + original.substring(1))) {
            var input = new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
            assertThatIllegalArgumentException().isThrownBy(() -> PARSER.load(input));
        }
    }

    @Test
    void shouldCheckYearBoundsAndCalendarDates_withoutChangingTheLegacySpelling() throws IOException {
        var date = bindings().fields().stream().filter(field -> field.key().equals("date")).findFirst().orElseThrow();
        for (var value : List.of("2024/2/29", "2000/02/29", "1900/1/01", "3100/12/31")) {
            assertThat(FieldValueRules.valid(date, value)).isTrue();
        }
        for (var value : List.of("1900/02/29", "2024/14/2", "1899/12/31", "3101/1/01", "24/01/01",
                "2024-02-29", "29/02/2024", "0000/1/1")) {
            assertThat(FieldValueRules.valid(date, value)).isFalse();
        }
    }

    @Test
    void shouldAllowExplicitEmptyFirstOption_withoutInferringAStatus() throws IOException {
        var sample = sample();
        var options = sample.withObject("/fields/status").put("type", "select").put("page", 1).putArray("options");
        options.addArray().add("").add("");
        options.addArray().add("done").add("Done");
        sample.withArray("/pages/0/items").addObject().put("kind", "field").put("key", "status");
        var status = PARSER.project(sample).fields().stream()
                .filter(field -> field.key().equals("status")).findFirst().orElseThrow();
        assertThat(status.optionValues()).containsExactly("", "done");
        assertThat(FieldValueRules.valid(status, "")).isTrue();
        assertThat(FieldValueRules.valid(status, "other")).isFalse();
        reject(sample, d -> d.withArray("/fields/status/options").addArray().add("").add(""));
        options.remove(0);
        reject(sample, d -> d.withArray("/fields/status/options").addArray().add("").add(""));
        reject(sample, d -> d.withArray("/fields/status/options").addArray().add("new").add(""));
        reject(sample, d -> d.withArray("/fields/status/options").addArray().add("done").add("Again"));
    }

    @Test
    void gridDimensionsAreBoundedAndCannotBeAppliedToInputs() throws IOException {
        var sample = sample();
        item(sample, 1, 7).put("height", 620).put("spacing", 2).put("padding", 0);
        assertThat(PARSER.project(sample)).isEqualTo(bindings());
        reject(sample, d -> item(d, 1, 7).put("height", 0));
        reject(sample, d -> item(d, 1, 7).put("height", 1201));
        reject(sample, d -> item(d, 1, 7).put("spacing", -1));
        reject(sample, d -> item(d, 1, 7).put("padding", 11));
        reject(sample, d -> item(d, 1, 7).put("padding", "12px"));
        reject(sample, d -> item(d, 1, 0).put("height", 10));
    }
}
