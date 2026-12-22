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

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A table that holds 0 for a flag that nobody has answered: the page has to know it, and nobody may take it for an entry of the clinician. */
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
        assertThat(saved.assigned()).isEmpty();
        // The suggestion of the other page is not saved yet, and the window still shows it.
        assertThat(saved.waiting()).containsOnlyKeys("agreed");
        SaveOutcome again = site.save(edit);
        assertThat(again.replayed()).isTrue();
        assertThat(again.stored()).isEqualTo(expected);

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
}
