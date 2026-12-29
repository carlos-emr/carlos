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

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome.Untouched;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What the record holds and the page does not show, such as 0 for a flag that nobody has answered: the page has to know it, and nobody may take it for an entry of the clinician. */
@Tag("unit")
class StoredAnswerUnitTest {
    private static final String FORM = "fake-flags";
    private final FakeClinic site = new FakeClinic();

    @BeforeEach
    void install() {
        site.writes("fake.task@1", Map.of("text", port(ValueType.TEXT, true)));
        site.storedAs.putAll(Map.of("smokes", "false", "done", "false", "agreed", "false"));
        site.install("""
                {"id": "fake-flags", "pages": [
                   {"items": [{"id": "smokes", "type": "boolean"}, {"id": "note", "type": "string"}, {"id": "summary", "type": "string"},
                      {"id": "visits", "type": "group", "items": [{"id": "word", "type": "string"}, {"id": "done", "type": "boolean"}]}]},
                   {"items": [{"id": "agreed", "type": "boolean"}]}],
                 "behaviour": {
                   "prefill": [{"item": "agreed", "value": true, "record": "page"}],
                   "effects": [
                     {"id": "smoking", "operation": "fake.task@1", "on": ["save", "saveExit"], "edited": ["smokes"], "when": {"answered": {"item": "smokes"}},
                      "input": {"text": {"text": {"item": "smokes"}}}},
                     {"id": "visit", "operation": "fake.task@1", "on": ["saveExit"], "edited": ["done"], "when": {"answered": {"item": "done"}},
                      "input": {"text": {"item": "word"}}}]}}
                """);
    }

    @Test
    void shouldTellThePage_whatTheRecordHoldsInstead() throws FormRefusal {
        Edit edit = edit(site.open(FORM, "new").token()).page("page-1").set("note", "FAKE").rows("visits", row("new-1", "word", "FAKE one", "done", "true"), row("new-2", "word", "FAKE two"));

        SaveOutcome saved = site.save(edit);

        var expected = new Answers(values("smokes", "false"), Map.of("visits", List.of(row("2", "done", "false"))));
        assertThat(saved.stored()).isEqualTo(expected);
        // Nobody has said No. The page must not take these for changes since the opening, as the server does not.
        assertThat(saved.untouched()).containsExactly(new Untouched("smokes", null), new Untouched("done", "2"));
        assertThat(saved.assigned()).isEmpty();
        // The suggestion of the other page is not saved yet, and the window still shows it.
        assertThat(saved.waiting()).containsOnlyKeys("agreed");
        SaveOutcome again = site.save(edit);
        assertThat(again.replayed()).isTrue();
        assertThat(again.stored()).isEqualTo(expected);
        assertThat(again.untouched()).isEqualTo(saved.untouched());

        // From now on the page sends and shows the same as the record.
        SaveOutcome second = site.save(edit(again.token()).page("page-1").set("note", "FAKE more"));
        assertThat(second.stored()).isEqualTo(Answers.EMPTY);
        assertThat(second.waiting()).containsOnlyKeys("agreed");
    }

    @Test
    void shouldWriteNothingIntoTheChart_forANoThatNobodyEntered() throws FormRefusal {
        SaveOutcome first = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE").rows("visits", row("new-1", "word", "FAKE one")));
        SaveOutcome second = site.save(edit(first.token()).set("note", "FAKE more"));
        assertThat(first.effects()).isEmpty();
        assertThat(second.effects()).isEmpty();
        assertThat(site.chart()).isEmpty();

        SaveOutcome yes = site.save(edit(second.token()).set("smokes", "true"));
        assertThat(site.chart()).containsExactly(Map.of("text", "true"));
        // Emptied, and nothing is said about it in the chart.
        SaveOutcome emptied = site.save(edit(yes.token()).set("smokes", null));
        assertThat(emptied.stored().values()).isEqualTo(values("smokes", "false"));
        // The chart says the same already.
        site.save(edit(emptied.token()).set("smokes", "true").complete());
        assertThat(site.chart()).hasSize(1);
    }

    /** What was entered in an earlier save of the window is a change, whatever the column makes of it afterwards. */
    @Test
    void shouldNotCallAnAnswerUntouched_thatWasEmptied() throws FormRefusal {
        SaveOutcome yes = site.save(edit(site.open(FORM, "new").token()).set("smokes", "true").rows("visits", row("new-1", "word", "FAKE one", "done", "true")));
        SaveOutcome again = site.save(edit(site.open(FORM, Integer.toString(yes.record().ref().id())).token()).set("smokes", null)
                .rows("visits", new Answers.Row("1", Collections.singletonMap("done", Answer.NULL)), row("new-1", "word", "FAKE two")));

        assertThat(again.stored()).isEqualTo(new Answers(values("smokes", "false"), Map.of("visits", List.of(row("1", "done", "false"), row("2", "done", "false")))));
        assertThat(again.untouched()).containsExactly(new Untouched("done", "2"));
    }

    /** No answer may be stored that the clinician cannot see: the page can lack what the server calculates with. */
    @Test
    void shouldTellThePage_whatOnlyTheServerHasCalculated() throws FormRefusal {
        site.storedAs.clear();
        site.install("""
                {"id": "fake-results", "pages": [{"items": [{"id": "kilo", "type": "decimal", "text": "FAKE kilo"}, {"id": "by", "type": "string", "text": "FAKE by"},
                     {"id": "total", "type": "decimal", "text": "FAKE total"},
                     {"id": "drugs", "type": "group", "text": "FAKE drugs", "items": [{"id": "drug", "type": "string", "text": "FAKE drug"}, {"id": "dose", "type": "decimal", "text": "FAKE dose"},
                        {"id": "fixed", "type": "decimal", "text": "FAKE fixed"}, {"id": "who", "type": "string", "text": "FAKE who"}]}]}],
                 "behaviour": {
                   "calculations": [{"item": "dose", "value": {"mul": [{"item": "kilo"}, 2]}}, {"item": "fixed", "value": {"add": [1, 1]}}, {"item": "total", "value": {"mul": [{"item": "kilo"}, 3]}}],
                   "copies": [{"from": "by", "to": "who"}]}}
                """);

        // Nothing in the new row is of its own: an answer above the table, a constant and a copy.
        SaveOutcome first = site.save(edit(site.open("fake-results", "new").token()).set("kilo", "70").set("by", "FAKE w").rows("drugs", row("new-1", "drug", "FAKE one")));
        assertThat(first.untouched()).as("results are changes since the opening").isEmpty();
        assertThat(first.stored()).isEqualTo(new Answers(values("total", "210"), Map.of("drugs", List.of(row("1", "dose", "140", "fixed", "2", "who", "FAKE w")))));

        SaveOutcome second = site.save(edit(first.token()).set("kilo", "80").set("total", "240"));
        assertThat(second.stored()).isEqualTo(new Answers(Map.of(), Map.of("drugs", List.of(row("1", "dose", "160")))));
        assertThat(second.untouched()).isEmpty();

        // What the page has sent, it shows already.
        SaveOutcome third = site.save(edit(second.token()).set("kilo", "90").set("total", "270").rows("drugs", row("1", "dose", "180")));
        assertThat(third.stored()).isEqualTo(Answers.EMPTY);
    }
}
