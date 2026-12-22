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
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
        try (var file = AnswerCasesUnitTest.class.getResourceAsStream("/native-forms/answer-cases.json")) {
            return StreamSupport.stream(PlanReader.JSON.readTree(file).path("cases").spliterator(), false).map(each -> Arguments.of(each.path("name").asText(), each));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void shouldStoreWhatTheBrowserShows_forTheSharedCases(String name, JsonNode each) throws FormRefusal {
        var form = PlanReader.JSON.createObjectNode().put("id", FORM);
        form.putArray("pages").addObject().set("items", each.path("items"));
        if (each.has("behaviour")) form.set("behaviour", each.path("behaviour"));
        FormPlan plan = site.install(PlanReader.of(form.toString(), "c".repeat(64)));
        var entries = new LinkedHashMap<String, JsonNode>();
        each.path("edits").forEach(edit -> edit.properties().forEach(entry -> entries.put(entry.getKey(), entry.getValue())));

        if (each.has("refused")) {
            assertThat(site.refused(filled(plan, each, entries)).issues()).extracting(FormRefusal.Issue::item)
                    .containsExactlyElementsOf(texts(each.path("refused")));
            return;
        }
        var sent = new LinkedHashMap<String, JsonNode>();
        each.path("sent").properties().forEach(entry -> sent.put(entry.getKey(), entry.getValue()));
        for (var patch : List.of(sent, entries)) assertThat(recorded(filled(plan, each, patch))).isEqualTo(expected(each));
    }

    private Edit filled(FormPlan plan, JsonNode each, Map<String, JsonNode> patch) throws FormRefusal {
        String record = "new";
        if (each.has("stored")) {
            var values = new LinkedHashMap<String, Answer>();
            each.path("stored").properties().forEach(entry -> values.put(entry.getKey(), Answer.of(entry.getValue().asText())));
            record = Integer.toString(site.existing(plan, values, Map.of()).id());
        }
        Edit edit = edit(site.open(FORM, record).token());
        patch.forEach((item, value) -> edit.set(item, value.isNull() ? null : value.asText()));
        return edit;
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
