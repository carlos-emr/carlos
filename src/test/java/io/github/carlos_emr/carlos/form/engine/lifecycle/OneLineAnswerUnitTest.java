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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.edit;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.one;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A question whose answer is one line, for a column or a claim that cannot have a line break. What the page makes of an entry is in
 * the shared cases. Here is what the page does not decide: the answers of the chart, and a program that sends the lines as they are.
 */
@Tag("unit")
class OneLineAnswerUnitTest {
    private static final String FORM = "fake-line";
    private static final String PACKAGE = """
            {"id": "fake-line", "pages": [{"items": [{"id": "name", "type": "text", "text": "FAKE name", "maxLength": 12}, {"id": "phone", "type": "text", "text": "FAKE phone", "readOnly": true},
                {"id": "number", "type": "text", "text": "FAKE number", "readOnly": true}, {"id": "note", "type": "text", "text": "FAKE note"}]}],
             CONTROLS "behaviour": {
               "prefill": [{"item": "name", "value": {"fact": "patient.name"}}],
               "live": [{"item": "phone", "value": {"fact": "patient.phone"}}],
               "chartRefresh": {"mode": "offer", "message": "FAKE the chart is different", "items": [{"item": "name", "value": {"fact": "patient.name"}}]},
               "effects": [{"id": "number", "operation": "fake.number@1", "on": ["save"], "input": {}, "assign": {"number": {"var": "row", "field": "id"}}}]}}
            """;
    private static final String CONTROLS = """
            "controls": {"name": {"newline": "blank"}, "phone": {"newline": "blank"}, "number": {"newline": "blank"}},""";
    private static final Map<String, Answer> RECORDED = values("name", "FAKE\r\nName", "phone", "555\r\n0100", "number", "1\r\n7");
    private final FakeClinic site = new FakeClinic();
    private FormPlan plan;

    @BeforeEach
    void install() {
        site.writes("fake.number@1", Map.of()).gives(Map.of("id", ValueType.TEXT)).behaviour = (_, _) -> one("id", "1\r\n7");
        site.facts.putAll(Map.of("patient.name", "FAKE\r\nName", "patient.phone", "555\r\n0100"));
        plan = site.install(PACKAGE.replace("CONTROLS", CONTROLS));
    }

    private OpenedForm recorded() throws FormRefusal {
        return site.open(FORM, Integer.toString(site.existing(plan, RECORDED, Map.of()).id()));
    }

    @Test
    void shouldRecordOneLine_whateverGivesTheAnswer() throws FormRefusal {
        OpenedForm opened = site.open(FORM, "new");
        assertThat(opened.initial()).containsAllEntriesOf(values("name", "FAKE Name", "phone", "555 0100"));

        assertThat(site.save(edit(opened.token()).set("note", "a\r\nb")).record().answers().values())
                .isEqualTo(values("name", "FAKE Name", "phone", "555 0100", "number", "1 7", "note", "a\r\nb"));
    }

    /** The chart says the same as the record. Nobody has changed anything, so nothing is offered and nothing is written anew. */
    @Test
    void shouldKeepTheLineBreaks_whenTheAnswerIsTheRecordedOne() throws FormRefusal {
        OpenedForm opened = recorded();
        assertThat(opened.chartRefresh()).isEmpty();

        Map<String, Answer> saved = site.save(edit(opened.token()).set("name", "FAKE\nName").set("note", "FAKE")).record().answers().values();

        assertThat(saved).containsAllEntriesOf(RECORDED).containsEntry("note", Answer.of("FAKE"));
    }

    @Test
    void shouldOfferOneLine_whenTheChartIsDifferent() throws FormRefusal {
        site.facts.put("patient.name", "FAKE\nOther");
        OpenedForm opened = recorded();
        assertThat(opened.chartRefresh()).extracting(OpenedForm.ChartChange::answer).containsExactly(Answer.of("FAKE Other"));

        assertThat(site.save(edit(opened.token()).refresh("name")).record().answers().values()).containsEntry("name", Answer.of("FAKE Other"));
    }

    @Test
    void shouldMakeTheWholeAnswerOneLine_whenALetterIsAdded() throws FormRefusal {
        assertThat(site.save(edit(recorded().token()).set("name", "FAKE\r\nNames")).record().answers().values()).containsEntry("name", Answer.of("FAKE Names"));
    }

    @Test
    void shouldCountTheBlank_whenAnAnswerIsMeasured() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        assertThat(site.refused(edit(token).set("name", "FAKE\r\nABCDEFGH")).issues()).singleElement()
                .satisfies(issue -> assertThat(issue.message()).contains("12", "13").doesNotContain("14"));

        assertThat(site.save(edit(token).set("name", "FAKE\r\nABCDEFG")).record().answers().values()).containsEntry("name", Answer.of("FAKE ABCDEFG"));
    }

    /** The page makes one line of it, as of every answer that it takes over. */
    @Test
    void shouldOfferTheDraft_thatFitsAsOneLine() throws FormRefusal {
        site.install(PACKAGE.replace("CONTROLS", "").replace("\"maxLength\": 12", "\"maxLength\": 13"));
        site.lifecycle.draft(site.user, site.session, site.open(FORM, "new").token(), new AnswerPatch(values("name", "FAKE\r\nABCDEFG", "note", "FAKE"), Map.of()));
        site.install(plan);

        assertThat(site.open(FORM, "new").draft().patch().values()).containsOnlyKeys("name", "note");
    }
}
