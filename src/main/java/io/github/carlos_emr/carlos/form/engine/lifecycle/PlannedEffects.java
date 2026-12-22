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

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome.EffectState;
import io.github.carlos_emr.carlos.form.engine.lifecycle.Window.Step;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The entries in other parts of the chart that follow from one save. It is decided before anything is written, so that the
 * clinician can be asked, and a repeated request finds the same.
 *
 * @param run steps to carry out, in the order of the package
 * @param entered those of {@code run} whose contents the clinician entered or changed since they were last written. The others
 *                only repeat what the record said when it was opened
 * @param unknown steps that this save should carry out, but nobody knows whether or with what
 * @param reasons for each effect of an unknown step the state of the operation that is missing
 * @param waiting effects that would be carried out with these answers, but belong to another submission
 */
record PlannedEffects(List<Step> run, Set<Step> entered, List<Step> unknown, Map<String, Missing> reasons, List<EffectState> waiting) {
    /**
     * @param stored answers of the save, for which the conditions and contents are evaluated
     * @param shown the same edits with everything that the window shows, to find out what was edited
     * @param submission null for a save by the timer, which never writes to the chart
     */
    static PlannedEffects of(Evaluation stored, Evaluation shown, Window window, String submission) {
        FormPlan plan = stored.plan();
        var run = new ArrayList<Step>();
        var entered = new LinkedHashSet<Step>();
        var unknown = new ArrayList<Step>();
        var reasons = new LinkedHashMap<String, Missing>();
        var waiting = new ArrayList<EffectState>();
        var compared = new HashMap<Answers, Evaluation>();
        for (Behaviour.Effect effect : plan.behaviour().effects()) {
            boolean now = submission != null && effect.submissions().contains(submission);
            var contents = new ArrayList<Expression>();
            collect(effect.input().values(), contents);
            var all = new ArrayList<>(contents);
            if (effect.when() != null) all.add(effect.when());
            String group = PlanEvaluator.rowGroup(plan, effect.edited());
            List<String> written = PlanEvaluator.named(plan, List.of(), contents.toArray(Expression[]::new));
            var left = new LinkedHashSet<String>();
            boolean waits = false;
            for (String row : rows(stored, group)) {
                var step = new Step(effect.id(), row == null ? null : group, row);
                Evaluation since = compared.computeIfAbsent(window.since(step), shown::since);
                List<String> edited = effect.edited().stream().filter(item -> PlanEvaluator.isChanged(since, item, group, row)).toList();
                if (effect.edited().isEmpty() ? !now && !since.isChanged() : edited.isEmpty()) continue;
                Missing missing = stored.unavailable(stored.current(), effect.when(), row);
                var scope = row == null ? stored.current() : stored.current().inRow(group, row);
                if (missing == null && effect.when() != null && !Boolean.TRUE.equals(effect.when().evaluate(scope))) continue;
                if (missing == null) missing = Missing.worst(contents.stream().map(value -> stored.unavailable(stored.current(), value, row)));
                if (!now) {
                    waits = true;
                    left.addAll(effect.edited().isEmpty() ? PlanEvaluator.named(plan, List.of(), all.toArray(Expression[]::new)).stream()
                            .filter(item -> PlanEvaluator.isChanged(since, item, group, row)).toList() : edited);
                } else if (missing == null) {
                    run.add(step);
                    if (written.isEmpty() || written.stream().anyMatch(item -> PlanEvaluator.isChanged(since, item, group, row))) entered.add(step);
                } else {
                    unknown.add(step);
                    reasons.merge(effect.id(), missing, (one, two) -> Missing.worst(Stream.of(one, two)));
                }
            }
            if (waits) waiting.add(new EffectState(effect.id(), "waiting", effect.submissions(), List.copyOf(left)));
        }
        return new PlannedEffects(run, entered, unknown, reasons, waiting);
    }

    /** One entry for each present row, or a single null when the effect is carried out once. */
    private static List<String> rows(Evaluation work, String group) {
        return group == null ? Collections.singletonList(null) : work.current().answers().rows(group).stream().map(Answers.Row::key).toList();
    }

    private static void collect(Collection<?> bound, List<Expression> found) {
        for (Object value : bound) {
            if (value instanceof Expression expression) found.add(expression);
            else if (value instanceof Map<?, ?> nested) collect(nested.values(), found);
        }
    }

    /**
     * @param earlier the same decision before some answers were given by a write
     * @param first the effects that have given them. They were carried out as it was decided then
     */
    PlannedEffects after(PlannedEffects earlier, Set<String> first) {
        var states = new LinkedHashMap<>(reasons);
        states.keySet().removeAll(first);
        earlier.reasons.forEach((effect, state) -> {
            if (first.contains(effect)) states.put(effect, state);
        });
        return new PlannedEffects(join(earlier.run, run, first, Step::effect), new LinkedHashSet<>(join(earlier.entered, entered, first, Step::effect)),
                join(earlier.unknown, unknown, first, Step::effect), states, join(earlier.waiting, waiting, first, EffectState::id));
    }

    private static <T> List<T> join(Collection<T> earlier, Collection<T> later, Set<String> first, Function<T, String> effect) {
        return Stream.concat(earlier.stream().filter(each -> first.contains(effect.apply(each))),
                later.stream().filter(each -> !first.contains(effect.apply(each)))).toList();
    }

    /** Everything that needs no further attention once this save is committed. */
    Set<Step> handled() {
        var all = new LinkedHashSet<>(run);
        all.addAll(unknown);
        return all;
    }
}
