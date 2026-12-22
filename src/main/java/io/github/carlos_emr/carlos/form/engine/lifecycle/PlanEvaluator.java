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
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Dependency.Effects;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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
    /** Start of the id with which the clinician accepts that a result was not calculated. No check id contains a colon. */
    static final String CALCULATION = "calculation:";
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
        // Whether an answer still applies can depend on a result, so nothing is cleared before the results are known.
        follow(work, order, copies);
        // Clearing an answer can change a result, and a result can be what another answer depends on.
        for (int pass = 0; pass < PASSES; pass++) {
            int version = work.current().answers().version();
            work.decided().clear();
            work.unresolved().clear();
            clearWhatNoLongerApplies(work);
            follow(work, order, copies);
            if (version == work.current().answers().version()) return;
        }
        throw new IllegalStateException("The rules of form " + work.plan().id() + " do not settle");
    }

    private static void follow(Evaluation work, Collection<String> order, Map<String, List<Behaviour.Copy>> copies) {
        mirror(work);
        for (String item : order) {
            Behaviour.Calculation calculation = work.plan().behaviour().calculations().get(item);
            for (Place place : work.places(item)) {
                boolean copied = copies.getOrDefault(item, List.of()).stream().anyMatch(copy -> copy(work, copy, place));
                if (!copied && calculation != null) calculate(work, calculation, place);
            }
        }
    }

    private static void clearWhatNoLongerApplies(Evaluation work) {
        for (Behaviour.Dependency dependency : work.plan().behaviour().dependencies()) {
            if (!dependency.clear() || dependency.effect() == Effects.LOCK) continue;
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
                    } else if (work.submitted().containsKey(place) && AnswerValues.isRecorded(work.submitted().get(place))) {
                        // What did not apply at opening is history. It stays, and it cannot be replaced by another answer.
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
        var condition = copy.when() == null ? Set.<Expression.Reference>of() : copy.when().references();
        if (work.isTouched(condition, target) || work.isChanged(source) || !new Condition(work, work.opened(), copy.when()).holds(target)) {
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
        OperationResult.State unavailable = submitted || calculation.automatic() ? unavailable(work, calculation.value(), place) : null;
        // The clinician may type another value than the calculated one. An empty answer does not replace a result that is unavailable.
        if (submitted && !calculation.locked() && (unavailable == null || AnswerValues.isRecorded(work.submitted().get(place)))) return;
        Question question = work.question(place);
        Set<Expression.Reference> sources = PlanIndex.of(work.plan()).sources().get(calculation.item());
        Answer before = work.before(place);
        boolean touched = work.isTouched(sources, place);
        boolean waiting = unavailable != null && (touched || work.isNewRecord());
        if (!submitted && !waiting && !(touched && calculation.automatic())) {
            // An earlier pass calculated it from an answer that has been cleared since.
            if (work.calculated().remove(place)) work.set(place, before);
            return;
        }
        if (!touched && submitted && AnswerValues.sameValue(question, before, work.submitted().get(place))) {
            work.set(place, before);
            return;
        }
        Object value = null;
        if (unavailable != null && work.hasInput(sources, place)) {
            // An earlier result is not a result of these answers, and a missing one is not zero. The save asks about both.
            work.set(place, before);
            work.unresolved().put(place, unavailable);
            work.decided().put(place, "rule.unavailable." + unavailable.name().toLowerCase(Locale.ROOT));
            return;
        } else if (unavailable == null) {
            value = calculation.value().evaluate(work.scope(work.current(), place));
        }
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

    /**
     * State of an operation without which this expression has no meaning, null when there is none. An operation that was
     * never loaded is a missing value and not a failure. {@code FAILED} comes first, because trying again can help.
     */
    private static OperationResult.State unavailable(Evaluation work, Expression expression, Place place) {
        OperationResult.State found = null;
        for (Expression.Reference reference : expression.references()) {
            String name = reference.name();
            OperationResult.State state = switch (reference.kind()) {
                case RESULT -> {
                    OperationResult result = work.current().known().results().get(name);
                    yield result == null || result.state() == OperationResult.State.OK ? null : result.state();
                }
                case DERIVED -> unavailable(work, work.plan().behaviour().derived().get(name), Place.of(place.item()));
                case ITEM -> work.unresolved().get(work.beside(place, name));
                case COLUMN -> work.places(name).stream().map(work.unresolved()::get).filter(Objects::nonNull).findFirst().orElse(null);
                default -> null;
            };
            if (state == OperationResult.State.FAILED) return state;
            if (state != null) found = state;
        }
        return found;
    }

    /** One question for each result that could not be calculated. Its id covers every row. */
    List<Issue> unresolved(Evaluation work) {
        return work.unresolved().entrySet().stream().map(entry -> new Issue(entry.getKey().item(), entry.getKey().row(),
                CALCULATION + entry.getKey().item(), sentence(work, entry.getKey(), "rule.unavailable." + entry.getValue().name().toLowerCase(Locale.ROOT)), true)).toList();
    }

    /**
     * Refuses submitted answers that the rules do not allow: another result than the calculation, an edit of a locked or
     * read-only question, or an answer that does not apply.
     */
    List<Issue> verifySubmitted(Evaluation work) {
        var issues = new LinkedHashMap<Place, Issue>();
        for (var edit : work.submitted().entrySet()) {
            Place place = edit.getKey();
            Question question = work.question(place);
            if (!AnswerValues.unchanged(edit.getValue(), work.now(place)) && !AnswerValues.sameValue(question, edit.getValue(), work.now(place))) {
                issues.put(place, issue(work, place, work.decided().getOrDefault(place, "rule.result")));
            } else if (question.readOnly() && work.isChanged(place) && !work.decided().containsKey(place)) {
                if (!PlanIndex.of(work.plan()).commandTargets().contains(place.item())) issues.put(place, issue(work, place, "rule.readOnly"));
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

    /** Answers that have no place in the storage of this record. */
    List<Issue> notStorable(Evaluation work, List<StoreRefusal.Item> items) {
        return items.stream().map(item -> {
            var place = new Place(item.linkId(), item.rowKey());
            return new Issue(place.item(), place.row(), null, sentence(work, place, "storage." + item.reason().name().toLowerCase(Locale.ROOT)), false);
        }).toList();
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
            String group = rowGroup(work.plan(), check.items(), check.valid());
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
                    default -> throw new IllegalStateException("Unknown severity of check " + check.id());
                }
            }
        }
        return findings;
    }

    static boolean isChanged(Evaluation work, String item, String group, String row) {
        return row != null && inGroup(work.plan(), item, group) ? work.isChanged(new Place(item, row)) : work.isChanged(item);
    }

    private static boolean inGroup(FormPlan plan, String item, String group) {
        Question question = plan.questions().get(item);
        return group != null && question != null && group.equals(question.group());
    }

    /** Questions with a recorded answer that the form does not show at the moment. */
    List<String> hidden(FormContext context) {
        var work = Evaluation.of(context);
        return notApplicable(context, false).stream().filter(place -> work.question(place) != null && AnswerValues.isRecorded(work.now(place)))
                .map(Place::item).distinct().toList();
    }

    /** Questions outside the form as it is answered now. {@code disabled}: include those that are shown but not enabled. */
    private static Set<Place> notApplicable(FormContext context, boolean disabled) {
        var work = Evaluation.of(context);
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
     * Results that nothing in this editor changed and that come from a prefilled answer which is not saved yet. They are
     * saved together with it, so a record never holds a result without the answer behind it.
     */
    Set<String> waitingResults(Evaluation work, Set<String> waiting) {
        var found = new LinkedHashSet<String>();
        if (waiting.isEmpty()) return found;
        for (String item : work.plan().behaviour().order()) {
            if (!work.plan().behaviour().calculations().containsKey(item) || work.question(Place.of(item)).group() != null
                    || work.submitted().containsKey(Place.of(item)) || work.isChanged(item)) continue;
            if (PlanIndex.of(work.plan()).sources().get(item).stream().filter(source -> source.kind() == Kind.ITEM)
                    .anyMatch(source -> waiting.contains(source.name()) || found.contains(source.name()))) found.add(item);
        }
        return found;
    }

    /** Repeating group for whose rows a rule is evaluated one by one, null when it is evaluated once. */
    static String rowGroup(FormPlan plan, List<String> items, Expression... expressions) {
        var groups = new HashSet<String>();
        items.forEach(item -> addGroup(plan, item, groups));
        if (groups.isEmpty()) {
            for (Expression expression : expressions) {
                if (expression == null) continue;
                expression.references().stream().filter(reference -> reference.kind() == Kind.ITEM).forEach(reference -> addGroup(plan, reference.name(), groups));
            }
        }
        return groups.size() == 1 ? groups.iterator().next() : null;
    }

    private static void addGroup(FormPlan plan, String item, Set<String> groups) {
        Question question = plan.questions().get(item);
        if (question != null && question.group() != null) groups.add(question.group());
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
