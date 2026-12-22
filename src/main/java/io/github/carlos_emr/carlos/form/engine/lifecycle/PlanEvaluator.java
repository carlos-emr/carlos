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

import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Dependency.Effects;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Applies the rules of a behaviour file to the answers of one editor. The browser applies the same rules while the
 * clinician types; the server repeats them on the revision that it locked and trusts nothing that was sent.
 */
@Service
public class PlanEvaluator {
    private static final int PASSES = 50;
    private static final String NOT_APPLICABLE = "rule.notApplicable";
    private final MessageComposer messages;

    public PlanEvaluator(MessageComposer messages) {
        this.messages = messages;
    }

    /** Failed checks: those that refuse, those that the clinician can confirm, and those that inform. */
    record Findings(List<Issue> errors, List<Issue> questions, List<String> warnings) { }

    /**
     * Carries out what follows from the edits: answers that no longer apply are cleared, equal answers and copies follow,
     * and results are calculated when an input has another value than at opening.
     */
    void settle(Evaluation work) {
        var behaviour = work.plan().behaviour();
        var copies = new HashMap<String, List<Behaviour.Copy>>();
        behaviour.copies().forEach(copy -> copies.computeIfAbsent(copy.to(), _ -> new ArrayList<>()).add(copy));
        var order = new LinkedHashSet<>(behaviour.order());
        order.addAll(copies.keySet());
        order.addAll(behaviour.calculations().keySet());
        // Clearing an answer can change a result, and a result can be what another answer depends on.
        for (int pass = 0; pass < PASSES; pass++) {
            int version = work.current().answers().version();
            work.decided().clear();
            clearWhatNoLongerApplies(work);
            mirror(work);
            for (String item : order) {
                Behaviour.Calculation calculation = behaviour.calculations().get(item);
                for (Place place : work.places(item)) {
                    boolean copied = copies.getOrDefault(item, List.of()).stream().anyMatch(copy -> copy(work, copy, place));
                    if (!copied && calculation != null) calculate(work, calculation, place);
                }
            }
            if (version == work.current().answers().version()) return;
        }
        throw new IllegalStateException("The rules of form " + work.plan().id() + " do not settle");
    }

    private static void clearWhatNoLongerApplies(Evaluation work) {
        for (Behaviour.Dependency dependency : work.plan().behaviour().dependencies()) {
            if (!dependency.clear() || dependency.effect() != Effects.ENABLE && dependency.effect() != Effects.SHOW) continue;
            var now = new Condition(work, work.current(), dependency.when());
            var before = new Condition(work, work.opened(), dependency.when());
            for (String item : dependency.items()) {
                if (work.plan().groups().containsKey(item)) {
                    if (!now.holds(Place.of(item)) && before.holds(Place.of(item))) work.current().answers().setRows(item, List.of());
                    continue;
                }
                for (Place place : work.places(item)) {
                    if (now.holds(place)) continue;
                    if (before.holds(place)) {
                        if (AnswerValues.isRecorded(work.now(place))) work.set(place, Answer.NULL);
                    } else if (work.submitted().containsKey(place)) {
                        // What did not apply at opening is history. It stays, but it cannot be edited either.
                        work.set(place, work.before(place));
                    } else {
                        continue;
                    }
                    work.decided().put(place, NOT_APPLICABLE);
                }
            }
        }
    }

    private static void mirror(Evaluation work) {
        for (Behaviour.Choice choice : work.plan().behaviour().choices()) {
            if (!choice.mirror()) continue;
            for (Place first : work.places(choice.members().getFirst())) {
                List<Place> members = choice.members().stream().map(member -> work.beside(first, member)).toList();
                List<Place> changed = members.stream().filter(work::isChanged).toList();
                if (changed.isEmpty()) continue;
                Place leader = changed.stream().filter(work.submitted()::containsKey).findFirst().orElse(changed.getFirst());
                for (Place member : members) {
                    if (member.equals(leader)) continue;
                    work.set(member, work.now(leader));
                    work.decided().put(member, "rule.mirror");
                }
            }
        }
    }

    /** @return whether the copy is active, so that nothing else decides the answer */
    private static boolean copy(Evaluation work, Behaviour.Copy copy, Place target) {
        if (!new Condition(work, work.current(), copy.when()).holds(target)) return false;
        Place source = work.beside(target, copy.from());
        boolean started = work.isNewRow(target) || !new Condition(work, work.opened(), copy.when()).holds(target);
        if (started || work.isChanged(source)) {
            work.set(target, work.now(source));
        } else if (work.submitted().containsKey(target) && !AnswerValues.unchanged(work.now(target), work.now(source))) {
            // A stored difference is kept until the clinician changes something that the copy depends on.
            work.set(target, work.before(target));
        }
        work.decided().put(target, "rule.copied");
        return true;
    }

    private static void calculate(Evaluation work, Behaviour.Calculation calculation, Place place) {
        if (NOT_APPLICABLE.equals(work.decided().get(place))) return;
        boolean submitted = work.submitted().containsKey(place);
        if (submitted && !calculation.locked()) return;
        Question question = work.question(place);
        Answer before = work.before(place);
        boolean changed = inputsChanged(work, calculation.value(), place);
        if (!submitted && !(changed && calculation.automatic())) {
            // An earlier pass calculated it from an answer that has been cleared since.
            if (work.calculated().remove(place)) work.set(place, before);
            return;
        }
        if (!changed && AnswerValues.sameValue(question, before, work.submitted().get(place))) {
            work.set(place, before);
            return;
        }
        Object value = calculation.value().evaluate(work.scope(work.current(), place));
        Answer result;
        if (value != null) result = AnswerValues.answer(question, value);
        else if (!AnswerValues.isRecorded(before) || "keep".equals(calculation.missing())) result = before;
        else result = "blank".equals(calculation.missing()) ? Answer.BLANK : Answer.NULL;
        // 12 and 12.0 are one result: keep the stored text.
        if (AnswerValues.isRecorded(before) && AnswerValues.sameValue(question, before, result)) result = before;
        work.set(place, result);
        work.calculated().add(place);
        work.decided().put(place, "rule.result");
    }

    /** Compares values and not texts, through derived values. Facts and results of operations do not change in an editor. */
    private static boolean inputsChanged(Evaluation work, Expression expression, Place place) {
        for (Expression.Reference reference : expression.references()) {
            String name = reference.name();
            boolean changed = switch (reference.kind()) {
                case ITEM -> !AnswerValues.same(work.scope(work.opened(), place).item(name), work.scope(work.current(), place).item(name));
                case COLUMN -> !AnswerValues.same(work.opened().column(name), work.current().column(name));
                case GROUP -> !AnswerValues.same(work.opened().rows(name), work.current().rows(name));
                case DERIVED -> inputsChanged(work, work.plan().behaviour().derived().get(name), new Place(place.item(), null));
                default -> false;
            };
            if (changed) return true;
        }
        return false;
    }

    /**
     * Refuses submitted answers that the rules do not allow: another result than the calculation, an edit of a locked or
     * read-only question, or an answer that does not apply.
     */
    List<Issue> verifySubmitted(Evaluation work) {
        var issues = new LinkedHashMap<Place, Issue>();
        Set<String> commandTargets = null;
        for (var edit : work.submitted().entrySet()) {
            Place place = edit.getKey();
            Question question = work.question(place);
            if (!AnswerValues.unchanged(edit.getValue(), work.now(place)) && !AnswerValues.sameValue(question, edit.getValue(), work.now(place))) {
                issues.put(place, issue(work, place, work.decided().getOrDefault(place, "rule.result")));
            } else if (question.readOnly() && work.isChanged(place) && !work.decided().containsKey(place)) {
                if (commandTargets == null) commandTargets = PlanReferences.commandTargets(work.plan());
                if (!commandTargets.contains(place.item())) issues.put(place, issue(work, place, "rule.readOnly"));
            }
        }
        for (Behaviour.Dependency dependency : work.plan().behaviour().dependencies()) {
            if (dependency.effect() != Effects.LOCK) continue;
            var now = new Condition(work, work.current(), dependency.when());
            var before = new Condition(work, work.opened(), dependency.when());
            for (Place place : work.submitted().keySet()) {
                if (!dependency.items().contains(place.item()) && !dependency.items().contains(work.question(place).group())) continue;
                // An answer that was typed before the clinician locked it is a valid edit.
                if (work.isChanged(place) && !work.isNewRow(place) && now.holds(place) && before.holds(place) && !work.decided().containsKey(place)) {
                    issues.putIfAbsent(place, issue(work, place, "rule.locked"));
                }
            }
        }
        return List.copyOf(issues.values());
    }

    /** At most one yes among exclusive answers. A conflict in an old record is refused only when one of them is edited. */
    List<Issue> verifyChoices(Evaluation work) {
        var issues = new ArrayList<Issue>();
        for (Behaviour.Choice choice : work.plan().behaviour().choices()) {
            if (choice.mirror()) continue;
            for (Place first : work.places(choice.members().getFirst())) {
                List<Place> members = choice.members().stream().map(member -> work.beside(first, member)).toList();
                List<Place> chosen = members.stream().filter(member -> Answer.YES.equals(work.now(member))).toList();
                if (chosen.size() < 2 || members.stream().noneMatch(work::isChanged)) continue;
                String names = messages.questions(work.plan(), work.language(), chosen.stream().map(Place::item).toList());
                for (Place member : chosen) {
                    issues.add(new Issue(member.item(), member.row(), null, messages.engine(work.language(), "rule.exclusive", names), false));
                }
            }
        }
        return issues;
    }

    /** Format rules for every answer that differs from the saved revision, whoever changed it. */
    List<Issue> verifyValues(Evaluation work, Answers saved, Answers next) {
        var issues = new ArrayList<Issue>();
        next.values().forEach((item, answer) -> {
            if (!answer.equals(saved.values().get(item))) verifyValue(work, Place.of(item), answer, issues);
        });
        next.rows().forEach((group, rows) -> {
            var before = new HashMap<String, Answers.Row>();
            saved.rows().getOrDefault(group, List.of()).forEach(row -> before.put(row.key(), row));
            for (Answers.Row row : rows) {
                Answers.Row old = before.get(row.key());
                row.values().forEach((item, answer) -> {
                    if (old == null || !answer.equals(old.values().get(item))) verifyValue(work, new Place(item, row.key()), answer, issues);
                });
            }
        });
        return issues;
    }

    private void verifyValue(Evaluation work, Place place, Answer answer, List<Issue> issues) {
        AnswerValues.Broken broken = AnswerValues.broken(work.question(place), answer);
        if (broken != null) {
            issues.add(new Issue(place.item(), place.row(), null, sentence(work, place, "value." + broken.key(), broken.arguments()), false));
        }
    }

    /**
     * Unanswered questions that have to be answered.
     *
     * @param stages {@code save}, {@code complete}, {@code print}: the moments that are happening
     */
    List<Issue> verifyRequired(Evaluation work, Set<String> stages) {
        var issues = new LinkedHashMap<Place, Issue>();
        Set<Place> outside = notApplicable(work.current(), true);
        // The package's own wording explains more than "has to be answered".
        for (Behaviour.Dependency dependency : work.plan().behaviour().dependencies()) {
            if (dependency.effect() != Effects.REQUIRE || Collections.disjoint(dependency.on(), stages)) continue;
            var condition = new Condition(work, work.current(), dependency.when());
            for (String item : dependency.items()) {
                boolean group = work.plan().groups().containsKey(item);
                for (Place place : group ? List.of(Place.of(item)) : work.places(item)) {
                    boolean answered = group ? !work.current().answers().rows(item).isEmpty() : AnswerValues.isRecorded(work.now(place));
                    if (answered || outside.contains(place) || !condition.holds(place)) continue;
                    String message = dependency.message() == null ? sentence(work, place, "rule.required")
                            : messages.text(work.plan(), work.language(), dependency.message(), work.scope(work.current(), place));
                    issues.putIfAbsent(place, new Issue(item, place.row(), null, message, false));
                }
            }
        }
        if (!stages.contains("complete")) return List.copyOf(issues.values());
        for (Question question : work.plan().questions().values()) {
            if (!question.required()) continue;
            for (Place place : work.places(question.linkId())) {
                if (!AnswerValues.isRecorded(work.now(place)) && !outside.contains(place)) issues.putIfAbsent(place, issue(work, place, "rule.required"));
            }
        }
        for (Behaviour.Choice choice : work.plan().behaviour().choices()) {
            if (!choice.required()) continue;
            for (Place first : work.places(choice.members().getFirst())) {
                List<Place> members = choice.members().stream().map(member -> work.beside(first, member)).filter(member -> !outside.contains(member)).toList();
                if (members.isEmpty() || members.stream().anyMatch(member -> Answer.YES.equals(work.now(member)))) continue;
                String label = choice.label() == null ? messages.questions(work.plan(), work.language(), choice.members())
                        : messages.text(work.plan(), work.language(), choice.label(), work.scope(work.current(), first));
                Place shown = members.getFirst();
                issues.putIfAbsent(shown, new Issue(shown.item(), shown.row(), null, messages.engine(work.language(), "rule.requiredChoice", label), false));
            }
        }
        return List.copyOf(issues.values());
    }

    /** Runs the checks of these moments. A check without a value passes: missing answers are the business of requirements. */
    Findings check(Evaluation work, Set<String> stages) {
        var findings = new Findings(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (Behaviour.Check check : work.plan().behaviour().checks()) {
            if (Collections.disjoint(check.on(), stages)) continue;
            String group = rowGroup(work.plan(), check.valid());
            List<String> rows = group == null ? Collections.singletonList(null)
                    : work.current().answers().rows(group).stream().map(Answers.Row::key).toList();
            for (String row : rows) {
                if (check.editedOnly() && !check.items().isEmpty() && check.items().stream().noneMatch(item -> isChanged(work, item, group, row))) continue;
                EvaluationContext scope = row == null ? work.current() : work.current().inRow(group, row);
                if (!Boolean.FALSE.equals(check.valid().evaluate(scope))) continue;
                String message = messages.text(work.plan(), work.language(), check.message(), scope);
                if (row != null) message = messages.engine(work.language(), "question.row", message, rows.indexOf(row) + 1);
                switch (check.severity()) {
                    case ERROR -> {
                        if (check.items().isEmpty()) findings.errors().add(new Issue(null, check.id(), message, false));
                        for (String item : check.items()) {
                            findings.errors().add(new Issue(item, inGroup(work.plan(), item, group) ? row : null, check.id(), message, false));
                        }
                    }
                    case CONFIRM -> findings.questions().add(new Issue(check.items().isEmpty() ? null : check.items().getFirst(), row, check.id(), message, true));
                    case WARNING -> findings.warnings().add(message);
                }
            }
        }
        return findings;
    }

    private static boolean isChanged(Evaluation work, String item, String group, String row) {
        return row != null && inGroup(work.plan(), item, group) ? work.isChanged(new Place(item, row)) : work.isChanged(item);
    }

    private static boolean inGroup(FormPlan plan, String item, String group) {
        Question question = plan.questions().get(item);
        return group != null && question != null && group.equals(question.group());
    }

    /** Questions with a recorded answer that the form does not show at the moment. */
    List<String> hidden(FormContext context) {
        var work = new Evaluation(context, context, Map.of());
        return notApplicable(context, false).stream().filter(place -> work.question(place) != null && AnswerValues.isRecorded(work.now(place)))
                .map(Place::item).distinct().toList();
    }

    /** Questions outside the form as it is answered now. {@code disabled}: include those that are shown but not enabled. */
    private static Set<Place> notApplicable(FormContext context, boolean disabled) {
        var work = new Evaluation(context, context, Map.of());
        var found = new LinkedHashSet<Place>();
        for (FormPlan.Page page : work.plan().pages()) {
            if (page.when() == null || Boolean.TRUE.equals(page.when().evaluate(context))) continue;
            work.plan().questions().values().stream().filter(question -> page.id().equals(question.page()))
                    .forEach(question -> found.addAll(work.places(question.linkId())));
        }
        for (Behaviour.Dependency dependency : work.plan().behaviour().dependencies()) {
            if (dependency.effect() != Effects.SHOW && !(disabled && dependency.effect() == Effects.ENABLE)) continue;
            var condition = new Condition(work, context, dependency.when());
            for (String item : dependency.items()) {
                var group = work.plan().groups().get(item);
                if (group == null) {
                    work.places(item).stream().filter(place -> !condition.holds(place)).forEach(found::add);
                } else if (!condition.holds(Place.of(item))) {
                    found.add(Place.of(item));
                    group.items().forEach(member -> found.addAll(work.places(member)));
                }
            }
        }
        return found;
    }

    /**
     * Prefilled answers that are not saved yet also hold back the results that were calculated from nothing else.
     *
     * @param waiting link ids that are not saved yet; results are added
     */
    void holdBack(Evaluation work, Collection<String> waiting) {
        if (waiting.isEmpty()) return;
        for (String item : work.plan().behaviour().order()) {
            Behaviour.Calculation calculation = work.plan().behaviour().calculations().get(item);
            if (calculation == null || work.submitted().containsKey(Place.of(item)) || work.isChanged(item)) continue;
            var recorded = new HashSet<String>();
            collectRecorded(work, calculation.value(), recorded);
            if (!recorded.isEmpty() && waiting.containsAll(recorded)) waiting.add(item);
        }
    }

    private static void collectRecorded(Evaluation work, Expression expression, Set<String> found) {
        for (Expression.Reference reference : expression.references()) {
            switch (reference.kind()) {
                case DERIVED -> collectRecorded(work, work.plan().behaviour().derived().get(reference.name()), found);
                case ITEM -> {
                    if (AnswerValues.isRecorded(work.current().answers().get(reference.name()))) found.add(reference.name());
                }
                case COLUMN, GROUP -> found.add(reference.name());
                default -> { }
            }
        }
    }

    /** Repeating group whose rows an expression is evaluated for, null when it is evaluated once. */
    static String rowGroup(FormPlan plan, Expression expression) {
        if (expression == null) return null;
        return expression.references().stream().filter(reference -> reference.kind() == Kind.ITEM).map(reference -> plan.questions().get(reference.name()))
                .filter(question -> question != null && question.group() != null).map(Question::group).findFirst().orElse(null);
    }

    private Issue issue(Evaluation work, Place place, String rule) {
        return new Issue(place.item(), place.row(), null, sentence(work, place, rule), false);
    }

    /** Every rule text starts with the name of the question as its first argument. */
    private String sentence(Evaluation work, Place place, String key, Object... arguments) {
        var all = new ArrayList<Object>();
        all.add(messages.question(work.plan(), work.language(), place.item(), work.question(place) == null ? 0 : work.number(place)));
        Collections.addAll(all, arguments);
        return messages.engine(work.language(), key, all.toArray());
    }

    /** One condition for many questions: evaluated once, or once for each row. A missing condition counts as false. */
    private static final class Condition {
        private final Evaluation work;
        private final FormContext context;
        private final Expression when;
        private final Map<String, Boolean> known = new HashMap<>();

        private Condition(Evaluation work, FormContext context, Expression when) {
            this.work = work;
            this.context = context;
            this.when = when;
        }

        private boolean holds(Place place) {
            if (when == null) return true;
            String row = place.row() == null ? "" : place.row();
            Boolean value = known.get(row);
            if (value == null) {
                value = Boolean.TRUE.equals(when.evaluate(work.scope(context, place)));
                known.put(row, value);
            }
            return value;
        }
    }
}
