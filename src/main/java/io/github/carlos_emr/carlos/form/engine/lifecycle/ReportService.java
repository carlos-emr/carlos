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

import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.form.engine.report.ReportRefused;
import io.github.carlos_emr.carlos.form.engine.report.ReportRenderer;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest.Cell;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Prints a saved record, or the answers of an open editor when the report allows that. Printing never saves. */
@Service
public class ReportService {
    private static final Set<String> PRINT = Set.of("print");
    private final RecordOpener opener;
    private final RecordLoader records;
    private final EditResolver edits;
    private final PlanEvaluator evaluator;
    private final ReportRenderer renderer;
    private final MessageComposer messages;
    private final Clock clock;

    @Autowired
    public ReportService(RecordOpener opener, RecordLoader records, EditResolver edits, PlanEvaluator evaluator, ReportRenderer renderer, MessageComposer messages) {
        this(opener, records, edits, evaluator, renderer, messages, Clock.systemDefaultZone());
    }

    ReportService(RecordOpener opener, RecordLoader records, EditResolver edits, PlanEvaluator evaluator, ReportRenderer renderer, MessageComposer messages, Clock clock) {
        this.opener = opener;
        this.records = records;
        this.edits = edits;
        this.evaluator = evaluator;
        this.renderer = renderer;
        this.messages = messages;
        this.clock = clock;
    }

    byte[] saved(LoggedInInfo user, ReportCommand command) throws FormRefusal {
        if (command.printCorrection() != null) return corrected(user, command);
        Opening opening = opener.open(user, new OpenRequest(command.formId(), command.demographicNo(), command.record(), command.source(), null, null, null,
                Map.of(), true)).opening();
        if (opening.record() == null) throw records.notFound(user);
        Reports.Report report = report(opening, command);
        var context = new FormContext(opening.known(null, new WorkLimit()), new AnswerState(opening.stored()));
        return render(opening, report, command.selection(), context, remarks(opening, opening.outdated().keySet(), Set.of(), Set.of(), opening.stored()), Set.of(), Set.of());
    }

    /** The caller pins the selected correction. The original release still supplies the record and its meaning. */
    private byte[] corrected(LoggedInInfo user, ReportCommand command) throws FormRefusal {
        records.requireAccess(user, command.demographicNo(), records.right(command.formId()), "r");
        if (Long.parseLong(command.record()) > Integer.MAX_VALUE) throw records.notFound(user);
        var original = records.asRecorded(user, command.demographicNo(), command.formId(), command.source(), Integer.parseInt(command.record()));
        FormPlan target = records.correction(user, original, command.printCorrection());
        Opening opening = opener.forCorrection(user, target, original.record());
        var context = new FormContext(opening.known(null, new WorkLimit()), new AnswerState(opening.stored()));
        var remarks = remarks(opening, opening.outdated().keySet(), Set.of(), Set.of(), opening.stored());
        return render(opening, report(opening, command), command.selection(), context, remarks, Set.of(), Set.of(), original.plan().release());
    }

    byte[] unsaved(LoggedInInfo user, Editor editor, ReportCommand command) throws FormRefusal {
        Opening opening = editor.opening();
        // The address and the editor must be the same form and patient.
        if (!opening.plan().id().equals(command.formId()) || opening.demographicNo() != command.demographicNo()) {
            throw refusal(opening, Code.NOT_FOUND, "refusal.notFound");
        }
        records.requireAccess(user, opening.demographicNo(), opening.plan().right(), "r");
        if (!records.mayRead(user, opening.demographicNo(), opening.plan(), opening.record())) throw records.denied(user);
        if (opening.readOnly()) throw refusal(opening, Code.DENIED, "refusal.readOnly");
        Reports.Report report = report(opening, command);
        var resolved = edits.resolve(opening, command.patch() == null ? AnswerPatch.NONE : command.patch(), command.refresh(), null);
        var answers = resolved.work().current().answers().answers();
        // The checks and the paper have the day of printing.
        Evaluation now = resolved.work().on(opening.today(clock));
        var suggested = new HashSet<>(SaveService.suggested(opening, resolved.work()).keySet());
        Set<String> ofSuggested = evaluator.waitingResults(resolved.work(), suggested);
        // An empty new form is paper to write on. It holds nothing that anybody could take for a saved answer.
        boolean untouched = opening.record() == null && (command.patch() == null || command.patch().isEmpty()) && command.refresh().isEmpty();
        Set<String> unsaved = opening.record() == null ? opening.plan().questions().keySet() : changed(opening.plan(), opening.stored(), answers);
        // A suggestion that waits says nothing about the answers beside it, which are saved.
        if (!report.showsUnsaved() && (opening.record() == null || unsaved.stream().anyMatch(item -> !suggested.contains(item) && !ofSuggested.contains(item)))) {
            throw refusal(opening, "refusal.reportUnsaved", List.of());
        }
        // A withdrawn release still prints what was saved with it, but no new paper is made with it.
        if (!unsaved.isEmpty()) records.requireUsable(opening.plan(), user, opening.language());
        var issues = new ArrayList<>(resolved.issues());
        issues.addAll(evaluator.verifyValues(resolved.work(), opening.stored(), answers));
        // Nobody can confirm anything on paper. So nothing is printed as long as it is not known whether it is right.
        var open = new ArrayList<Issue>();
        issues.addAll(evaluator.verifyRequired(resolved.work(), PRINT, opening.unavailable(), open));
        PlanEvaluator.Findings findings = evaluator.check(now, resolved.window(), PRINT);
        issues.addAll(findings.errors());
        findings.questions().stream().filter(question -> question.check().startsWith(PlanEvaluator.UNCHECKED)).forEach(open::add);
        open.addAll(evaluator.unresolved(resolved.work()));
        open.forEach(issue -> issues.add(new Issue(issue.item(), issue.row(), issue.check(), issue.message(), false)));
        if (!issues.isEmpty()) throw refusal(opening, "refusal.report", issues);
        var remarks = remarks(opening, resolved.work().outdated().keySet(), suggested, ofSuggested, answers);
        suggested.addAll(ofSuggested);
        return render(opening, report, command.selection(), now.current(), remarks, untouched ? Set.of() : unsaved, suggested);
    }

    /** Questions with another answer than in the record. When rows were added, removed or moved, that is every question of the group. */
    private static Set<String> changed(FormPlan plan, Answers stored, Answers now) {
        var changed = new LinkedHashSet<String>();
        for (Question question : plan.questions().values()) {
            String item = question.linkId();
            List<Answers.Row> before = question.group() == null ? List.of() : stored.rows().getOrDefault(question.group(), List.of());
            List<Answers.Row> after = question.group() == null ? List.of() : now.rows().getOrDefault(question.group(), List.of());
            boolean same = Objects.equals(stored.values().get(item), now.values().get(item)) && before.size() == after.size();
            for (int i = 0; same && i < before.size(); i++) {
                same = before.get(i).key().equals(after.get(i).key()) && Objects.equals(before.get(i).values().get(item), after.get(i).values().get(item));
            }
            if (!same) changed.add(item);
        }
        return changed;
    }

    /** What the page says beside an answer that is not an ordinary one. The paper has to say it as well. */
    private Map<Cell, String> remarks(Opening opening, Set<Place> outdated, Set<String> suggested, Set<String> madeOfSuggested, Answers answers) {
        var remarks = new HashMap<Cell, String>();
        var state = new AnswerState(answers);
        madeOfSuggested.forEach(item -> remark(remarks, opening, state, Place.of(item), "answer.suggestedResult", null));
        suggested.forEach(item -> remark(remarks, opening, state, Place.of(item), "answer.suggested", null));
        outdated.forEach(place -> remark(remarks, opening, state, place, "answer.notRecalculated", "answer.notCalculated"));
        Set<String> damaged = damaged(opening);
        opening.unavailable().forEach(item -> {
            String key = damaged.contains(item) ? "value.damaged" : "value.unavailable";
            remark(remarks, opening, state, Place.of(item), key, key);
        });
        return remarks;
    }

    /** @param empty key for a place without an answer, null when it needs no remark */
    private void remark(Map<Cell, String> remarks, Opening opening, AnswerState state, Place place, String recorded, String empty) {
        Answer answer = place.row() == null ? state.get(place.item()) : state.get(opening.plan().questions().get(place.item()).group(), place.row(), place.item());
        String key = AnswerValues.isRecorded(answer) ? recorded : empty;
        if (key != null) remarks.put(new Cell(place.item(), place.row()), messages.engine(opening.language(), key));
    }

    static ReportRequest.Kept kept(StoredRecord.Undisplayed value, String language, MessageComposer messages) {
        return new ReportRequest.Kept(value.label() == null ? value.column() : value.label(),
                value.noDate() ? messages.engine(language, "value.noDate", value.text()) : value.text(), value.group() == KeptGroup.DETAILS);
    }

    private byte[] render(Opening opening, Reports.Report report, String selection, FormContext context, Map<Cell, String> remarks,
                          Set<String> unsaved, Set<String> suggested) throws FormRefusal {
        return render(opening, report, selection, context, remarks, unsaved, suggested, null);
    }

    private byte[] render(Opening opening, Reports.Report report, String selection, FormContext context, Map<Cell, String> remarks,
                          Set<String> unsaved, Set<String> suggested, String correctedFrom) throws FormRefusal {
        StoredRecord record = opening.record();
        List<ReportRequest.Kept> undisplayed = record == null ? List.of() : record.undisplayed().stream().map(each -> kept(each, opening.language(), messages)).toList();
        FormPlan plan = opening.plan();
        try {
            Map<String, String> unavailable = unavailable(plan, context);
            unavailable.putAll(notReadable(opening));
            return renderer.render(new ReportRequest(plan, report.id(), selection, context.answers().answers(), context, undisplayed, unavailable, remarks,
                    unsaved, suggested, opening.language(), correctedFrom));
        } catch (ReportRefused refused) {
            throw new FormRefusal(Code.REPORT, refused.getMessage(), refused.items().stream()
                    .map(item -> new Issue(item, null, messages.question(plan, opening.language(), item, 0), false)).toList());
        }
    }

    /**
     * A list whose text is damaged, or whose whole table is missing at this site, has no rows. A condition or a check must not take that for
     * "none". When only a part of its columns is missing, everybody can still see how many rows there are.
     */
    private Map<String, String> notReadable(Opening opening) {
        FormPlan plan = opening.plan();
        var reasons = new HashMap<String, String>();
        Set<String> damaged = damaged(opening);
        var questions = new LinkedHashSet<>(damaged);
        questions.addAll(opening.unavailable());
        for (String item : questions) {
            String group = plan.questions().get(item).group();
            String place = group != null && (damaged.contains(item) || opening.unavailable().containsAll(plan.groups().get(group).items())) ? group : item;
            reasons.computeIfAbsent(ReportRequest.stored(place), _ -> messages.question(plan, opening.language(), place, 0) + ": "
                    + messages.engine(opening.language(), damaged.contains(item) ? "value.damaged" : "value.unavailable"));
        }
        return reasons;
    }

    private static Set<String> damaged(Opening opening) {
        return opening.record() == null ? Set.of() : opening.record().unreadable();
    }

    /** Paper has no place for "press to read": an operation that waits for a command and was not run is unavailable as well. */
    private Map<String, String> unavailable(FormPlan plan, FormContext context) {
        var reasons = new HashMap<String, String>();
        for (Behaviour.OperationUse use : plan.behaviour().operations().values()) {
            OperationResult result = context.known().results().get(use.name());
            // Rows that were read can lack some as well. A plot says so, because nobody sees that a point is missing.
            boolean isTold = result != null && result.message() != null && (result.state() == OperationResult.State.OK || result.incomplete() != null);
            if (isTold) reasons.put(ReportRequest.unshown(use.name()), result.message());
            if (result == null ? use.onOpen() : result.state() == OperationResult.State.OK) continue;
            String reason = result == null || result.message() == null ? messages.engine(context.known().language(), "operation.failed") : result.message();
            reasons.put(use.name(), reason);
        }
        return reasons;
    }

    private Reports.Report report(Opening opening, ReportCommand command) throws FormRefusal {
        Reports reports = opening.plan().reports();
        Reports.Report report = reports == null || command.report() == null ? null : reports.reports().get(command.report());
        if (report == null || command.selection() != null && report.chosen(command.selection()).isEmpty()) {
            throw new FormRefusal(Code.INVALID, messages.engine(opening.language(), "refusal.invalid"));
        }
        return report;
    }

    private FormRefusal refusal(Opening opening, Code code, String key) {
        return new FormRefusal(code, messages.engine(opening.language(), key));
    }

    private FormRefusal refusal(Opening opening, String key, List<Issue> issues) {
        return new FormRefusal(Code.REPORT, messages.engine(opening.language(), key), issues);
    }
}
