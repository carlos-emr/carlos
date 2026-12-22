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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.edit;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The cases that the browser runs as well (scripts/native-form-model.test.js). The server has to accept what the browser
 * sends and store what the clinician saw, and it has to find the same by itself when only the entries are sent.
 */
@Tag("unit")
class AnswerCasesUnitTest {
    private static final String FORM = "fake-case";
    private final FakeClinic site = new FakeClinic();

    static Stream<Arguments> cases() throws IOException {
        return read("cases");
    }

    static Stream<Arguments> suggestions() throws IOException {
        return read("suggestions");
    }

    static Stream<Arguments> saves() throws IOException {
        return read("saves");
    }

    private static Stream<Arguments> read(String name) throws IOException {
        try (var file = AnswerCasesUnitTest.class.getResourceAsStream("/native-forms/answer-cases.json")) {
            return StreamSupport.stream(AuthoredForm.JSON.readTree(file).path(name).spliterator(), false).map(each -> Arguments.of(each.path("name").asText(), each));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("suggestions")
    void shouldLeaveOutTheSameSuggestions_asTheBrowser(String name, JsonNode each) throws FormRefusal {
        FormPlan plan = site.install(form(each).toString());
        OpenedForm opened = site.open(FORM, each.has("stored") ? Integer.toString(site.existing(plan, texts(each, "stored"), Map.of()).id()) : "new");
        assertThat(opened.initial()).isEqualTo(texts(each, "initial"));
        assertThat(opened.waiting()).isEqualTo(StreamSupport.stream(each.path("waiting").properties().spliterator(), false)
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().asText())));

        Edit edit = edit(opened.token()).page(each.path("page").asText());
        each.path("edits").forEach(step -> step.properties().forEach(entry -> {
            if (entry.getValue().isArray()) edit.rows(entry.getKey(), rows(entry.getValue()));
            else edit.set(entry.getKey(), entry.getValue().isNull() ? null : entry.getValue().asText());
        }));
        texts(each.path("accepted")).forEach(item -> edit.set(item, opened.initial().get(item).text()));
        SaveOutcome saved = site.save(edit);

        List<String> left = texts(each.path("left"));
        Map<String, Answer> recorded = saved.record().answers().values();
        assertThat(opened.initial().keySet().stream().filter(item -> !AnswerValues.isRecorded(recorded.get(item))).sorted().toList()).isEqualTo(left);
        assertThat(saved.waiting().keySet()).containsExactlyInAnyOrderElementsOf(left.stream().filter(opened.waiting()::containsKey).toList());
    }

    private static Map<String, Answer> texts(JsonNode each, String name) {
        var found = new LinkedHashMap<String, Answer>();
        each.path(name).properties().forEach(entry -> found.put(entry.getKey(), stored(entry.getValue())));
        return found;
    }

    private static Answers.Row[] rows(JsonNode list) {
        var rows = new ArrayList<Answers.Row>();
        for (JsonNode row : list) {
            var values = new ArrayList<Object>();
            row.properties().forEach(entry -> values.addAll(List.of(entry.getKey(), entry.getValue().asText())));
            rows.add(FakeClinic.row("new-" + (rows.size() + 1), values.toArray()));
        }
        return rows.toArray(Answers.Row[]::new);
    }

    /** A form with the pages and the rules of a case. */
    private static ObjectNode form(JsonNode each) {
        var form = AuthoredForm.JSON.createObjectNode().put("id", FORM);
        form.set("pages", each.path("pages"));
        var layout = form.putArray("layoutPages");
        for (JsonNode page : each.path("pages")) {
            var own = layout.addObject();
            for (String name : List.of("id", "when")) if (page.has(name)) own.set(name, page.path(name));
        }
        form.set("behaviour", each.path("behaviour"));
        return form;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void shouldStoreWhatTheBrowserShows_forTheSharedCases(String name, JsonNode each) throws FormRefusal {
        var form = AuthoredForm.JSON.createObjectNode().put("id", FORM);
        form.putArray("pages").addObject().set("items", each.path("items"));
        for (String part : List.of("behaviour", "controls")) if (each.has(part)) form.set(part, each.path(part));
        FormPlan plan = site.install(form.toString());
        var entries = new LinkedHashMap<String, JsonNode>();
        each.path("edits").forEach(edit -> edit.properties().forEach(entry -> entries.put(entry.getKey(), entry.getValue())));

        if (each.has("refused")) {
            assertThat(site.refused(filled(plan, each, entries)).issues()).extracting(FormRefusal.Issue::item)
                    .containsExactlyElementsOf(texts(each.path("refused")));
            return;
        }
        var sent = new LinkedHashMap<String, JsonNode>();
        each.path("sent").properties().forEach(entry -> sent.put(entry.getKey(), entry.getValue()));
        List<String> asks = texts(each.path("asks"));
        // An answer that was typed again as it is recorded leaves no trace. Only the page can tell the server what follows from it.
        Map<String, Answer> before = texts(each, "stored");
        boolean isSeen = entries.entrySet().stream().anyMatch(entry -> !AnswerValues.unchanged(before.get(entry.getKey()), entry.getValue().isNull() ? Answer.NULL : Answer.of(entry.getValue().asText())));
        for (var patch : isSeen ? List.of(sent, entries) : List.of(sent)) {
            Edit edit = filled(plan, each, patch);
            if (!asks.isEmpty()) {
                assertThat(site.refused(edit).issues()).allMatch(FormRefusal.Issue::confirmable).extracting(FormRefusal.Issue::check).containsExactlyInAnyOrderElementsOf(asks);
            }
            assertThat(recorded(edit.accept(asks.toArray(String[]::new)))).isEqualTo(expected(each));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("saves")
    void shouldRefuseAndAskLikeTheBrowser_forSavesOfOneWindow(String name, JsonNode each) throws FormRefusal {
        each.path("behaviour").path("operations").properties().forEach(use -> site.reads(use.getValue().path("operation").asText(), (_, _) -> {
            if (texts(each.path("unavailable")).contains(use.getKey())) throw new OperationFailure("FAKE failure");
            return OperationResult.ok(List.of());
        }, Map.of()).lists(Map.of("name", ValueType.TEXT)));
        String token = opened(site.install(form(each).toString()), each);

        var entries = new LinkedHashMap<String, JsonNode>();
        for (JsonNode step : each.path("steps")) {
            // What a refused save would have stored is still in the window.
            step.path("edits").properties().forEach(entry -> entries.put(entry.getKey(), entry.getValue()));
            var first = filled(token, step, entries);
            List<String> refused = texts(step.path("refused"));
            List<String> asks = texts(step.path("asks"));
            if (!refused.isEmpty()) {
                assertThat(site.refused(first).issues()).extracting(FormRefusal.Issue::item).containsExactlyInAnyOrderElementsOf(refused);
                continue;
            }
            if (!asks.isEmpty()) {
                assertThat(site.refused(first).issues()).allMatch(FormRefusal.Issue::confirmable).extracting(FormRefusal.Issue::check).containsExactlyInAnyOrderElementsOf(asks);
            }
            token = site.save(filled(token, step, entries).accept(asks.toArray(String[]::new))).token();
            entries.clear();
        }
    }

    private static Edit filled(String token, JsonNode step, Map<String, JsonNode> entries) {
        Edit edit = edit(token);
        entries.forEach((item, value) -> edit.set(item, value.isNull() ? null : value.asText()));
        return step.path("submission").asText().equals("saveExit") ? edit.complete() : edit;
    }

    private Edit filled(FormPlan plan, JsonNode each, Map<String, JsonNode> patch) throws FormRefusal {
        Edit edit = edit(opened(plan, each));
        patch.forEach((item, value) -> edit.set(item, value.isNull() ? null : value.asText()));
        return edit;
    }

    /** Opens the record of a case, or a new one, and gives the token of its editor. */
    private String opened(FormPlan plan, JsonNode each) throws FormRefusal {
        if (!each.has("stored")) return site.open(FORM, "new").token();
        var values = new LinkedHashMap<String, Answer>();
        each.path("stored").properties().forEach(entry -> values.put(entry.getKey(), stored(entry.getValue())));
        return site.open(FORM, Integer.toString(site.existing(plan, values, Map.of()).id())).token();
    }

    /** A text, or a state with its text as in the page data. */
    private static Answer stored(JsonNode answer) {
        return answer.isArray() ? new Answer(Answer.State.valueOf(answer.path(0).asText()), answer.path(1).asText()) : Answer.of(answer.asText());
    }

    private Map<String, String> recorded(Edit edit) throws FormRefusal {
        var found = new LinkedHashMap<String, String>();
        site.save(edit).record().answers().values().forEach((item, answer) -> {
            if (AnswerValues.isRecorded(answer)) found.put(item, answer.text());
        });
        return found;
    }

    private static Map<String, String> expected(JsonNode each) {
        var expected = new LinkedHashMap<String, String>();
        each.path("answers").properties().forEach(entry -> expected.put(entry.getKey(), entry.getValue().asText()));
        return expected;
    }

    private static List<String> texts(JsonNode list) {
        return StreamSupport.stream(list.spliterator(), false).map(JsonNode::asText).toList();
    }
}
