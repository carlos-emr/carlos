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
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.DeliveryStore;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
    /** What the server says about a number that breaks a limit of the control. */
    private static final Map<String, List<String>> BROKEN = Map.of("fractionDigits", List.of("decimals", "whole"), "integerDigits", List.of("wholeDigits"),
            "min", List.of("minimum", "above"), "max", List.of("maximum"), "signed", List.of("negative"));
    private final FakeClinic site = new FakeClinic();

    static Stream<Arguments> cases() throws IOException {
        return read("answer-cases", "cases");
    }

    static Stream<Arguments> suggestions() throws IOException {
        return read("answer-cases", "suggestions");
    }

    static Stream<Arguments> saves() throws IOException {
        return read("answer-cases", "saves");
    }

    static Stream<Arguments> numbers() throws IOException {
        return read("number-cases", "cases");
    }

    private static Stream<Arguments> read(String file, String name) throws IOException {
        try (var cases = AnswerCasesUnitTest.class.getResourceAsStream("/native-forms/" + file + ".json")) {
            return StreamSupport.stream(AuthoredForm.JSON.readTree(cases).path(name).spliterator(), false)
                    .map(each -> Arguments.of(each.path("name").asText(each.path("typed").asText() + " with " + each.path("number")), each));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("numbers")
    void shouldAcceptTheSameNumbers_asTheBrowser(String name, JsonNode each) throws FormRefusal {
        String number = each.path("number").toString();
        FormPlan plan = site.install("""
                {"id": "fake-case", "pages": [{"items": [{"id": "size", "type": "decimal"}, {"id": "note", "type": "string"}]}], "controls": {"size": {"number": %s}, "note": {"number": %s}}}
                """.formatted(number, number));
        Answer typed = Answer.of(each.path("typed").asText());
        for (String item : List.of("size", "note")) {
            AnswerValues.Broken broken = AnswerValues.broken(plan.questions().get(item), typed);
            Edit edit = edit(site.open(FORM, "new").token()).set(item, typed.text());
            if (each.has("broken")) {
                assertThat(broken.key()).as(item).isIn(BROKEN.get(each.path("broken").asText()));
                assertThat(site.refused(edit).issues()).extracting(FormRefusal.Issue::item).containsExactly(item);
            } else {
                assertThat(broken).as(item).isNull();
                assertThat(site.save(edit).record().answers().values()).containsEntry(item, typed);
            }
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
        for (var patch : isSeen && !each.path("pageOnly").asBoolean() ? List.of(sent, entries) : List.of(sent)) {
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
        var answers = new HashMap<String, JsonNode>();
        each.path("behaviour").path("operations").properties().forEach(use -> {
            var ports = new HashMap<String, FormOperation.Port>();
            use.getValue().path("input").fieldNames().forEachRemaining(port -> ports.put(port, FakeClinic.port(ValueType.TEXT, false)));
            FakeOperation operation = site.reads(use.getValue().path("operation").asText(), (_, _) -> {
                JsonNode answer = answers.get(use.getKey());
                if (answer == null ? texts(each.path("unavailable")).contains(use.getKey()) : !answer.has("gives")) throw new OperationFailure("failed");
                return OperationResult.ok(answer == null ? List.of() : List.of(Map.of("dose", new BigDecimal(answer.get("gives").asText()))));
            }, ports);
            if (ports.isEmpty()) operation.lists(Map.of("name", ValueType.TEXT));
            else operation.gives(Map.of("dose", ValueType.DECIMAL));
        });
        each.path("behaviour").path("effects").forEach(effect -> site.writes(effect.path("operation").asText(), Map.of("text", FakeClinic.port(ValueType.TEXT, true)))
                .changing(site.operations.keySet().toArray(String[]::new)));
        each.path("stores").properties().forEach(entry -> site.storedAs.put(entry.getKey(), entry.getValue().asText()));
        FormPlan plan = site.install(form(each).toString());
        for (boolean isPage : each.path("steps").findValue("sent") == null ? List.of(false) : List.of(true, false)) {
            answers.clear();
            play(opened(plan, each), each, answers, isPage);
        }
    }

    /**
     * @param answers what the operations give from now on
     * @param isPage whether the server gets what the page sends, where the case says it, and not only the entries
     */
    private void play(String opened, JsonNode each, Map<String, JsonNode> answers, boolean isPage) throws FormRefusal {
        String token = opened;
        var entries = new LinkedHashMap<String, JsonNode>();
        for (JsonNode step : each.path("steps")) {
            // What a refused save would have stored is still in the window.
            step.path("edits").properties().forEach(entry -> entries.put(entry.getKey(), entry.getValue()));
            for (JsonNode lookup : step.path("lookups")) {
                answers.put(lookup.path("operation").asText(), lookup);
                var arguments = new HashMap<String, Object>();
                lookup.path("input").properties().forEach(entry -> arguments.put(entry.getKey(), entry.getValue().asText()));
                var found = site.lifecycle.invoke(site.user, site.session, token, lookup.path("operation").asText(), arguments, null);
                assertThat(found.result().state()).isEqualTo(lookup.has("gives") ? OperationResult.State.OK : OperationResult.State.FAILED);
                assertThat(found.isRenewed()).as(lookup.toString()).isEqualTo(lookup.path("renewed").asBoolean());
            }
            boolean isSent = isPage && step.has("sent");
            var first = isSent ? sent(token, step.path("sent")) : filled(token, step, entries);
            List<String> refused = texts(step.path("refused"));
            List<String> asks = texts(step.path("asks"));
            if (!refused.isEmpty()) {
                assertThat(site.refused(first).issues()).extracting(FormRefusal.Issue::item).containsExactlyInAnyOrderElementsOf(refused);
                continue;
            }
            if (!asks.isEmpty()) {
                assertThat(site.refused(first).issues()).allMatch(FormRefusal.Issue::confirmable).extracting(FormRefusal.Issue::check).containsExactlyInAnyOrderElementsOf(asks);
            }
            step.path("renewed").properties().forEach(entry -> answers.put(entry.getKey(), entry.getValue()));
            SaveOutcome saved = site.save((isSent ? sent(token, step.path("sent")) : filled(token, step, entries)).accept(asks.toArray(String[]::new)));
            assertThat(saved.results().entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().state() == OperationResult.State.OK)))
                    .isEqualTo(step.path("renewed").properties().stream().collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().has("gives"))));
            if (each.has("stores")) {
                assertThat(saved.untouched()).extracting(place -> place.item() + (place.row() == null ? "" : " " + place.row())).as("untouched").containsExactlyElementsOf(texts(step.path("untouched")));
            }
            if (each.has("outdated")) {
                assertThat(saved.outdated()).extracting(place -> place.item() + (place.row() == null ? "" : " " + place.row())).as("outdated").containsExactlyInAnyOrderElementsOf(texts(step.path("outdated")));
            }
            Answers recorded = saved.record().answers();
            step.path("shown").properties().forEach(entry -> {
                if (!entry.getValue().isObject()) assertThat(recorded.values().getOrDefault(entry.getKey(), Answer.NULL)).as(entry.getKey()).isEqualTo(stored(entry.getValue()));
                else entry.getValue().fieldNames().forEachRemaining(row -> assertThat(recorded.rows().get(entry.getKey()).get(Integer.parseInt(row) - 1).values())
                        .as("row " + row).containsAllEntriesOf(texts(entry.getValue(), row)));
            });
            token = saved.token();
            entries.clear();
            step.path("during").properties().forEach(entry -> entries.put(entry.getKey(), entry.getValue()));
        }
    }

    /** The request of the page. */
    private static Edit sent(String token, JsonNode patch) {
        Edit edit = edit(token);
        patch.path("set").properties().forEach(entry -> edit.set(entry.getKey(), entry.getValue().isNull() ? null : entry.getValue().asText()));
        patch.path("rows").properties().forEach(group -> edit.rows(group.getKey(), StreamSupport.stream(group.getValue().spliterator(), false)
                .map(row -> new Answers.Row(row.path("key").asText(), texts(row, "set"))).toArray(Answers.Row[]::new)));
        return edit;
    }

    private static Edit filled(String token, JsonNode step, Map<String, JsonNode> entries) {
        Edit edit = edit(token);
        entries.forEach((item, value) -> {
            if (!value.isObject()) edit.set(item, value.isNull() ? null : value.asText());
            else if (!step.path("rows").has(item)) edit.rows(item, row(value, "1"), row(value, "2"));
        });
        // All rows of a group are named in their order. What is not entered in a row is not sent.
        step.path("rows").properties().forEach(group -> edit.rows(group.getKey(), texts(group.getValue()).stream()
                .map(key -> row(step.path("edits").path(group.getKey()), key)).toArray(Answers.Row[]::new)));
        return step.path("submission").asText().equals("saveExit") ? edit.complete() : edit;
    }

    private static Answers.Row row(JsonNode rows, String key) {
        return new Answers.Row(key, texts(rows, key));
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
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        each.path("storedRows").properties().forEach(group -> {
            var list = new ArrayList<Answers.Row>();
            for (JsonNode row : group.getValue()) list.add(new Answers.Row(Integer.toString(list.size() + 1), texts(AuthoredForm.JSON.createObjectNode().set("row", row), "row")));
            rows.put(group.getKey(), list);
        });
        RecordRef record = site.existing(plan, values, rows);
        if (each.has("outdated")) mark(record, texts(each.path("outdated")));
        return site.open(FORM, Integer.toString(record.id())).token();
    }

    /** The record says of these results that they do not belong to the answers beside them, as after a save that accepted them. */
    private void mark(RecordRef record, List<String> places) {
        var outdated = new LinkedHashMap<Place, Missing>();
        places.stream().map(place -> place.split(" ")).forEach(place -> outdated.put(new Place(place[0], place.length > 1 ? place[1] : null), Missing.FAILED));
        site.deliveries().add(new DeliveryStore.Delivery(UUID.randomUUID(), Evidence.EFFECT, Evidence.EFFECT, FakeClinic.PATIENT, 1, "101", record, DeliveryStore.State.ACKNOWLEDGED,
                "", null, new Evidence(Set.of(), outdated).text()));
    }

    /** A text, or a state with its text as in the page data. */
    private static Answer stored(JsonNode answer) {
        if (answer.isNull()) return Answer.NULL;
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
