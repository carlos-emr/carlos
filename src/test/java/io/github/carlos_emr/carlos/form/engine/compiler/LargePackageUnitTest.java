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
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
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

    private static void removeConditions(JsonNode node) {
        if (node instanceof ObjectNode object) object.remove("when");
        node.forEach(LargePackageUnitTest::removeConditions);
    }

    private static ArrayNode element(ObjectNode node, String tag) {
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
        // Processor time of this thread, because the clock would also measure what else the build machine is doing. The compiler
        // does all its work on the calling thread. If it ever uses other threads, their time must be added here.
        var clock = ManagementFactory.getThreadMXBean();
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            long start = clock.getCurrentThreadCpuTime();
            compiler.compile(directory);
            best = Math.min(best, clock.getCurrentThreadCpuTime() - start);
        }
        System.getLogger("test").log(System.Logger.Level.INFO, "1500 questions compile in {0} ms", best / 1_000_000);
        // The usual time is a small part of this bound.
        assertThat(Duration.ofNanos(best)).isPositive().isLessThan(Duration.ofSeconds(1));
    }

    private SpecException refusal(SamplePackage content) {
        content.write(directory);
        return catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory));
    }

    @Test
    @DisplayName("should accept 64 pages and refuse 65")
    void shouldRefusePages_aboveLimit() {
        assertThat(refusal(form(64, 2))).isNull();
        assertThat(refusal(form(65, 2)).toString()).startsWith("SCHEMA").contains("/pages").contains("at most 64");
    }

    @Test
    @DisplayName("should accept 10000 questions and refuse one more")
    void shouldRefuseQuestions_aboveLimit() {
        // A condition for each question would reach the limit for expressions first.
        assertThat(refusal(form(50, 200).layout(LargePackageUnitTest::removeConditions))).isNull();
        var more = form(50, 200).edit(SamplePackage.QUESTIONNAIRE, root -> ((ArrayNode) root.at("/item/49/item")).addObject().put("linkId", "more").put("type", "string"));
        assertThat(refusal(more).toString()).isEqualTo("LIMIT assets/questionnaire.json#/item/49/item/200: A form can have 10000 questions");
    }

    @Test
    @DisplayName("should accept 100000 layout nodes and refuse one more")
    void shouldRefuseLayout_aboveLimit() {
        assertThat(refusal(nodes(100_000))).isNull();
        assertThat(refusal(nodes(100_001)).toString()).startsWith("LIMIT").contains("A form can have 100000 layout nodes");
    }

    /** One page with this many nodes: a field, and lists of texts. */
    private static SamplePackage nodes(int count) {
        return SamplePackage.of("visit-check").edit(SamplePackage.QUESTIONNAIRE, root -> {
            var item = root.putArray("item").addObject().put("linkId", "page-1").put("type", "group").put("text", "Page").putArray("item");
            item.addObject().put("linkId", "q").put("type", "string").put("text", "Question");
        }).layout(layout -> {
            layout.removeAll();
            var body = layout.putArray("pages").addObject().put("id", "p").put("label", "Page").putArray("items");
            body.addObject().put("kind", "field").put("item", "q");
            for (int left = count - 1; left > 0; ) {
                int texts = Math.min(left - 1, 10_000);
                var part = element(body.addObject(), "div");
                for (int i = 0; i < texts; i++) part.add("x");
                left -= texts + 1;
            }
        }).edit("assets/behaviour.json", behaviour -> {
            behaviour.removeAll();
            behaviour.put("format", 1);
        });
    }

    /** Each value is a sum of 998 numbers, which are 1000 parts with the operator and its list. */
    @Test
    @DisplayName("should accept 20000 expression parts in a file and refuse one more")
    void shouldRefuseExpressions_aboveLimit() {
        assertThat(refusal(expressions(20_000))).isNull();
        assertThat(refusal(expressions(20_001)).toString()).startsWith("LIMIT assets/behaviour.json#/derived/").contains("All expressions of a file together can have 20000 parts");
    }

    private static SamplePackage expressions(int parts) {
        return nodes(1).edit("assets/behaviour.json", behaviour -> {
            var derived = behaviour.putObject("derived");
            for (int left = parts; left > 0; left -= 1000) {
                // The object of the operator and its list are two parts.
                var sum = derived.putObject("d" + left).putObject("value").putArray("add");
                for (int i = 2; i < Math.min(left, 1000); i++) sum.add(1);
            }
        });
    }

    /** Of the 60 levels of a file, a calculation starts on the fourth and each operator takes two. */
    @Test
    @DisplayName("should accept 28 nested operators in a calculation and refuse 29")
    void shouldRefuseNesting_aboveLimit() {
        assertThat(refusal(nested(28))).isNull();
        assertThat(refusal(nested(29)).toString()).startsWith("LIMIT assets/behaviour.json");
    }

    private static SamplePackage nested(int depth) {
        return SamplePackage.of("visit-check").set("behaviour", "/calculations/0/value", "{'abs': [".repeat(depth) + "{'item': 'comfortScore'}" + "]}".repeat(depth));
    }

    @Test
    @DisplayName("should accept 64 MiB of files and refuse one byte more")
    void shouldRefuseBytes_aboveLimit() throws Exception {
        for (int more : new int[] {0, 1}) {
            Path target = directory.resolve("size" + more);
            var content = SamplePackage.of("visit-check");
            content.write(target);
            long size;
            try (var files = Files.walk(target)) {
                size = files.filter(Files::isRegularFile).mapToLong(file -> file.toFile().length()).sum();
            }
            long left = (64L << 20) + more - size;
            for (int i = 0; left > 0; i++) {
                int part = (int) Math.min(left, 16 << 20);
                Files.write(target.resolve("assets/fill" + i + ".png"), new byte[part]);
                left -= part;
            }
            var refusal = catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(target));
            // At the limit only the missing entry of the manifest is wrong.
            assertThat(refusal.code() == SpecException.Code.LIMIT).as("%d bytes more: %s", more, refusal).isEqualTo(more == 1);
        }
    }
}
