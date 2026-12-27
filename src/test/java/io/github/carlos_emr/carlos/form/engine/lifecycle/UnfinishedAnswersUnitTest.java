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

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Outdated;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.State;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest.Cell;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Suggested answers that nobody has confirmed, and results that do not belong to the answers beside them. Both are always named. */
@Tag("unit")
class UnfinishedAnswersUnitTest {
    private static final String FORM = "fake-unfinished";
    private static final String PACKAGE = """
            {"id": "fake-unfinished", "reports": {"reports": {"current": {"shows": "current"}}}, "pages": [
              {"items": [{"id": "perKilo", "type": "decimal", "text": "FAKE dose per kilogram"}, {"id": "dose", "type": "decimal", "text": "FAKE dose"},
                {"id": "twice", "type": "decimal", "text": "FAKE double dose"}, {"id": "note", "type": "text", "text": "FAKE note"}]},
              {"items": [{"id": "smoker", "type": "string", "text": "FAKE smoker", "required": true}, {"id": "packs", "type": "decimal", "text": "FAKE packs"},
                {"id": "years", "type": "decimal", "text": "FAKE years"}, {"id": "total", "type": "decimal", "text": "FAKE pack years"}]}],
             "behaviour": {
              "prefill": [{"item": "smoker", "value": {"fact": "chart.smoker"}, "record": "offered"},
                {"item": "packs", "value": {"fact": "chart.packs"}, "record": "offered"}],
              "calculations": [
                {"item": "dose", "value": {"mul": [{"item": "perKilo"}, {"result": "weight", "field": "kilo"}]}},
                {"item": "twice", "value": {"mul": [{"item": "dose"}, 2]}},
                {"item": "total", "value": {"mul": [{"item": "packs"}, {"item": "years"}]}}],
              "operations": {"weight": {"operation": "fake.weight@1", "load": "open"}}}}
            """;
    private final FakeClinic site = new FakeClinic();
    private FakeOperation weight;
    private FormPlan plan;

    @BeforeEach
    void install() {
        weight = site.reads("fake.weight@1", (_, _) -> one("kilo", new BigDecimal("50")), Map.of()).gives(Map.of("kilo", ValueType.DECIMAL));
        plan = site.install(PACKAGE);
    }

    // Suggestions

    @Test
    void shouldSayWhichSuggestionsAreNotSaved_untilTheyAreConfirmed() throws FormRefusal {
        site.facts.put("chart.smoker", "FAKE never");
        OpenedForm opened = site.open(FORM, "new");
        assertThat(opened.initial()).containsEntry("smoker", Answer.of("FAKE never"));
        assertThat(opened.waiting()).isEqualTo(Map.of("smoker", ""));

        SaveOutcome first = site.save(edit(opened.token()).set("note", "FAKE"));
        assertThat(first.waiting()).isEqualTo(Map.of("smoker", ""));
        assertThat(first.record().answers().values()).doesNotContainKey("smoker");
        // A suggestion does not answer a question that has to be answered.
        assertThat(site.refused(edit(first.token()).complete()).issues()).extracting(Issue::item).containsExactly("smoker");

        // Confirming it is sending it unchanged.
        SaveOutcome second = site.save(edit(first.token()).set("smoker", "FAKE never").complete());
        assertThat(second.waiting()).isEmpty();
        assertThat(second.record().answers().values()).containsEntry("smoker", Answer.of("FAKE never"));
    }

    /** The earlier pages stored blanks for an empty box. They stay in the record, and the question still has to be answered. */
    @Test
    void shouldStillRequireAnAnswer_whenTheBoxHasOnlyBlanks() throws FormRefusal {
        String blanks = "  \u00a0";
        String token = site.open(FORM, "new").token();

        assertThat(site.refused(edit(token).set("smoker", blanks).complete()).issues()).extracting(Issue::item).containsExactly("smoker");
        assertThat(site.save(edit(token).set("smoker", blanks)).record().answers().values()).containsEntry("smoker", Answer.of(blanks));
    }

    @Test
    void shouldNotStoreAResult_thatWasMadeWithAnUnconfirmedSuggestion() throws FormRefusal {
        site.facts.put("chart.packs", new BigDecimal("2"));
        OpenedForm opened = site.open(FORM, "new");

        FormRefusal refusal = site.refused(edit(opened.token()).set("years", "10"));

        assertThat(refusal.issues()).singleElement().satisfies(issue -> {
            assertThat(issue.item()).isEqualTo("packs");
            assertThat(issue.confirmable()).isFalse();
            assertThat(issue.message()).isEqualTo("FAKE packs is only a suggestion from the chart so far, and FAKE pack years was made with it."
                    + " Confirm or change FAKE packs before you save.");
        });
        assertThat(site.save(edit(opened.token()).set("years", "10").set("packs", "2")).record().answers().values()).containsEntry("total", Answer.of("20"));
        assertThat(site.save(edit(site.open(FORM, "new").token()).set("years", "10").set("packs", null)).record().answers().values().get("total")).isIn(null, Answer.NULL);
    }

    private Map<Cell, String> remarks(String record, String token, AnswerPatch patch) throws FormRefusal {
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, record, null, token, patch, "current", null));
        return site.printed.getLast().remarks();
    }

    @Test
    void shouldSayOnPaper_thatNobodyHasConfirmedASuggestion() throws FormRefusal {
        site.facts.putAll(Map.of("chart.smoker", "FAKE never", "chart.packs", new BigDecimal("2")));
        String token = site.open(FORM, "new").token();

        assertThat(remarks(null, token, AnswerPatch.NONE)).isEqualTo(Map.of(new Cell("smoker", null), "Suggested, not saved", new Cell("packs", null), "Suggested, not saved"));
        assertThat(remarks(null, token, new AnswerPatch(values("smoker", "FAKE never"), Map.of()))).containsOnlyKeys(new Cell("packs", null));
    }

    /** A page that was never saved. The record has neither its suggestion nor what was made of it, also when another page was saved. */
    @Test
    void shouldSayOnPaper_thatThePageOfASuggestionWasNeverSaved() throws FormRefusal {
        plan = site.install("""
                {"id": "fake-unfinished", "reports": {"reports": {"current": {"shows": "current"}}}, "pages": [
                  {"items": [{"id": "note", "type": "text", "text": "FAKE note"}]},
                  {"items": [{"id": "rhesus", "type": "string", "text": "FAKE rhesus factor"}, {"id": "packs", "type": "decimal", "text": "FAKE packs"},
                    {"id": "twice", "type": "decimal", "text": "FAKE double"}, {"id": "same", "type": "string", "text": "FAKE rhesus factor again"}]}],
                 "behaviour": {
                  "prefill": [{"item": "rhesus", "value": "FAKE unknown", "record": "page"}, {"item": "packs", "value": 2, "record": "page"}],
                  "calculations": [{"item": "twice", "value": {"mul": [{"item": "packs"}, 2]}}],
                  "copies": [{"from": "rhesus", "to": "same"}]}}
                """);
        String token = site.open(FORM, "new").token();
        var all = Map.of(new Cell("rhesus", null), "Suggested, not saved", new Cell("packs", null), "Suggested, not saved",
                new Cell("twice", null), "Not saved: this result was made from suggested answers", new Cell("same", null), "Not saved: this result was made from suggested answers");
        assertThat(remarks(null, token, AnswerPatch.NONE)).isEqualTo(all);
        assertThat(remarks(null, token, new AnswerPatch(values("packs", "3"), Map.of()))).containsOnlyKeys(new Cell("rhesus", null), new Cell("same", null));

        SaveOutcome first = site.save(edit(token).set("note", "FAKE").page("page-1"));
        assertThat(remarks(null, first.token(), AnswerPatch.NONE)).isEqualTo(all);
        // Also when the record is opened again: what follows from a suggestion is shown beside it.
        OpenedForm again = site.open(FORM, "1");
        assertThat(again.initial()).isEqualTo(values("rhesus", "FAKE unknown", "packs", "2", "twice", "4", "same", "FAKE unknown"));
        assertThat(remarks(null, again.token(), AnswerPatch.NONE)).isEqualTo(all);

        SaveOutcome second = site.save(edit(again.token()).page("page-2"));
        assertThat(second.record().answers().values()).containsAllEntriesOf(again.initial());
        assertThat(remarks(null, second.token(), AnswerPatch.NONE)).isEmpty();
    }

    /** The page shows the suggestion and an empty result. With the suggestion the record would hold an empty result that nobody was asked about. */
    @Test
    void shouldAskAboutAResult_whenOnlyItsSuggestionIsKnown() throws FormRefusal {
        plan = site.install("""
                {"id": "fake-unfinished", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}]},
                  {"items": [{"id": "perKilo", "type": "decimal", "text": "FAKE dose per kilogram"}, {"id": "dose", "type": "decimal", "text": "FAKE dose"},
                    {"id": "twice", "type": "decimal", "text": "FAKE double dose"}]}],
                 "behaviour": {
                  "prefill": [{"item": "perKilo", "value": 2, "record": "page"}],
                  "calculations": [{"item": "dose", "value": {"mul": [{"item": "perKilo"}, {"result": "weight", "field": "kilo"}]}, "override": "allowed"},
                    {"item": "twice", "value": {"mul": [{"item": "dose"}, 2]}}],
                  "operations": {"weight": {"operation": "fake.weight@1", "load": "open"}}}}
                """);
        site.existing(plan, values("note", "FAKE"), Map.of());
        fails();
        String token = site.open(FORM, "1").token();

        // The suggestion is not part of the first page.
        SaveOutcome first = site.save(edit(token).set("note", "FAKE other").page("page-1"));
        assertThat(site.refused(edit(first.token()).page("page-2")).issues()).extracting(FormRefusal.Issue::check).containsExactly("calculation:dose", "calculation:twice");
        // A dose that the clinician knows is one.
        assertThat(site.save(edit(token(first.record())).set("dose", "90").page("page-2")).record().answers().values()).containsAllEntriesOf(values("dose", "90", "twice", "180"));

        site.existing(plan, values("note", "FAKE"), Map.of());
        SaveOutcome kept = site.save(edit(token(site.open(FORM, "latest").record())).page("page-2").accept("calculation:dose", "calculation:twice"));
        assertThat(kept.record().answers().values()).containsEntry("perKilo", Answer.of("2")).doesNotContainKey("dose");
        assertThat(kept.outdated()).as("the page of this window has no other way to know it").containsExactlyInAnyOrder(new Outdated("dose", null), new Outdated("twice", null));
        String id = Integer.toString(kept.record().ref().id());
        assertThat(site.open(FORM, id).outdated()).containsExactlyInAnyOrder(new Outdated("dose", null), new Outdated("twice", null));
        weight.behaviour = (_, _) -> one("kilo", new BigDecimal("50"));
        assertThat(site.open(FORM, id).initial()).isEqualTo(values("dose", "100", "twice", "200"));
    }

    /** The dose waits for its button and is the recorded one, so nobody is asked about the total that reads it. */
    @Test
    void shouldNotAskAboutAResult_thatReadsASuggestionThroughAButton() throws FormRefusal {
        plan = site.install("""
                {"id": "fake-unfinished", "pages": [{"items": [{"id": "dose", "type": "decimal", "text": "FAKE dose"}, {"id": "total", "type": "decimal", "text": "FAKE total"}]},
                  {"items": [{"id": "perKilo", "type": "decimal", "text": "FAKE dose per kilogram"}]}],
                 "behaviour": {
                  "prefill": [{"item": "perKilo", "value": 2, "record": "page"}],
                  "calculations": [{"item": "dose", "mode": "command", "override": "allowed", "value": {"mul": [{"item": "perKilo"}, 40]}},
                    {"item": "total", "value": {"mul": [{"item": "dose"}, {"result": "weight", "field": "kilo"}]}}],
                  "operations": {"weight": {"operation": "fake.weight@1", "load": "open"}}}}
                """);
        site.existing(plan, values("dose", "90"), Map.of());
        fails();

        assertThat(site.save(edit(site.open(FORM, "1").token()).page("page-2")).record().answers().values()).containsAllEntriesOf(values("dose", "90", "perKilo", "2")).doesNotContainKey("total");
    }

    private String token(StoredRecord record) throws FormRefusal {
        return site.open(FORM, Integer.toString(record.ref().id())).token();
    }

    // Results that were kept

    private void fails() {
        weight.behaviour = (_, _) -> {
            throw new OperationFailure("failed");
        };
    }

    /** The clinician has changed 2 to 3 for each kilogram and accepted that the old results of 90 and 180 stay. */
    private SaveOutcome accepted() throws FormRefusal {
        fails();
        site.existing(plan, values("perKilo", "2", "dose", "90", "twice", "180", "smoker", "FAKE never"), Map.of());
        return site.save(edit(site.open(FORM, "1").token()).set("perKilo", "3").accept("calculation:dose", "calculation:twice"));
    }

    @Test
    void shouldStillNameTheResult_atEveryLaterOpening() throws FormRefusal {
        accepted();

        OpenedForm again = site.open(FORM, "2");
        assertThat(again.record().answers().values()).containsEntry("dose", Answer.of("90"));
        assertThat(again.outdated()).containsExactlyInAnyOrder(new Outdated("dose", null), new Outdated("twice", null));

        // Another edit does not ask again, and it does not lose the mark.
        site.save(edit(again.token()).set("note", "FAKE"));
        assertThat(site.open(FORM, "3").outdated()).hasSize(2);
        assertThat(site.open(FORM, "1").outdated()).isEmpty();
    }

    /** A later release that opens the records of this one can give up a calculation. That does not make its last result belong to the answers beside it. */
    @Test
    void shouldStillNameTheResult_whenThePackageCalculatesItNoLonger() throws FormRefusal {
        accepted();
        String twice = "{\"item\": \"twice\", \"value\": {\"mul\": [{\"item\": \"dose\"}, 2]}},";
        String withoutTwice = PACKAGE.replace(twice, "");
        assertThat(withoutTwice).isNotEqualTo(PACKAGE);
        FormPlan next = site.install(withoutTwice);
        site.forms.presenters.put(plan.manifest(), next);

        OpenedForm later = site.open(FORM, "2");
        assertThat(later.plan()).isSameAs(next);
        assertThat(later.record().answers().values()).containsEntry("twice", Answer.of("180"));
        assertThat(later.outdated()).containsExactlyInAnyOrder(new Outdated("dose", null), new Outdated("twice", null));
        assertThat(remarks("2", null, null)).containsEntry(new Cell("twice", null), "Not recalculated");

        // Confirm the change of release. A later edit under the same release needs no second confirmation.
        var request = edit(later.token()).set("note", "FAKE");
        var review = site.refused(request).issues();
        assertThat(review).singleElement().satisfies(issue -> assertThat(issue.check()).startsWith("release:"));
        SaveOutcome kept = site.save(request.accept(review.getFirst().check()));
        assertThat(kept.outdated()).containsExactlyInAnyOrder(new Outdated("dose", null), new Outdated("twice", null));
        assertThat(site.save(edit(kept.token()).set("twice", "200")).outdated()).containsExactly(new Outdated("dose", null));
        assertThat(site.open(FORM, "4").outdated()).containsExactly(new Outdated("dose", null));
    }

    @Test
    void shouldSayOnPaper_thatAResultIsAnEarlierOne() throws FormRefusal {
        String token = accepted().token();
        var expected = Map.of(new Cell("dose", null), "Not recalculated", new Cell("twice", null), "Not recalculated");

        assertThat(remarks("2", null, null)).isEqualTo(expected);
        assertThat(remarks(null, token, AnswerPatch.NONE)).isEqualTo(expected);
        assertThat(remarks("1", null, null)).isEmpty();
        assertThat(site.printed.getLast().unavailable()).containsOnlyKeys("weight");
    }

    @Test
    void shouldSayOnPaper_thatThisSiteCannotStoreAnAnswer() throws FormRefusal {
        site.withoutPlace.add("years");
        site.existing(plan, values("smoker", "FAKE never"), Map.of());

        assertThat(remarks("1", null, null)).isEqualTo(Map.of(new Cell("years", null), "Not available"));
    }

    @Test
    void shouldNameTheResultAlsoInTheSameWindow_afterTheNextSave() throws FormRefusal {
        SaveOutcome next = site.save(edit(accepted().token()).set("note", "FAKE"));
        assertThat(next.record().ref().id()).isEqualTo(3);
        assertThat(next.outdated()).containsExactlyInAnyOrder(new Outdated("dose", null), new Outdated("twice", null));
        assertThat(site.open(FORM, "3").outdated()).hasSize(2);
    }

    /** The page never got the answer to its second try, so it asked the clinician about results that the server could calculate. */
    @Test
    void shouldGiveThePageTheResult_whenOnlyTheServerHasTheChart() throws FormRefusal {
        fails();
        site.existing(plan, values("perKilo", "2", "dose", "90", "twice", "180", "smoker", "FAKE never"), Map.of());
        String token = site.open(FORM, "1").token();
        weight.behaviour = (_, _) -> one("kilo", new BigDecimal("40"));
        site.lifecycle.invoke(site.user, site.session, token, "weight", Map.of(), null);

        SaveOutcome saved = site.save(edit(token).set("perKilo", "3").accept("calculation:dose", "calculation:twice"));

        assertThat(saved.stored()).isEqualTo(new Answers(values("dose", "120", "twice", "240"), Map.of()));
        assertThat(saved.untouched()).as("a check of what was edited looks at both, here and on the page").isEmpty();
        assertThat(saved.outdated()).isEmpty();
    }

    @Test
    void shouldSuggestTheRightResult_whenTheChartCanBeReadAgain() throws FormRefusal {
        accepted();
        weight.behaviour = (_, _) -> one("kilo", new BigDecimal("40"));

        OpenedForm opened = site.open(FORM, "2");
        assertThat(opened.initial()).containsEntry("dose", Answer.of("120")).containsEntry("twice", Answer.of("240"));
        assertThat(opened.waiting()).containsEntry("dose", "").containsEntry("twice", "");
        assertThat(opened.outdated()).isEmpty();

        // Only the clinician replaces what was recorded.
        SaveOutcome first = site.save(edit(opened.token()).set("note", "FAKE"));
        assertThat(first.record().answers().values()).containsEntry("dose", Answer.of("90")).containsEntry("twice", Answer.of("180"));
        assertThat(first.waiting()).containsKeys("dose", "twice");
        assertThat(first.stored()).isEqualTo(Answers.EMPTY);
        assertThat(first.outdated()).isEmpty();
        SaveOutcome second = site.save(edit(first.token()).set("dose", "120").set("twice", "240"));
        assertThat(second.record().answers().values()).containsEntry("dose", Answer.of("120")).containsEntry("twice", Answer.of("240"));
        assertThat(second.waiting()).isEmpty();
        fails();
        assertThat(site.open(FORM, "4").outdated()).isEmpty();
    }

    @Test
    void shouldForgetTheMark_whenTheResultIsRightAfterAll() throws FormRefusal {
        accepted();
        weight.behaviour = (_, _) -> one("kilo", new BigDecimal("30"));

        OpenedForm opened = site.open(FORM, "2");
        assertThat(opened.waiting()).isEmpty();
        assertThat(opened.outdated()).isEmpty();
        site.save(edit(opened.token()).set("note", "FAKE"));
        fails();
        assertThat(site.open(FORM, "3").outdated()).isEmpty();
    }

    @Test
    void shouldForgetTheMark_whenAnInputChangesAndTheChartIsThere() throws FormRefusal {
        SaveOutcome saved = accepted();
        weight.behaviour = (_, _) -> one("kilo", new BigDecimal("40"));
        assertThat(site.lifecycle.invoke(site.user, site.session, saved.token(), "weight", Map.of(), null).result().state()).isEqualTo(State.OK);

        assertThat(site.save(edit(saved.token()).set("perKilo", "4")).record().answers().values()).containsEntry("dose", Answer.of("160"));
        fails();
        assertThat(site.open(FORM, "3").outdated()).isEmpty();
    }
}
