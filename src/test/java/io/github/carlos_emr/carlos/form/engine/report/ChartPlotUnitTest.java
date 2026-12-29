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
package io.github.carlos_emr.carlos.form.engine.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

/** The cases of {@code native-forms/plots.json}, which the browser runs as well. */
@Tag("unit")
@DisplayName("Places of the points of a plot")
class ChartPlotUnitTest {
    @TempDir
    private Path folder;

    @TestFactory
    Stream<DynamicTest> shouldPlacePoints_asTheScreenDoes() throws IOException {
        JsonNode file;
        try (var source = getClass().getResourceAsStream("/native-forms/plots.json")) {
            file = ReportFixture.JSON.readTree(source);
        }
        var cases = new ArrayList<JsonNode>();
        file.get("cases").forEach(cases::add);
        assertThat(cases).isNotEmpty();
        return cases.stream().map(each -> DynamicTest.dynamicTest(each.get("name").asText(), () -> check(file, each)));
    }

    @Test
    void shouldNotStealWrittenDecimals_fromUnrelatedOperands() {
        String questions = """
                {
                  "first": {"type": "decimal", "text": "First"},
                  "second": {"type": "decimal", "text": "Second"},
                  "third": {"type": "decimal", "text": "Third"},
                  "unit": {"type": "string", "text": "Unit"},
                  "age": {"type": "decimal", "text": "Age", "group": "visits"},
                  "weight": {"type": "decimal", "text": "Weight", "group": "visits"}
                }""";
        String reports = """
                {
                  "plots": {
                    "p": {
                      "x": {"min": 0, "max": 10, "from": 100, "to": 300},
                      "y": {"min": 0, "max": 50, "from": 400, "to": 200},
                      "series": [
                        {"points": [
                          {"x": 5, "y": {"item": "first"}},
                          {"x": 5, "y": {"div": [3600, {"item": "second"}]}},
                          {"x": 5, "y": {"sub": [120, {"item": "second"}]}},
                          {"x": 5, "y": {"mul": [{"item": "third"}, {"item": "second"}]}},
                          {"x": 5, "y": {"if": [{"eq": [{"item": "second"}, 60]}, {"item": "first"}, {"item": "second"}]}},
                          {"x": 5, "y": {"first": [{"item": "first"}, {"item": "second"}]}},
                          {"x": 5, "y": {"mul": [{"item": "second"}, {"if": [{"eq": [{"item": "unit"}, "lb"]}, 0.45359237, 1]}]}}
                        ]},
                        {"points": {"from": {"rows": "visits"}, "x": {"var": "row", "field": "age"}, "y": {"var": "row", "field": "weight"}}}
                      ]
                    }
                  },
                  "reports": {"r": {"title": "FAKE"}}
                }""";
        var form = new ReportFixture(questions, reports, Map.of(), folder);
        Map<String, Object> submitted = Map.of(
                "first", "60",
                "second", "60.000",
                "third", "1",
                "unit", "kg",
                "visits", List.of(Map.of("age", "5", "weight", "60.1250")));
        ReportRequest request = form.request("r", null, submitted);
        var values = new ReportValues(request);
        var drawn = new ChartPlot(values, ChartPlot.source(values, "p"), values.context(), new PrintedAnswers(form.plan, request.answers(), Map.of()));

        assertThat(drawn.notDrawn()).extracting(Continuation.Entry::text).containsExactly(
                "x 5, y 60",
                "x 5, y 60",
                "x 5, y 60",
                "x 5, y 60",
                "x 5, y 60",
                "x 5, y 60",
                "x 5, y 60.000",
                "x 5, y 60.1250");
    }

    private void check(JsonNode file, JsonNode each) {
        ObjectNode plot = ReportFixture.JSON.createObjectNode();
        plot.set("x", each.has("x") ? each.get("x") : file.get("x"));
        plot.set("y", file.get("y"));
        plot.set("series", each.get("series"));
        if (each.has("outside")) plot.set("outside", each.get("outside"));
        ObjectNode reports = ReportFixture.JSON.createObjectNode();
        reports.putObject("plots").set("p", plot);
        reports.putObject("reports").putObject("r").put("title", "FAKE");
        if (each.has("derived")) reports.set("derived", each.get("derived"));
        var form = new ReportFixture(file.get("questions").toString(), reports.toString(), Map.of(), folder);
        each.path("results").properties().forEach(result -> form.results.put(result.getKey(), ReportFixture.JSON.convertValue(result.getValue(), new TypeReference<List<Map<String, Object>>>() { })));
        each.path("facts").properties().forEach(fact -> form.facts.put(fact.getKey(), LocalDate.parse(fact.getValue().asText())));
        ReportRequest request = form.request("r", null, answers(each.get("answers")));
        var values = new ReportValues(request);
        var drawn = new ChartPlot(values, ChartPlot.source(values, "p"), values.context(), new PrintedAnswers(form.plan, request.answers(), Map.of()));
        assertThat(drawn.places()).usingRecursiveComparison().isEqualTo(ReportFixture.JSON.convertValue(each.get("places"), new TypeReference<List<List<float[]>>>() { }));
        assertThat(drawn.notDrawn()).hasSize(each.get("notDrawn").asInt());
        if (!each.has("words")) return;
        var expected = each.get("words").valueStream().map(point -> "x " + word(values, point.get(0)) + ", y " + word(values, point.get(1))).toList();
        // The paper also says of a recorded text that the chart has no use for it.
        assertThat(drawn.notDrawn()).extracting(entry -> entry.text().replace(" (" + values.word("unusable") + ")", "")).isEqualTo(expected);
    }

    private static String word(ReportValues values, JsonNode text) {
        return text.isNull() ? values.word("missing") : text.asText().equals("?") ? values.word("unusable") : text.asText();
    }

    private static Map<String, Object> answers(JsonNode source) {
        var answers = new LinkedHashMap<String, Object>();
        source.properties().forEach(entry -> {
            if (!entry.getValue().isArray()) answers.put(entry.getKey(), entry.getValue().asText());
            else {
                var rows = new ArrayList<Map<String, Object>>();
                entry.getValue().forEach(row -> rows.add(answers(row)));
                answers.put(entry.getKey(), List.copyOf(rows));
            }
        });
        return answers;
    }
}
