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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.operation.ChartFacts;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.State;
import io.github.carlos_emr.carlos.form.engine.operation.SiteSettings;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Chart information that is refused or cannot be read is not an empty chart. No rule may conclude "none" or "missing" from
 * it: not a prefill, a comparison, a condition, a check, another operation or an entry in the chart.
 */
@Tag("unit")
class UnavailableChartUnitTest {
    private static final String FORM = "fake-review";
    private static final String TEMPLATE = """
            {"id": "fake-review", "pages": [{"items": [
               {"id": "allergyNote", "type": "string", "text": "FAKE allergies"}, {"id": "weight", "type": "decimal", "text": "FAKE weight"},
               {"id": "reason", "type": "string", "text": "FAKE reason"}, {"id": "none", "type": "boolean", "text": "FAKE none"},
               {"id": "dose", "type": "decimal", "text": "FAKE dose"}, {"id": "note", "type": "string", "text": "FAKE note"}]}],
             "behaviour": {
               "derived": {"noAllergy": {"type": "boolean", "value": {"eq": [{"countRows": {"result": "allergies"}}, 0]}}},
               EXTRA
               "operations": {"allergies": {"operation": "fake.allergies@1", "load": "open"}},
               "lifecycle": {"autosave": {"mode": "revision"}}}}
            """;
    private final FakeClinic site = new FakeClinic();
    private FakeOperation allergies;

    @BeforeEach
    void prepare() {
        allergies = site.reads("fake.allergies@1", (_, _) -> OperationResult.ok(List.of()), Map.of(), new FormOperation.Privilege("_fakeAllergy", "r")).lists(Map.of("textName", ValueType.TEXT));
        site.forms.grants.add("_fakeAllergy:r");
    }

    private FormPlan install(String extra) {
        return site.install(TEMPLATE.replace("EXTRA", extra));
    }

    private void unavailable(boolean denied) {
        if (denied) site.forms.grants.remove("_fakeAllergy:r");
        else allergies.behaviour = (_, _) -> {
            throw new OperationFailure("earlierForm");
        };
    }

    private static List<String> texts(OpenedForm opened) {
        return opened.notices().stream().map(Notice::text).toList();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldLeaveAPrefillEmpty_andSayWhy(boolean denied) throws FormRefusal {
        install("""
                "prefill": [{"item": "allergyNote", "value": "FAKE none known", "when": {"derived": "noAllergy"}, "missing": "FAKE never shown"},
                  {"item": "none", "value": {"missing": {"result": "allergies", "field": "textName"}}, "missing": "FAKE never shown"}],""");
        assertThat(site.open(FORM, "new").initial()).isEqualTo(values("allergyNote", "FAKE none known", "none", "true"));
        unavailable(denied);

        OpenedForm opened = site.open(FORM, "new");

        assertThat(opened.initial()).isEmpty();
        assertThat(texts(opened)).containsExactly(denied
                ? "Not filled in, because information that is needed is not available to you: FAKE allergies, FAKE none."
                : "Not filled in, because information that is needed could not be read: FAKE allergies, FAKE none.");
        assertThat(site.save(edit(opened.token()).set("note", "FAKE")).record().answers().values()).isEqualTo(values("note", "FAKE"));
    }

    private static Demographic chart(int number) {
        var chart = new Demographic();
        chart.setDemographicNo(number);
        chart.setLastName("FAKE");
        return chart;
    }

    /** This form names nothing of the chart and has no report. It would open empty, and nobody could see whose form it is. */
    @Test
    void shouldRefuseToOpen_withoutTheChartOfThisPatient() throws FormRefusal {
        FormPlan plan = install("");
        site.existing(plan, values("note", "FAKE"), Map.of());
        var charts = mock(DemographicManager.class);
        site.chart = new ChartFacts(site.forms.security, charts, mock(DemographicExtDao.class), mock(ProviderDao.class), mock(ProviderExtDao.class), mock(UserPropertyDAO.class),
                mock(ClinicDAO.class), mock(AppointmentManager.class), mock(SiteSettings.class));

        for (var found : Arrays.asList(null, chart(FakeClinic.OTHER_PATIENT))) {
            when(charts.getDemographic(site.user, FakeClinic.PATIENT)).thenReturn(found);
            for (String record : List.of("new", "1")) {
                assertThatThrownBy(() -> site.open(FORM, record)).as(record).isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(FormRefusal.Code.UNAVAILABLE))
                        .hasMessageStartingWith("CARLOS could not finish this request.");
            }
        }
        assertThat(Collections.list(site.session.getAttributeNames())).as("nothing that a save could name").isEmpty();

        when(charts.getDemographic(site.user, FakeClinic.PATIENT)).thenReturn(chart(FakeClinic.PATIENT));
        assertThat(site.open(FORM, "new").initial()).isEmpty();
        assertThat(site.open(FORM, "1").record().answers().values()).isEqualTo(values("note", "FAKE"));
    }

    /** Nobody sees these columns on the page, so the save says which one stays empty and why. */
    @Test
    void shouldAsk_beforeAColumnWithoutAQuestionStaysEmpty() throws FormRefusal {
        site.install(TEMPLATE.replace("EXTRA", "").stripTrailing().replaceFirst("\\}$", """
                , "storage": {"backend": "mapped", "source": "fakeReviews", "record": {"id": "ID", "patient": "demographic_no"},
                   "fields": {"allergyNote": {"column": "a"}, "weight": {"column": "b"}, "reason": {"column": "c"}, "none": {"column": "d"}, "dose": {"column": "e"}, "note": {"column": "f"}},
                   "columns": {"phoneNo": {"set": "revision", "value": {"fact": "patient.phone"}},
                     "known": {"set": "create", "value": {"if": [{"derived": "noAllergy"}, "FAKE none", "FAKE some"]}}}}}"""));
        site.facts.put("patient.phone", "555-123-4567 x89");
        site.room.put("phoneNo", 10);
        unavailable(true);
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE");

        assertThat(site.refused(edit).issues()).containsExactly(
                new Issue(null, null, "column:known", "A detail that is stored with this form (known) is not known, because information that it needs is not available to you."
                        + " Confirm to save the form without it.", true),
                new Issue(null, null, "column:phoneNo", "A number that is stored with this form (phoneNo) is longer than its place in the record. That place stays empty,"
                        + " because a part of a number would be the number of somebody else. Confirm to save the form without it.", true));

        String token = site.save(edit.accept("column:known", "column:phoneNo")).token();
        assertThat(site.refused(edit(token).set("note", "FAKE two")).issues()).extracting(Issue::check).containsExactly("column:phoneNo");
        site.facts.put("patient.phone", "5551234567");
        assertThat(site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE two")).record().ref().id()).isEqualTo(2);
    }

    /** For example a weight that the chart only has in another unit. */
    @Test
    void shouldSayWhatIsWrongInTheChart_besideTheWordsOfThePackage() throws FormRefusal {
        install("");
        unavailable(false);
        assertThat(site.open(FORM, "new").results().get("allergies").message()).isEqualTo("An earlier form of this patient cannot be read. Please tell your administrator.");

        site.install(TEMPLATE.replace("EXTRA", "").replace("\"load\": \"open\"", "\"load\": \"open\", \"unavailable\": \"FAKE type it.\""));
        OpenedForm opened = site.open(FORM, "new");

        assertThat(opened.results().get("allergies")).returns(OperationResult.State.FAILED, OperationResult::state).returns(List.of(), OperationResult::rows)
                .returns("FAKE type it. An earlier form of this patient cannot be read. Please tell your administrator.", OperationResult::message);
        assertThat(site.save(edit(opened.token()).set("note", "FAKE")).record().answers().values()).isEqualTo(values("note", "FAKE"));
    }

    /** A saved record still has the copy of its last save. A new one would only be empty. */
    @Test
    void shouldSayWhyALiveAnswerIsEmpty_inANewRecord() throws FormRefusal {
        FormPlan plan = install("""
                "live": [{"item": "allergyNote", "value": {"if": [{"derived": "noAllergy"}, "FAKE none known", "FAKE see the list"]}}],""");
        unavailable(false);

        OpenedForm opened = site.open(FORM, "new");

        assertThat(opened.initial()).isEmpty();
        assertThat(texts(opened)).containsExactly("Not filled in, because information that is needed could not be read: FAKE allergies.");
        site.existing(plan, values("allergyNote", "FAKE see the list"), Map.of());
        assertThat(site.open(FORM, "1").initial()).isEmpty();
    }

    @Test
    void shouldNotOfferAnOlderReason_whenTheFirstOneIsUnknown() throws FormRefusal {
        // The first prefill that applies decides. When nobody can tell whether it applies, the second one must not take its place.
        install("""
                "prefill": [{"item": "allergyNote", "value": "FAKE see the list", "when": {"not": {"derived": "noAllergy"}}}, {"item": "allergyNote", "value": "FAKE none known"}],""");
        unavailable(false);
        assertThat(site.open(FORM, "new").initial()).isEmpty();
    }

    @Test
    void shouldNotOfferAChartValue_thatCouldNotBeRead() throws FormRefusal {
        FormPlan plan = install("\"chartRefresh\": {\"mode\": \"offer\", \"items\": [{\"item\": \"none\", \"value\": {\"derived\": \"noAllergy\"}}]},");
        site.existing(plan, values("none", "false"), Map.of());
        assertThat(site.open(FORM, "1").chartRefresh()).hasSize(1);
        unavailable(false);

        OpenedForm opened = site.open(FORM, "1");

        assertThat(opened.chartRefresh()).isEmpty();
        assertThat(texts(opened)).containsExactly("Not compared with the chart, because information that is needed could not be read: FAKE none.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"error", "confirm", "warning"})
    void shouldAsk_whenACheckCannotBeCarriedOut(String severity) throws FormRefusal {
        // With the list, no allergy is recorded, so a reason is needed. Without it nobody knows.
        install("\"checks\": [{\"id\": \"known\", \"items\": [\"note\"], \"valid\": {\"derived\": \"noAllergy\"}, \"severity\": \"" + severity + "\", \"message\": \"FAKE known allergy\"}],");
        unavailable(true);
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE");
        String text = "FAKE note was not checked, because information that the check needs is not available to you. Please check it yourself.";
        if (severity.equals("warning")) {
            assertThat(site.save(edit).notices()).containsExactly(new Notice("warning", text));
            return;
        }

        FormRefusal refusal = site.refused(edit);

        assertThat(refusal.issues()).containsExactly(new Issue("note", null, "unchecked:known", text, true));
        // The confirmation of a finding is not a confirmation that nobody could look.
        assertThat(site.refused(edit.accept("known")).issues()).hasSize(1);
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE").accept("unchecked:known"));
        assertThat(site.deliveries()).singleElement().satisfies(entry -> assertThat(entry.result()).isEqualTo("[{\"check\":\"unchecked:known\"}]"));
        assertThat(site.save(edit(site.open(FORM, "new").token()).set("reason", "FAKE other question")).notices()).isEmpty();
    }

    @Test
    void shouldNotClearAnAnswer_whenItsConditionIsUnknown() throws FormRefusal {
        FormPlan plan = install("""
                "dependencies": [{"items": ["reason"], "when": {"gt": [{"countRows": {"result": "allergies"}}, 0]}, "effect": "show", "otherwise": "clear"},
                  {"items": ["weight"], "when": {"derived": "noAllergy"}, "effect": "require", "on": ["save", "complete"], "message": "FAKE weight is needed"}],""");
        site.existing(plan, values("reason", "FAKE rash"), Map.of());
        unavailable(false);

        Edit other = edit(site.open(FORM, "1").token()).set("note", "FAKE");
        // Nobody knows either whether the weight is needed, so that is a question and no refusal.
        assertThat(site.refused(other).issues()).allMatch(Issue::confirmable).extracting(Issue::check).containsExactly("required:weight");
        assertThat(site.save(other.accept("required:weight")).record().answers().values()).isEqualTo(values("reason", "FAKE rash", "note", "FAKE"));
        // A new answer is not cleared because of a condition that nobody knows.
        assertThat(site.save(edit(site.open(FORM, "2").token()).set("reason", "FAKE hives").accept("required:weight")).record().answers().values())
                .containsEntry("reason", Answer.of("FAKE hives"));
    }

    @Test
    void shouldPassTheReasonOn_toAnOperationThatNeedsTheResult() throws FormRefusal {
        FakeOperation advice = site.reads("fake.advice@1", (_, _) -> OperationResult.ok(List.of()), Map.of("name", port(ValueType.TEXT, true))).lists(Map.of("text", ValueType.TEXT));
        site.install(TEMPLATE.replace("EXTRA", "\"prefill\": [{\"item\": \"none\", \"value\": {\"eq\": [{\"countRows\": {\"result\": \"advice\"}}, 0]}}],").replace("\"operations\": {",
                "\"operations\": {\"advice\": {\"operation\": \"fake.advice@1\", \"load\": \"open\", \"input\": {\"name\": {\"result\": \"allergies\", \"field\": \"textName\"}}}, "));
        // There is no allergy to ask about, so nothing was looked up. That is not the answer "none".
        OpenedForm empty = site.open(FORM, "new");
        assertThat(empty.initial()).isEmpty();
        assertThat(empty.results().get("advice")).isEqualTo(new OperationResult(State.FAILED, List.of(), "Nothing was looked up, because an answer that is needed for it is missing."));
        unavailable(false);

        OpenedForm opened = site.open(FORM, "new");

        assertThat(opened.results().get("advice").state()).isEqualTo(State.FAILED);
        assertThat(opened.initial()).isEmpty();
        assertThat(advice.calls).isEmpty();
    }

    @Test
    void shouldAskBeforeLeavingOutAnEntry_whenItsContentIsUnknown() throws FormRefusal {
        site.writes("fake.task@1", Map.of("text", port(ValueType.TEXT, true)));
        install("""
                "effects": [{"id": "task", "operation": "fake.task@1", "on": ["save"], "when": {"derived": "noAllergy"}, "input": {"text": {"item": "note"}}}],""");
        unavailable(true);
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE");

        assertThat(site.refused(edit).issues()).containsExactly(new Issue("note", null, "effect:task",
                "An entry in the chart that belongs to this step (FAKE note) cannot be made, because information that it needs is not available to you. Confirm to save the form without the entry.", true));

        SaveOutcome saved = site.save(edit.accept("effect:task"));
        assertThat(saved.effects()).containsExactly(new SaveOutcome.EffectState("task", "FAKE note", "skipped"));
        assertThat(site.chart()).isEmpty();
        assertThat(site.deliveries()).singleElement().satisfies(entry -> assertThat(entry.result()).isEqualTo("[{\"check\":\"effect:task\"}]"));
    }

    /** A question without a place at this site has no answer that anybody could read. That says nothing about the patient. */
    @Test
    void shouldConcludeNothing_fromAQuestionWithoutAPlace() throws FormRefusal {
        FormPlan plan = install("""
                "dependencies": [{"items": ["reason"], "when": {"answered": {"item": "weight"}}, "effect": "show", "otherwise": "clear"},
                  {"items": ["allergyNote"], "when": {"missing": {"item": "weight"}}, "effect": "require", "on": ["save"], "message": "FAKE needed without a weight"}],
                "calculations": [{"item": "dose", "value": {"mul": [{"item": "weight"}, 2]}}],""");
        site.existing(plan, values("reason", "FAKE rash", "dose", "80"), Map.of());
        assertThat(site.refused(edit(site.open(FORM, "1").token()).set("note", "FAKE")).issues()).extracting(Issue::item).containsExactly("allergyNote");
        site.withoutPlace.add("weight");

        assertThat(site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE").accept("required:allergyNote")).record().answers().values())
                .isEqualTo(values("reason", "FAKE rash", "dose", "80", "note", "FAKE"));
    }

    /** One missing column hides an answer of a row, but everybody can still see how many rows there are. Without its table, nobody knows. */
    @Test
    void shouldCountRows_unlessTheirWholeTableIsMissing() throws FormRefusal {
        FormPlan plan = site.install("""
                {"id": "fake-review", "pages": [{"items": [{"id": "note", "type": "string", "text": "FAKE note"}, {"id": "many", "type": "string", "text": "FAKE many"},
                   {"id": "drugs", "type": "group", "text": "FAKE drugs", "max": 5, "items": [{"id": "drug", "type": "string", "text": "FAKE drug"}, {"id": "daily", "type": "string", "text": "FAKE daily"}]}]}],
                 "behaviour": {"dependencies": [{"items": ["many"], "when": {"ge": [{"countRows": "drugs"}, 1]}, "effect": "require", "on": ["save"], "message": "FAKE needed with drugs"}]}}
                """);
        site.existing(plan, values(), Map.of("drugs", List.of(row("1", "drug", "FAKE one"))));
        site.withoutPlace.add("daily");
        assertThat(site.refused(edit(site.open(FORM, "1").token()).set("note", "FAKE")).issues()).extracting(Issue::check, Issue::confirmable).containsExactly(org.assertj.core.groups.Tuple.tuple(null, false));

        site.withoutPlace.add("drug");
        assertThat(site.refused(edit(site.open(FORM, "1").token()).set("note", "FAKE")).issues()).extracting(Issue::check).containsExactly("required:many");
    }

    /** The package may name the form in its own words. Who may not see that form is not told its name where a curve is drawn without it. */
    @ParameterizedTest
    @EnumSource(value = State.class, names = {"OK", "DENIED"})
    void shouldSayInTheWordsOfTheEngine_whatAPlotLeavesOut(State state) throws FormRefusal {
        var rows = state == State.OK ? List.<Map<String, Object>>of(Map.of("weight", new BigDecimal("8.4"))) : List.<Map<String, Object>>of();
        var growth = site.reads("fake.growth@1", (_, _) -> new OperationResult(state, rows, null, OperationResult.Remark.of("measurementsWithheld")), Map.of())
                .lists(Map.of("weight", ValueType.DECIMAL));
        site.install("""
                {"id": "fake-review", "pages": [{"items": [{"id": "note", "type": "string", "text": "FAKE note"}]}],
                 "behaviour": {"derived": {"heaviest": {"type": "decimal", "value": {"max": {"result": "drawn", "field": "weight"}}}},
                   "operations": {"drawn": {"operation": "fake.growth@1", "load": "open", "unavailable": "FAKE growth form could not be read."},
                     "listed": {"operation": "fake.growth@1", "load": "open", "unavailable": "FAKE growth form could not be read."}}},
                 "reports": {"reports": {"current": {"shows": "current"}}, "plots": {"curve": {"title": "FAKE curve", "x": {"min": 0, "max": 10, "from": 100, "to": 300},
                   "y": {"min": 0, "max": 50, "from": 400, "to": 200}, "series": [{"label": "FAKE weight", "points": [{"x": 1, "y": {"derived": "heaviest"}, "label": "FAKE"}]}]}}}}
                """);
        String words = "Some measurements of this patient are not shown here, because you have no access to the form that they come from.";

        OpenedForm opened = site.open(FORM, "new");

        assertThat(opened.results().get("drawn").message()).isEqualTo(words);
        assertThat(opened.results().get("listed").message()).isEqualTo(state == State.OK ? null : "FAKE growth form could not be read.");
        var command = new ReportCommand(FORM, FakeClinic.PATIENT, null, null, opened.token(), null, "current", null);
        site.lifecycle.report(site.user, site.session, command);
        assertThat(site.printed.getLast().unavailable()).containsEntry(ReportRequest.unshown("drawn"), words);

        growth.behaviour = (_, _) -> OperationResult.ok(List.of());
        opened = site.open(FORM, "new");
        assertThat(opened.results().get("drawn").message()).isNull();
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, null, null, opened.token(), null, "current", null));
        assertThat(site.printed.getLast().unavailable()).isEmpty();
    }

    /** Hidden records and a reading in another unit: neither sentence takes the place of the other, on the page or on paper. */
    @Test
    void shouldSayBoth_whenRecordsAreWithheldAndAReadingHasAnotherUnit() throws FormRefusal {
        String unit = "WT: The reading in the chart is in lbs. This form uses kg, so the reading is not offered here.";
        site.reads("fake.growth@1", (_, _) -> new OperationResult(State.DENIED, List.of(), null, OperationResult.Remark.of("measurementsWithheld")), Map.of())
                .lists(Map.of("weight", ValueType.DECIMAL));
        site.reads("fake.latest@1", (_, _) -> OperationResult.ok(List.of(Map.of("otherUnit", "lbs")), List.of(OperationResult.Remark.of("measurementOtherUnit", "WT", "lbs", "kg"))), Map.of())
                .lists(Map.of("weight", ValueType.DECIMAL, "otherUnit", ValueType.TEXT));
        String points = "{\"label\": \"FAKE weight\", \"points\": [{\"x\": 1, \"y\": {\"max\": {\"result\": \"OF\", \"field\": \"weight\"}}, \"label\": \"FAKE\"}]}";
        site.install("""
                {"id": "fake-review", "pages": [{"items": [{"id": "note", "type": "string", "text": "FAKE note"}]}],
                 "behaviour": {"operations": {"growth": {"operation": "fake.growth@1", "load": "open", "unavailable": "FAKE growth form could not be read."},
                     "latest": {"operation": "fake.latest@1", "load": "open"}}},
                 "reports": {"reports": {"current": {"shows": "current"}}, "plots": {"curve": {"title": "FAKE curve", "x": {"min": 0, "max": 10, "from": 100, "to": 300},
                   "y": {"min": 0, "max": 50, "from": 400, "to": 200}, "series": [SERIES]}}}}
                """.replace("SERIES", points.replace("OF", "growth") + ", " + points.replace("OF", "latest")));
        String withheld = "Some measurements of this patient are not shown here, because you have no access to the form that they come from.";

        OpenedForm opened = site.open(FORM, "new");
        assertThat(opened.results().get("growth").message()).isEqualTo(withheld);
        assertThat(opened.results().get("latest").message()).isEqualTo(unit);

        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, null, null, opened.token(), null, "current", null));
        assertThat(site.printed.getLast().unavailable()).containsEntry(ReportRequest.unshown("growth"), withheld).containsEntry(ReportRequest.unshown("latest"), unit)
                .doesNotContainKey("latest");
    }

    @Test
    void shouldNotPrintUnsavedAnswers_whenACheckOfThePaperCannotBeCarriedOut() throws FormRefusal {
        site.install(TEMPLATE.replace("EXTRA",
                "\"checks\": [{\"id\": \"known\", \"items\": [\"dose\"], \"valid\": {\"derived\": \"noAllergy\"}, \"on\": [\"print\"], \"message\": \"FAKE known allergy\"}],")
                .replaceFirst("\\{\"id\"", "{\"reports\": {\"reports\": {\"current\": {\"shows\": \"current\"}}}, \"id\""));
        unavailable(false);
        String token = site.open(FORM, "new").token();
        var command = new ReportCommand(FORM, FakeClinic.PATIENT, null, null, token,
                new io.github.carlos_emr.carlos.form.engine.store.AnswerPatch(values("dose", new BigDecimal("5")), Map.of()), "current", null);
        assertThat(org.assertj.core.api.Assertions.catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.report(site.user, site.session, command)).issues())
                .extracting(Issue::item).containsExactly("dose");
        assertThat(site.printed).isEmpty();
    }
}
