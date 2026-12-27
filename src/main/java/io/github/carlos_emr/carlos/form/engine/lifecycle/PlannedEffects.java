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
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * The entries in other parts of the chart that follow from one save. It is decided before anything is written, so that the
 * clinician can be asked, and a repeated request finds the same.
 *
 * @param run steps to carry out, in the order of the package
 * @param entered those of {@code run} whose contents the clinician entered or changed since they were last written. The others
 *                only repeat what the record said when it was opened
 * @param unknown steps that this save should carry out, but nobody knows whether or with what, or the user has no right to it
 * @param reasons for each effect of an unknown step the state of the operation that is missing
 * @param unreadable for some of them the question whose stored answer nobody can read
 * @param forbidden those effects of them that only this user cannot carry out
 * @param waiting effects that would be carried out with these answers, but belong to another submission
 */
record PlannedEffects(List<Step> run, Set<Step> entered, List<Step> unknown, Map<String, Missing> reasons,
                      Map<String, String> unreadable, Set<String> forbidden, List<EffectState> waiting) {
    /**
     * @param stored answers of the save, for which the conditions and contents are evaluated
     * @param shown the same edits with everything that the window shows, to find out what was edited
     * @param submission null for a save by the timer, which never writes to the chart
     * @param mayWrite whether the user has the right to it
     * @param name what an effect is called
     * @param unreadable answers behind its contents that nobody can read
     */
    static PlannedEffects of(Evaluation stored, Evaluation shown, Window window, String submission, Predicate<Behaviour.Effect> mayWrite,
                             Function<Behaviour.Effect, String> name, BiFunction<Behaviour.Effect, FormContext, OperationRunner.Unreadable> unreadable) {
        FormPlan plan = stored.plan();
        var run = new ArrayList<Step>();
        var entered = new LinkedHashSet<Step>();
        var unknown = new ArrayList<Step>();
        var reasons = new LinkedHashMap<String, Missing>();
        var damaged = new LinkedHashMap<String, String>();
        var forbidden = new LinkedHashSet<String>();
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
                Evaluation since = compared.computeIfAbsent(window.since(step), earlier -> shown.since(earlier, window.given()));
                List<String> edited = effect.edited().stream().filter(item -> PlanEvaluator.isChanged(since, item, group, row)).toList();
                if (effect.edited().isEmpty() ? !now && !since.isChanged() : edited.isEmpty()) continue;
                FormContext scope = row == null ? stored.current() : stored.current().inRow(group, row);
                Missing missing = stored.unavailable(stored.current(), effect.when(), row);
                // An answer that nobody can read is not an empty one: an entry that is not made because of it would be missed by nobody.
                Set<String> lost = scope.unreadable(effect.when());
                if (missing == null && !lost.isEmpty()) missing = Missing.UNREADABLE;
                if (missing == null && effect.when() != null && !Boolean.TRUE.equals(effect.when().evaluate(scope))) continue;
                if (missing == null) missing = Missing.worst(contents.stream().map(value -> stored.unavailable(stored.current(), value, row)));
                if (missing == null) {
                    lost = unreadable.apply(effect, scope).needed();
                    if (!lost.isEmpty()) missing = Missing.UNREADABLE;
                }
                if (!now) {
                    waits = true;
                    left.addAll(effect.edited().isEmpty() ? PlanEvaluator.named(plan, List.of(), all.toArray(Expression[]::new)).stream()
                            .filter(item -> PlanEvaluator.isChanged(since, item, group, row)).toList() : edited);
                } else if (missing == null && !mayWrite.test(effect)) {
                    unknown.add(step);
                    forbidden.add(effect.id());
                    reasons.putIfAbsent(effect.id(), Missing.DENIED);
                } else if (missing == null) {
                    run.add(step);
                    if (written.isEmpty() || written.stream().anyMatch(item -> PlanEvaluator.isChanged(since, item, group, row))) entered.add(step);
                } else {
                    unknown.add(step);
                    lost.stream().findFirst().or(() -> behind(scope, all)).ifPresent(item -> damaged.putIfAbsent(effect.id(), item));
                    reasons.merge(effect.id(), missing, (one, two) -> Missing.worst(Stream.of(one, two)));
                }
            }
            if (waits) waiting.add(new EffectState(effect.id(), name.apply(effect), "waiting", effect.submissions(), List.copyOf(left)));
        }
        return new PlannedEffects(run, entered, unknown, reasons, damaged, forbidden, waiting);
    }

    /** An answer that nobody can read behind the results that an effect needs. */
    private static Optional<String> behind(FormContext scope, List<Expression> needed) {
        FormPlan plan = scope.known().plan();
        return PlanEvaluator.named(plan, List.of(), needed.toArray(Expression[]::new)).stream()
                .flatMap(item -> PlanIndex.of(plan).sources().getOrDefault(item, Set.of()).stream()).filter(scope::isUnreadable).map(Expression.Reference::name).findFirst();
    }

    /** Questions with which an effect is explained: those that the entry is made of, or else those that it follows from. */
    static List<String> about(FormPlan plan, Behaviour.Effect effect) {
        var contents = new ArrayList<Expression>();
        collect(effect.input().values(), contents);
        List<String> made = PlanEvaluator.named(plan, List.of(), contents.toArray(Expression[]::new));
        return made.isEmpty() ? PlanEvaluator.named(plan, plan.questions().keySet().stream().filter(effect.edited()::contains).toList(), effect.when()) : made;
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
        return new PlannedEffects(join(earlier.run, run, first, Step::effect), new LinkedHashSet<>(join(earlier.entered, entered, first, Step::effect)),
                join(earlier.unknown, unknown, first, Step::effect), join(earlier.reasons, reasons, first), join(earlier.unreadable, unreadable, first),
                new LinkedHashSet<>(join(earlier.forbidden, forbidden, first, Function.identity())), join(earlier.waiting, waiting, first, EffectState::id));
    }

    private static <T> List<T> join(Collection<T> earlier, Collection<T> later, Set<String> first, Function<T, String> effect) {
        return Stream.concat(earlier.stream().filter(each -> first.contains(effect.apply(each))),
                later.stream().filter(each -> !first.contains(effect.apply(each)))).toList();
    }

    private static <T> Map<String, T> join(Map<String, T> earlier, Map<String, T> later, Set<String> first) {
        var all = new LinkedHashMap<>(later);
        all.keySet().removeAll(first);
        earlier.forEach((effect, value) -> {
            if (first.contains(effect)) all.put(effect, value);
        });
        return all;
    }

    /** Everything that needs no further attention once this save is committed. */
    Set<Step> handled() {
        var all = new LinkedHashSet<>(run);
        all.addAll(unknown);
        return all;
    }
}
