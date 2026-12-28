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
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.Remark;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.State;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A reading that the clinic removed is not filed again by a form that still shows it, and the clinician is told. */
@Tag("unit")
class WriteRemarkUnitTest {
    private static final String FORM = "fake-readings";
    private static final String TOLD = "FAKE pulse from 2026-03-10 had already been removed from the measurements, so it was not filed again. To record it again, enter it in the measurements.";
    private final FakeClinic site = new FakeClinic();
    private FakeOperation file;
    private FormPlan plan;

    @BeforeEach
    void install() {
        file = site.writes("fake.file@1", Map.of("value", port(ValueType.DECIMAL, true), "date", port(ValueType.DATE, false), "comment", port(ValueType.TEXT, false)));
        plan = site.install("""
                {"id": "fake-readings", "messages": {"heading": "FAKE readings"}, "french": {"heading": "FAKE mesures"}, "pages": [{"items": [{"id": "pulse", "type": "decimal", "text": "FAKE pulse"}, {"id": "taken", "type": "date", "text": "FAKE taken"},
                    {"id": "comment", "type": "string", "text": "FAKE comment"}, {"id": "note", "type": "text", "text": "FAKE note"},
                    {"id": "more", "type": "group", "text": "FAKE more", "items": [{"id": "reading", "type": "decimal", "text": "FAKE reading"}]}]}],
                 "behaviour": {
                   "operations": {"fileNow": {"operation": "fake.file@1", "load": "demand", "input": {"value": {"item": "pulse"}}}},
                   "effects": [
                     {"id": "pulse", "operation": "fake.file@1", "on": ["saveExit"], "when": {"answered": {"item": "pulse"}},
                      "input": {"value": {"item": "pulse"}, "date": {"item": "taken"}, "comment": {"item": "comment"}}},
                     {"id": "rows", "operation": "fake.file@1", "on": ["saveExit"], "edited": ["reading"], "input": {"value": {"item": "reading"}}}]}}
                """);
    }

    private List<Boolean> entered() {
        return file.calls.stream().map(OperationContext::isEntered).toList();
    }

    private String recorded() throws FormRefusal {
        site.existing(plan, values("pulse", "72", "taken", "2026-01-02"), Map.of());
        return site.open(FORM, "1").token();
    }

    /** As the operation for measurements does it. */
    private void removed() {
        file.behaviour = (context, _) -> OperationResult.ok(List.of(),
                context.isEntered() ? List.of() : List.of(Remark.of("measurementRemoved", "FAKE pulse", "2026-03-10")));
    }

    // Whether the clinician entered it

    @Test
    void shouldNotCallItEntered_whenTheFormRepeatsWhatItsRecordSays() throws FormRefusal {
        SaveOutcome saved = site.save(edit(recorded()).set("note", "FAKE").complete());
        assertThat(entered()).containsExactly(false);
        assertThat(saved.record().answers().values()).containsKey("pulse");
    }

    @Test
    void shouldCallItEntered_whenAnyPartOfItIsEdited() throws FormRefusal {
        String token = recorded();
        for (var part : Map.of("pulse", "80", "taken", "2026-01-03", "comment", "FAKE").entrySet()) {
            file.calls.clear();
            SaveOutcome saved = site.save(edit(token).set(part.getKey(), part.getValue()).complete());
            assertThat(entered()).as(part.getKey()).containsExactly(true);
            token = site.open(FORM, Integer.toString(saved.record().ref().id())).token();
        }
    }

    @Test
    void shouldRememberTheEdit_untilItIsWritten() throws FormRefusal {
        SaveOutcome first = site.save(edit(recorded()).set("pulse", "80"));
        assertThat(file.calls).isEmpty();
        SaveOutcome second = site.save(edit(first.token()).complete());
        assertThat(entered()).containsExactly(true);
        site.save(edit(site.open(FORM, Integer.toString(second.record().ref().id())).token()).complete());
        assertThat(entered()).containsExactly(true, false);
    }

    @Test
    void shouldTellForEachRow_whetherItWasEntered() throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).rows("more", row("new-1", "reading", "1"), row("new-2", "reading", "2")).complete());
        assertThat(entered()).containsExactly(true, true);
    }

    @Test
    void shouldCallItEntered_whenTheClinicianPressesAButton() throws FormRefusal {
        site.lifecycle.invoke(site.user, site.session, recorded(), "fileNow", Map.of(), UUID.randomUUID().toString());
        assertThat(entered()).containsExactly(true);
    }

    // What the clinician is told

    @Test
    void shouldTell_whenAnEntryWasLeftOut() throws FormRefusal {
        removed();
        var edit = edit(recorded()).set("note", "FAKE").complete();

        SaveOutcome saved = site.save(edit);
        assertThat(saved.notices()).containsExactly(new Notice("warning", TOLD));

        SaveOutcome again = site.save(edit);
        assertThat(again.replayed()).isTrue();
        assertThat(again.notices()).isEqualTo(saved.notices());
        assertThat(file.calls).hasSize(1);
        // The next opening asks nothing about it.
        assertThat(site.open(FORM, Integer.toString(saved.record().ref().id())).notices()).isEmpty();
    }

    /** The form has French words, so CARLOS speaks French in it as well. */
    @Test
    void shouldTell_inTheLanguageOfTheUser() throws FormRefusal {
        removed();
        site.user.setLocale(Locale.CANADA_FRENCH);
        assertThat(site.save(edit(recorded()).set("note", "FAKE").complete()).notices()).singleElement()
                .satisfies(notice -> assertThat(notice.text()).isEqualTo(new MessageComposer().engine("fr", "operation.measurementRemoved", "FAKE pulse", "2026-03-10")).isNotEqualTo(TOLD));
    }

    @Test
    void shouldTellAgain_whenACommandIsRepeated() throws FormRefusal {
        file.behaviour = (_, _) -> OperationResult.ok(List.of(Map.of("id", "7")), List.of(Remark.of("measurementRemoved", "FAKE pulse", "2026-03-10")));
        String token = recorded();
        String receipt = UUID.randomUUID().toString();

        OperationResult first = site.lifecycle.invoke(site.user, site.session, token, "fileNow", Map.of(), receipt).result();
        OperationResult again = site.lifecycle.invoke(site.user, site.session, token, "fileNow", Map.of(), receipt).result();

        assertThat(first.message()).isEqualTo(TOLD);
        assertThat(again.message()).isEqualTo(TOLD);
        assertThat(again.rows()).isEqualTo(first.rows());
        assertThat(file.calls).hasSize(1);
    }

    /** Whatever an operation answers, nothing may look written when it is not. */
    @Test
    void shouldSaveNothing_whenAWriteDoesNotReportSuccess() throws FormRefusal {
        file.behaviour = (_, _) -> new OperationResult(State.FAILED, List.of(), "FAKE words of the operation");
        FormRefusal refusal = site.refused(edit(recorded()).set("note", "FAKE").complete());
        assertThat(refusal.code()).isEqualTo(Code.CHECK);
        assertThat(refusal.getMessage()).isEqualTo("This information could not be read just now. Please try again.");
        assertThat(site.open(FORM, "latest").record().ref().id()).isEqualTo(1);
    }
}
