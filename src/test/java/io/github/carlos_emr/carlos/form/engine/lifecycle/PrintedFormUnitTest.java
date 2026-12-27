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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.row;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.report.PdfReportRenderer;
import io.github.carlos_emr.carlos.form.engine.report.PrintedPdf;
import io.github.carlos_emr.carlos.form.engine.report.ReportRefused;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** What stands on the paper: the real way from the open form to the pages of the PDF. */
@Tag("unit")
class PrintedFormUnitTest {
    private static final String FORM = "fake-paper";
    private static final String WAITING = "UNSAVED ANSWERS";
    private final PdfReportRenderer renderer = new PdfReportRenderer(HtmlPdfTestServices.newService());
    private final FakeClinic site = new FakeClinic();

    private List<String> print(String record, String token, AnswerPatch patch, String report, String selection) throws Exception {
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, record, null, token, patch, report, selection));
        return PrintedPdf.pages(renderer.render(site.printed.getLast()));
    }

    private static final String PAPER = """
            {"id": "fake-paper", "release": "1.0.0", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}]}],
             "reports": {"reports": {"print": {"sheets": [{"id": "a", "marks": [
               {"kind": "text", "value": {"item": "note"}, "x": 50, "y": 700, "width": 280, "height": 22}]}]}}}}
            """;

    @Test
    void shouldPrintOnlyTheSelectedApprovedCopy_fromTheSavedAnswers() throws Exception {
        FormPlan original = site.install(PAPER);
        site.existing(original, values("note", "FAKE saved text"), Map.of());
        FormPlan corrected = site.install(PAPER.replace("1.0.0", "1.0.1").replace("280", "400"));
        assertThat(original.reports().correctionKey()).isNotNull().isEqualTo(corrected.reports().correctionKey());
        assertThat(site.compile(PAPER.replace("FAKE note", "FAKE revised")).reports().correctionKey()).isNotEqualTo(original.reports().correctionKey());
        site.forms.printCorrections.put(original.manifest(), corrected);
        assertThat(print("1", null, null, "print", null)).singleElement().asString().contains("FAKE saved text").doesNotContain("CORRECTED COPY");
        assertThat(site.printed.getLast().plan().manifest()).isEqualTo(original.manifest());

        var command = new ReportCommand(FORM, FakeClinic.PATIENT, "1", null, null, null, List.of(), "print", null, corrected.manifest());
        site.lifecycle.report(site.user, site.session, command);
        var copy = site.printed.getLast();
        assertThat(copy.plan().manifest()).isEqualTo(corrected.manifest());
        assertThat(PrintedPdf.pages(renderer.render(copy))).singleElement().asString().contains("CORRECTED COPY", "1.0.0", "1.0.1", "FAKE saved text");
        assertThat(site.open(FORM, "1").plan().manifest()).isEqualTo(original.manifest());

        site.forms.printCorrections.clear();
        assertThatThrownBy(() -> site.lifecycle.report(site.user, site.session, command)).isInstanceOf(FormRefusal.class);
    }

    @Test
    void shouldRequireStoredInputs_throughEveryDerivedValueOfACorrectedReport() {
        String derived = """
                {"id": "fake-paper", "pages": [{"items": [{"id": "packs", "type": "decimal", "text": "FAKE packs"}]}],
                 "behaviour": {"derived": {"load": {"value": {"mul": [{"derived": "base"}, 7]}}, "base": {"value": {"item": "packs"}}}},
                 "reports": {"reports": {"sheet": {"sheets": [{"id": "a", "marks": [
                   {"kind": "text", "value": {"item": "packs"}, "x": 50, "y": 700},
                   {"kind": "text", "value": {"derived": "load"}, "x": 50, "y": 600}]}]}}}}
                """;
        assertThat(site.compile(derived).reports().correctionKey()).isNotNull();
        var live = derived.replace("\"base\": {\"value\": {\"item\": \"packs\"}", "\"base\": {\"value\": {\"fact\": \"chart.packs\"}");
        assertThat(site.compile(live).reports().correctionKey()).isNull();
    }

    @Test
    void shouldNeverExportAPresentersQuestionnaire_asTheOneThatRecordedTheAnswers() throws Exception {
        FormPlan original = site.install(PAPER);
        site.existing(original, values("note", "FAKE saved text"), Map.of());
        FormPlan presenter = site.install(PAPER.replace("1.0.0", "1.0.1"));
        site.forms.presenters.put(original.manifest(), presenter);

        assertThat(site.open(FORM, "1").plan().manifest()).isEqualTo(presenter.manifest());
        assertThat(site.lifecycle.export(site.user, FORM, FakeClinic.PATIENT, 1, null).plan().manifest()).isEqualTo(original.manifest());
        site.forms.releases.remove(original.manifest());
        assertThatThrownBy(() -> site.lifecycle.export(site.user, FORM, FakeClinic.PATIENT, 1, null)).isInstanceOf(FormRefusal.class);
        assertThat(site.open(FORM, "1").plan().manifest()).isEqualTo(presenter.manifest());
    }

    // A list that nobody can read

    /** Damaged text, or no table for it at this site. "No medication" would be a statement about the patient. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldNotSayNone_whenNobodyCanReadTheList(boolean damaged) throws Exception {
        FormPlan plan = site.install("""
                {"id": "fake-paper", "pages": [{"items": [{"id": "drugs", "type": "group", "text": "FAKE drugs", "max": 5, "items": [{"id": "drug", "type": "string", "text": "FAKE drug"}]},
                   {"id": "note", "type": "text", "text": "FAKE note"}]}],
                 "reports": {"reports": {
                   "marks": {"unplaced": [{"item": "drug", "print": "omit", "reason": "FAKE"}], "sheets": [{"id": "a", "marks": [{"kind": "text", "value": {"item": "note"}, "x": 50, "y": 700},
                     {"kind": "caption", "text": "No medication", "when": {"eq": [{"countRows": "drugs"}, 0]}, "x": 50, "y": 600}]}]},
                   "document": {"unplaced": [{"item": "note", "print": "omit", "reason": "FAKE"}], "sheets": [{"id": "a", "body": [{"kind": "repeat", "group": "drugs", "items": [{"kind": "field", "item": "drug"}], "empty": ["No medication"]}]}]},
                   "strict": {"checks": [{"refuseWhen": {"gt": [{"countRows": "drugs"}, 3]}, "message": "FAKE too many"}], "unplaced": [{"item": "drug", "print": "omit", "reason": "FAKE"}, {"item": "note", "print": "omit", "reason": "FAKE"}], "sheets": [{"id": "a", "marks": []}]}}}}
                """);
        if (damaged) site.damaged(plan, values("note", "FAKE"), Set.of("drug"));
        else {
            site.existing(plan, values("note", "FAKE"), Map.of());
            assertThat(print("1", null, null, "marks", null)).singleElement().asString().contains("No medication");
            site.withoutPlace.add("drug");
        }

        for (String report : List.of("marks", "document")) {
            assertThat(print("1", null, null, report, null)).as(report).noneMatch(page -> page.contains("No medication")).first().asString().contains("could not be read");
        }
        assertThatThrownBy(() -> print("1", null, null, "strict", null)).isInstanceOf(ReportRefused.class).hasMessageContaining("FAKE drugs");
    }

    /** One missing column hides an answer of each row, but not how many rows there are. */
    @Test
    void shouldCountTheRows_whenOnlyOneColumnIsMissing() throws Exception {
        FormPlan plan = site.install("""
                {"id": "fake-paper", "pages": [{"items": [{"id": "drugs", "type": "group", "text": "FAKE drugs", "max": 5,
                   "items": [{"id": "drug", "type": "string", "text": "FAKE drug"}, {"id": "daily", "type": "string", "text": "FAKE daily"}]}]}],
                 "reports": {"reports": {"marks": {"sheets": [{"id": "a", "marks": [{"kind": "caption", "text": "FAKE single row", "when": {"eq": [{"countRows": "drugs"}, 1]}, "x": 50, "y": 700},
                     {"kind": "rows", "from": {"rows": "drugs"}, "step": -20, "marks": [{"kind": "text", "value": {"item": "drug"}, "x": 50, "y": 600},
                       {"kind": "text", "value": {"item": "daily"}, "x": 300, "y": 600}]}]}]}}}}
                """);
        site.existing(plan, values(), Map.of("drugs", List.of(row("1", "drug", "FAKE one"))));
        site.withoutPlace.add("daily");

        List<String> pages = print("1", null, null, "marks", null);

        assertThat(pages.getFirst()).contains("FAKE single row", "FAKE one", "could not be read");
        assertThat(pages.getLast()).containsOnlyOnce("FAKE daily");
    }

    // The mark for unsaved answers

    private void installSheets() {
        site.facts.put("chart.packs", new BigDecimal("2"));
        site.install("""
                {"id": "fake-paper", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}, {"id": "years", "type": "decimal", "text": "FAKE years"},
                     {"id": "copy", "type": "text", "text": "FAKE copy"}, {"id": "months", "type": "decimal", "text": "FAKE months"}]},
                   {"items": [{"id": "packs", "type": "decimal", "text": "FAKE packs"}]}],
                 "behaviour": {
                   "derived": {"load": {"type": "decimal", "value": {"mul": [{"item": "packs"}, 7]}}},
                   "prefill": [{"item": "packs", "value": {"fact": "chart.packs"}, "record": "page"}],
                   "calculations": [{"item": "months", "value": {"mul": [{"item": "years"}, 12]}}],
                   "copies": [{"from": "note", "to": "copy"}]},
                 "reports": {"reports": {
                   "current": {"shows": "current", "sheets": [
                     {"id": "note", "marks": [{"kind": "text", "value": {"item": "note"}, "x": 50, "y": 700}]},
                     {"id": "made", "marks": [{"kind": "text", "value": {"item": "copy"}, "x": 50, "y": 700}, {"kind": "text", "value": {"item": "months"}, "x": 50, "y": 600}]},
                     {"id": "years", "marks": [{"kind": "text", "value": {"item": "years"}, "x": 50, "y": 700}]},
                     {"id": "packs", "marks": [{"kind": "text", "value": {"item": "packs"}, "x": 50, "y": 700}]},
                     {"id": "load", "marks": [{"kind": "text", "value": {"derived": "load"}, "x": 50, "y": 700}]}],
                     "selections": {"note": {"label": "FAKE", "sheets": ["note"]}, "made": {"label": "FAKE", "sheets": ["made"]}, "packs": {"label": "FAKE", "sheets": ["packs"]},
                       "load": {"label": "FAKE", "sheets": ["load"]}}},
                   "stored": {"shows": "saved", "sheets": [{"id": "note", "marks": [{"kind": "text", "value": {"item": "note"}, "x": 50, "y": 700}]},
                     {"id": "rest", "marks": [{"kind": "text", "value": {"item": "packs"}, "x": 50, "y": 700}, {"kind": "text", "value": {"item": "copy"}, "x": 50, "y": 600},
                       {"kind": "text", "value": {"item": "years"}, "x": 50, "y": 500}, {"kind": "text", "value": {"item": "months"}, "x": 50, "y": 400}]}],
                     "selections": {"note": {"label": "FAKE", "sheets": ["note"]}, "rest": {"label": "FAKE", "sheets": ["rest"]}}}}}}
                """);
    }

    /** The weight waits as a suggestion, and everything on the sheet is saved. */
    @Test
    void shouldNotMarkThePaper_whileOnlyASuggestionElsewhereWaits() throws Exception {
        installSheets();
        SaveOutcome saved = site.save(edit(site.open(FORM, "new").token()).page("page-1").set("note", "FAKE").set("years", "3"));
        assertThat(saved.waiting()).containsOnlyKeys("packs");

        assertThat(print(null, saved.token(), AnswerPatch.NONE, "current", "note")).singleElement().asString().contains("FAKE").doesNotContain(WAITING);
        assertThat(print(null, saved.token(), AnswerPatch.NONE, "stored", "note")).singleElement().asString().contains("FAKE").doesNotContain(WAITING);
        // Beside the suggestion itself stands what it is.
        assertThat(print(null, saved.token(), AnswerPatch.NONE, "current", "packs")).noneMatch(page -> page.contains(WAITING)).last().asString().contains("Suggested, not saved");
        assertThatThrownBy(() -> print(null, saved.token(), AnswerPatch.NONE, "stored", "rest")).isInstanceOf(ReportRefused.class);
        // Nothing on this sheet names the question that its number is made of.
        assertThat(print(null, saved.token(), AnswerPatch.NONE, "current", "load")).first().asString().contains("14", WAITING);
    }

    @Test
    void shouldMarkThePaper_whenAPrintedAnswerFollowsAnUnsavedOne() throws Exception {
        installSheets();
        SaveOutcome saved = site.save(edit(site.open(FORM, "new").token()).page("page-1").set("note", "FAKE").set("years", "3"));

        AnswerPatch years = new AnswerPatch(values("years", "4"), Map.of());
        assertThat(print(null, saved.token(), years, "current", "note")).singleElement().asString().doesNotContain(WAITING);
        assertThat(print(null, saved.token(), years, "current", "made")).first().asString().contains("48", WAITING);
        assertThat(print(null, saved.token(), new AnswerPatch(values("note", "FAKE new"), Map.of()), "current", "made")).first().asString().contains("FAKE new", WAITING);
        assertThatThrownBy(() -> print(null, saved.token(), years, "stored", "note")).isInstanceOf(FormRefusal.class);
    }
}
