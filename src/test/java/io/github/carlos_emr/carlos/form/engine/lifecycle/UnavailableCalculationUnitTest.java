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
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.State;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A result that needs chart data which is refused or cannot be read: the rules in "Results without their chart data" of runtime.md. */
@Tag("unit")
class UnavailableCalculationUnitTest {
    private static final String FORM = "fake-dose";
    private final FakeClinic site = new FakeClinic();
    private FakeOperation weight;
    private FormPlan plan;

    @BeforeEach
    void install() {
        weight = site.reads("fake.weight@1", (_, _) -> one("kilo", new BigDecimal("50")), Map.of(), new FormOperation.Privilege("_fakeWeight", "r")).gives(Map.of("kilo", ValueType.DECIMAL));
        plan = site.install("""
                {"id": "fake-dose", "pages": [{"items": [
                  {"id": "perKilo", "type": "decimal", "text": "FAKE dose per kilogram"}, {"id": "dose", "type": "decimal", "text": "FAKE dose"},
                  {"id": "twice", "type": "decimal", "text": "FAKE double dose"}, {"id": "typed", "type": "decimal", "text": "FAKE typed dose"},
                  {"id": "note", "type": "text", "text": "FAKE note"}]}],
                 "behaviour": {
                  "calculations": [
                    {"item": "dose", "value": {"mul": [{"item": "perKilo"}, {"result": "weight", "field": "kilo"}]}},
                    {"item": "twice", "value": {"mul": [{"item": "dose"}, 2]}},
                    {"item": "typed", "value": {"mul": [{"item": "perKilo"}, {"result": "weight", "field": "kilo"}]}, "override": "allowed"}],
                  "operations": {"weight": {"operation": "fake.weight@1", "load": "open"}}}}
                """);
        site.forms.grants.add("_fakeWeight:r");
    }

    private void fails() {
        weight.behaviour = (_, _) -> {
            throw new OperationFailure("failed");
        };
    }

    private Edit openSaved() throws FormRefusal {
        var record = site.existing(plan, values("perKilo", "2", "dose", "90", "twice", "180", "typed", "95", "note", "FAKE old"), Map.of());
        return edit(site.open(FORM, Integer.toString(record.id())).token());
    }

    private Map<String, Answer> save(Edit edit) throws FormRefusal {
        return site.save(edit).record().answers().values();
    }

    @Test
    void shouldCalculate_whenTheChartDataIsThere() throws FormRefusal {
        // 3 for each kilogram and 50 kilograms.
        assertThat(save(edit(site.open(FORM, "new").token()).set("perKilo", "3")))
                .containsEntry("dose", Answer.of("150")).containsEntry("twice", Answer.of("300")).containsEntry("typed", Answer.of("150"));
    }

    @Test
    void shouldKeepTheStoredResultSilently_whenNoInputChanged() throws FormRefusal {
        fails();

        var saved = site.save(openSaved().set("note", "FAKE new"));

        assertThat(saved.record().answers().values()).containsEntry("dose", Answer.of("90")).containsEntry("twice", Answer.of("180")).containsEntry("note", Answer.of("FAKE new"));
        assertThat(saved.notices()).isEmpty();
    }

    @Test
    void shouldAskBeforeKeepingAnOldResult_whenAnInputChanged() throws FormRefusal {
        fails();
        Edit edit = openSaved().set("perKilo", "3");

        FormRefusal refusal = site.refused(edit);

        assertThat(refusal.code()).isEqualTo(Code.CHECK);
        assertThat(refusal.issues()).allMatch(Issue::confirmable).extracting(Issue::item, Issue::check).containsExactly(
                tuple("dose", "calculation:dose"), tuple("twice", "calculation:twice"), tuple("typed", "calculation:typed"));
        assertThat(refusal.issues().getFirst().message()).startsWith("FAKE dose was not calculated, because information that it needs could not be read.");
        assertThat(save(edit.accept("calculation:dose", "calculation:twice", "calculation:typed"))).containsEntry("perKilo", Answer.of("3"))
                .containsEntry("dose", Answer.of("90")).containsEntry("twice", Answer.of("180")).containsEntry("typed", Answer.of("95"));
        // Who confirmed what stays with the revision, and a repeated request does not add it again.
        assertThat(site.save(edit).replayed()).isTrue();
        assertThat(site.deliveries()).singleElement().satisfies(entry -> {
            assertThat(entry.receipt()).hasToString(edit.receipt);
            assertThat(entry.record().id()).isEqualTo(2);
            assertThat(entry.providerNo()).isEqualTo("101");
            assertThat(entry.result()).isEqualTo("[{\"check\":\"calculation:dose\"},{\"check\":\"calculation:twice\"},{\"check\":\"calculation:typed\"},"
                    + "{\"outdated\":\"dose\",\"state\":\"FAILED\"},{\"outdated\":\"twice\",\"state\":\"FAILED\"},{\"outdated\":\"typed\",\"state\":\"FAILED\"}]");
        });
    }

    @Test
    void shouldNotRecordAConfirmation_thatWasNotNeeded() throws FormRefusal {
        // The browser could not calculate, but the server can.
        assertThat(save(openSaved().set("perKilo", "3").accept("calculation:dose"))).containsEntry("dose", Answer.of("150"));
        assertThat(site.deliveries()).isEmpty();
    }

    @Test
    void shouldNotAskAboutAResult_thatTheClinicianTyped() throws FormRefusal {
        fails();
        Edit edit = openSaved().set("perKilo", "3").set("typed", "140");

        assertThat(site.refused(edit).issues()).extracting(Issue::item).containsExactly("dose", "twice");
        assertThat(save(edit.accept("calculation:dose", "calculation:twice"))).containsEntry("typed", Answer.of("140"));
    }

    @Test
    void shouldRefuseAMadeUpResult_whenItCannotBeCalculated() throws FormRefusal {
        fails();

        FormRefusal refusal = site.refused(openSaved().set("perKilo", "3").set("dose", "150").accept("calculation:dose", "calculation:twice", "calculation:typed"));

        assertThat(refusal.issues()).filteredOn(issue -> !issue.confirmable()).extracting(Issue::item).containsExactly("dose");
    }

    @Test
    void shouldLeaveTheResultMissing_onANewRecord() throws FormRefusal {
        fails();
        OpenedForm opened = site.open(FORM, "new");
        assertThat(opened.results().get("weight").state()).isEqualTo(State.FAILED);
        assertThat(opened.initial()).isEmpty();
        Edit edit = edit(opened.token()).set("perKilo", "3");

        assertThat(site.refused(edit).issues()).extracting(Issue::check).containsExactly("calculation:dose", "calculation:twice", "calculation:typed");
        assertThat(save(edit.accept("calculation:dose", "calculation:twice", "calculation:typed"))).containsEntry("perKilo", Answer.of("3"))
                .satisfies(values -> assertThat(List.of("dose", "twice", "typed")).noneMatch(item -> AnswerValues.isRecorded(values.get(item))));
    }

    @Test
    void shouldUseTheDeclaredEmptyResult_whenAnInputIsMissing() throws FormRefusal {
        // A missing input is not a failure, whether or not the chart data is there.
        assertThat(save(openSaved().set("perKilo", null))).containsEntry("dose", Answer.NULL).containsEntry("twice", Answer.NULL);
        fails();
        assertThat(save(openSaved().set("perKilo", null))).containsEntry("dose", Answer.NULL).containsEntry("twice", Answer.NULL);
        assertThat(save(edit(site.open(FORM, "new").token()).set("note", "FAKE"))).containsOnlyKeys("note");
    }

    @Test
    void shouldSayOnlyThatItIsNotAvailable_whenTheFactIsDenied() throws FormRefusal {
        site.forms.grants.remove("_fakeWeight:r");
        OpenedForm opened = site.open(FORM, "new");

        assertThat(opened.results().get("weight")).isEqualTo(new OperationResult(State.DENIED, List.of(), "This information is not available to you."));
        assertThat(weight.calls).isEmpty();
        assertThat(site.refused(edit(opened.token()).set("perKilo", "3")).issues().getFirst().message())
                .startsWith("FAKE dose was not calculated, because information that it needs is not available to you.").doesNotContain("weight", "kilo ");
    }

    @Test
    void shouldCalculateAgain_afterARetrySucceeds() throws FormRefusal {
        fails();
        OpenedForm opened = site.open(FORM, "new");
        assertThat(site.lifecycle.invoke(site.user, site.session, opened.token(), "weight", Map.of(), null).result().state()).isEqualTo(State.FAILED);
        weight.behaviour = (_, _) -> one("kilo", new BigDecimal("40"));
        assertThat(site.lifecycle.invoke(site.user, site.session, opened.token(), "weight", Map.of(), null).result().state()).isEqualTo(State.OK);

        assertThat(save(edit(opened.token()).set("perKilo", "3"))).containsEntry("dose", Answer.of("120")).containsEntry("twice", Answer.of("240"));
    }

    @Test
    void shouldNotReplaceASavedResult_whenOnlyTheRetrySucceeded() throws FormRefusal {
        fails();
        Edit edit = openSaved().set("note", "FAKE new");
        weight.behaviour = (_, _) -> one("kilo", new BigDecimal("40"));
        site.lifecycle.invoke(site.user, site.session, edit.request().token(), "weight", Map.of(), null);

        assertThat(save(edit)).containsEntry("dose", Answer.of("90"));

        // Its input changes, so now the new chart data counts: 3 for each of 40 kilograms.
        Edit changed = edit(site.open(FORM, "2").token()).set("perKilo", "3");
        assertThat(save(changed)).containsEntry("dose", Answer.of("120")).containsEntry("twice", Answer.of("240"));
    }
}
