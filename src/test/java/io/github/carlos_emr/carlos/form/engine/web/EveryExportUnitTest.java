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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.lifecycle.QuestionnaireResponseComposer;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Reads the export of every package as another program does: with nothing but the Questionnaire that it names. The property
 * {@value #PACKAGES} names a directory with more packed packages.
 */
@Tag("unit")
class EveryExportUnitTest {
    private static final String PACKAGES = "native.forms.test.packages";
    private static final Map<String, String> VALUES = Map.of("boolean", "valueBoolean", "string", "valueString", "text", "valueString",
            "date", "valueDate", "decimal", "valueDecimal", "choice", "valueCoding");

    static Stream<Named<Path>> packages() throws Exception {
        var folders = new ArrayList<Path>();
        for (String place : Stream.of(SamplePackage.directory("").toString(), System.getProperty(PACKAGES)).filter(Objects::nonNull).toList()) {
            try (var found = Files.list(Path.of(place))) {
                found.filter(folder -> Files.isRegularFile(folder.resolve("manifest.json"))).sorted().forEach(folders::add);
            }
        }
        return folders.stream().map(folder -> Named.of(folder.getFileName().toString(), folder));
    }

    @ParameterizedTest
    @MethodSource("packages")
    void shouldFollowItsQuestionnaire_forEveryAnswer(Path folder) throws Exception {
        var contracts = new DeclaredContracts();
        FormPlan plan = new DefaultPackageCompiler(new DefaultExpressionCompiler(), contracts, contracts).compile(folder);
        Map<String, JsonNode> definitions = definitions(folder);
        assertThat(definitions).hasSize(1 + plan.alternates().size());
        verify(definitions, plan, null);
        for (var alternate : plan.alternates().entrySet()) verify(definitions, alternate.getValue(), alternate.getKey());
    }

    private static void verify(Map<String, JsonNode> definitions, FormPlan plan, String alternate) throws Exception {
        verify(definitions, plan, alternate, question -> Answer.of(fitting(question)), true);
        verify(definitions, plan, alternate, question -> new Answer(Answer.State.UNREPRESENTED, "FAKE ?"), false);
        // A question or a page that is left out must not move the others.
        verify(definitions, plan, alternate, question -> question.linkId().hashCode() % 3 == 0 ? Answer.of(fitting(question)) : null, true);
    }

    private static void verify(Map<String, JsonNode> definitions, FormPlan plan, String alternate, Function<Question, Answer> answer, boolean fits) throws Exception {
        var values = new LinkedHashMap<String, Answer>();
        var repeated = new LinkedHashMap<String, Map<String, Answer>>();
        int given = 0;
        for (Question question : plan.questions().values()) {
            Answer own = answer.apply(question);
            if (own == null) continue;
            (question.group() == null ? values : repeated.computeIfAbsent(question.group(), _ -> new LinkedHashMap<>())).put(question.linkId(), own);
            given += question.group() == null ? 1 : 2;
        }
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        repeated.forEach((group, row) -> rows.put(group, List.of(new Answers.Row("1", row), new Answers.Row("2", Map.of()), new Answers.Row("3", row))));
        JsonNode response = WebFixture.JSON.readTree(QuestionnaireResponseComposer.json(plan, alternate, WebFixture.record(plan, new Answers(values, rows)), WebFixture.ZONE));

        String name = response.get("questionnaire").textValue();
        assertThat(definitions).containsKey(name);
        assertThat(walk(name, response, definitions.get(name), fits)).as("answers in %s", name).isEqualTo(given);
    }

    /** @return number of answered questions */
    private static int walk(String place, JsonNode response, JsonNode definition, boolean fits) {
        int answers = 0;
        int last = -1;
        for (JsonNode item : response.path("item")) {
            String linkId = item.get("linkId").textValue();
            int at = 0;
            while (at < definition.path("item").size() && !definition.at("/item/" + at + "/linkId").asText().equals(linkId)) at++;
            JsonNode defined = definition.path("item").path(at);
            assertThat(defined.isMissingNode()).as("%s has no %s", place, linkId).isFalse();
            assertThat(at).as("place of %s in %s", linkId, place).isGreaterThanOrEqualTo(defined.path("repeats").asBoolean() ? last : last + 1);
            last = at;
            if (item.has("text") && defined.has("text")) assertThat(item.get("text")).isEqualTo(defined.get("text"));
            String type = defined.get("type").textValue();
            if (type.equals("group")) {
                assertThat(item.has("answer")).as("answer of the group %s", linkId).isFalse();
                answers += walk(linkId, item, defined, fits);
                continue;
            }
            answers++;
            assertThat(VALUES).as("type of %s", linkId).containsKey(type);
            assertThat(item.has("item")).as("items below %s", linkId).isFalse();
            // What the type cannot express has no answer. The extension of the export has its text.
            assertThat(item.path("answer")).as("answers of %s", linkId).hasSize(fits ? 1 : 0);
            if (!fits) continue;
            JsonNode answer = item.get("answer").get(0);
            assertThat(answer.has(VALUES.get(type))).as("%s has %s for a %s", linkId, answer, type).isTrue();
            if (type.equals("choice")) assertThat(defined.get("answerOption")).contains(answer);
        }
        return answers;
    }

    private static String fitting(Question question) {
        return switch (question.type()) {
            // A box without its tick is no answer, so only a question with a No can be answered with it.
            case BOOLEAN -> question.isTick() ? "true" : "false";
            case DATE -> "2026-12-31";
            case DECIMAL -> "102.50";
            case CHOICE -> question.options().getLast().code();
            case STRING, TEXT -> "FAKE";
        };
    }

    /** The Questionnaires of a package by address and version. */
    private static Map<String, JsonNode> definitions(Path folder) throws Exception {
        var definitions = new HashMap<String, JsonNode>();
        try (var files = Files.walk(folder)) {
            for (Path file : files.filter(name -> name.toString().endsWith(".json")).toList()) {
                JsonNode content = WebFixture.JSON.readTree(file.toFile());
                if (content.path("resourceType").asText().equals("Questionnaire")) definitions.put(content.get("url").textValue() + '|' + content.get("version").textValue(), content);
            }
        }
        return definitions;
    }
}
