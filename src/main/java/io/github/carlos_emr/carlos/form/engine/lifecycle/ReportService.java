/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
import java.util.List;
import java.util.Map;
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
        Opening opening = opener.open(user, new OpenRequest(command.formId(), command.demographicNo(), command.record(), command.source(), null, null, null,
                Map.of(), true)).opening();
        if (opening.record() == null) throw records.notFound(user);
        Reports.Report report = report(opening, command);
        var context = new FormContext(opening.known(null, new WorkLimit()), new AnswerState(opening.stored()));
        return render(opening, report, command.selection(), context, remarks(opening, opening.outdated().keySet(), Set.of(), Set.of(), opening.stored()), false);
    }

    byte[] unsaved(LoggedInInfo user, Editor editor, ReportCommand command) throws FormRefusal {
        Opening opening = editor.opening();
        // The address and the editor must be the same form and patient.
        if (!opening.plan().id().equals(command.formId()) || opening.demographicNo() != command.demographicNo()) throw records.notFound(user);
        records.requireAccess(user, opening.demographicNo(), opening.plan().right(), "r");
        if (!records.mayRead(user, opening.demographicNo(), opening.plan(), opening.record())) throw records.denied(user);
        Reports.Report report = report(opening, command);
        var resolved = edits.resolve(opening, command.patch() == null ? AnswerPatch.NONE : command.patch(), command.refresh(), null);
        var answers = resolved.work().current().answers().answers();
        // The checks and the paper have the day of printing.
        Evaluation now = resolved.work().on(opening.today(clock));
        boolean unsaved = opening.record() == null || !answers.equals(opening.stored());
        if (unsaved && !report.showsUnsaved()) throw refusal(opening, "refusal.reportUnsaved", List.of());
        // A withdrawn release still prints what was saved with it, but no new paper is made with it.
        if (unsaved) records.requireUsable(opening.plan(), user, opening.language());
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
        Set<String> suggested = SaveService.suggested(opening, resolved.work()).keySet();
        var remarks = remarks(opening, resolved.work().outdated().keySet(), suggested, evaluator.waitingResults(resolved.work(), suggested), answers);
        // An empty new form is paper to write on. It holds nothing that anybody could take for a saved answer.
        boolean untouched = opening.record() == null && (command.patch() == null || command.patch().isEmpty()) && command.refresh().isEmpty();
        return render(opening, report, command.selection(), now.current(), remarks, unsaved && !untouched);
    }

    /** What the page says beside an answer that is not an ordinary one. The paper has to say it as well. */
    private Map<Cell, String> remarks(Opening opening, Set<Place> outdated, Set<String> suggested, Set<String> madeOfSuggested, Answers answers) {
        var remarks = new HashMap<Cell, String>();
        var state = new AnswerState(answers);
        madeOfSuggested.forEach(item -> remark(remarks, opening, state, Place.of(item), "answer.suggestedResult", null));
        suggested.forEach(item -> remark(remarks, opening, state, Place.of(item), "answer.suggested", null));
        outdated.forEach(place -> remark(remarks, opening, state, place, "answer.notRecalculated", "answer.notCalculated"));
        Set<String> damaged = opening.record() == null ? Set.of() : opening.record().unreadable();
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

    private ReportRequest.Kept kept(StoredRecord.Undisplayed value, String language) {
        return new ReportRequest.Kept(value.label() == null ? value.column() : value.label(),
                value.noDate() ? messages.engine(language, "value.noDate", value.text()) : value.text(), value.group() == KeptGroup.DETAILS);
    }

    private byte[] render(Opening opening, Reports.Report report, String selection, FormContext context, Map<Cell, String> remarks, boolean unsaved)
            throws FormRefusal {
        StoredRecord record = opening.record();
        List<ReportRequest.Kept> undisplayed = record == null ? List.of() : record.undisplayed().stream().map(each -> kept(each, opening.language())).toList();
        FormPlan plan = opening.plan();
        try {
            Map<String, String> unavailable = unavailable(plan, context);
            if (record != null) unavailable.putAll(damaged(plan, record.unreadable(), opening.language()));
            return renderer.render(new ReportRequest(plan, report.id(), selection, context.answers().answers(), context, undisplayed, unavailable, remarks,
                    unsaved, opening.language()));
        } catch (ReportRefused refused) {
            throw new FormRefusal(Code.REPORT, refused.getMessage(), refused.items().stream()
                    .map(item -> new Issue(item, null, messages.question(plan, opening.language(), item, 0), false)).toList());
        }
    }

    /** A list whose text is damaged has no rows, which a condition or a check must not take for "none". */
    private Map<String, String> damaged(FormPlan plan, Set<String> questions, String language) {
        var reasons = new HashMap<String, String>();
        for (String item : questions) {
            String group = plan.questions().get(item).group();
            String place = group == null ? item : group;
            reasons.computeIfAbsent(ReportRequest.stored(place), _ -> messages.question(plan, language, place, 0) + ": " + messages.engine(language, "value.damaged"));
        }
        return reasons;
    }

    /** Paper has no place for "press to read": an operation that waits for a command and was not run is unavailable as well. */
    private Map<String, String> unavailable(FormPlan plan, FormContext context) {
        var reasons = new HashMap<String, String>();
        for (Behaviour.OperationUse use : plan.behaviour().operations().values()) {
            OperationResult result = context.known().results().get(use.name());
            if (result != null && result.remark() != null) reasons.put(ReportRequest.withheld(use.name()), result.message());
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

    private FormRefusal refusal(Opening opening, String key, List<Issue> issues) {
        return new FormRefusal(Code.REPORT, messages.engine(opening.language(), key), issues);
    }
}
