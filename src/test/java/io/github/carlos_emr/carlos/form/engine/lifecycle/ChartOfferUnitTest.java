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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Chart values that are offered for a saved record, here also for answers that nobody can type. */
@Tag("unit")
class ChartOfferUnitTest {
    private static final String FORM = "fake-visits";
    private final FakeClinic site = new FakeClinic();

    /** A saved visit with the name and the birth date that the chart had at that time. */
    private OpenedForm visit(String mode) throws FormRefusal {
        FormPlan plan = site.install("""
                {"id": "fake-visits", "pages": [{"items": [{"id": "name", "type": "string", "text": "FAKE name", "readOnly": true},
                   {"id": "born", "type": "date", "text": "FAKE birth date", "readOnly": true}, {"id": "phone", "type": "string", "text": "FAKE phone"},
                   {"id": "note", "type": "text", "text": "FAKE note"}]}],
                 "behaviour": {"chartRefresh": {"mode": "MODE", "message": "FAKE the chart is different", "items": [{"item": "name", "value": {"fact": "patient.name"}},
                   {"item": "born", "value": {"fact": "patient.birthDate"}}, {"item": "phone", "value": {"fact": "patient.phone"}}]}},
                 "reports": {"reports": {"print": {"shows": "current"}}}}
                """.replace("MODE", mode));
        site.facts.putAll(Map.of("patient.name", "FAKE-New", "patient.birthDate", LocalDate.parse("1980-02-01"), "patient.phone", "555-0100"));
        site.existing(plan, values("name", "FAKE-Old", "born", "1980-01-02", "phone", "555-0199"), Map.of());
        return site.open(FORM, "1");
    }

    private void print(String token, AnswerPatch patch, String... accepted) throws FormRefusal {
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, null, null, token, patch, List.of(accepted), "print", null));
    }

    /** An earlier page sends an accepted value among the changes as well. */
    @ParameterizedTest
    @ValueSource(strings = {"offer", "command"})
    void shouldStoreAnAcceptedValue_whenNobodyCanTypeIt(String mode) throws FormRefusal {
        OpenedForm opened = visit(mode);
        assertThat(opened.chartRefresh()).extracting(OpenedForm.ChartChange::item).containsExactly("name", "born", "phone");

        SaveOutcome saved = site.save(edit(opened.token()).set("name", "FAKE-New").set("note", "FAKE").refresh("name", "born"));

        assertThat(saved.record().answers().values()).containsAllEntriesOf(values("name", "FAKE-New", "born", "1980-02-01", "phone", "555-0199", "note", "FAKE"));
        assertThat(site.open(FORM, "1").record().answers().values()).containsAllEntriesOf(values("name", "FAKE-Old", "born", "1980-01-02"));
    }

    /** Nobody could store it, so it would only be a question that leads nowhere. */
    @Test
    void shouldOfferNothing_toAReaderAndForANewRecord() throws FormRefusal {
        assertThat(visit("offer").chartRefresh()).hasSize(3);

        OpenedForm read = site.lifecycle.open(site.user, site.session, new OpenRequest(FORM, FakeClinic.PATIENT, "1", null, null, null, null, Map.of(), true));

        assertThat(read.token()).isNull();
        assertThat(read.chartRefresh()).isEmpty();
        OpenedForm fresh = site.open(FORM, "new");
        assertThat(fresh.chartRefresh()).isEmpty();
        assertThat(site.refused(edit(fresh.token()).refresh("name")).code()).isEqualTo(Code.INVALID);
        assertThat(site.records()).hasSize(1);
    }

    @Test
    void shouldRefuseAnyOtherValue_ofAnAnswerThatNobodyCanType() throws FormRefusal {
        String token = visit("offer").token();

        // Without the acceptance, although it is the value of the chart.
        FormRefusal typed = site.refused(edit(token).set("name", "FAKE-New"));
        assertThat(typed.code()).isEqualTo(Code.CHECK);
        assertThat(typed.issues()).extracting(Issue::item).containsExactly("name");
        // With the acceptance of something else, and with another value than the accepted one.
        assertThat(site.refused(edit(token).set("name", "FAKE-New").refresh("born")).issues()).extracting(Issue::item).containsExactly("name");
        assertThat(site.refused(edit(token).set("name", "FAKE-Typed").refresh("name")).issues()).extracting(Issue::item).containsExactly("name");
        assertThat(site.records()).hasSize(1);
    }

    @Test
    void shouldKeepWhatWasTyped_afterAnOfferWasAccepted() throws FormRefusal {
        String token = visit("offer").token();
        assertThat(site.save(edit(token).set("phone", "555-0111").refresh("phone")).record().answers().values()).containsEntry("phone", Answer.of("555-0111"));
    }

    /** The clinician took the chart value, saw that it is wrong and typed the recorded one again. */
    @Test
    void shouldKeepTheRecordedAnswer_whenItWasTypedAgainAfterTheOffer() throws FormRefusal {
        String token = visit("offer").token();

        SaveOutcome saved = site.save(edit(token).set("phone", "555-0199").set("note", "FAKE").refresh("phone"));

        assertThat(saved.record().answers().values()).containsEntry("phone", Answer.of("555-0199"));
        print(saved.token(), new AnswerPatch(values("phone", "555-0199"), Map.of()), "phone");
        assertThat(site.printed.getLast().answers().values()).containsEntry("phone", Answer.of("555-0199"));
    }

    /** The list of the page stays as it was opened, so the same value can be accepted once more after another one was saved. */
    @Test
    void shouldTakeTheSameOfferAgain_afterAnotherAnswerWasSaved() throws FormRefusal {
        SaveOutcome first = site.save(edit(visit("offer").token()).refresh("phone", "name"));
        SaveOutcome other = site.save(edit(first.token()).set("phone", "555-0111"));

        SaveOutcome again = site.save(edit(other.token()).set("phone", "555-0100").set("name", "FAKE-New").refresh("phone", "name"));

        assertThat(again.record().answers().values()).containsEntry("phone", Answer.of("555-0100")).containsEntry("name", Answer.of("FAKE-New"));
        assertThat(site.save(edit(again.token()).set("note", "FAKE")).record().answers().values()).containsEntry("phone", Answer.of("555-0100"));
    }

    /** The clinician accepted what was on the screen. The newer value is offered at the next opening. */
    @Test
    void shouldStoreTheValueThatWasOffered_whenTheChartHasChangedSince() throws FormRefusal {
        String token = visit("offer").token();
        site.facts.put("patient.name", "FAKE-Newest");

        SaveOutcome saved = site.save(edit(token).refresh("name"));

        assertThat(saved.record().answers().values()).containsEntry("name", Answer.of("FAKE-New"));
        assertThat(site.open(FORM, Integer.toString(saved.record().ref().id())).chartRefresh()).filteredOn(change -> change.item().equals("name")).singleElement()
                .satisfies(change -> assertThat(change.answer()).isEqualTo(Answer.of("FAKE-Newest")));
    }

    @Test
    void shouldPrintAnAcceptedValue_beforeItIsSaved() throws FormRefusal {
        String token = visit("offer").token();

        print(token, AnswerPatch.NONE, "born");

        assertThat(site.printed.getLast().answers().values()).containsAllEntriesOf(values("name", "FAKE-Old", "born", "1980-02-01"));
        assertThat(site.printed.getLast().unsaved()).contains("born");
        FormRefusal refusal = catchThrowableOfType(FormRefusal.class, () -> print(token, AnswerPatch.NONE, "note"));
        assertThat(refusal.code()).isEqualTo(Code.INVALID);
    }

    /** In a table of the earlier program every visit stays editable. Its values are of its own day, the offered ones are of today. */
    @Test
    void shouldNameTheDayOfTheVisit_whenANewerOneExists() throws FormRefusal {
        FormPlan plan = site.install("""
                {"id": "fake-visits", "pages": [{"items": [{"id": "phone", "type": "string", "text": "FAKE phone"}]}],
                 "storage": {"backend": "mapped", "source": "fakeVisits", "record": {"id": "ID", "patient": "demographic_no"}, "fields": {"phone": {"column": "phone"}}},
                 "behaviour": {"chartRefresh": {"mode": "offer", "items": [{"item": "phone", "value": {"fact": "patient.phone"}}]}}}
                """);
        site.facts.put("patient.phone", "555-0100");
        site.day("2026-01-05");
        site.existing(plan, values("phone", "555-0199"), Map.of());
        site.day("2026-03-10");
        assertThat(site.open(FORM, "1").notices()).isEmpty();
        site.existing(plan, values("phone", "555-0150"), Map.of());

        OpenedForm older = site.open(FORM, "1");

        assertThat(older.chartRefresh()).hasSize(1);
        assertThat(older.notices()).extracting(OpenedForm.Notice::text).contains("This record is from 2026-01-05. The chart values that are offered here are those of today.");
        site.facts.put("patient.phone", "555-0199");
        assertThat(site.open(FORM, "1").notices()).extracting(OpenedForm.Notice::text).noneMatch(text -> text.contains("of today"));
    }

    @Test
    void shouldOnlyInform_whenThePackageOnlyWarns() throws FormRefusal {
        OpenedForm opened = visit("warn");
        assertThat(opened.chartRefresh()).hasSize(3);
        assertThat(site.refused(edit(opened.token()).refresh("name")).code()).isEqualTo(Code.INVALID);
    }
}
