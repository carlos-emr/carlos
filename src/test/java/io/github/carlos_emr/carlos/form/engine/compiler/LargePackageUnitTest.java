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
package io.github.carlos_emr.carlos.form.engine.compiler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.function.IntFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A generated form of the size of the largest paper records. */
@Tag("unit")
@DisplayName("Large packages")
class LargePackageUnitTest {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final String[] TYPES = {"string", "decimal", "boolean", "date", "text"};

    @TempDir
    private Path directory;

    /** Every fifth question is a number, and every tenth of these is the sum of the nine before it. */
    private static SamplePackage form(int pages, int perPage) {
        int count = pages * perPage;
        var content = SamplePackage.of("visit-check");
        content.edit(SamplePackage.QUESTIONNAIRE, root -> {
            var items = root.putArray("item");
            for (int page = 0; page < pages; page++) {
                var group = items.addObject().put("linkId", "page-" + (page + 1)).put("type", "group").put("text", "Page").putArray("item");
                for (int i = page * perPage; i < (page + 1) * perPage; i++) {
                    group.addObject().put("linkId", "q" + i).put("type", TYPES[i % 5]).put("text", "Question " + i);
                }
            }
        });
        content.layout(layout -> {
            layout.removeAll();
            var list = layout.putArray("pages");
            for (int page = 0; page < pages; page++) {
                var body = element(list.addObject().put("id", "p" + page).put("label", "Page").putArray("items").addObject(), "table");
                for (int i = page * perPage; i < (page + 1) * perPage; i++) {
                    var row = element(body.addObject(), "tr");
                    element(row.addObject(), "td").add("Question " + i);
                    var cell = row.addObject();
                    element(cell, "td").addObject().put("kind", "field").put("item", "q" + i);
                    if (i > 0) cell.set("when", SamplePackage.parse("{'not': [{'eq': [{'item': 'q" + (i / 5 * 5 + 1) + "'}, 99]}]}"));
                }
            }
        });
        content.set("behaviour", "/lifecycle", "{}").edit("assets/behaviour.json", behaviour -> {
            behaviour.removeAll();
            behaviour.put("format", 1);
            behaviour.set("calculations", list(count / 50, i -> {
                var sum = JSON.arrayNode();
                for (int part = 0; part < 9; part++) sum.addObject().put("item", "q" + (i * 50 + part * 5 + 1));
                var rule = JSON.objectNode().put("item", "q" + (i * 50 + 46));
                rule.set("value", JSON.objectNode().set("add", sum));
                return rule;
            }));
            behaviour.set("checks", list(count / 5, i -> SamplePackage.parse("{'id': 'c" + i + "', 'valid': {'not': [{'gt': [{'item': 'q" + (i * 5 + 3)
                    + "'}, {'fact': 'today'}]}]}, 'items': ['q" + (i * 5 + 3) + "'], 'message': 'Not after today'}")));
        });
        return content;
    }

    private static com.fasterxml.jackson.databind.node.ArrayNode element(com.fasterxml.jackson.databind.node.ObjectNode node, String tag) {
        return node.put("kind", "element").put("tag", tag).putArray("items");
    }

    private static JsonNode list(int count, IntFunction<JsonNode> entry) {
        var result = JSON.arrayNode();
        for (int i = 0; i < count; i++) result.add(entry.apply(i));
        return result;
    }

    @Test
    @DisplayName("should compile 1500 questions in well under a second")
    void shouldCompileQuickly_withManyQuestions() throws SpecException {
        form(10, 150).write(directory);
        var compiler = SamplePackage.compiler();
        FormPlan plan = compiler.compile(directory);
        assertThat(plan.questions()).hasSize(1500);
        assertThat(plan.layoutExpressions()).hasSize(1499);
        assertThat(plan.behaviour().order()).hasSize(30);
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            long start = System.nanoTime();
            compiler.compile(directory);
            best = Math.min(best, System.nanoTime() - start);
        }
        System.getLogger("test").log(System.Logger.Level.INFO, "1500 questions compile in {0} ms", best / 1_000_000);
        // The bound leaves room for a busy build machine; the usual time is a small part of it.
        assertThat(Duration.ofNanos(best)).isLessThan(Duration.ofSeconds(1));
    }

    @Test
    @DisplayName("should refuse more questions, pages or nodes than the specification allows")
    void shouldRefuse_aboveLimits() {
        for (int[] size : new int[][] {{64, 160}, {65, 2}}) {
            form(size[0], size[1]).write(directory);
            var refusal = catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory));
            assertThat(refusal).as("%d pages of %d questions", size[0], size[1]).isNotNull();
            assertThat(refusal.code()).isIn(SpecException.Code.LIMIT, SpecException.Code.SCHEMA);
        }
    }
}
