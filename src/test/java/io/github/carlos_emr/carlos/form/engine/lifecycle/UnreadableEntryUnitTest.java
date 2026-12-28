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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.port;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.row;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome.EffectState;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** An entry in the chart that is made of a stored answer which nobody can read. Without a word it would look complete. */
@Tag("unit")
class UnreadableEntryUnitTest {
    private static final String FORM = "fake-entry";
    private static final Answer DAMAGED = new Answer(Answer.State.UNREPRESENTED, "FAKE about 80");
    private static final String NEW_NOTE = "FAKE new";
    private final FakeClinic site = new FakeClinic();

    @BeforeEach
    void install() {
        var operation = site.writes("fake.entry@1", Map.of("value", port(ValueType.TEXT, true), "comment", port(ValueType.TEXT, false)));
        operation.behaviour = (_, input) -> {
            var entry = new HashMap<String, Object>(input);
            entry.values().removeIf(Objects::isNull);
            site.chart().add(entry);
            return OperationResult.ok(List.of());
        };
    }

    /** A saved record in which the note was edited, which makes the entry due. */
    private Edit edited(String effect, Answer size) throws FormRefusal {
        FormPlan plan = site.install("""
                {"id": "fake-entry", "pages": [{"items": [{"id": "size", "type": "decimal", "text": "FAKE size"}, {"id": "note", "type": "string", "text": "FAKE note"}]}],
                 "behaviour": {"operations": {"now": {"operation": "fake.entry@1", "load": "demand", "input": {"value": {"text": {"item": "size"}}}}},
                   "effects": [{"id": "entry", "operation": "fake.entry@1", "on": ["save"], "edited": ["note"], %s}]}}
                """.formatted(effect));
        var answers = new HashMap<>(values("note", "FAKE old"));
        answers.put("size", size);
        return edit(site.open(FORM, Integer.toString(site.existing(plan, answers, Map.of()).id())).token()).set("note", NEW_NOTE);
    }

    /** The entry needs it, a text would lack one of its parts, or nobody can say whether there should be an entry at all. */
    @ParameterizedTest
    @ValueSource(strings = {
            "'input': {'value': {'text': {'item': 'size'}}}",
            "'input': {'value': {'item': 'note'}, 'comment': {'concat': [{'item': 'note'}, ' ', {'text': {'item': 'size'}}]}}",
            "'when': {'gt': [{'item': 'size'}, 100]}, 'input': {'value': {'item': 'note'}}"})
    void shouldAsk_whenTheEntryNeedsAnAnswerThatNobodyCanRead(String effect) throws FormRefusal {
        Edit edit = edited(effect.replace('\'', '"'), DAMAGED);

        FormRefusal refusal = site.refused(edit);

        assertThat(refusal.code()).isEqualTo(Code.CHECK);
        assertThat(refusal.issues()).extracting(Issue::item, Issue::check, Issue::confirmable).containsExactly(tuple("size", "effect:entry", true));
        assertThat(refusal.issues().getFirst().message()).contains("because a stored answer that it needs cannot be read: FAKE size.").doesNotContain("about 80");
        SaveOutcome saved = site.save(edit.accept("effect:entry"));
        assertThat(saved.record().answers().values()).containsEntry("size", DAMAGED).containsEntry("note", Answer.of(NEW_NOTE));
        assertThat(saved.effects()).extracting(EffectState::state).containsExactly("skipped");
        assertThat(site.chart()).isEmpty();
    }

    @Test
    void shouldSayWhichDetailIsMissing_whenTheOperationCanDoWithoutIt() throws FormRefusal {
        Edit edit = edited("\"input\": {\"value\": {\"item\": \"note\"}, \"comment\": {\"text\": {\"item\": \"size\"}}}", DAMAGED);

        SaveOutcome saved = site.save(edit);

        assertThat(site.chart()).containsExactly(Map.of("value", NEW_NOTE));
        assertThat(saved.notices()).extracting(Notice::text)
                .containsExactly("An entry in the chart was made without this detail, because its stored answer cannot be read: FAKE size.");
        assertThat(site.save(edit).notices()).as("the same request again").isEqualTo(saved.notices());
    }

    @Test
    void shouldMakeTheEntry_whenTheAnswerIsReadableOrEmpty() throws FormRefusal {
        String effect = "\"input\": {\"value\": {\"item\": \"note\"}, \"comment\": {\"text\": {\"item\": \"size\"}}}";
        assertThat(site.save(edited(effect, Answer.of("80"))).notices()).isEmpty();
        assertThat(site.save(edited(effect, Answer.NULL)).notices()).isEmpty();
        assertThat(site.chart()).containsExactly(Map.of("value", NEW_NOTE, "comment", "80"), Map.of("value", NEW_NOTE));
    }

    /** One row is damaged. The entries of the others are made. */
    @Test
    void shouldAskForTheDamagedRowOnly_whenEachRowHasItsEntry() throws FormRefusal {
        FormPlan plan = site.install("""
                {"id": "fake-entry", "pages": [{"items": [{"id": "tests", "type": "group", "text": "FAKE tests", "items": [{"id": "size", "type": "decimal", "text": "FAKE size"},
                   {"id": "note", "type": "string", "text": "FAKE note"}]}]}],
                 "behaviour": {"effects": [{"id": "entry", "operation": "fake.entry@1", "on": ["save"], "edited": ["note"], "input": {"value": {"text": {"item": "size"}}}}]}}
                """);
        site.existing(plan, values(), Map.of("tests", List.of(row("1", "size", "7"), new Answers.Row("2", Map.of("size", DAMAGED)))));
        String token = site.open(FORM, "1").token();

        assertThat(site.save(edit(token).rows("tests", row("1", "note", "FAKE"), row("2"))).effects()).extracting(EffectState::state).containsExactly("done");
        assertThat(site.chart()).containsExactly(Map.of("value", "7"));
        Edit second = edit(site.open(FORM, "2").token()).rows("tests", row("1"), row("2", "note", "FAKE"));
        assertThat(site.refused(second).issues()).extracting(Issue::check).containsExactly("effect:entry");
    }

    /** A command has nothing to confirm, so it does not write at all. */
    @Test
    void shouldRefuseTheCommand_whenItsEntryNeedsAnAnswerThatNobodyCanRead() throws FormRefusal {
        String token = edited("\"input\": {\"value\": {\"item\": \"note\"}}", DAMAGED).request().token();

        FormRefusal refusal = catchThrowableOfType(FormRefusal.class,
                () -> site.lifecycle.invoke(site.user, site.session, token, "now", Map.of(), "7b0f8f3e-2f0e-4c61-9f3a-0d3c1f0a9b11"));

        assertThat(refusal.code()).isEqualTo(Code.CHECK);
        assertThat(refusal.getMessage()).isEqualTo("An entry in the chart cannot be made, because a stored answer that it needs cannot be read (FAKE size). Nothing was saved now.");
        assertThat(site.chart()).isEmpty();
    }
}
