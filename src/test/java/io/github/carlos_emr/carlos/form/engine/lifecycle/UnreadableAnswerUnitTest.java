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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.port;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.row;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Outdated;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A stored answer that its question cannot express, a 7 in a tick box for example. For a calculation or a check it is not
 * an empty answer: a score without it would be too low, and would change by itself with the next edit.
 */
@Tag("unit")
class UnreadableAnswerUnitTest {
    private static final String FORM = "fake-burden";
    private static final Answer SEVEN = new Answer(Answer.State.UNREPRESENTED, "7");
    private final FakeClinic site = new FakeClinic();
    private FormPlan plan;

    @BeforeEach
    void install() {
        site.writes("fake.tell@1", Map.of("score", port(ValueType.DECIMAL, true)));
        plan = site.install("""
                {"id": "fake-burden", "pages": [{"items": [
                  {"id": "tired", "type": "boolean", "text": "FAKE tired"}, {"id": "alone", "type": "boolean", "text": "FAKE alone"},
                  {"id": "score", "type": "decimal", "text": "FAKE score"}, {"id": "level", "type": "string", "text": "FAKE level"},
                  {"id": "detail", "type": "string", "text": "FAKE detail"}, {"id": "note", "type": "string", "text": "FAKE note"},
                  {"id": "days", "type": "group", "text": "FAKE days", "max": 5, "items": [{"id": "hours", "type": "decimal", "text": "FAKE hours"},
                    {"id": "double", "type": "decimal", "text": "FAKE double hours"}]},
                  {"id": "allHours", "type": "decimal", "text": "FAKE all hours"}]}],
                 "behaviour": {
                  "derived": {"points": {"type": "decimal", "value": {"add": [{"if": [{"item": "tired"}, 50, 0]}, {"if": [{"item": "alone"}, 9, 0]}]}}},
                  "calculations": [
                    {"item": "score", "value": {"derived": "points"}},
                    {"item": "level", "value": {"if": [{"ge": [{"item": "score"}, 55]}, "FAKE high", "FAKE low"]}},
                    {"item": "double", "value": {"mul": [{"item": "hours"}, 2]}},
                    {"item": "allHours", "value": {"sum": [{"column": "hours"}]}}],
                  "dependencies": [{"items": ["detail"], "when": {"item": "tired"}, "effect": "show"}],
                  "effects": [{"id": "tellScore", "operation": "fake.tell@1", "on": ["saveExit"], "input": {"score": {"item": "score"}}}]}}
                """);
    }

    private Edit openSaved() throws FormRefusal {
        var stored = new LinkedHashMap<>(values("alone", "false", "score", "50", "level", "FAKE low"));
        stored.put("tired", SEVEN);
        site.existing(plan, stored, Map.of());
        return edit(site.open(FORM, "1").token());
    }

    @Test
    void shouldKeepTheScoreAndAsk_whenAnotherAnswerChanged() throws FormRefusal {
        Edit edit = openSaved().set("alone", "true");

        assertThat(site.refused(edit).issues()).allMatch(Issue::confirmable).extracting(Issue::check).containsExactly("calculation:score", "calculation:level");
        assertThat(site.refused(edit).issues().getFirst().message())
                .startsWith("FAKE score was not calculated, because a stored answer that it needs cannot be read.").doesNotContain("7", "50");
        var saved = site.save(edit.accept("calculation:score", "calculation:level")).record().answers().values();
        assertThat(saved).containsEntry("tired", SEVEN).containsEntry("alone", Answer.YES).containsEntry("score", Answer.of("50")).containsEntry("level", Answer.of("FAKE low"));
    }

    @Test
    void shouldStillMarkTheScore_atEveryLaterOpening() throws FormRefusal {
        site.save(openSaved().set("alone", "true").accept("calculation:score", "calculation:level"));

        OpenedForm again = site.open(FORM, "2");

        assertThat(again.outdated()).containsExactlyInAnyOrder(new Outdated("score", null), new Outdated("level", null));
        // The answer is still there, so the score of the readable ones is no suggestion.
        assertThat(again.waiting()).isEmpty();
        assertThat(again.initial()).isEmpty();
        // The clinician gives the answer again: 50 and 9.
        assertThat(site.save(edit(again.token()).set("tired", "true")).record().answers().values()).containsEntry("score", Answer.of("59")).containsEntry("level", Answer.of("FAKE high"));
        assertThat(site.open(FORM, "3").outdated()).isEmpty();
    }

    @Test
    void shouldNotAsk_whenNothingBehindTheScoreChanged() throws FormRefusal {
        // The condition reads the answer as an empty one, as before: the hidden question keeps what it has.
        assertThat(site.save(openSaved().set("note", "FAKE")).record().answers().values()).containsEntry("score", Answer.of("50")).containsEntry("tired", SEVEN);
        assertThat(site.open(FORM, "2").outdated()).isEmpty();
    }

    @Test
    void shouldTellNobodyAnOldScore_withoutAsking() throws FormRefusal {
        FormRefusal refusal = site.refused(openSaved().set("alone", "true").complete());

        assertThat(refusal.issues()).extracting(Issue::check).containsExactlyInAnyOrder("calculation:score", "calculation:level", "effect:tellScore");
        assertThat(refusal.issues()).extracting(Issue::message).anyMatch(text -> text.contains("(FAKE score) cannot be made, because a stored answer that it needs cannot be read: FAKE tired. Check that answer, or confirm"));
    }

    /** A sum of ticks, as several questionnaires have it. An unreadable tick is not a No: the sum would be too low. */
    @Test
    void shouldKeepTheNumberOfTicks_whenOneOfThemCannotBeRead() throws FormRefusal {
        FormPlan ticks = site.install("""
                {"id": "fake-ticks", "pages": [{"items": [{"id": "one", "type": "boolean", "text": "FAKE one"}, {"id": "two", "type": "boolean", "text": "FAKE two"},
                   {"id": "three", "type": "boolean", "text": "FAKE three"}, {"id": "total", "type": "decimal", "text": "FAKE total"}]}],
                 "behaviour": {"calculations": [{"item": "total", "override": "allowed",
                   "value": {"if": [{"anyAnswered": {"items": ["one", "two", "three"]}}, {"count": {"items": ["one", "two", "three"]}}, null]}}]}}
                """);
        var stored = new LinkedHashMap<>(values("two", "true", "three", "false", "total", "2"));
        stored.put("one", SEVEN);
        site.existing(ticks, stored, Map.of());

        Edit edit = edit(site.open("fake-ticks", "1").token()).set("three", "true");

        assertThat(site.refused(edit).issues()).extracting(Issue::check).containsExactly("calculation:total");
        OpenedForm later = site.open("fake-ticks", Integer.toString(site.save(edit.accept("calculation:total")).record().ref().id()));
        assertThat(later.record().answers().values()).containsEntry("total", Answer.of("2")).containsEntry("one", SEVEN);
        assertThat(later.outdated()).containsExactly(new Outdated("total", null));
        assertThat(site.save(edit(later.token()).set("one", "true")).record().answers().values()).containsEntry("total", Answer.of("3"));
    }

    @Test
    void shouldKeepTheResultsOfItsRowAndOfAllRows_whenOneAnswerOfARowCannotBeRead() throws FormRefusal {
        var unreadable = new LinkedHashMap<>(row("1", "double", "6").values());
        unreadable.put("hours", new Answer(Answer.State.UNREPRESENTED, "FAKE 3"));
        site.existing(plan, values("allHours", "5"), Map.of("days", List.of(new Answers.Row("1", unreadable), row("2", "hours", "2", "double", "4"))));

        Edit edit = edit(site.open(FORM, "1").token()).rows("days", row("1"), row("2", "hours", "4"));

        assertThat(site.refused(edit).issues()).extracting(Issue::item, Issue::check).containsExactly(tuple("allHours", "calculation:allHours"));
        Answers saved = site.save(edit.accept("calculation:allHours")).record().answers();
        assertThat(saved.values()).containsEntry("allHours", Answer.of("5"));
        assertThat(saved.rows().get("days").getFirst().values()).containsEntry("double", Answer.of("6"));
        assertThat(saved.rows().get("days").getLast().values()).containsEntry("double", Answer.of("8"));
    }
}
