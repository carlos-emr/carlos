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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.port;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.row;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Entries in the chart that nobody takes back when the answers behind them are corrected or removed. The clinician has to know that once. */
@Tag("unit")
class EarlierEntryUnitTest {
    private static final String FORM = "fake-visit";
    private final FakeClinic site = new FakeClinic();

    @BeforeEach
    void install() {
        FakeOperation file = site.writes("fake.file@1", Map.of("value", port(ValueType.TEXT, true)), new FormOperation.Privilege("_fakeFile", "w"));
        file.earlier = (before, now) -> before.equals(now) || !site.chart().contains(before) ? null
                : OperationResult.Remark.of("measurementStays", "FAKE weight", before.get("value"), "2026-03-10");
        site.reads("fake.last@1", (_, _) -> one("value", "70"), Map.of()).gives(Map.of("value", ValueType.TEXT));
        site.forms.grants.add("_fakeFile:w");
        site.install("""
                {"id": "fake-visit", "pages": [{"id": "only", "items": [{"id": "weight", "type": "string", "text": "FAKE weight"}, {"id": "note", "type": "string", "text": "FAKE note"},
                    {"id": "wounds", "type": "group", "text": "FAKE wounds", "items": [{"id": "length", "type": "string", "text": "FAKE length"}]}]}],
                 "behaviour": {
                   "operations": {"last": {"operation": "fake.last@1", "load": "open"}},
                   "prefill": [{"item": "weight", "value": {"result": "last", "field": "value"}, "record": "page"}],
                   "effects": [
                     {"id": "weight", "operation": "fake.file@1", "on": ["save"], "edited": ["weight"], "when": {"answered": {"item": "weight"}}, "input": {"value": {"item": "weight"}}},
                     {"id": "length", "operation": "fake.file@1", "on": ["save"], "edited": ["length"], "when": {"answered": {"item": "length"}}, "input": {"value": {"item": "length"}}}],
                   "lifecycle": {"autosave": {"mode": "revision"}}}}
                """);
    }

    private static String stays(String value) {
        return "The earlier entry FAKE weight " + value + " from 2026-03-10 is still in the chart. To correct or remove it, use the measurements.";
    }

    private static List<String> told(SaveOutcome saved) {
        return saved.notices().stream().map(OpenedForm.Notice::text).toList();
    }

    private Edit again(SaveOutcome saved) throws FormRefusal {
        return edit(site.open(FORM, Integer.toString(saved.record().ref().id())).token());
    }

    @Test
    void shouldTellOnce_whenAFiledValueIsCorrected() throws FormRefusal {
        SaveOutcome first = site.save(edit(site.open(FORM, "new").token()).set("weight", "84.3"));
        assertThat(told(first)).isEmpty();

        Edit correction = again(first).set("weight", "83.4");
        SaveOutcome corrected = site.save(correction);
        assertThat(told(corrected)).containsExactly(stays("84.3"));
        assertThat(site.chart()).containsExactly(Map.of("value", "84.3"), Map.of("value", "83.4"));
        // The same request says the same, and nothing is filed again.
        assertThat(told(site.save(correction))).containsExactly(stays("84.3"));
        assertThat(told(site.save(edit(corrected.token()).set("note", "FAKE")))).isEmpty();
    }

    @Test
    void shouldTellOnce_whenAFiledValueIsRemoved() throws FormRefusal {
        SaveOutcome first = site.save(edit(site.open(FORM, "new").token()).set("weight", "84.3"));

        SaveOutcome removed = site.save(edit(first.token()).set("weight", null));
        assertThat(told(removed)).containsExactly(stays("84.3"));
        SaveOutcome note = site.save(edit(removed.token()).set("note", "FAKE"));
        assertThat(told(note)).isEmpty();
        assertThat(site.chart()).hasSize(1);
        // This is a new entry, and the first one was mentioned already.
        assertThat(told(site.save(edit(note.token()).set("weight", "80")))).isEmpty();
        assertThat(site.chart()).hasSize(2);
    }

    @Test
    void shouldTellOfTheRow_whoseValueWasCorrectedOrRemoved() throws FormRefusal {
        SaveOutcome first = site.save(edit(site.open(FORM, "new").token()).rows("wounds", row("new-1", "length", "2"), row("new-2", "length", "3"), row("new-3", "length", "4")));
        List<String> keys = first.rowKeys().get("wounds");

        SaveOutcome second = site.save(again(first).rows("wounds", row(keys.get(0), "length", "2.5"), row(keys.get(2))));

        assertThat(told(second)).containsExactly(stays("2"), stays("3"));
        assertThat(told(site.save(edit(second.token()).set("note", "FAKE")))).isEmpty();
    }

    /** The chart has the value, but this record has not filed it. */
    @Test
    void shouldSayNothing_whenOnlyASuggestionIsReplaced() throws FormRefusal {
        site.chart().add(Map.of("value", "70"));
        OpenedForm opened = site.open(FORM, "new");
        assertThat(opened.initial()).containsKey("weight");
        assertThat(told(site.save(edit(opened.token()).set("weight", "71")))).isEmpty();
    }

    @Test
    void shouldSayNothing_whenTheEntryIsNotInTheChart() throws FormRefusal {
        SaveOutcome first = site.save(edit(site.open(FORM, "new").token()).set("weight", "84.3"));
        site.chart().clear();
        assertThat(told(site.save(edit(first.token()).set("weight", "83.4")))).isEmpty();
    }

    /** The timer makes no entry and tells nothing. The save of the clinician does both. */
    @Test
    void shouldTellAtTheSaveOfTheClinician_afterTheTimerHasSavedTheCorrection() throws FormRefusal {
        SaveOutcome first = site.save(edit(site.open(FORM, "new").token()).set("weight", "84.3"));
        SaveOutcome timed = site.save(again(first).set("weight", "83.4").timed());
        assertThat(told(timed)).isEmpty();
        assertThat(told(site.save(edit(timed.token()).set("note", "FAKE")))).containsExactly(stays("84.3"));
    }

    @Test
    void shouldSayNothing_withoutTheRightToTheOperation() throws FormRefusal {
        SaveOutcome first = site.save(edit(site.open(FORM, "new").token()).set("weight", "84.3"));
        site.forms.grants.remove("_fakeFile:w");
        assertThat(told(site.save(edit(first.token()).set("weight", null)))).isEmpty();
    }
}
