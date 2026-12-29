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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.row;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.ChartChange;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.State;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.report.ReportRenderer;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpSession;

/** What a new and a saved record show when they are opened, and which of it a save stores. */
@Tag("unit")
class RecordOpenerUnitTest {
    private static final String FORM = "fake-order";
    private static final String OLDER = "You have unsaved work from 2026-03-10 that was started from another version of this record or form.";
    private static final String PARTLY = OLDER + " Part of it no longer fits and is left out. Compare the rest with the record before you use it."
            + " Saving the restored answers or discarding the draft will delete the omitted answers.";
    private static final String GONE = " Your unsaved work has answers to questions that this version of the form does not have.";
    private static final String WITH_ROWS = """
            {"id": "fake-order", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"},
               {"id": "drugs", "type": "group", "text": "FAKE drugs", "items": [{"id": "drug", "type": "string", "text": "FAKE drug"}]}]}]}
            """;
    private static final String UNUSABLE = OLDER + " None of it fits this version, so it cannot be used here.";
    private static final String TEMPLATE = """
            {"id": "fake-order", "pages": [
               {"items": [{"id": "name", "type": "string", "text": "FAKE name", "readOnly": true}, {"id": "clinician", "type": "string", "text": "FAKE clinician"},
                  {"id": "phone", "type": "string", "text": "FAKE phone", "maxLength": 12}, {"id": "clinic", "type": "string", "text": "FAKE clinic", "maxLength": 8},
                  {"id": "note", "type": "text", "text": "FAKE note"}, {"id": "asked", "type": "string", "text": "FAKE asked"}]},
               {"items": [{"id": "weight", "type": "decimal", "text": "FAKE weight"}, {"id": "half", "type": "decimal", "text": "FAKE half"},
                  {"id": "hint", "type": "string", "text": "FAKE hint"}, {"id": "remark", "type": "text", "text": "FAKE remark"}]}],
             "registration": {"capture": "CAPTURE", "entries": [{"id": "one"}, {"id": "two", "page": "page-2"}],
                "parameters": {"asked": {"type": "text", "maxLength": 10}}},
             "behaviour": {
               "prefill": [
                 {"item": "name", "value": {"fact": "patient.name"}, "overflow": "cut"},
                 {"item": "clinician", "value": {"result": "orderer", "field": "text"}, "missing": "FAKE choose the clinician."},
                 {"item": "phone", "value": {"fact": "patient.phone"}}, {"item": "clinic", "value": {"fact": "clinic.name"}, "overflow": "ellipsis"},
                 {"item": "asked", "value": {"parameter": "asked"}},
                 {"item": "weight", "value": {"fact": "chart.weight"}, "record": "page"},
                 {"item": "hint", "value": {"fact": "chart.hint"}, "record": "offered"}],
               "calculations": [{"item": "half", "value": {"div": [{"item": "weight"}, 2]}}],
               EXTRA
               "operations": {"orderer": {"operation": "fake.orderer@1", "load": "open"}},
               "links": {"orders": {"to": "fakeOrders", "with": {"name": {"item": "name"}}}, "gone": {"to": "none"}},
               "lifecycle": {}},
             "reports": {"reports": {"print": {}}}}
            """;
    private static final String LIVE_NAME = "\"live\": [{\"item\": \"name\", \"value\": {\"fact\": \"patient.name\"}}],";
    private final FakeClinic site = new FakeClinic();
    private FakeClinic.FakeOperation orderer;
    private FormPlan first;

    private FormPlan install(String capture, String extra) {
        return site.install(TEMPLATE.replace("CAPTURE", capture).replace("EXTRA", extra));
    }

    @BeforeEach
    void prepare() {
        // As the host's operation for a new order: it never answers for a record that exists.
        orderer = site.reads("fake.orderer@1", (context, _) -> {
            if (context.record() != null) throw new OperationFailure("orderClinician");
            return one("text", "FAKE Dr " + context.user().getLoggedInProviderNo());
        }, Map.of()).gives(Map.of("text", ValueType.TEXT));
        first = install("snapshot", "");
        site.facts.put("patient.name", "FAKE-Smith");
        site.facts.put("chart.weight", new BigDecimal("80"));
        site.facts.put("chart.hint", "FAKE hint");
    }

    private OpenedForm open(OpenRequest request) throws FormRefusal {
        return site.lifecycle.open(site.user, site.session, request);
    }

    private OpenRequest request(String record, String entry, String page, Integer appointment, Map<String, String> parameters) {
        return new OpenRequest(FORM, FakeClinic.PATIENT, record, null, entry, page, appointment, parameters, false);
    }

    private static List<String> texts(OpenedForm opened) {
        return opened.notices().stream().map(Notice::text).toList();
    }

    @Test
    void shouldFillEveryQuestion_ofANewRecord() throws FormRefusal {
        site.facts.put("clinic.name", "FAKE long clinic");
        site.facts.put("patient.phone", "555-123-4567 x89");

        OpenedForm opened = open(request("new", null, null, null, Map.of("asked", "FAKE why")));

        // The phone number is shown in full, because leaving out digits would make another number of it.
        assertThat(opened.initial()).containsAllEntriesOf(values("name", "FAKE-Smith", "clinician", "FAKE Dr 101", "clinic", "FAKE lo\u2026",
                "phone", "555-123-4567 x89", "asked", "FAKE why", "weight", "80", "half", "40", "hint", "FAKE hint"));
        assertThat(texts(opened)).containsExactly("The chart value for FAKE phone has 16 characters, and the form can save 12. Shorten it before you save.",
                "The chart has more text than this form can save. The text was shortened for the record: FAKE clinic.");
        assertThat(opened.links()).containsOnlyKeys("orders");
        // Nobody has touched the box, and the refusal still names it. After it was shortened the form is saved.
        assertThat(site.refused(edit(opened.token())).issues()).extracting(FormRefusal.Issue::item, FormRefusal.Issue::message)
                .containsExactly(tuple("phone", "FAKE phone can have at most 12 characters and has 16 now."));
        assertThat(site.save(edit(opened.token()).set("phone", "555-123-4567")).record().answers().values()).containsEntry("phone", Answer.of("555-123-4567"));
    }

    /** A window that asked CARLOS for the address of the guideline of the package got an error in the log and no link. */
    @Test
    void shouldNotAskCarlos_forTheAddressOfAFileOfThePackage() throws FormRefusal {
        site.install("""
                {"id": "fake-guide", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}]}], "documents": ["assets/notes.pdf"],
                 "behaviour": {"links": {"orders": {"to": "fakeOrders"}, "notes": {"to": "asset", "with": {"path": "assets/notes.pdf"}, "asset": "assets/notes.pdf"}}}}
                """);

        assertThat(site.open("fake-guide", "new").links()).containsOnlyKeys("orders");
    }

    @Test
    void shouldStorePrefilledAnswers_whenTheirPageIsSaved() throws FormRefusal {
        OpenedForm opened = site.open(FORM, "new");

        SaveOutcome first = site.save(edit(opened.token()).set("note", "FAKE").page("page-1"));
        assertThat(first.record().answers().values()).containsKeys("name", "clinician", "note").doesNotContainKeys("weight", "half", "hint");

        SaveOutcome second = site.save(edit(first.token()).set("remark", "FAKE").page("page-2"));
        assertThat(second.record().answers().values()).containsEntry("weight", Answer.of("80")).containsEntry("half", Answer.of("40")).doesNotContainKey("hint");

        SaveOutcome third = site.save(edit(second.token()).set("hint", "FAKE hint").page("page-2"));
        assertThat(third.record().answers().values()).containsEntry("hint", Answer.of("FAKE hint"));
    }

    @Test
    void shouldFillAnUntouchedPage_ofASavedRecord() throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE").page("page-1"));
        site.facts.put("chart.weight", new BigDecimal("90"));
        site.facts.put("patient.name", "FAKE-Changed");

        OpenedForm opened = site.open(FORM, "1");

        assertThat(opened.initial()).containsOnly(Map.entry("weight", Answer.of("90")), Map.entry("half", Answer.of("45")));
        assertThat(opened.record().answers().values()).containsEntry("name", Answer.of("FAKE-Smith"));
    }

    /** The names of the chart and a result are in the record since the first save, but nobody has seen the page on which they stand. */
    @Test
    void shouldSuggestAgain_whileOnlyTheFormHasAnsweredOnAPage() throws FormRefusal {
        site.install("""
                {"id": "fake-order", "pages": [
                   {"items": [{"id": "name", "type": "string", "text": "FAKE name", "readOnly": true}, {"id": "clinic", "type": "string", "text": "FAKE clinic"},
                              {"id": "doctor", "type": "string", "text": "FAKE doctor"}, {"id": "remark", "type": "text", "text": "FAKE remark"},
                              {"id": "double", "type": "decimal", "text": "FAKE double weight"}]},
                   {"items": [{"id": "weight", "type": "decimal", "text": "FAKE weight"}]}],
                 "behaviour": {"live": [{"item": "name", "value": {"fact": "patient.name"}}],
                   "prefill": [{"item": "clinic", "value": "FAKE clinic"}, {"item": "doctor", "value": "FAKE Dr", "record": "page"}, {"item": "weight", "value": 80}],
                   "calculations": [{"item": "double", "value": {"mul": [{"item": "weight"}, 2]}}]}}
                """);

        SaveOutcome first = site.save(edit(site.open(FORM, "new").token()).page("page-2"));
        assertThat(first.record().answers().values()).isEqualTo(values("name", "FAKE-Smith", "clinic", "FAKE clinic", "double", "160", "weight", "80"));
        OpenedForm again = site.open(FORM, "1");
        assertThat(again.initial()).isEqualTo(values("doctor", "FAKE Dr"));
        assertThat(again.waiting()).containsOnlyKeys("doctor");

        // Now somebody has filled in the page, and has removed the suggestion.
        site.save(edit(again.token()).set("remark", "FAKE").set("doctor", null).page("page-1"));
        assertThat(site.open(FORM, "2").initial()).isEmpty();
    }

    /**
     * A date of zeros is what an earlier release stored. It is the only answer of the record, and today's date must not stand in its
     * place, also when the date can be a copy, which says nothing about whether somebody has filled in the page.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSuggestNothing_whereAStoredAnswerCannotBeRead(boolean isCopied) throws FormRefusal {
        FormPlan plan = site.install("""
                {"id": "fake-visit", "pages": [{"items": [{"id": "seen", "type": "date", "text": "FAKE seen on"}, {"id": "place", "type": "string", "text": "FAKE place"},
                   {"id": "planned", "type": "date", "text": "FAKE planned for"}]}],
                 "behaviour": {"copies": [%s],
                   "prefill": [{"item": "seen", "value": {"fact": "today"}, "record": "page"}, {"item": "place", "value": "FAKE clinic", "record": "page"}]}}
                """.formatted(isCopied ? "{\"from\": \"planned\", \"to\": \"seen\"}" : ""));
        var zeros = new Answer(Answer.State.UNREPRESENTED, "0000-00-00");
        site.existing(plan, Map.of("seen", zeros), Map.of());

        OpenedForm opened = site.open("fake-visit", "1");

        assertThat(opened.initial()).isEqualTo(isCopied ? values("place", "FAKE clinic") : Map.of());
        assertThat(opened.waiting().keySet()).isEqualTo(opened.initial().keySet());
        assertThat(opened.record().answers().values()).containsEntry("seen", zeros);
        assertThat(site.save(edit(opened.token()).set("place", "FAKE")).record().answers().values()).containsEntry("seen", zeros);
    }

    /** Height is on the first page and its weight on the second: 80 / (2 * 2) = 20, and 100 / (2 * 2) = 25. */
    @Test
    void shouldSaveAResult_togetherWithThePrefilledAnswerBehindIt() throws FormRefusal {
        FormPlan plan = site.install("""
                {"id": "fake-order", "pages": [
                   {"items": [{"id": "height", "type": "decimal", "text": "FAKE height"}, {"id": "index", "type": "decimal", "text": "FAKE index"},
                              {"id": "note", "type": "text", "text": "FAKE note"}]},
                   {"items": [{"id": "weight", "type": "decimal", "text": "FAKE weight"}]}],
                 "behaviour": {"prefill": [{"item": "weight", "value": {"fact": "chart.weight"}, "record": "page"}],
                   "calculations": [{"item": "index", "value": {"div": [{"item": "weight"}, {"mul": [{"item": "height"}, {"item": "height"}]}]}}]}}
                """);
        site.existing(plan, values("height", "2", "index", "20"), Map.of());
        site.facts.put("chart.weight", new BigDecimal("100"));

        OpenedForm opened = site.open(FORM, "1");
        assertThat(opened.initial()).isEqualTo(values("weight", "100", "index", "25"));

        SaveOutcome first = site.save(edit(opened.token()).set("note", "FAKE").page("page-1"));
        assertThat(first.record().answers().values()).containsEntry("index", Answer.of("20")).doesNotContainKey("weight");
        SaveOutcome second = site.save(edit(first.token()).page("page-2"));
        assertThat(second.record().answers().values()).containsEntry("weight", Answer.of("100")).containsEntry("index", Answer.of("25"));
    }

    /** Saved orders keep the clinician who was stored, whoever opens them and whatever is opened with them. */
    @Test
    void shouldKeepTheStoredClinician_whenAnotherUserEditsTheOrder() throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE").page("page-1"));
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE second").page("page-1"));
        site.user = FakeClinic.user("202", 22);
        orderer.calls.clear();

        OpenedForm two = site.open(FORM, "2");
        OpenedForm stale = site.open(FORM, "1");
        open(new OpenRequest(FORM, FakeClinic.PATIENT, "2", null, null, null, null, Map.of(), true));
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, "2", null, null, null, "print", null));
        site.lifecycle.invoke(site.user, site.session, two.token(), "orderer", Map.of(), null);

        // Every call named the record, so the operation for a new order refused each time.
        assertThat(orderer.calls).hasSize(5).allMatch(call -> call.record() != null);
        assertThat(two.results().get("orderer").state()).isEqualTo(State.FAILED);
        assertThat(two.initial()).doesNotContainKeys("clinician", "name");
        assertThat(stale.initial()).doesNotContainKeys("clinician", "name");

        SaveOutcome saved = site.save(edit(two.token()).set("remark", "FAKE unrelated"));
        assertThat(saved.record().answers().values()).containsEntry("clinician", Answer.of("FAKE Dr 101")).containsEntry("name", Answer.of("FAKE-Smith"));

        site.lifecycle.draft(site.user, site.session, saved.token(), new AnswerPatch(values("note", "FAKE third"), Map.of()));
        OpenedForm drafted = site.open(FORM, "3");
        assertThat(drafted.draft().patch().values()).containsOnlyKeys("note");
        assertThat(orderer.calls).allMatch(call -> call.record() != null);
        assertThat(site.save(edit(drafted.token()).set("note", "FAKE third")).record().answers().values()).containsEntry("clinician", Answer.of("FAKE Dr 101"));
    }

    /**
     * Who has saved a page is a statement in the record. An answer of another page behind a result that waits for its button
     * changes nothing on the page of that result, so its provider stays the one who saved it.
     */
    @Test
    void shouldKeepWhoSavedAPage_untilOneOfItsOwnAnswersChanges() throws FormRefusal {
        site.install("""
                {"id": "fake-order", "pages": [
                   {"items": [{"id": "note", "type": "text", "text": "FAKE note"}, {"id": "score", "type": "decimal", "text": "FAKE score"}, {"id": "savedBy1", "type": "string", "text": "FAKE saved by"}]},
                   {"items": [{"id": "weight", "type": "decimal", "text": "FAKE weight"}, {"id": "savedBy2", "type": "string", "text": "FAKE saved by"}]}],
                 "behaviour": {"calculations": [
                   {"item": "score", "mode": "command", "override": "allowed", "value": {"mul": [{"item": "weight"}, 2]}},
                   {"item": "savedBy1", "value": {"if": [{"anyAnswered": [{"item": "note"}, {"item": "score"}]}, {"fact": "provider.number"}, {"fact": "provider.number"}]}},
                   {"item": "savedBy2", "value": {"if": [{"anyAnswered": [{"item": "weight"}]}, {"fact": "provider.number"}, {"fact": "provider.number"}]}}]}}
                """);
        site.facts.put("provider.number", "101");
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE").set("weight", "50").set("score", "100"));

        site.facts.put("provider.number", "202");
        SaveOutcome other = site.save(edit(site.open(FORM, "1").token()).set("weight", "60"));
        assertThat(other.record().answers().values()).containsAllEntriesOf(values("note", "FAKE", "weight", "60", "score", "100", "savedBy1", "101", "savedBy2", "202"));

        site.facts.put("provider.number", "303");
        SaveOutcome pressed = site.save(edit(site.open(FORM, "2").token()).set("score", "120"));
        assertThat(pressed.record().answers().values()).containsAllEntriesOf(values("weight", "60", "score", "120", "savedBy1", "303", "savedBy2", "202"));
    }

    @Test
    void shouldOpenTheNewestRecord_ofALongitudinalForm() throws FormRefusal {
        install("longitudinal", "");
        site.save(edit(site.open(FORM, null).token()).set("note", "FAKE one"));

        assertThat(site.open(FORM, null).record().ref()).isEqualTo(new RecordRef(FORM, 1));
        assertThat(site.open(FORM, "new").record()).isNull();
    }

    @Test
    void shouldNotStartASecondRecord_whenALongitudinalOneAppeared() throws FormRefusal {
        install("longitudinal", "");
        String first = site.open(FORM, null).token();
        String second = site.open(FORM, null).token();
        site.save(edit(first).set("note", "FAKE one"));

        assertThat(site.refused(edit(second).set("note", "FAKE two")).code()).isEqualTo(Code.STALE);
    }

    /** Two people fill in the same visit. Who opens the newest record afterwards does not see the other one. */
    @Test
    void shouldAsk_whenSomebodySavedARecordWhileANewOneWasOpen() throws FormRefusal {
        SaveOutcome before = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE before"));
        String mine = site.open(FORM, "new").token();
        String other = site.open(FORM, "new").token();
        site.save(edit(other).set("note", "FAKE other"));

        FakeClinic.Edit edit = edit(mine).set("note", "FAKE mine");
        assertThat(site.refused(edit).issues()).singleElement().satisfies(issue -> {
            assertThat(issue.check()).isEqualTo("newer:2");
            assertThat(issue.confirmable()).isTrue();
            assertThat(issue.message()).startsWith("A newer record of this form from ").doesNotContain("FAKE other");
        });
        assertThat(site.save(edit.accept("newer:2")).record().ref()).isEqualTo(new RecordRef(FORM, 3));
        // The record that was there at the opening is no news, and neither is the own one.
        SaveOutcome next = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE next"));
        assertThat(site.save(edit(next.token()).set("note", "FAKE more")).record().ref().id()).isEqualTo(5);
        assertThat(before.record().ref().id()).isEqualTo(1);
    }

    /** The clinician saw this name while filling in the form. A later one is offered when the record is opened again. */
    @Test
    void shouldStoreTheChartValueThatWasShown_whenTheChartHasChangedSince() throws FormRefusal {
        install("snapshot", "\"chartRefresh\": {\"mode\": \"offer\", \"items\": [{\"item\": \"name\", \"value\": {\"fact\": \"patient.name\"}}]},");
        OpenedForm opened = site.open(FORM, "new");
        assertThat(opened.initial()).containsEntry("name", Answer.of("FAKE-Smith"));
        site.facts.put("patient.name", "FAKE-New");

        assertThat(site.save(edit(opened.token()).set("note", "FAKE")).record().answers().values()).containsEntry("name", Answer.of("FAKE-Smith"));

        assertThat(site.open(FORM, "1").chartRefresh()).extracting(ChartChange::item, ChartChange::answer).containsExactly(tuple("name", Answer.of("FAKE-New")));
    }

    @Test
    void shouldStartANewRecord_ofASnapshotForm() throws FormRefusal {
        site.save(edit(site.open(FORM, null).token()).set("note", "FAKE one"));

        assertThat(site.open(FORM, null).record()).isNull();
        assertThatThrownBy(() -> site.lifecycle.open(site.user, site.session, new OpenRequest(FORM, FakeClinic.OTHER_PATIENT, "latest", null, null, null, null, Map.of(), false)))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.NOT_FOUND));
    }

    @Test
    void shouldChooseEntryAndPage_fromTheRequest() throws FormRefusal {
        assertThat(open(request("new", "two", null, null, Map.of())).page()).isEqualTo("page-2");
        assertThat(open(request("new", "two", "page-1", null, Map.of())).page()).isEqualTo("page-1");
        // Nobody has named a page. A rule of the package that begins with this one can then go on, such as "the page for men".
        assertThat(open(request("new", null, "unknown", null, Map.of())).page()).isNull();
        OpenedForm opened = open(request("new", null, null, null, Map.of()));
        assertThat(opened.page()).isNull();
        SaveOutcome saved = site.save(edit(opened.token()).set("note", "FAKE").page("page-1"));
        assertThat(open(request(Integer.toString(saved.record().ref().id()), null, null, null, Map.of())).page()).isEqualTo("page-1");
        assertThatThrownBy(() -> open(request("new", "three", null, null, Map.of())))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.INVALID));
    }

    @Test
    void shouldLeaveOutParameters_thatAreNotDeclaredOrTooLong() throws FormRefusal {
        OpenedForm opened = open(request("new", null, null, null, Map.of("asked", "FAKE much too long", "other", "FAKE")));

        assertThat(opened.parameters()).isEmpty();
        assertThat(texts(opened)).containsExactly("The link that opened this form had values that the form does not accept. They were not used.");
    }

    @Test
    void shouldUseAnAppointment_onlyOfThisPatient() throws FormRefusal {
        site.appointment(5, FakeClinic.PATIENT);
        site.appointment(6, FakeClinic.OTHER_PATIENT);
        open(request("new", null, null, 5, Map.of()));
        open(request("new", null, null, 6, Map.of()));

        assertThat(orderer.calls).extracting(call -> call.appointmentNo()).containsExactly(5, null);
    }

    @Test
    void shouldTellWhatIsMissing_whenAnOperationHasNoAnswer() throws FormRefusal {
        orderer.behaviour = (_, _) -> OperationResult.ok(List.of());

        assertThat(texts(site.open(FORM, "new"))).containsExactly("FAKE choose the clinician.");
    }

    // Values that follow the chart

    @Test
    void shouldShowTheChartValue_ofALiveQuestion() throws FormRefusal {
        FormPlan plan = install("snapshot", LIVE_NAME);
        site.existing(plan, values("name", "FAKE-Old", "note", "FAKE"), Map.of());

        OpenedForm opened = site.open(FORM, "1");
        assertThat(opened.initial()).containsEntry("name", Answer.of("FAKE-Smith"));
        assertThat(site.save(edit(opened.token()).set("note", "FAKE new")).record().answers().values()).containsEntry("name", Answer.of("FAKE-Smith"));

        site.facts.remove("patient.name");
        assertThat(site.open(FORM, "2").initial()).containsEntry("name", Answer.NULL);
        assertThat(open(new OpenRequest(FORM, FakeClinic.PATIENT, "2", null, null, null, null, Map.of(), true)).initial()).isEmpty();
    }

    @Test
    void shouldOfferChartValues_andStoreOnlyTheAcceptedOnes() throws FormRefusal {
        FormPlan plan = install("snapshot", """
                "chartRefresh": {"mode": "offer", "items": [{"item": "weight", "value": {"fact": "chart.weight"}, "label": "FAKE chart weight"},
                  {"item": "phone", "value": {"fact": "patient.phone"}}, {"item": "note", "value": {"fact": "chart.note"}}]},""");
        site.facts.put("patient.phone", "555-0100");
        site.existing(plan, values("weight", "70", "half", "35", "phone", "555-0199", "note", "FAKE"), Map.of());

        OpenedForm opened = site.open(FORM, "1");

        assertThat(opened.chartRefresh()).containsExactly(new ChartChange("weight", "FAKE chart weight", "70", "80", Answer.of("80")),
                new ChartChange("phone", "FAKE phone", "555-0199", "555-0100", Answer.of("555-0100")));
        assertThat(opened.initial()).isEmpty();
        // The accepted weight changes the result that is made of it.
        assertThat(site.save(edit(opened.token()).refresh("weight")).record().answers().values()).containsEntry("weight", Answer.of("80"))
                .containsEntry("half", Answer.of("40")).containsEntry("phone", Answer.of("555-0199"));
        assertThat(site.refused(edit(site.open(FORM, "1").token()).refresh("note")).code()).isEqualTo(Code.INVALID);
    }

    /** A record that holds the shortened text is not out of date. A text that nobody could save is named and not offered. */
    @Test
    void shouldCompareTheShortenedText_withTheRecord() throws FormRefusal {
        FormPlan plan = install("snapshot", """
                "chartRefresh": {"mode": "offer", "items": [{"item": "clinic", "value": {"fact": "clinic.name"}}, {"item": "phone", "value": {"fact": "patient.phone"}}]},""");
        site.facts.putAll(Map.of("clinic.name", "FAKE long clinic", "patient.phone", "555-123-4567 x89"));
        site.existing(plan, values("clinic", "FAKE lo\u2026", "phone", "555-0199"), Map.of());

        OpenedForm same = site.open(FORM, "1");
        assertThat(same.chartRefresh()).isEmpty();
        assertThat(texts(same)).containsExactly("The chart value for FAKE phone does not fit this question, so it was not filled in.");

        site.facts.putAll(Map.of("clinic.name", "FAKE other clinic", "patient.phone", "555-0199"));
        assertThat(site.open(FORM, "1").chartRefresh()).containsExactly(new ChartChange("clinic", "FAKE clinic", "FAKE lo\u2026", "FAKE ot\u2026", Answer.of("FAKE ot\u2026")));
    }

    /** What the clinician does with one chart value says nothing about another one that the form cannot take. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepTheNoticeOfAnUnusableValue_whateverIsDoneWithTheOffer(boolean accepted) throws FormRefusal {
        FormPlan plan = install("snapshot", """
                "chartRefresh": {"mode": "offer", "items": [{"item": "weight", "value": {"fact": "chart.weight"}}, {"item": "phone", "value": {"fact": "patient.phone"}}]},""");
        site.facts.put("patient.phone", "555-123-4567 x89");
        site.existing(plan, values("weight", "70", "phone", "555-0199"), Map.of());
        String unusable = "The chart value for FAKE phone does not fit this question, so it was not filled in.";
        OpenedForm opened = site.open(FORM, "1");
        assertThat(opened.chartRefresh()).extracting(ChartChange::item).containsExactly("weight");
        assertThat(texts(opened)).containsExactly(unusable);

        FakeClinic.Edit edit = edit(opened.token()).set("note", "FAKE");
        SaveOutcome saved = site.save(accepted ? edit.refresh("weight") : edit);

        assertThat(saved.record().answers().values()).containsEntry("phone", Answer.of("555-0199")).containsEntry("weight", Answer.of(accepted ? "80" : "70"));
        OpenedForm again = site.open(FORM, Integer.toString(saved.record().ref().id()));
        assertThat(texts(again)).containsExactly(unusable);
        assertThat(again.chartRefresh()).extracting(ChartChange::item).isEqualTo(accepted ? List.of() : List.of("weight"));
    }

    /** The clinician cannot correct a name that comes from the chart, so a letter that the old table does not know must not stop the save. */
    @Test
    void shouldReplaceUnknownLetters_onlyInACopyThatNobodyCanEdit() throws FormRefusal {
        FormPlan plan = install("snapshot", "\"chartRefresh\": {\"mode\": \"offer\", \"items\": [{\"item\": \"name\", \"value\": {\"fact\": \"patient.name\"}}]},");
        site.facts.putAll(Map.of("patient.name", "FAKE-\u017Bak", "patient.phone", "\u017B 1"));

        OpenedForm opened = site.open(FORM, "new");
        assertThat(opened.initial()).containsEntry("name", Answer.of("FAKE-?ak")).containsEntry("phone", Answer.of("\u017B 1"));
        assertThat(texts(opened)).containsExactly("The record cannot hold some characters of the chart. They are replaced with ? in the record, and the chart keeps them: FAKE name.");

        site.existing(plan, values("name", "FAKE-?ak"), Map.of());
        assertThat(site.open(FORM, "1").chartRefresh()).isEmpty();
    }

    /** Nobody can shorten an answer that nobody can edit, so it must not stop the save. */
    @Test
    void shouldShortenALiveAnswer_thatTheClinicianCannotEdit() throws FormRefusal {
        FormPlan plan = site.install(TEMPLATE.replace("CAPTURE", "snapshot").replace("EXTRA", LIVE_NAME)
                .replace("\"FAKE name\", ", "\"FAKE name\", \"maxLength\": 6, "));
        site.existing(plan, values("name", "FAKE-O"), Map.of());

        OpenedForm opened = site.open(FORM, "1");

        assertThat(texts(opened)).containsExactly("The chart has more text than this form can save. The text was shortened for the record: FAKE name.");
        assertThat(site.save(edit(opened.token()).set("note", "FAKE")).record().answers().values()).containsEntry("name", Answer.of("FAKE-S"));
        assertThat(texts(site.open(FORM, "2"))).hasSize(1);
        assertThat(site.open(FORM, "2").initial()).isEmpty();
    }

    /** A package need not say it twice. The names of the chart stand on a new form as well, and are saved with it. */
    @Test
    void shouldFillALiveAnswer_ofANewRecordToo() throws FormRefusal {
        site.install("""
                {"id": "fake-order", "pages": [{"items": [{"id": "name", "type": "string", "text": "FAKE name", "readOnly": true}, {"id": "note", "type": "text", "text": "FAKE note"}]}],
                 "behaviour": {"live": [{"item": "name", "value": {"fact": "patient.name"}}]}}
                """);

        OpenedForm opened = site.open(FORM, "new");

        assertThat(opened.initial()).isEqualTo(values("name", "FAKE-Smith"));
        assertThat(opened.waiting()).isEmpty();
        assertThat(site.save(edit(opened.token()).set("note", "FAKE")).record().answers().values()).containsEntry("name", Answer.of("FAKE-Smith"));
    }

    /** A part of a health number is the number of somebody else, and so is the one that the patient had before. */
    @Test
    void shouldLeaveANumberOut_whenTheBoxCannotHoldAllOfIt() throws FormRefusal {
        FormPlan plan = site.install(TEMPLATE.replace("CAPTURE", "snapshot").replace("EXTRA", LIVE_NAME.replace("patient.name", "patient.hin"))
                .replace("\"FAKE name\", ", "\"FAKE name\", \"maxLength\": 10, "));
        site.existing(plan, values("name", "9000000001"), Map.of());
        site.facts.put("patient.hin", "900000000123");

        OpenedForm opened = site.open(FORM, "1");

        assertThat(opened.initial()).containsEntry("name", Answer.NULL);
        assertThat(texts(opened)).containsExactly("The chart has more text than this form can save, so it was not filled in: FAKE name.");
        assertThat(site.save(edit(opened.token()).set("note", "FAKE")).record().answers().values().getOrDefault("name", Answer.NULL).isRecorded()).isFalse();
        site.facts.put("patient.hin", "9000000002");
        assertThat(site.open(FORM, "2").initial()).containsEntry("name", Answer.of("9000000002"));
    }

    /** A letter outside of the basic plane takes two units of a Java text and one place of a utf8mb4 column. */
    @Test
    void shouldNotCutInsideALetter_ofAnAnswerThatNobodyCanEdit() throws FormRefusal {
        site.letters = text -> text;
        site.facts.put("patient.name", "FAKE-\uD842\uDFB7\uD842\uDFB7");
        site.install(TEMPLATE.replace("CAPTURE", "snapshot").replace("EXTRA", "").replace("\"FAKE name\", ", "\"FAKE name\", \"maxLength\": 6, "));

        OpenedForm opened = site.open(FORM, "new");

        assertThat(opened.initial()).containsEntry("name", Answer.of("FAKE-\uD842\uDFB7"));
        assertThat(site.save(edit(opened.token()).set("clinician", "FAKE")).record().answers().values()).containsEntry("name", Answer.of("FAKE-\uD842\uDFB7"));
    }

    @Test
    void shouldOnlyInform_whenThePackageWarnsAboutChartValues() throws FormRefusal {
        FormPlan plan = install("snapshot", "\"chartRefresh\": {\"mode\": \"warn\", \"items\": [{\"item\": \"weight\", \"value\": {\"fact\": \"chart.weight\"}}]},");
        site.existing(plan, values("weight", "70"), Map.of());
        OpenedForm opened = site.open(FORM, "1");

        assertThat(opened.chartRefresh()).hasSize(1);
        assertThat(site.refused(edit(opened.token()).refresh("weight")).code()).isEqualTo(Code.INVALID);
    }

    // Releases

    @Test
    void shouldOpenWithItsOwnRelease_afterANewerOneWasInstalled() throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE"));
        String open = site.open(FORM, "1").token();
        FormPlan later = site.install(TEMPLATE.replace("CAPTURE", "snapshot").replace("EXTRA", "").replace("FAKE remark", "FAKE later remark"));

        assertThat(later.manifest()).isNotEqualTo(first.manifest());
        assertThat(site.open(FORM, "1").plan().manifest()).isEqualTo(first.manifest());
        assertThat(site.open(FORM, "new").plan()).isSameAs(later);
        // The open editor goes on with the release that the clinician sees.
        assertThat(site.save(edit(open).set("note", "FAKE more")).record().manifest()).isEqualTo(first.manifest());
        // On the sheet of another release an answer could stand beside another question.
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, "1", null, null, null, "print", null));
        assertThat(site.printed.getLast().plan().manifest()).isEqualTo(first.manifest());
    }

    @Test
    void shouldOnlyRead_whenTheReleaseHasAProblem() throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE"));
        String before = site.open(FORM, "1").token();
        site.forms.releaseProblems.put(first.manifest(), HandlerProblem.of(HandlerState.REVOKED, FORM, "FAKE", "FAKE reason"));

        OpenedForm opened = site.open(FORM, "1");

        assertThat(opened.token()).isNull();
        assertThat(opened.record()).isNotNull();
        assertThat(texts(opened)).singleElement().asString().contains("was withdrawn");
        assertThat(site.refused(edit(before).set("note", "FAKE more")).code()).isEqualTo(Code.UNAVAILABLE);
        assertThatThrownBy(() -> draft(before, "note", "FAKE more")).isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE));
        assertThatThrownBy(() -> site.lifecycle.invoke(site.user, site.session, before, "orderer", Map.of(), null))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE));
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, "1", null, null, null, "print", null));
        assertThat(site.printed).hasSize(1);
    }

    /** A page of a report without a name on it says whose it is, and no package has to ask for that. The browser does not need it. */
    @Test
    void shouldReadThePatient_forTheReportsOnly() throws FormRefusal {
        Map<String, Object> patient = Map.of("patient.fullName", "FAKE-Smith, FAKE-Ann", "patient.birthDate", LocalDate.of(1980, 1, 1), "patient.hin", "FAKE-1", "patient.hinVersion", "AB",
                "patient.chartNo", "FAKE-7");
        site.facts.putAll(patient);
        assertThat(patient).containsOnlyKeys(ReportRenderer.IDENTITY);
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE").page("page-1"));

        assertThat(site.open(FORM, "1").facts()).doesNotContainKeys(patient.keySet().toArray(String[]::new));
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, "1", null, null, null, "print", null));
        patient.forEach((name, value) -> assertThat(site.printed.getLast().context().fact(name)).isEqualTo(value));
    }

    @Test
    void shouldExplain_whenTheReleaseIsNotInstalled() {
        FormPlan missing = site.compile(TEMPLATE.replace("CAPTURE", "snapshot").replace("EXTRA", "").replace("FAKE remark", "FAKE remark of another release"));
        site.existing(missing, values("note", "FAKE"), Map.of());

        assertThatThrownBy(() -> site.open(FORM, "1")).isInstanceOfSatisfying(FormRefusal.class, refusal -> {
            assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE);
            assertThat(refusal.getMessage()).contains("version").doesNotContain(missing.manifest().substring(0, 8));
        });
    }

    // Drafts

    private void draft(String token, Object... answers) throws FormRefusal {
        site.lifecycle.draft(site.user, site.session, token, new AnswerPatch(values(answers), Map.of()));
    }

    @Test
    void shouldOfferTheDraft_toItsOwnUserOnly() throws FormRefusal {
        draft(site.open(FORM, "new").token(), "note", "FAKE unsaved");
        site.session.invalidate();

        // Signing in again makes a new session and a new object for the same person.
        OpenedForm mine = site.lifecycle.open(FakeClinic.user("101", 11), new MockHttpSession(), request("new", null, null, null, Map.of()));
        OpenedForm other = site.lifecycle.open(FakeClinic.user("202", 22), new MockHttpSession(), request("new", null, null, null, Map.of()));

        assertThat(mine.draft().patch().values()).isEqualTo(values("note", "FAKE unsaved"));
        assertThat(mine.initial()).doesNotContainKey("note");
        assertThat(mine.notices()).isEmpty();
        assertThat(other.draft()).isNull();
        assertThat(site.records()).isEmpty();
    }

    @Test
    void shouldRemoveTheDraft_whenItsAnswersAreSavedOrDiscarded() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        draft(token, "note", "FAKE unsaved");
        site.save(edit(token).set("note", "FAKE unsaved"));
        assertThat(site.drafts()).isEmpty();
        assertThatThrownBy(() -> draft(token, "note", "FAKE late")).isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.STALE));

        String next = site.open(FORM, "1").token();
        draft(next, "note", "FAKE again");
        site.lifecycle.draft(site.user, site.session, next, null);
        assertThat(site.drafts()).isEmpty();
    }

    /** A command sets a read-only answer together with a typed one, such as the day of a new weight. One without the other would be wrong. */
    @Test
    void shouldOfferWhatACommandHasSet_inTheDraftOfAnEarlierRevision() throws FormRefusal {
        site.existing(install("snapshot", "\"commands\": {\"stamp\": {\"steps\": [{\"do\": \"assign\", \"assign\": [{\"item\": \"name\", \"value\": {\"fact\": \"patient.name\"}}]}]}}, \"events\": [{\"on\": \"change\", \"items\": [\"remark\"], \"command\": \"stamp\"}],"),
                values("note", "FAKE one"), Map.of());
        String slow = site.open(FORM, "1").token();
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two"));
        draft(slow, "remark", "FAKE weight", "name", "FAKE-Stamped");

        OpenedForm opened = site.open(FORM, "2");

        assertThat(opened.draft().patch().values()).isEqualTo(values("remark", "FAKE weight", "name", "FAKE-Stamped"));
        assertThat(site.save(edit(opened.token()).set("remark", "FAKE weight").set("name", "FAKE-Stamped")).record().answers().values())
                .containsEntry("name", Answer.of("FAKE-Stamped"));
    }

    /** Both windows are a new record of the same user, and there is one place for unsaved work. */
    @Test
    void shouldLeaveTheDraftOfAnotherWindow_whateverThisOneDoes() throws FormRefusal {
        String first = site.open(FORM, "new").token();
        String second = site.open(FORM, "new").token();
        draft(first, "note", "FAKE first");

        assertThatThrownBy(() -> draft(second, "note", "FAKE second")).isInstanceOfSatisfying(FormRefusal.class, refusal -> {
            assertThat(refusal.code()).isEqualTo(Code.CONFLICT);
            assertThat(refusal.getMessage()).startsWith("Another window of this form has unsaved work of yours");
        });
        site.lifecycle.draft(site.user, site.session, second, null);
        site.save(edit(second).set("note", "FAKE second"));
        assertThat(site.open(FORM, "new").draft().patch().values()).isEqualTo(values("note", "FAKE first"));

        // The first window goes on with its own draft, and its save removes it.
        draft(first, "note", "FAKE first and more");
        site.save(edit(first).set("note", "FAKE first and more").accept("newer:1"));
        assertThat(site.drafts()).isEmpty();
        assertThat(site.records()).hasSize(2);
    }

    @Test
    void shouldGoOnWithAnOfferedDraft_onlyInTheFirstWindowThatTakesIt() throws FormRefusal {
        draft(site.open(FORM, "new").token(), "note", "FAKE yesterday");
        String first = site.open(FORM, "new").token();
        String second = site.open(FORM, "new").token();

        draft(first, "note", "FAKE yesterday, first");

        assertThatThrownBy(() -> draft(second, "note", "FAKE yesterday, second")).isInstanceOf(FormRefusal.class);
        assertThat(site.open(FORM, "new").draft().patch().values()).isEqualTo(values("note", "FAKE yesterday, first"));
        // The second window can keep its work again when that place is free.
        site.save(edit(first).set("note", "FAKE yesterday, first"));
        draft(second, "note", "FAKE yesterday, second");
        assertThat(site.drafts()).hasSize(1);
    }

    /** Work of an earlier day is offered. As long as the clinician has not decided about it, no save removes it. */
    @Test
    void shouldLeaveTheOfferedDraft_untilTheClinicianHasDecided() throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE one"));
        draft(site.open(FORM, "1").token(), "remark", "FAKE yesterday");
        OpenedForm opened = site.open(FORM, "1");
        assertThat(opened.draft().patch().values()).isEqualTo(values("remark", "FAKE yesterday"));

        SaveOutcome first = site.save(edit(opened.token()).set("note", "FAKE two").keepDraft());
        assertThat(first.hasDraft()).isTrue();
        assertThat(site.drafts()).hasSize(1);
        assertThat(site.open(FORM, "2").draft().patch().values()).isEqualTo(values("remark", "FAKE yesterday"));

        site.save(edit(first.token()).set("remark", "FAKE yesterday"));
        assertThat(site.drafts()).isEmpty();
    }

    @Test
    void shouldAskForAReview_whenTheDraftBelongsToAnEarlierRevision() throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE one"));
        String slow = site.open(FORM, "1").token();
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two"));
        draft(slow, "note", "FAKE unsaved", "phone", "far too long for this form");
        site.day("2026-03-12");

        OpenedForm opened = site.open(FORM, "2");

        assertThat(opened.draft().patch().values()).isEqualTo(values("note", "FAKE unsaved"));
        assertThat(opened.draft().notice()).isEqualTo(PARTLY + " The part left out has answers to: FAKE phone. Enter them again if you still need them.");
        assertThat(texts(opened)).as("the sentence goes with the offer").isEmpty();
        site.save(edit(opened.token()).set("note", "FAKE merged"));
        assertThat(site.drafts()).isEmpty();
    }

    /** Else the older one would be offered again after the newer one was saved. Of what did not fit nothing is in the newer one. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReplaceTheOlderDraftOfTheWindow_unlessAPartOfItWasLeftOut(boolean isPartly) throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE one"));
        String slow = site.open(FORM, "1").token();
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two"));
        if (isPartly) draft(slow, "remark", "FAKE unsaved", "phone", "far too long for this form");
        else draft(slow, "remark", "FAKE unsaved");
        site.day("2026-03-12");
        String token = site.open(FORM, "2").token();

        draft(token, "remark", "FAKE unsaved and more");

        assertThat(site.drafts()).hasSize(isPartly ? 2 : 1);
        assertThat(site.open(FORM, "2").draft()).returns(values("remark", "FAKE unsaved and more"), offered -> offered.patch().values()).returns(null, OpenedForm.OfferedDraft::notice);
        site.save(edit(token).set("remark", "FAKE unsaved and more"));
        assertThat(site.drafts()).isEmpty();
    }

    @Test
    void shouldKeepOnlyExcludedRows_whenAnEarlierDraftIsAutosavedReopenedAndSaved() throws FormRefusal {
        site.install(WITH_ROWS);
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE one"));
        String slow = site.open(FORM, "1").token();
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two"));
        var rows = Map.of("drugs", List.of(row("new-1", "drug", "FAKE drug")));
        site.lifecycle.draft(site.user, site.session, slow, new AnswerPatch(values("note", "FAKE earlier"), rows));
        var originalTime = site.drafts().values().iterator().next().kept();
        OpenedForm restored = site.open(FORM, "2");
        assertThat(restored.draft().patch()).isEqualTo(new AnswerPatch(values("note", "FAKE earlier"), Map.of()));

        // Even if the clinic clock steps back, both replacement tokens must advance.
        site.day("2026-03-10");
        draft(restored.token(), "note", "FAKE updated");
        assertThatThrownBy(() -> draft(slow, "note", "FAKE late"))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.CONFLICT));
        OpenedForm reopened = site.open(FORM, "2");
        assertThat(reopened.draft().patch()).isEqualTo(new AnswerPatch(values("note", "FAKE updated"), Map.of()));
        var updatedTime = site.drafts().values().stream().filter(draft -> draft.base().id() == 2).findFirst().orElseThrow().kept();
        site.save(edit(reopened.token()).set("note", "FAKE updated"));

        assertThat(site.drafts().values()).singleElement().satisfies(remaining -> {
            assertThat(remaining.patch()).isEqualTo(new AnswerPatch(Map.of(), rows));
            assertThat(remaining.kept()).isAfter(originalTime).isBefore(updatedTime);
        });
        OpenedForm latest = site.open(FORM, "3");
        assertThat(latest.draft().patch().isEmpty()).isTrue();
        assertThat(latest.draft().notice()).contains("FAKE drugs");
    }

    @Test
    void shouldSayWhatBecameOfTheDraft_whenNothingOfItCanBeOffered() throws FormRefusal {
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE one"));
        String slow = site.open(FORM, "1").token();
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two"));
        draft(slow, "phone", "far too long for this form");

        OpenedForm opened = site.open(FORM, "2");

        assertThat(opened.draft().patch().isEmpty()).isTrue();
        assertThat(opened.draft().isOlder()).isTrue();
        assertThat(opened.draft().notice()).isEqualTo(UNUSABLE + " It has answers to: FAKE phone.");
        assertThat(texts(opened)).as("the sentence goes with the offer").isEmpty();
    }

    /** Rows of another revision are never carried over. They are the work of the clinician all the same, and only the clinician throws it away. */
    @Test
    void shouldLeaveADraftOfRowsAlone_untilTheClinicianDiscardsIt() throws FormRefusal {
        site.install(WITH_ROWS);
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE one"));
        String slow = site.open(FORM, "1").token();
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two"));
        site.lifecycle.draft(site.user, site.session, slow, new AnswerPatch(Map.of(), Map.of("drugs", List.of(row("new-1", "drug", "FAKE one"), row("new-2", "drug", "FAKE two")))));

        OpenedForm opened = site.open(FORM, "2");
        assertThat(opened.draft().patch().isEmpty()).isTrue();
        assertThat(opened.draft().notice()).isEqualTo(UNUSABLE + " It has answers to: FAKE drugs.");
        SaveOutcome saved = site.save(edit(opened.token()).set("note", "FAKE three").keepDraft());
        assertThat(site.drafts()).hasSize(1);

        site.lifecycle.draft(site.user, site.session, saved.token(), null);
        assertThat(site.drafts()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE two", "FAKE reverted"})
    void shouldRetainOnlyExcludedRows_whenRestoredAnswersMatchOrRevertToTheNewRevision(String restored) throws FormRefusal {
        site.install(WITH_ROWS);
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE one"));
        String slow = site.open(FORM, "1").token();
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two"));
        var partial = new AnswerPatch(values("note", restored), Map.of("drugs", List.of(row("new-1", "drug", "FAKE drug"))));
        site.lifecycle.draft(site.user, site.session, slow, partial);
        String token = site.open(FORM, "2").token();
        assertThat(site.lifecycle.draft(site.user, site.session, token, AnswerPatch.NONE)).isTrue();
        assertThat(site.drafts()).hasSize(1);
        assertThat(site.open(FORM, "2").draft().patch().isEmpty()).isTrue();
        draft(token, "note", "FAKE later");
        assertThat(site.drafts()).hasSize(2);
        assertThat(site.lifecycle.draft(site.user, site.session, token, AnswerPatch.NONE)).isTrue();
        assertThat(site.drafts()).hasSize(1);
        assertThat(site.open(FORM, "2").draft().patch().isEmpty()).isTrue();
        assertThat(site.open(FORM, "2").draft().notice()).contains("FAKE drugs");
        site.lifecycle.draft(site.user, site.session, token, null);
        assertThat(site.drafts()).isEmpty();
    }

    /** The next save removes the draft with what was left out, so the clinician has to know before what that was. */
    @Test
    void shouldNameEverythingThatIsLeftOut_whenTheRestCanBeUsed() throws FormRefusal {
        site.install(WITH_ROWS);
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE one"));
        String slow = site.open(FORM, "1").token();
        site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two"));
        site.lifecycle.draft(site.user, site.session, slow, new AnswerPatch(values("note", "FAKE unsaved"), Map.of("drugs", List.of(row("new-1", "drug", "FAKE one")))));

        OpenedForm opened = site.open(FORM, "2");

        assertThat(opened.draft().patch()).isEqualTo(new AnswerPatch(values("note", "FAKE unsaved"), Map.of()));
        assertThat(opened.draft().notice()).isEqualTo(PARTLY + " The part left out has answers to: FAKE drugs. Enter them again if you still need them.");
    }

    /** An "and 3 more" would hide what is thrown away. */
    @Test
    void shouldNameEachQuestion_howeverManyAreLeftOut() throws FormRefusal {
        List<String> many = IntStream.rangeClosed(1, 20).mapToObj(number -> "many" + number).toList();
        String form = "{\"id\": \"fake-order\", \"pages\": [{\"items\": [{\"id\": \"note\", \"type\": \"text\", \"text\": \"FAKE note\"}, "
                + many.stream().map(id -> "{\"id\": \"%s\", \"type\": \"string\", \"text\": \"FAKE %s\", \"maxLength\": 9}".formatted(id, id)).collect(Collectors.joining(", ")) + "]}]}";
        site.install(form);
        var typed = new LinkedHashMap<>(values("note", "FAKE unsaved"));
        many.forEach(id -> typed.put(id, Answer.of("FAKE long")));
        site.lifecycle.draft(site.user, site.session, site.open(FORM, "new").token(), new AnswerPatch(typed, Map.of()));
        site.install(form.replace("\"maxLength\": 9", "\"maxLength\": 5"));

        assertThat(site.open(FORM, "new").draft().notice()).contains(many.stream().map(id -> "FAKE " + id).toList());
    }

    @Test
    void shouldSayThatQuestionsAreMissing_whenTheRestCanBeUsed() throws FormRefusal {
        draft(site.open(FORM, "new").token(), "note", "FAKE unsaved", "remark", "FAKE gone");
        site.install("""
                {"id": "fake-order", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}]}]}
                """);

        assertThat(site.open(FORM, "new").draft().notice()).isEqualTo(PARTLY + GONE);
    }

    @Test
    void shouldNameNoQuestion_whenTheFormHasNoneOfThemAnyMore() throws FormRefusal {
        draft(site.open(FORM, "new").token(), "note", "FAKE unsaved");
        site.install("""
                {"id": "fake-order", "pages": [{"items": [{"id": "other", "type": "text", "text": "FAKE other"}]}]}
                """);

        assertThat(site.open(FORM, "new").draft().notice()).isEqualTo(UNUSABLE + GONE);
    }

    @Test
    void shouldRefuseAutosave_whenAnEditedGroupWouldReplaceUnavailableRows() throws FormRefusal {
        site.install("""
                {"id": "fake-order", "pages": [{"items": [
                  {"id": "note", "type": "text", "text": "FAKE note"},
                  {"id": "drugs", "type": "group", "text": "FAKE drugs", "items": [
                    {"id": "drug", "type": "string", "text": "FAKE drug"},
                    {"id": "dose", "type": "string", "text": "FAKE dose"}]}]}]}
                """);
        var original = new AnswerPatch(values("note", "FAKE original"),
                Map.of("drugs", List.of(row("new-1", "drug", "FAKE hidden", "dose", "one"))));
        site.lifecycle.draft(site.user, site.session, site.open(FORM, "new").token(), original);
        site.withoutPlace.add("drug");
        var partial = site.open(FORM, "new");
        assertThat(partial.draft().patch().rows()).isEmpty();
        var edited = new AnswerPatch(values("note", "FAKE changed"), Map.of("drugs", List.of(row("new-1", "dose", "two"))));
        assertThatThrownBy(() -> site.lifecycle.draft(site.user, site.session, partial.token(), edited))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.CONFLICT))
                .hasMessageContaining("draft").hasMessageNotContaining("FAKE hidden");
        site.withoutPlace.clear();
        assertThat(site.open(FORM, "new").draft().patch()).isEqualTo(original);
    }

    @Test
    void shouldKeepUnavailableAnswers_whenTheSameReleaseReopensAndCleansUpADraft() throws FormRefusal {
        site.install(WITH_ROWS);
        var patch = new AnswerPatch(values("note", "FAKE keep"), Map.of("drugs", List.of(row("new-1", "drug", "FAKE drug"))));
        site.lifecycle.draft(site.user, site.session, site.open(FORM, "new").token(), patch);
        site.withoutPlace.add("drug");

        var partial = site.open(FORM, "new");
        assertThat(partial.draft().patch().rows()).isEmpty();
        assertThat(partial.draft().notice()).contains("cannot be restored here", "FAKE drugs").doesNotContain("another version");
        draft(partial.token(), "note", "FAKE changed");

        site.withoutPlace.add("note");
        var blocked = site.open(FORM, "new");
        assertThat(blocked.draft().patch().isEmpty()).isTrue();
        assertThat(blocked.draft().notice()).contains("FAKE note", "FAKE drugs");
        assertThatThrownBy(() -> draft(blocked.token(), "note", "FAKE unavailable replacement"))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.CONFLICT));
        assertThat(site.lifecycle.draft(site.user, site.session, blocked.token(), AnswerPatch.NONE)).isTrue();

        site.withoutPlace.clear();
        var available = site.open(FORM, "new");
        assertThat(available.draft().patch()).isEqualTo(new AnswerPatch(values("note", "FAKE changed"), patch.rows()));
        assertThat(available.draft().notice()).isNull();
    }

    @Test
    void shouldPreserveExcludedFieldsOfPartialDraft_whenNewFormIsEditedAndAutosaved() throws FormRefusal {
        String wider = """
                {"id": "fake-order", "pages": [{"items": [
                   {"id": "note", "type": "text", "text": "FAKE note"},
                   {"id": "phone", "type": "string", "text": "FAKE phone", "maxLength": 30},
                   {"id": "legacy", "type": "string", "text": "FAKE legacy"}]}]}
                """;
        String narrower = """
                {"id": "fake-order", "pages": [{"items": [
                   {"id": "note", "type": "text", "text": "FAKE note"},
                   {"id": "phone", "type": "string", "text": "FAKE phone", "maxLength": 8}]}]}
                """;
        site.install(wider);
        draft(site.open(FORM, "new").token(), "note", "FAKE first", "phone", "far too long for v2", "legacy", "FAKE kept");
        site.install(narrower);
        site.day("2026-03-12");

        OpenedForm reopened = site.open(FORM, "new");
        assertThat(reopened.draft().patch().values()).isEqualTo(values("note", "FAKE first"));
        assertThat(reopened.draft().notice()).isEqualTo(PARTLY + " The part left out has answers to: FAKE phone. Enter them again if you still need them." + GONE);

        // Editing the usable field and autosaving must keep the excluded answers and notice intact.
        draft(reopened.token(), "note", "FAKE updated");
        String keptToday = PARTLY.replace("2026-03-10", "2026-03-12");

        OpenedForm afterAutosave = site.open(FORM, "new");
        assertThat(afterAutosave.draft().patch().values()).isEqualTo(values("note", "FAKE updated"));
        assertThat(afterAutosave.draft().notice()).isEqualTo(keptToday + " The part left out has answers to: FAKE phone. Enter them again if you still need them." + GONE);

        // Replacing phone with a valid answer drops phone from the excluded list, while removed legacy stays protected.
        draft(afterAutosave.token(), "note", "FAKE updated", "phone", "555-1234");
        OpenedForm afterPhoneFixed = site.open(FORM, "new");
        assertThat(afterPhoneFixed.draft().patch().values()).isEqualTo(values("note", "FAKE updated", "phone", "555-1234"));
        assertThat(afterPhoneFixed.draft().notice()).isEqualTo(keptToday + GONE);

        // Reverting everything visible must not discard a removed field, even on the same base.
        site.lifecycle.draft(site.user, site.session, afterPhoneFixed.token(), AnswerPatch.NONE);
        OpenedForm afterCleanup = site.open(FORM, "new");
        assertThat(afterCleanup.draft().patch().isEmpty()).isTrue();
        assertThat(afterCleanup.draft().notice()).contains(GONE);

        // Explicit save removes the partial draft completely.
        site.save(edit(afterCleanup.token()).set("note", "FAKE updated").set("phone", "555-1234"));
        assertThat(site.drafts()).isEmpty();
    }

    @Test
    void shouldUpgradePartialNewFormDraft_whenClinicianReplacesEveryExcludedField() throws FormRefusal {
        String wider = """
                {"id": "fake-order", "pages": [{"items": [
                   {"id": "note", "type": "text", "text": "FAKE note"},
                   {"id": "phone", "type": "string", "text": "FAKE phone", "maxLength": 30}]}]}
                """;
        String narrower = """
                {"id": "fake-order", "pages": [{"items": [
                   {"id": "note", "type": "text", "text": "FAKE note"},
                   {"id": "phone", "type": "string", "text": "FAKE phone", "maxLength": 8}]}]}
                """;
        site.install(wider);
        draft(site.open(FORM, "new").token(), "note", "FAKE first", "phone", "far too long for v2");
        site.install(narrower);

        OpenedForm reopened = site.open(FORM, "new");
        assertThat(reopened.draft().notice()).contains("FAKE phone");

        draft(reopened.token(), "note", "FAKE updated", "phone", "555-1234");

        OpenedForm upgraded = site.open(FORM, "new");
        assertThat(upgraded.draft().patch().values()).isEqualTo(values("note", "FAKE updated", "phone", "555-1234"));
        assertThat(upgraded.draft().notice()).isNull();
    }

    @Test
    void shouldPreserveExcludedRowsOfPartialDraft_andRefuseConcurrentOverwrite() throws FormRefusal {
        String widerRows = """
                {"id": "fake-order", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"},
                   {"id": "drugs", "type": "group", "text": "FAKE drugs", "items": [{"id": "drug", "type": "string", "text": "FAKE drug", "maxLength": 30}]}]}]}
                """;
        String narrowerRows = """
                {"id": "fake-order", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"},
                   {"id": "drugs", "type": "group", "text": "FAKE drugs", "items": [{"id": "drug", "type": "string", "text": "FAKE drug", "maxLength": 8}]}]}]}
                """;
        site.install(widerRows);
        site.lifecycle.draft(site.user, site.session, site.open(FORM, "new").token(),
                new AnswerPatch(values("note", "FAKE note"), Map.of("drugs", List.of(row("new-1", "drug", "FAKE far too long drug")))));
        site.install(narrowerRows);

        OpenedForm firstWindow = site.open(FORM, "new");
        OpenedForm secondWindow = site.open(FORM, "new");
        assertThat(firstWindow.draft().patch()).isEqualTo(new AnswerPatch(values("note", "FAKE note"), Map.of()));
        assertThat(firstWindow.draft().notice()).contains("FAKE drugs");

        // Editing note in window 1 preserves the excluded drugs rows.
        draft(firstWindow.token(), "note", "FAKE edited");
        OpenedForm afterFirst = site.open(FORM, "new");
        assertThat(afterFirst.draft().patch()).isEqualTo(new AnswerPatch(values("note", "FAKE edited"), Map.of()));
        assertThat(afterFirst.draft().notice()).contains("FAKE drugs");

        // Window 2 still holds the old kept timestamp, so autosaving there is refused with CONFLICT.
        assertThatThrownBy(() -> draft(secondWindow.token(), "note", "FAKE stale window"))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.CONFLICT));
    }

    @Test
    void shouldPreserveExcludedFieldsOfPartialDraft_onSameSavedRevisionAfterUpgrade() throws FormRefusal {
        String storage = ", \"storage\": {\"backend\": \"mapped\", \"source\": \"fakeOrders\", \"record\": {\"id\": \"ID\", \"patient\": \"demographic_no\"}, "
                + "\"fields\": {\"note\": {\"column\": \"note\"}, \"phone\": {\"column\": \"phone\"}}}";
        String wider = """
                {"id": "fake-order", "pages": [{"items": [
                   {"id": "note", "type": "text", "text": "FAKE note"},
                   {"id": "phone", "type": "string", "text": "FAKE phone", "maxLength": 30}]}]""" + storage + "}";
        String narrower = """
                {"id": "fake-order", "pages": [{"items": [
                   {"id": "note", "type": "text", "text": "FAKE note"},
                   {"id": "phone", "type": "string", "text": "FAKE phone", "maxLength": 8}]}]""" + storage + "}";
        site.install(wider);
        site.inSource("fakeOrders", 1, values("note", "FAKE saved"));
        site.forms.row("fakeOrders", 1, "2020-01-02");
        draft(site.open(FORM, "1").token(), "note", "FAKE draft", "phone", "far too long for v2");
        FormPlan upgradedPlan = site.install(narrower);
        site.forms.granted.put(upgradedPlan.manifest(), java.util.Set.of("fakeOrders"));

        OpenedForm reopened = site.open(FORM, "1");
        assertThat(reopened.draft().patch().values()).isEqualTo(values("note", "FAKE draft"));
        assertThat(reopened.draft().notice()).contains("FAKE phone");

        draft(reopened.token(), "note", "FAKE draft edited");

        OpenedForm afterAutosave = site.open(FORM, "1");
        assertThat(afterAutosave.draft().patch().values()).isEqualTo(values("note", "FAKE draft edited"));
        assertThat(afterAutosave.draft().notice()).contains("FAKE phone");

        site.save(edit(afterAutosave.token()).set("note", "FAKE draft edited"));
        assertThat(site.drafts()).isEmpty();
    }

    /** A form that was only read, or whose changes were all taken back, leaves nothing that would be offered at the next opening. */
    @Test
    void shouldKeepNoDraft_whenNothingIsChanged() throws FormRefusal {
        String token = site.open(FORM, "new").token();

        draft(token);
        assertThat(site.drafts()).isEmpty();
        draft(token, "note", "FAKE unsaved");
        draft(token);

        assertThat(site.drafts()).isEmpty();
        assertThat(site.open(FORM, "new").draft()).isNull();
    }

    @Test
    void shouldKeepThePreviousDraft_whenTheNewPatchMisplacesRowAnswers() throws FormRefusal {
        site.install(WITH_ROWS);
        String token = site.open(FORM, "new").token();
        draft(token, "note", "FAKE saved draft");
        var before = Map.copyOf(site.drafts());
        var misplaced = List.of(new AnswerPatch(values("drug", "FAKE"), Map.of()),
                new AnswerPatch(Map.of(), Map.of("unknown", List.of(row("new-1", "drug", "FAKE")))),
                new AnswerPatch(Map.of(), Map.of("drugs", List.of(row("new-1", "note", "FAKE")))));
        for (var patch : misplaced) {
            assertThatThrownBy(() -> site.lifecycle.draft(site.user, site.session, token, patch))
                    .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.INVALID));
            assertThat(site.drafts()).isEqualTo(before);
        }
    }

    @Test
    void shouldRefuseADraft_ofQuestionsThatDoNotExist() throws FormRefusal {
        String token = site.open(FORM, "new").token();

        assertThatThrownBy(() -> draft(token, "unknown", "FAKE")).isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.INVALID));
        assertThat(site.drafts()).isEmpty();
    }
}
