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
package io.github.carlos_emr.carlos.form.engine.expression;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import io.github.carlos_emr.carlos.form.engine.expression.ExpressionFixtures.Context;
import io.github.carlos_emr.carlos.form.engine.expression.ExpressionFixtures.Scope;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The server half of the native form expression language. scripts/native-form-expression.test.js runs the same fixtures
 * in the browser module; scripts/native-forms/expression-vectors.py derives their expected values.
 */
@Tag("unit")
@DisplayName("Native form expressions")
class ExpressionFixtureUnitTest {
    private static final JsonMapper JSON = JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    private static final JsonNode FIXTURES = load("expressions.json");
    private final ExpressionCompiler compiler = new DefaultExpressionCompiler();

    private static JsonNode load(String name) {
        try (var file = Objects.requireNonNull(ExpressionFixtureUnitTest.class.getResourceAsStream("/native-forms/" + name), name)) {
            return JSON.readTree(file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The corpus was written by scripts/native-forms/expression-differential.js with the results of the browser module. EXPRESSION_CORPUS adds
     * a larger one, so that a longer comparison needs no test of its own.
     */
    static Stream<Named<JsonNode>> files() throws IOException {
        var files = Stream.of("expressions.json", "expression-corpus.json").map(name -> Named.of(name, load(name)));
        var larger = System.getenv("EXPRESSION_CORPUS");
        return larger == null ? files : Stream.concat(files, Stream.of(Named.of(larger, JSON.readTree(Path.of(larger).toFile()))));
    }

    @ParameterizedTest
    @MethodSource("files")
    void shouldEvaluateEveryExpression_ofFile(JsonNode file) throws SpecException {
        var differences = differences(file);
        differences.addAll(calculationDifferences(file));
        assertThat(differences.stream().limit(20)).as("%d differences", differences.size()).isEmpty();
    }

    private List<String> differences(JsonNode file) {
        var differences = new ArrayList<String>();
        var scope = new Scope(file.path("types"));
        for (var vector : file.path("vectors")) {
            var context = new Context(scope.types(), file.path("contexts").path(vector.path("context").asInt()));
            compare(vector.path("expression"), scope, context, vector, differences);
        }
        return differences;
    }

    private List<String> calculationDifferences(JsonNode file) throws SpecException {
        var differences = new ArrayList<String>();
        for (var calculation : file.path("calculations")) {
            var types = JSON.createObjectNode().set("item", calculation.path("types"));
            var compiled = compiler.compile(calculation.path("expression"), new Scope(types), null, "fixture", "");
            for (var vector : calculation.path("vectors")) {
                var given = JSON.createObjectNode().set("item", vector.path("answers"));
                var actual = ExpressionFixtures.canonical(compiled.evaluate(new Context(types, given)));
                if (!Objects.equals(actual, ExpressionFixtures.canonical(vector.path("expected"))))
                    differences.add(calculation.path("name") + " " + vector + " gives " + actual);
            }
        }
        return differences;
    }

    private void compare(JsonNode expression, Scope scope, Context context, JsonNode vector, List<String> differences) {
        Object actual;
        try {
            actual = ExpressionFixtures.canonical(compiler.compile(expression, scope, null, "fixture", "").evaluate(context));
        } catch (SpecException e) {
            actual = "refused " + e.pointer();
        } catch (IllegalStateException _) {
            actual = "limit";
        }
        var expected = vector.has("refused") ? "refused " + vector.path("refused").textValue()
                : vector.has("limit") ? "limit" : ExpressionFixtures.canonical(vector.path("expected"));
        if (!Objects.equals(actual, expected)) differences.add(expression + " gives " + actual + ", expected " + expected);
    }

    @Test
    void shouldHaveOperatorTable_ofBrowser() {
        var signatures = new TreeMap<String, String>();
        Operators.TABLE.forEach((name, operator) -> signatures.put(name, operator.signature()));
        assertThat(signatures).isEqualTo(new TreeMap<>(JSON.convertValue(FIXTURES.path("operators"), Map.class)));
    }

    @Test
    void shouldRefuseWrongExpression_atItsPosition() {
        var scope = new Scope(FIXTURES.path("types"));
        for (var vector : FIXTURES.path("errors")) {
            assertThatThrownBy(() -> compiler.compile(vector.path("expression"), scope, null, "form.json", "/base"))
                    .as(vector.toString()).isInstanceOfSatisfying(SpecException.class, error -> {
                        assertThat(error.code()).as(vector.toString()).hasToString(vector.path("code").textValue());
                        assertThat(error.pointer()).as(vector.toString()).isEqualTo("/base" + vector.path("pointer").textValue());
                        assertThat(error.file()).isEqualTo("form.json");
                    });
        }
    }

    @Test
    void shouldWriteMonths_inLanguageOfForm() {
        for (var vector : FIXTURES.path("months"))
            assertThat(Values.format(Values.date("2026-08-01", "year-first"), vector.path("pattern").textValue(), Locale.forLanguageTag(vector.path("locale").textValue())))
                    .isEqualTo(vector.path("expected").textValue());
    }

    @Test
    void shouldRefuseResult_ofOtherType() throws Exception {
        var scope = new Scope(FIXTURES.path("types"));
        assertThatThrownBy(() -> compiler.compile(JSON.readTree("{\"add\": [1, 2]}"), scope, ValueType.TEXT, "form.json", "/x"))
                .isInstanceOf(SpecException.class).hasMessageContaining("text is expected, found decimal");
        assertThat(compiler.compile(JSON.nullNode(), scope, ValueType.TEXT, "form.json", "/x").type()).isEqualTo(ValueType.MISSING);
    }

    private static JsonNode nested(String operator, int times, JsonNode start) {
        var result = start;
        for (int i = 0; i < times; i++) result = JSON.createObjectNode().set(operator, result);
        return result;
    }

    private static JsonNode repeated(String operator, int times, JsonNode argument) {
        return JSON.createObjectNode().set(operator, JSON.createArrayNode().addAll(Collections.nCopies(times, argument)));
    }

    @Test
    void shouldBoundSize_ofExpression() throws Exception {
        var one = JSON.getNodeFactory().numberNode(1);
        compile(nested("neg", 200, one));
        assertThatThrownBy(() -> compile(nested("neg", 201, one))).hasMessageContaining("200 operators deep");
        compile(repeated("add", 5, repeated("add", 998, one)));
        assertThatThrownBy(() -> compile(repeated("add", 5, repeated("add", 999, one)))).hasMessageContaining("5000 parts");
        assertThatThrownBy(() -> compile(repeated("add", 1001, one))).hasMessageContaining("takes 1 to 1000");
    }

    @Test
    void shouldBoundWork_ofRequest() throws Exception {
        var context = new Context(FIXTURES.path("types"), FIXTURES.path("contexts").path(0));
        var sum = compile(JSON.readTree("{\"add\": [1, 2]}"));
        for (int i = 0; i < WorkLimit.NODES; i++) sum.evaluate(context);
        assertThatThrownBy(() -> sum.evaluate(context)).isInstanceOf(IllegalStateException.class);
        JsonNode text = JSON.getNodeFactory().textNode("x".repeat(10_000));
        for (int i = 0; i < 3; i++) text = repeated("concat", 10, text);
        var huge = compile(text);
        assertThatThrownBy(() -> huge.evaluate(new Context(context.types(), context.given()))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldListReferences_withoutDuplicates() throws Exception {
        var expression = compile(JSON.readTree("""
                {"and": [{"gt": [{"countRows": ["visits", {"gt": [{"item": "weight"}, {"item": "n"}]}]}, {"mean": {"each": [{"result": "history"},
                 {"var": "row", "field": "value"}]}}]}, {"items": ["b", "c"]}, {"item": "b"}, {"eq": [{"stored": "s"}, {"record": "id"}]}]}"""));
        assertThat(expression.references()).extracting(reference -> reference.kind() + " " + reference.name()).containsExactly("GROUP visits", "COLUMN weight",
                "ITEM n", "RESULT history", "ITEM b", "ITEM c", "STORED s", "RECORD id");
        assertThat(new HashSet<>(expression.references())).hasSize(8);
    }

    /** An operator that leaves missing values out needs one of them, every other one needs all. */
    @Test
    void shouldTellAlternatives_fromWhatIsNeeded() throws Exception {
        assertThat(names(compile(JSON.readTree("""
                {"and": [{"item": "b"}, {"first": [{"and": [{"item": "b"}, {"item": "c"}]}, true, {"first": [{"item": "c"}, {"item": "b"}]}]}, {"item": "b"}]}""")).needs()))
                .isEqualTo("[b, first[[b, c], [], [first[[c], [b]]]], b]");
        assertThat(names(compile(JSON.readTree("{\"first\": {\"items\": [\"b\", \"c\"]}}")).needs())).isEqualTo("[first[[b], [c]]]");
        assertThat(names(compile(JSON.readTree("{\"concat\": [{\"item\": \"s\"}, \"-\", {\"join\": [\"/\", {\"item\": \"t\"}]}]}")).needs())).isEqualTo("[all[[s], [], [all[[], [t]]]]]");
        assertThat(names(compile(JSON.readTree("{\"and\": {\"items\": [\"b\", \"c\"]}}")).needs())).isEqualTo("[b, c]");
        assertThat(names(compile(JSON.readTree("{\"if\": [{\"item\": \"b\"}, {\"and\": {\"items\": [\"b\", \"c\"]}}, {\"item\": \"c\"}]}")).needs())).isEqualTo("[chosen[[b, c], [c]]]");
        assertThat(names(compile(JSON.readTree("{\"cases\": [[{\"item\": \"b\"}, {\"item\": \"s\"}], [{\"item\": \"c\"}, \"-\"], {\"item\": \"t\"}]}")).needs())).isEqualTo("[chosen[[s], [], [t]]]");
        assertThat(names(compile(JSON.readTree("{\"map\": [{\"item\": \"s\"}, {\"a\": {\"item\": \"t\"}, \"b\": \"-\"}, {\"item\": \"h\"}]}")).needs())).isEqualTo("[keyed[[t], [], [h], [s]]]");
        assertThat(names(compile(JSON.readTree("{\"bands\": [{\"item\": \"n\"}, [[0, {\"item\": \"m\"}]], 1]}")).needs())).isEqualTo("[keyed[[m], [], [n]]]");
        var selected = "{\"where\": [\"visits\", {\"eq\": [{\"item\": \"place\"}, {\"item\": \"s\"}]}]}";
        assertThat(names(compile(JSON.readTree("{\"countRows\": [%s, {\"item\": \"seen\"}]}".formatted(selected))).needs())).isEqualTo("[visits]");
        assertThat(names(compile(JSON.readTree("{\"max\": {\"each\": [%s, {\"add\": [{\"item\": \"weight\"}, {\"item\": \"n\"}]}]}}".formatted(selected))).needs())).isEqualTo("[all[[visits, visits[weight, n]]]]");
    }

    private static String names(List<Expression.Need> needs) {
        return needs.stream().map(need -> switch (need) {
            case Expression.Reference read -> read.name();
            case Expression.OfRows rows -> rows.group() + names(rows.needs());
            case Expression.Some some -> some.taken().name().toLowerCase(Locale.ROOT) + some.alternatives().stream().map(Expression.Alternative::needs).map(ExpressionFixtureUnitTest::names).toList();
        }).toList().toString();
    }

    @Test
    void shouldTellWhichResult_aConditionChooses() throws Exception {
        var context = new Context(FIXTURES.path("types"), FIXTURES.path("contexts").path(0));
        assertThat(FIXTURES.path("choices")).isNotEmpty();
        for (var vector : FIXTURES.path("choices")) {
            var some = (Expression.Some) compile(vector.path("expression")).needs().getFirst();
            assertThat(some.choice().apply(context)).as(vector.toString()).isEqualTo(new Expression.Choice(vector.path("position").intValue(), vector.path("isCertain").booleanValue()));
        }
    }

    /** What the condition of a selection reads can be other rows. */
    @Test
    void shouldNameSource_ofSelectedRows() throws Exception {
        assertThat(compile(JSON.readTree("{\"where\": [{\"result\": \"history\"}, {\"gt\": [{\"countRows\": [\"visits\"]}, 0]}]}")).source()).hasToString("Reference[kind=RESULT, name=history, field=null]");
        assertThat(compile(JSON.readTree("{\"where\": [\"visits\", {\"gt\": [{\"countRows\": [{\"result\": \"history\"}]}, 0]}]}")).source()).hasToString("Reference[kind=GROUP, name=visits, field=null]");
        assertThat(compile(JSON.readTree("{\"where\": [{\"var\": \"list\"}, {\"gt\": [{\"countRows\": [\"visits\"]}, 0]}]}")).source()).hasToString("Reference[kind=VARIABLE, name=list, field=null]");
    }

    private Expression compile(JsonNode source) throws SpecException {
        return compiler.compile(source, new Scope(FIXTURES.path("types")), null, "fixture", "");
    }
}
