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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome.EffectState;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.DeliveryStore;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Entries that a form makes in other parts of the chart, timed saves, and printing. */
@Tag("unit")
class ChartWritesUnitTest {
    private static final String FORM = "fake-writes";
    private static final FormOperation.Privilege WRITE = new FormOperation.Privilege("_fakeMeasure", "w");
    private final FakeClinic site = new FakeClinic();
    private FakeOperation measure;
    private FakeOperation task;

    @BeforeEach
    void install() {
        measure = site.writes("fake.measure@1", Map.of("type", new FormOperation.Port(ValueType.TEXT, true, true), "value", port(ValueType.DECIMAL, true)), WRITE);
        task = site.writes("fake.task@1", Map.of("text", port(ValueType.TEXT, true)));
        site.writes("encounter.append@1", Map.of("text", port(ValueType.TEXT, true)));
        site.forms.grants.add("_fakeMeasure:w");
        site.install("""
                {"id": "fake-writes", "pages": [{"items": [
                   {"id": "pulse", "type": "decimal", "text": "FAKE pulse"}, {"id": "remind", "type": "string", "text": "FAKE reminder"},
                   {"id": "note", "type": "text", "text": "FAKE note", "required": true},
                   {"id": "tests", "type": "group", "text": "FAKE tests", "items": [{"id": "test", "type": "string", "text": "FAKE test"}, {"id": "order", "type": "boolean"}]}]}],
                 "behaviour": {
                   "checks": [{"id": "pulse-range", "items": ["pulse"], "valid": {"or": [{"missing": {"item": "pulse"}}, {"lt": [{"item": "pulse"}, 300]}]},
                      "on": ["print"], "message": "FAKE pulse cannot be printed"}],
                   "operations": {"measureNow": {"operation": "fake.measure@1", "load": "demand", "input": {"type": "FAKE", "value": {"item": "pulse"}}}},
                   "effects": [
                     {"id": "pulse", "operation": "fake.measure@1", "on": ["save", "saveExit"], "edited": ["pulse"], "when": {"answered": {"item": "pulse"}},
                      "input": {"type": "FAKE", "value": {"item": "pulse"}}},
                     {"id": "reminder", "operation": "fake.task@1", "on": ["saveExit"], "when": {"answered": {"item": "remind"}}, "input": {"text": {"item": "remind"}}},
                     {"id": "tests", "operation": "fake.task@1", "on": ["saveExit"], "edited": ["test", "order"], "when": {"item": "order"}, "input": {"text": {"item": "test"}}}],
                   "lifecycle": {"autosave": {"mode": "revision"}, "encounterText": {"text": "summary", "with": {"pulse": {"item": "pulse"}}}}},
                 "messages": {"summary": "FAKE pulse {pulse}"},
                 "reports": {"reports": {"current": {"shows": "current", "selections": {"first": {"label": "FAKE first", "sheets": ["all"]}}}, "stored": {"shows": "saved"}}}}
                """);
    }

    private Edit start() throws FormRefusal {
        return edit(site.open(FORM, "new").token()).set("note", "FAKE");
    }

    @Test
    void shouldWriteInTheOrderOfThePackage_withTheSavedRecord() throws FormRefusal {
        Edit edit = start().set("pulse", "72").set("remind", "FAKE call").rows("tests", row("new-1", "test", "FAKE A", "order", "true"),
                row("new-2", "test", "FAKE B"), row("new-3", "test", "FAKE C", "order", "true")).complete();

        SaveOutcome saved = site.save(edit);

        assertThat(site.chart()).containsExactly(Map.of("type", "FAKE", "value", new BigDecimal("72")), Map.of("text", "FAKE call"), Map.of("text", "FAKE A"),
                Map.of("text", "FAKE C"));
        assertThat(saved.effects()).containsExactly(new EffectState("pulse", "FAKE pulse", "done"), new EffectState("reminder", "FAKE reminder", "done"), new EffectState("tests", "FAKE test", "done"));
        assertThat(measure.calls).allSatisfy(call -> {
            assertThat(call.record()).isEqualTo(saved.record().ref());
            assertThat(call.receipt()).isEqualTo(edit.receipt);
        });
        // A repeated request writes nothing again.
        site.save(edit);
        assertThat(site.chart()).hasSize(4);
    }

    @Test
    void shouldWriteAgain_onlyWhenItsAnswerIsEdited() throws FormRefusal {
        SaveOutcome first = site.save(start().set("pulse", "72"));
        SaveOutcome second = site.save(edit(first.token()).set("note", "FAKE more"));
        assertThat(site.chart()).hasSize(1);
        assertThat(second.effects()).isEmpty();

        site.save(edit(second.token()).set("pulse", "80"));
        assertThat(site.chart()).hasSize(2);
    }

    @Test
    void shouldSaveNothing_whenOneEntryIsRefused() throws FormRefusal {
        task.behaviour = (_, _) -> {
            throw new OperationFailure("entry.exists");
        };
        FormRefusal refusal = site.refused(start().set("pulse", "72").set("remind", "FAKE call").complete());
        assertThat(refusal.code()).isEqualTo(Code.CHECK);
        assertThat(refusal.getMessage()).isEqualTo("This entry in the chart was added after this form was opened. Reload the form.");
        // The answers that the entry is made of are named, because only they can be corrected.
        assertThat(refusal.issues()).containsExactly(new Issue("remind", null, "effect:reminder",
                "This answer belongs to an entry in the chart that cannot be made. This entry in the chart was added after this form was opened. Reload the form.", false));

        Edit rows = start().rows("tests", row("new-1", "test", "FAKE A"), row("new-2", "test", "FAKE B", "order", "true")).complete();
        assertThat(site.refused(rows).issues()).extracting(Issue::item, Issue::row).containsExactly(tuple("test", "new-2"));
        rows = start().rows("tests", row("new-1", "test", null, "order", "true")).complete();
        assertThat(site.refused(rows).getMessage()).isEqualTo("An entry in the chart that belongs to this step is not complete (FAKE test). Nothing was saved now.");
    }

    /** The answers are his to save. Only the entry is not, and he has to know that nobody makes it. */
    @Test
    void shouldLeaveOutTheEntry_whenTheUserHasNoRightToIt() throws FormRefusal {
        site.forms.grants.remove("_fakeMeasure:w");
        Edit edit = start().set("pulse", "72").set("remind", "FAKE call").complete();

        FormRefusal refusal = site.refused(edit);

        assertThat(refusal.code()).isEqualTo(Code.CHECK);
        assertThat(refusal.issues()).containsExactly(new Issue("pulse", null, "effect:pulse", "You are not allowed to make an entry in the chart that belongs to this step"
                + " (FAKE pulse). Only this entry is left out: confirm to save the form without it.", true));
        assertThat(site.save(start().set("remind", "FAKE other")).record().answers().values()).containsKey("remind");

        // The other record was saved while this window was open, which is asked too.
        SaveOutcome saved = site.save(edit.accept("effect:pulse").accept("newer:1"));
        var expected = List.of(new EffectState("pulse", "FAKE pulse", "skipped"), new EffectState("reminder", "FAKE reminder", "done"));
        assertThat(saved.record().answers().values()).containsEntry("pulse", Answer.of("72"));
        assertThat(saved.effects()).isEqualTo(expected);
        assertThat(measure.calls).isEmpty();
        // A repeated request says what was done then, whatever the user is allowed to do now.
        site.forms.grants.add("_fakeMeasure:w");
        assertThat(site.save(edit).effects()).isEqualTo(expected);
        assertThat(measure.calls).isEmpty();
    }

    @Test
    void shouldCallAnEntry_whatThePackageCallsIt() throws FormRefusal {
        site.install("""
                {"id": "fake-writes", "pages": [{"items": [{"id": "pulse", "type": "decimal", "text": "FAKE pulse"}, {"id": "note", "type": "text", "text": "FAKE note"}]}],
                 "behaviour": {"effects": [{"id": "pulse", "label": {"text": "entry", "with": {"note": {"item": "note"}}}, "operation": "fake.measure@1", "on": ["save"],
                      "input": {"type": "FAKE", "value": {"item": "pulse"}}}]},
                 "messages": {"entry": "FAKE heart rate {note}"}}
                """);
        assertThat(site.save(start().set("pulse", "72")).effects()).containsExactly(new EffectState("pulse", "FAKE heart rate FAKE", "done"));
    }

    @Test
    void shouldTellThatWorkIsWaiting_whenItIsOnlyQueued() throws FormRefusal {
        // The host's operation for another system writes its own entry under the receipt of the save.
        var deliveries = site.deliveries();
        task.behaviour = (context, _) -> {
            site.deliveries().add(new DeliveryStore.Delivery(UUID.fromString(context.receipt()), "reminder", "fake.task@1", FakeClinic.PATIENT, 11, "101",
                    context.record(), DeliveryStore.State.PENDING, "0", "{}", null));
            return OperationResult.ok(List.of());
        };

        assertThat(site.save(start().set("remind", "FAKE call").complete()).effects()).contains(new EffectState("reminder", "FAKE reminder", "pending"));
        assertThat(deliveries).hasSize(1);
    }

    // Timed saves

    @Test
    void shouldSaveByTime_withoutRequirementsOrChartEntries() throws FormRefusal {
        SaveOutcome timed = site.save(edit(site.open(FORM, "new").token()).set("pulse", "72").timed());

        assertThat(timed.record().answers().values()).containsEntry("pulse", Answer.of("72"));
        // It says that the value is not in the chart yet, and which saves write it.
        assertThat(timed.effects()).containsExactly(new EffectState("pulse", "FAKE pulse", "waiting", Set.of("save", "saveExit"), List.of("pulse")));
        assertThat(site.chart()).isEmpty();
        assertThat(site.refused(edit(timed.token()).timed()).getMessage()).isEqualTo("There is nothing new to save.");
        assertThat(site.refused(edit(timed.token()).set("pulse", "x").timed()).issues()).extracting(Issue::item).containsExactly("pulse");
        assertThat(site.refused(edit(timed.token()).set("note", "FAKE").complete().timed()).code()).isEqualTo(Code.INVALID);
    }

    // Entries without a save

    @Test
    void shouldWriteOnce_whenAConfirmedEntryIsRepeated() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        String receipt = UUID.randomUUID().toString();

        OperationResult first = site.lifecycle.invoke(site.user, site.session, token, "measureNow", Map.of("value", new BigDecimal("66")), receipt).result();
        OperationResult again = site.lifecycle.invoke(site.user, site.session, token, "measureNow", Map.of("value", new BigDecimal("66.0")), receipt).result();

        assertThat(site.chart()).containsExactly(Map.of("type", "FAKE", "value", new BigDecimal("66")));
        assertThat(again).isEqualTo(first);
        assertThatThrownBy(() -> site.lifecycle.invoke(site.user, site.session, token, "measureNow", Map.of("value", new BigDecimal("67")), receipt))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.CONFLICT));
    }

    @Test
    void shouldRefuseAnEntry_withoutReceiptRightOrDeclaration() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        String receipt = UUID.randomUUID().toString();

        assertThatThrownBy(() -> site.lifecycle.invoke(site.user, site.session, token, "measureNow", Map.of("value", 66), null)).isInstanceOf(FormRefusal.class);
        assertThatThrownBy(() -> site.lifecycle.invoke(site.user, site.session, token, "unknown", Map.of(), receipt)).isInstanceOf(FormRefusal.class);
        assertThatThrownBy(() -> site.lifecycle.invoke(site.user, site.session, token, "measureNow", Map.of("type", "FAKE other", "value", 66), receipt))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.INVALID));
        site.forms.grants.remove("_fakeMeasure:w");
        assertThatThrownBy(() -> site.lifecycle.invoke(site.user, site.session, token, "measureNow", Map.of("value", 66), receipt))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.DENIED));
        site.forms.grants.remove("_form:w");
        assertThatThrownBy(() -> site.lifecycle.invoke(site.user, site.session, token, "measureNow", Map.of("value", 66), receipt)).isInstanceOf(SecurityException.class);
        assertThat(site.chart()).isEmpty();
        assertThat(site.deliveries()).isEmpty();
    }

    // Printing

    private byte[] print(String record, String token, AnswerPatch patch, String report, String selection) throws FormRefusal {
        return site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, record, null, token, patch, report, selection));
    }

    @Test
    void shouldPrintUnsavedAnswers_whenTheReportAllowsIt() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        AnswerPatch patch = new AnswerPatch(FakeClinic.values("pulse", "72"), Map.of());

        assertThat(print(null, token, patch, "current", "first")).startsWith("%PDF".getBytes(StandardCharsets.US_ASCII));

        ReportRequest printed = site.printed.getLast();
        assertThat(printed.unsaved()).contains("pulse");
        assertThat(printed.answers().values()).containsEntry("pulse", Answer.of("72"));
        assertThat(site.records()).isEmpty();
        assertThatThrownBy(() -> print(null, token, patch, "stored", null)).isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.REPORT));
        assertThatThrownBy(() -> print(null, token, new AnswerPatch(FakeClinic.values("pulse", "400"), Map.of()), "current", null))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.issues()).extracting(Issue::message).containsExactly("FAKE pulse cannot be printed"));
        assertThatThrownBy(() -> print(null, token, patch, "current", "unknown")).isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.INVALID));
    }

    /** The clinic prints empty forms to write on. */
    @Test
    void shouldPrintAnEmptyNewForm_withoutTheMark() throws FormRefusal {
        String token = site.open(FORM, "new").token();

        print(null, token, AnswerPatch.NONE, "current", "first");

        assertThat(site.printed.getLast().unsaved()).isEmpty();
        // A report of saved records stays one.
        assertThatThrownBy(() -> print(null, token, AnswerPatch.NONE, "stored", null)).isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.REPORT));
    }

    @Test
    void shouldPrintASavedRecord_asItIsStored() throws FormRefusal {
        SaveOutcome saved = site.save(start().set("pulse", "72"));

        print("1", null, null, "stored", null);
        assertThat(site.printed.getLast().unsaved()).isEmpty();
        assertThat(site.printed.getLast().answers()).isEqualTo(saved.record().answers());
        print(null, saved.token(), AnswerPatch.NONE, "stored", null);
        assertThat(site.printed.getLast().unsaved()).isEmpty();
        assertThat(site.begun).isEqualTo(1);
    }

    @Test
    void shouldNotPrint_forAnotherPatient() throws FormRefusal {
        String token = site.save(start()).token();

        assertThatThrownBy(() -> site.lifecycle.report(site.user, site.session,
                new ReportCommand(FORM, FakeClinic.OTHER_PATIENT, null, null, token, null, "current", null)))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.NOT_FOUND));
        assertThatThrownBy(() -> site.lifecycle.report(site.user, site.session,
                new ReportCommand(FORM, FakeClinic.OTHER_PATIENT, "1", null, null, null, "current", null)))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.NOT_FOUND));
    }
}
