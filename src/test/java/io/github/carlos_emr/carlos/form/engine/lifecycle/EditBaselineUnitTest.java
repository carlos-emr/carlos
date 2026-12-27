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
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome.EffectState;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What the clinician has changed since the window was opened. An intermediate save, by hand or by the timer, must not make a
 * later submission believe that nothing was edited.
 */
@Tag("unit")
class EditBaselineUnitTest {
    private static final String FORM = "fake-baseline";
    private final FakeClinic site = new FakeClinic();
    private FormPlan plan;

    @BeforeEach
    void install() {
        var write = new FormOperation.Privilege("_fakeMeasure", "w");
        site.writes("fake.measure@1", Map.of("value", port(ValueType.DECIMAL, true)), write);
        site.writes("fake.task@1", Map.of("text", port(ValueType.TEXT, true)), write);
        site.forms.grants.add("_fakeMeasure:w");
        plan = site.install("""
                {"id": "fake-baseline", "pages": [{"items": [
                   {"id": "pulse", "type": "decimal", "text": "FAKE pulse"}, {"id": "score", "type": "decimal", "text": "FAKE score"},
                   {"id": "note", "type": "text", "text": "FAKE note"}, {"id": "stop", "type": "string", "text": "FAKE stop"},
                   {"id": "tests", "type": "group", "text": "FAKE tests", "items": [{"id": "test", "type": "string", "text": "FAKE test"}, {"id": "comment", "type": "string"}]}]}],
                 "behaviour": {
                   "checks": [
                     {"id": "score-range", "items": ["score"], "valid": {"lt": [{"item": "score"}, 28]}, "scope": "edited", "severity": "error",
                      "on": ["complete"], "message": "FAKE score is out of range"},
                     {"id": "score-high", "items": ["score"], "valid": {"lt": [{"item": "score"}, 20]}, "scope": "edited", "severity": "confirm",
                      "on": ["complete"], "message": "FAKE score is high"},
                     {"id": "no-stop", "items": ["stop"], "valid": {"missing": {"item": "stop"}}, "scope": "edited", "severity": "error", "on": ["save"],
                      "message": "FAKE stop"},
                     {"id": "pulse-high", "items": ["pulse"], "valid": {"lt": [{"item": "pulse"}, 200]}, "scope": "edited", "severity": "confirm", "on": ["save"],
                      "message": "FAKE pulse is high"}],
                   "effects": [
                     {"id": "pulse", "operation": "fake.measure@1", "on": ["saveExit"], "edited": ["pulse"], "when": {"answered": {"item": "pulse"}},
                      "input": {"value": {"item": "pulse"}}},
                     {"id": "tests", "operation": "fake.task@1", "on": ["saveExit"], "edited": ["test"], "when": {"answered": {"item": "test"}},
                      "input": {"text": {"item": "test"}}}],
                   "lifecycle": {"autosave": {"mode": "revision"}}}}
                """);
    }

    private String window() throws FormRefusal {
        return site.open(FORM, "new").token();
    }

    private static EffectState waits(String id, String... items) {
        return new EffectState(id, "FAKE " + items[0], "waiting", Set.of("saveExit"), List.of(items));
    }

    // Entries in the chart

    @Test
    void shouldMakeTheEntry_whenSaveIsFollowedBySaveAndExit() throws FormRefusal {
        SaveOutcome saved = site.save(edit(window()).set("pulse", "72"));
        assertThat(saved.effects()).containsExactly(waits("pulse", "pulse"));
        assertThat(site.chart()).isEmpty();

        SaveOutcome left = site.save(edit(saved.token()).complete());

        assertThat(left.effects()).containsExactly(new EffectState("pulse", "FAKE pulse", "done"));
        assertThat(site.chart()).extracting(entry -> entry.get("value").toString()).containsExactly("72");
    }

    @Test
    void shouldMakeTheEntryOnce_whenTheSameWindowExitsAgain() throws FormRefusal {
        SaveOutcome first = site.save(edit(window()).set("pulse", "72").complete());
        SaveOutcome second = site.save(edit(first.token()).set("note", "FAKE").complete());
        assertThat(second.effects()).isEmpty();
        assertThat(site.chart()).hasSize(1);

        SaveOutcome third = site.save(edit(second.token()).set("pulse", "80"));
        assertThat(third.effects()).containsExactly(waits("pulse", "pulse"));
        site.save(edit(third.token()).complete());
        assertThat(site.chart()).extracting(entry -> entry.get("value").toString()).containsExactly("72", "80");
    }

    @Test
    void shouldKeepTheEntryWaiting_afterSavesByTheTimer() throws FormRefusal {
        SaveOutcome timed = site.save(edit(window()).set("pulse", "72").timed());
        assertThat(timed.effects()).containsExactly(waits("pulse", "pulse"));
        SaveOutcome again = site.save(edit(timed.token()).set("note", "FAKE").timed());
        assertThat(again.effects()).containsExactly(waits("pulse", "pulse"));
        assertThat(site.chart()).isEmpty();

        // Nothing is changed any more, but the save has something to do.
        assertThat(site.save(edit(again.token()).complete()).effects()).containsExactly(new EffectState("pulse", "FAKE pulse", "done"));
        assertThat(site.chart()).hasSize(1);
    }

    @Test
    void shouldMakeNoEntry_whenTheAnswerIsAsAtOpeningAgain() throws FormRefusal {
        site.existing(plan, values("pulse", "72"), Map.of());
        SaveOutcome changed = site.save(edit(site.open(FORM, "1").token()).set("pulse", "80"));
        SaveOutcome back = site.save(edit(changed.token()).set("pulse", "72"));
        assertThat(back.effects()).isEmpty();
        assertThat(site.save(edit(back.token()).complete()).effects()).isEmpty();
        assertThat(site.chart()).isEmpty();
    }

    @Test
    void shouldFollowEachRow_alsoAfterItsKeyIsStored() throws FormRefusal {
        SaveOutcome first = site.save(edit(window()).rows("tests", row("new-1", "test", "FAKE A"), row("new-2", "test", "FAKE B")).complete());
        assertThat(first.rowKeys()).containsEntry("tests", List.of("1", "2"));
        assertThat(site.chart()).hasSize(2);

        SaveOutcome second = site.save(edit(first.token()).rows("tests", row("1"), row("2", "comment", "FAKE"), row("new-1", "test", "FAKE C")));
        assertThat(second.effects()).containsExactly(waits("tests", "test"));
        // The first row goes, so the others move up. Only the new one belongs into the chart.
        SaveOutcome third = site.save(edit(second.token()).rows("tests", row("2"), row("3")).complete());

        assertThat(third.record().answers().rows().get("tests")).hasSize(2);
        assertThat(site.chart()).extracting(entry -> entry.get("text")).containsExactly("FAKE A", "FAKE B", "FAKE C");
    }

    @Test
    void shouldGiveTheSameAnswer_whenTheSaveIsRepeated() throws FormRefusal {
        FakeClinic.Edit edit = edit(window()).set("pulse", "72");
        SaveOutcome first = site.save(edit);
        SaveOutcome again = site.save(edit);
        assertThat(again.replayed()).isTrue();
        assertThat(again.effects()).isEqualTo(first.effects());

        site.save(edit(again.token()).complete());
        assertThat(site.chart()).hasSize(1);
    }

    // Checks

    @Test
    void shouldCheckAnEarlierEdit_whenTheFormIsCompleted() throws FormRefusal {
        SaveOutcome saved = site.save(edit(window()).set("score", "99"));

        FormRefusal refusal = site.refused(edit(saved.token()).complete());

        assertThat(refusal.issues()).extracting(Issue::message).containsExactly("FAKE score is out of range");
        // Correcting it is enough.
        SaveOutcome corrected = site.save(edit(saved.token()).set("score", "12").complete());
        assertThat(corrected.record().complete()).isTrue();
    }

    @Test
    void shouldAskAgain_forEachSubmissionOfTheWindow() throws FormRefusal {
        SaveOutcome saved = site.save(edit(window()).set("score", "22"));
        assertThat(site.refused(edit(saved.token()).complete()).issues()).extracting(Issue::check).containsExactly("score-high");
        assertThat(site.save(edit(saved.token()).complete().accept("score-high")).record().complete()).isTrue();
    }

    @Test
    void shouldLeaveOldAnswersAlone_whenOnlyOthersAreEdited() throws FormRefusal {
        site.existing(plan, values("score", "99"), Map.of());
        SaveOutcome saved = site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE"));
        assertThat(site.save(edit(saved.token()).complete()).record().answers().values()).containsEntry("score", Answer.of("99"));
    }

    @Test
    void shouldNotSaveByTheTimer_whatASaveWouldRefuseOrAsk() throws FormRefusal {
        String token = window();
        assertThat(site.refused(edit(token).set("stop", "FAKE").timed()).issues()).extracting(Issue::message).containsExactly("FAKE stop");
        assertThat(site.refused(edit(token).set("pulse", "250").timed()).issues()).extracting(Issue::check).containsExactly("pulse-high");
        // An answer that the clinician has accepted by hand does not stop the timer later.
        SaveOutcome saved = site.save(edit(token).set("pulse", "250").accept("pulse-high"));
        assertThat(site.save(edit(saved.token()).set("note", "FAKE").timed().accept("pulse-high")).record().answers().values()).containsKey("note");
    }
}
