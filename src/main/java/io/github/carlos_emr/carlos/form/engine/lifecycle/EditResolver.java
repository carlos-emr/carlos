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
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Puts the changes of the browser on top of the answers that the editor was opened with, and lets the rules follow. */
@Service
public class EditResolver {
    static final String NEW_ROW = "new-";
    private final PlanEvaluator evaluator;
    private final MessageComposer messages;

    public EditResolver(PlanEvaluator evaluator, MessageComposer messages) {
        this.evaluator = evaluator;
        this.messages = messages;
    }

    /**
     * @param work answers at opening and now, with all rules applied
     * @param window the same compared with what the window was opened with, over all saves
     * @param issues edits that the rules refuse
     * @param edited something is different from what was opened
     */
    record Resolved(Evaluation work, Evaluation window, List<Issue> issues, boolean edited) { }

    /**
     * @param refresh questions whose offered chart value the clinician accepted
     * @throws FormRefusal {@code INVALID} for a request that no form page can send
     */
    Resolved resolve(Opening opening, AnswerPatch patch, Collection<String> refresh, String page) throws FormRefusal {
        FormPlan plan = opening.plan();
        Answers shown = opening.shown();
        var state = new AnswerState(shown);
        var submitted = new LinkedHashMap<Place, Answer>();
        var issues = new ArrayList<Issue>();
        for (var edit : patch.values().entrySet()) {
            Question question = plan.questions().get(edit.getKey());
            if (question == null || question.group() != null) throw invalid(opening);
            if (submit(Place.of(edit.getKey()), shown.values().get(edit.getKey()), edit.getValue(), opening, submitted)) {
                state.set(edit.getKey(), submitted.get(Place.of(edit.getKey())));
            }
        }
        for (var change : patch.rows().entrySet()) rows(opening, change.getKey(), change.getValue(), state, submitted, issues);
        for (String item : refresh) {
            Answer chart = opening.refresh().get(item);
            if (chart == null) throw invalid(opening);
            Answer sent = patch.values().get(item);
            // What the clinician typed after accepting the chart value is newer, also when it is the answer from before.
            if (sent == null) state.set(item, chart);
            // An earlier page sends the accepted value among the changes as well. Where nobody can type, exactly this value is not an edit.
            else if (plan.questions().get(item).readOnly() && AnswerValues.unchanged(chart, sent)) submitted.remove(Place.of(item));
        }
        // One limit for the whole recalculation of this request.
        var limit = new WorkLimit();
        var known = opening.known(page, limit);
        var work = new Evaluation(new FormContext(known, new AnswerState(shown)), new FormContext(known, state), submitted, opening.renewed(),
                opening.outdated());
        evaluator.settle(work);
        submitted.forEach((place, answer) -> {
            if (opening.unavailable().contains(place.item()) && work.isChanged(place)) {
                issues.add(new Issue(place.item(), place.row(), null, messages.engine(opening.language(), "storage.not_available",
                        messages.question(plan, opening.language(), place.item(), work.number(place))), false));
            }
        });
        issues.addAll(evaluator.verifySubmitted(work));
        issues.addAll(evaluator.verifyChoices(work));
        boolean edited = work.isChanged() || submitted.keySet().stream().anyMatch(place -> opening.waiting().containsKey(place.item()));
        return new Resolved(work, work.since(opening.window().opened(), opening.window().given()), issues, edited);
    }

    /**
     * Notes an answer that the clinician gave. One that was sent although it is not different counts only where that says
     * something: it confirms a waiting answer, or it stands in place of a result that would be calculated otherwise.
     *
     * @return whether it differs from the answer before
     */
    private static boolean submit(Place place, Answer before, Answer edit, Opening opening, Map<Place, Answer> submitted) {
        Answer answer = edit.isRecorded() ? AnswerValues.written(opening.plan().questions().get(place.item()), before, edit) : Answer.NULL;
        if (!AnswerValues.unchanged(before, answer)) {
            submitted.put(place, answer);
            return true;
        }
        Behaviour.Calculation calculation = opening.plan().behaviour().calculations().get(place.item());
        boolean typedOver = calculation != null && calculation.automatic() && !calculation.locked();
        if (typedOver || place.row() == null && opening.waiting().containsKey(place.item())) submitted.put(place, before == null ? answer : before);
        return false;
    }

    private void rows(Opening opening, String name, List<Answers.Row> sent, AnswerState state, Map<Place, Answer> submitted, List<Issue> issues)
            throws FormRefusal {
        FormPlan.Group group = opening.plan().groups().get(name);
        if (group == null) throw invalid(opening);
        int before = state.rows(name).size();
        var next = new ArrayList<Answers.Row>();
        var keys = new HashSet<String>();
        for (Answers.Row row : sent) {
            Answers.Row old = state.row(name, row.key());
            if (!keys.add(row.key()) || old == null && !row.key().startsWith(NEW_ROW) || !group.items().containsAll(row.values().keySet())) throw invalid(opening);
            Map<String, Answer> values = new LinkedHashMap<>(old == null ? Map.of() : old.values());
            row.values().forEach((item, edit) -> {
                var place = new Place(item, row.key());
                if (submit(place, values.get(item), edit, opening, submitted)) values.put(item, submitted.get(place));
            });
            next.add(new Answers.Row(row.key(), values));
        }
        if (group.maximum() > 0 && next.size() > group.maximum() && next.size() > before) {
            issues.add(new Issue(name, null, messages.engine(opening.language(), "rule.rows",
                    messages.question(opening.plan(), opening.language(), name, 0), group.maximum()), false));
        }
        state.setRows(name, next);
    }

    /**
     * What a save writes of these answers. A suggested one that is still waiting stays out, and one that has no place at
     * this site as well: the revision keeps what it had there.
     */
    static Answers without(Answers answers, Answers saved, Set<String> waiting) {
        if (waiting.isEmpty()) return answers;
        var values = keep(answers.values(), saved.values(), waiting);
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        answers.rows().forEach((group, list) -> {
            var before = new HashMap<String, Answers.Row>();
            saved.rows().getOrDefault(group, List.of()).forEach(row -> before.put(row.key(), row));
            rows.put(group, list.stream().map(row -> new Answers.Row(row.key(),
                    keep(row.values(), before.containsKey(row.key()) ? before.get(row.key()).values() : Map.of(), waiting))).toList());
        });
        return new Answers(values, rows);
    }

    private static Map<String, Answer> keep(Map<String, Answer> now, Map<String, Answer> saved, Set<String> items) {
        if (Collections.disjoint(now.keySet(), items)) return now;
        var values = new LinkedHashMap<>(now);
        for (String item : items) {
            if (saved.containsKey(item)) values.put(item, saved.get(item));
            else values.remove(item);
        }
        return values;
    }

    private FormRefusal invalid(Opening opening) {
        return new FormRefusal(Code.INVALID, messages.engine(opening.language(), "refusal.invalid"));
    }
}
