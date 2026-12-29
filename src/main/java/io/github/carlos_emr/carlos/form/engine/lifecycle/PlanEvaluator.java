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

import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.Dependency.Effects;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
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
import java.util.Set;
import java.util.stream.Collectors;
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
    /** The same for a check, or a requirement, about which nobody can tell whether it is met. */
    static final String UNCHECKED = "unchecked:";
    static final String REQUIRED = "required:";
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
                Behaviour.Copy active = active(work, work.current(), copies.getOrDefault(item, List.of()), place);
                if (active != null) copy(work, active, active(work, work.opened(), copies.get(item), place), place);
                else if (calculation != null) calculate(work, calculation, place);
            }
        }
    }

    /** The first copy into this place that applies decides its answer. While nobody can tell whether one applies, no later one takes its place. */
    private static Behaviour.Copy active(Evaluation work, FormContext context, List<Behaviour.Copy> copies, Place target) {
        for (Behaviour.Copy copy : copies) {
            var condition = new Condition(work, context, copy.when(), false);
            if (condition.unknown(target) != null) return null;
            if (condition.holds(target)) return copy;
        }
        return null;
    }

    private static void clearWhatNoLongerApplies(Evaluation work) {
        for (Behaviour.Dependency dependency : work.plan().behaviour().dependencies()) {
            if (!dependency.clear() || dependency.effect() == Effects.LOCK) continue;
            // Nothing is cleared or refused because of a condition that nobody can know now.
            var now = new Condition(work, work.current(), dependency.when(), true);
            var before = new Condition(work, work.opened(), dependency.when(), true);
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

    /** @param before the copy that decided this answer at opening, null when there was none */
    private static void copy(Evaluation work, Behaviour.Copy copy, Behaviour.Copy before, Place target) {
        Place source = work.beside(target, copy.from());
        var condition = copy.when() == null ? Set.<Expression.Reference>of() : copy.when().references();
        if (!copy.equals(before) || work.isTouched(condition, target) || work.isChanged(source)) {
            work.set(target, work.now(source));
        } else if (work.submitted().containsKey(target) && !AnswerValues.unchanged(work.now(target), copied(work, source, target))) {
            // A stored difference is kept until the clinician changes something that the copy depends on.
            work.set(target, work.before(target));
        }
        work.decided().put(target, "rule.copied");
    }

    /** What the copy of an answer is at its place, null for none. The place can be a text of one line. */
    private static Answer copied(Evaluation work, Place source, Place target) {
        Answer answer = work.now(source);
        return answer == null ? null : AnswerValues.written(work.question(target), work.before(target), answer);
    }

    private static void calculate(Evaluation work, Behaviour.Calculation calculation, Place place) {
        if (NOT_APPLICABLE.equals(work.decided().get(place))) return;
        boolean submitted = work.submitted().containsKey(place);
        Missing unavailable = submitted || calculation.automatic() ? work.unknown(calculation.value(), place.row()) : null;
        Answer before = work.before(place);
        // The clinician may type another value than the calculated one, or remove it. An empty answer where nothing was recorded
        // says nothing about a result that is unavailable.
        if (submitted && !calculation.locked() && (unavailable == null || AnswerValues.isRecorded(before) || AnswerValues.isRecorded(work.submitted().get(place)))) return;
        Question question = work.question(place);
        Set<Expression.Reference> sources = PlanIndex.of(work.plan()).sources().get(calculation.item());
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
            work.decided().put(place, "rule.unavailable." + name(unavailable));
            return;
        } else if (unavailable == null) {
            value = calculation.value().evaluate(work.scope(work.current(), place));
        }
        Answer result;
        if (value != null) result = AnswerValues.answer(question, value, before);
        else if (!AnswerValues.isRecorded(before) || "keep".equals(calculation.missing())) result = before;
        else result = "blank".equals(calculation.missing()) ? Answer.BLANK : Answer.NULL;
        // 12 and 12.0 are one result: keep the stored text.
        if (AnswerValues.isRecorded(before) && AnswerValues.sameValue(question, before, result)) result = before;
        work.set(place, result);
        work.calculated().add(place);
        work.decided().put(place, "rule.result");
    }

    /** One question for each result that could not be calculated. Its id covers every row. */
    List<Issue> unresolved(Evaluation work) {
        return work.unresolved().entrySet().stream().map(entry -> new Issue(entry.getKey().item(), entry.getKey().row(),
                CALCULATION + entry.getKey().item(), sentence(work, entry.getKey(), "rule.unavailable." + name(entry.getValue())), true)).toList();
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
        List<Behaviour.Lookup> lookups = work.plan().behaviour().lookups();
        for (Behaviour.Lookup lookup : lookups) {
            List<Place> changed = lookup.values().keySet().stream().map(item -> new Place(item, null))
                    .filter(place -> work.submitted().containsKey(place) && work.isChanged(place) && !work.decided().containsKey(place)).toList();
            // Several commands can fill the same questions, each from its own directory.
            boolean isListed = changed.isEmpty() || lookups.stream().anyMatch(each -> each.values().keySet().equals(lookup.values().keySet()) && isFromOneRow(work, each));
            if (!isListed) changed.forEach(place -> issues.putIfAbsent(place, issue(work, place, "rule.notListed")));
        }
        for (Behaviour.Dependency dependency : work.plan().behaviour().dependencies()) {
            if (dependency.effect() != Effects.LOCK) continue;
            var now = new Condition(work, work.current(), dependency.when(), false);
            var before = new Condition(work, work.opened(), dependency.when(), false);
            for (Place place : work.submitted().keySet()) {
                if (!names(dependency, work, place)) continue;
                // An answer that was typed before the clinician locked it is a valid edit.
                if (work.isChanged(place) && !work.isNewRow(place) && now.holds(place) && before.holds(place) && !work.decided().containsKey(place)) {
                    issues.putIfAbsent(place, issue(work, place, "rule.locked"));
                }
            }
        }
        return List.copyOf(issues.values());
    }

    /**
     * Whether one entry of a directory gives all of these answers. Nobody can type them, so anything else was not made by the
     * page: the name of one clinic with the address of another would send results to the wrong place. A directory that could
     * not be read proves nothing. An answer that the clinician has taken from the chart since is not from the entry.
     */
    private static boolean isFromOneRow(Evaluation work, Behaviour.Lookup lookup) {
        FormContext.Known known = work.current().known();
        OperationResult read = known.results().get(lookup.operation());
        if (read == null) return false;
        return read.state() == OperationResult.State.FAILED || read.rows().stream().anyMatch(row -> {
            var scope = new FormContext(known.with(lookup.variable(), row), work.current().answers());
            return lookup.values().entrySet().stream().allMatch(each -> {
                var place = new Place(each.getKey(), null);
                Answer listed = AnswerValues.answer(work.question(place), each.getValue().evaluate(scope), work.before(place));
                boolean isFromChart = work.isChanged(place) && !work.submitted().containsKey(place);
                return isFromChart || work.decided().containsKey(place) || AnswerValues.unchanged(listed, work.now(place)) || AnswerValues.sameValue(work.question(place), listed, work.now(place));
            });
        });
    }

    /** Whether a rule is about this question, by its own name or by that of its group. */
    private static boolean names(Behaviour.Dependency dependency, Evaluation work, Place place) {
        String group = work.question(place).group();
        return dependency.items().contains(place.item()) || group != null && dependency.items().contains(group);
    }

    /** At most one yes among exclusive answers. A conflict in an old record is refused only when one of them is edited. */
    List<Issue> verifyChoices(Evaluation work) {
        var issues = new ArrayList<Issue>();
        for (Conflict conflict : conflicts(work)) {
            if (conflict.members().stream().noneMatch(work::isChanged)) continue;
            for (Place member : conflict.chosen()) {
                issues.add(new Issue(member.item(), member.row(), null, messages.engine(work.language(), "rule.exclusive", conflict.names()), false));
            }
        }
        return issues;
    }

    /** Names of exclusive answers that a record holds together. Nobody can tell which of them is right, so both stay until the clinician decides. */
    Set<String> contradictions(Evaluation work) {
        return conflicts(work).stream().map(Conflict::names).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** @param members the exclusive answers, {@code chosen} those that are yes */
    private record Conflict(List<Place> members, List<Place> chosen, String names) { }

    private List<Conflict> conflicts(Evaluation work) {
        var conflicts = new ArrayList<Conflict>();
        for (Behaviour.Choice choice : work.plan().behaviour().choices()) {
            if (choice.mirror()) continue;
            for (Place first : work.places(choice.members().getFirst())) {
                List<Place> members = choice.members().stream().map(member -> work.beside(first, member)).toList();
                List<Place> chosen = members.stream().filter(member -> Answer.YES.equals(work.now(member))).toList();
                if (chosen.size() > 1) {
                    conflicts.add(new Conflict(members, chosen, messages.questions(work.plan(), work.language(), chosen.stream().map(Place::item).toList())));
                }
            }
        }
        return conflicts;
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
            String key = "storage." + item.reason().name().toLowerCase(Locale.ROOT);
            StoreRefusal.Size size = item.size();
            String sentence = size == null ? sentence(work, place, key) : sentence(work, place, key + (size.inBytes() ? ".bytes" : ".characters"), size.actual(), size.allowed());
            return new Issue(place.item(), place.row(), null, sentence, false);
        }).toList();
    }

    private void verifyValue(Evaluation work, Place place, Answer answer, List<Issue> issues) {
        AnswerValues.Broken broken = AnswerValues.broken(work.question(place), answer);
        if (broken != null) {
            issues.add(new Issue(place.item(), place.row(), null, sentence(work, place, "value." + broken.key(), broken.arguments().toArray()), false));
        }
    }

    /**
     * Unanswered questions that have to be answered.
     *
     * @param stages {@code save}, {@code complete}, {@code print}: the moments that are happening
     * @param unavailable questions without a place for an answer at this site
     * @param questions receives those of which nobody can tell now whether they have to be answered
     */
    List<Issue> verifyRequired(Evaluation work, Set<String> stages, Set<String> unavailable, List<Issue> questions) {
        var issues = new LinkedHashMap<Place, Issue>();
        var unknown = new LinkedHashMap<Place, Issue>();
        Set<Place> outside = notApplicable(work.current(), true);
        // The package's own wording explains more than "has to be answered".
        for (Behaviour.Dependency dependency : work.plan().behaviour().dependencies()) {
            if (dependency.effect() != Effects.REQUIRE || Collections.disjoint(dependency.on(), stages)) continue;
            var condition = new Condition(work, work.current(), dependency.when(), false);
            for (String item : dependency.items()) {
                if (unavailable.contains(item)) continue;
                boolean group = work.plan().groups().containsKey(item);
                for (Place place : group ? List.of(Place.of(item)) : work.places(item)) {
                    boolean answered = group ? !work.current().answers().rows(item).isEmpty() : AnswerValues.isAnswer(work.now(place));
                    if (answered || outside.contains(place)) continue;
                    Missing reason = condition.unknown(place);
                    if (reason != null) {
                        unknown.putIfAbsent(place, new Issue(item, place.row(), REQUIRED + item, sentence(work, place, "rule.requiredUnknown." + name(reason)), true));
                    }
                    if (!condition.holds(place)) continue;
                    String message = dependency.message() == null ? sentence(work, place, "rule.required")
                            : ownWords(work, place, dependency.message());
                    issues.putIfAbsent(place, new Issue(item, place.row(), null, message, false));
                }
            }
        }
        unknown.forEach((place, issue) -> {
            if (!issues.containsKey(place)) questions.add(issue);
        });
        if (!stages.contains("complete")) return List.copyOf(issues.values());
        for (Question question : work.plan().questions().values()) {
            if (!question.required() || unavailable.contains(question.linkId())) continue;
            for (Place place : work.places(question.linkId())) {
                if (!AnswerValues.isAnswer(work.now(place)) && !outside.contains(place)) issues.putIfAbsent(place, issue(work, place, "rule.required"));
            }
        }
        for (Behaviour.Choice choice : work.plan().behaviour().choices()) {
            if (!choice.required()) continue;
            for (Place first : work.places(choice.members().getFirst())) {
                List<Place> members = choice.members().stream().map(member -> work.beside(first, member))
                        .filter(member -> !outside.contains(member) && !unavailable.contains(member.item())).toList();
                if (members.isEmpty() || members.stream().anyMatch(member -> Answer.YES.equals(work.now(member)))) continue;
                String label = choice.label() == null ? messages.questions(work.plan(), work.language(), choice.members())
                        : ownWords(work, first, choice.label());
                Place shown = members.getFirst();
                issues.putIfAbsent(shown, new Issue(shown.item(), shown.row(), null, messages.engine(work.language(), "rule.requiredChoice", label), false));
            }
        }
        return List.copyOf(issues.values());
    }

    /**
     * Runs the checks of these moments. A check without a value passes: missing answers are the business of requirements. A
     * check that needs something which could not be read has not passed. It is a question of its own.
     *
     * @param window the same answers compared with those that this window was opened with. A save in between does not end an
     *        edit, because the check of a later submission has not seen it yet
     */
    Findings check(Evaluation work, Evaluation window, Set<String> stages) {
        var findings = new Findings(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (Behaviour.Check check : work.plan().behaviour().checks()) {
            if (Collections.disjoint(check.on(), stages)) continue;
            String group = rowGroup(work.plan(), check.items());
            List<String> rows = group == null ? Collections.singletonList(null)
                    : work.current().answers().rows(group).stream().map(Answers.Row::key).toList();
            for (String row : rows) {
                if (check.editedOnly() && !check.items().isEmpty() && check.items().stream().noneMatch(item -> isChanged(window, item, group, row))) continue;
                EvaluationContext scope = row == null ? work.current() : work.current().inRow(group, row);
                Missing unknown = work.unknown(check.valid(), row);
                if (unknown != null) {
                    String names = messages.questions(work.plan(), work.language(), named(work.plan(), check.items(), check.valid()));
                    String text = messages.engine(work.language(), (names.isEmpty() ? "rule.uncheckedForm." : "rule.unchecked.") + name(unknown),
                            row == null ? names : messages.engine(work.language(), "question.row", names, rows.indexOf(row) + 1));
                    if (check.severity() == Behaviour.Check.Severity.WARNING) findings.warnings().add(text);
                    else findings.questions().add(new Issue(check.items().isEmpty() ? null : check.items().getFirst(), row, UNCHECKED + check.id(), text, true));
                    continue;
                }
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

    /** Questions with which a rule is explained: its own, or those that it reads. */
    static List<String> named(FormPlan plan, List<String> items, Expression... expressions) {
        if (!items.isEmpty()) return items;
        var found = new LinkedHashSet<String>();
        for (Expression expression : expressions) addQuestions(plan, expression, found);
        return List.copyOf(found);
    }

    private static void addQuestions(FormPlan plan, Expression expression, Set<String> found) {
        if (expression == null) return;
        for (Expression.Reference reference : expression.references()) {
            if (reference.kind() == Kind.DERIVED) addQuestions(plan, plan.behaviour().derived().get(reference.name()), found);
            else if (Set.of(Kind.ITEM, Kind.WRITTEN, Kind.COLUMN, Kind.GROUP).contains(reference.kind())) found.add(reference.name());
        }
    }

    /** Part of a text key. */
    static String name(Missing reason) {
        return reason.name().toLowerCase(Locale.ROOT);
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
                .filter(place -> !work.question(place).isUnrecorded(work.now(place).text())).map(Place::item).distinct().toList();
    }

    /** Questions and lists that are in the form only because a stored answer that decides about them cannot be read. */
    Set<String> undecided(FormContext context) {
        var work = Evaluation.of(context);
        Set<Place> outside = notApplicable(context, true);
        var found = new LinkedHashSet<String>();
        for (FormPlan.Page page : work.plan().pages()) {
            if (work.unknown(page.when(), null) != Missing.UNREADABLE) continue;
            work.plan().questions().values().stream().filter(question -> page.id().equals(question.page()) && !question.isHidden())
                    .map(question -> question.group() == null ? question.linkId() : question.group()).filter(item -> !outside.contains(Place.of(item))).forEach(found::add);
        }
        for (Behaviour.Dependency dependency : work.plan().behaviour().dependencies()) {
            if (dependency.effect() != Effects.SHOW && dependency.effect() != Effects.ENABLE) continue;
            dependency.items().stream().filter(item -> isUndecided(work, dependency.when(), item, outside)).forEach(found::add);
        }
        return found;
    }

    /** Questions that a copy may have to fill, when a stored answer that decides about it cannot be read. */
    Set<String> undecidedCopies(FormContext context) {
        var work = Evaluation.of(context);
        Set<Place> outside = notApplicable(context, true);
        return work.plan().behaviour().copies().stream().filter(copy -> isUndecided(work, copy.when(), copy.to(), outside))
                .map(Behaviour.Copy::to).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static boolean isUndecided(Evaluation work, Expression when, String item, Set<Place> outside) {
        List<Place> places = work.plan().groups().containsKey(item) ? List.of(Place.of(item)) : work.places(item);
        return places.stream().anyMatch(place -> !outside.contains(place) && work.unknown(work.current(), when, place.row()) == Missing.UNREADABLE);
    }

    /** Questions outside the form as it is answered now. {@code disabled}: include those that are shown but not enabled. */
    private static Set<Place> notApplicable(FormContext context, boolean disabled) {
        var work = Evaluation.of(context);
        var found = new LinkedHashSet<Place>();
        for (FormPlan.Page page : work.plan().pages()) {
            if (new Condition(work, context, page.when(), true).holds(Place.of(null))) continue;
            work.plan().questions().values().stream().filter(question -> page.id().equals(question.page()))
                    .forEach(question -> found.addAll(work.places(question.linkId())));
        }
        for (Behaviour.Dependency dependency : work.plan().behaviour().dependencies()) {
            if (dependency.effect() != Effects.SHOW && !(disabled && dependency.effect() == Effects.ENABLE)) continue;
            // What the clinician cannot see would not be noticed. So a question stays in the form when nobody knows whether it belongs there.
            var condition = new Condition(work, context, dependency.when(), true);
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
     * Results and copies that nothing in this editor changed and that come from a suggested answer which is not saved yet.
     * They are saved together with it, so a record never holds a result without the answer behind it.
     */
    Set<String> waitingResults(Evaluation work, Set<String> waiting) {
        var found = new LinkedHashSet<String>();
        if (waiting.isEmpty()) return found;
        int size;
        do {
            size = found.size();
            sourcesOfResults(work.plan()).forEach((item, sources) -> {
                Place place = Place.of(item);
                boolean own = work.submitted().containsKey(place) || work.calculated().contains(place) || work.isChanged(item) || !PlanIndex.isFollowing(work.plan(), item);
                if (!own && work.question(place).group() == null && sources.stream().anyMatch(source -> waiting.contains(source) || found.contains(source))) found.add(item);
            });
        } while (found.size() > size);
        return found;
    }

    /**
     * Results that cannot be calculated from suggestions which this save stores. The page has shown the suggestions since the
     * opening, so nothing has changed behind these results, but nobody was asked about them yet.
     *
     * @param confirmed suggestions that become answers with this save
     * @param held what this save leaves out
     */
    void missingResults(Evaluation work, Set<String> confirmed, Set<String> held) {
        if (confirmed.isEmpty()) return;
        var behind = new HashSet<>(confirmed);
        var sources = sourcesOfResults(work.plan());
        for (String item : work.plan().behaviour().order()) {
            if (held.contains(item) || !PlanIndex.isFollowing(work.plan(), item) || Collections.disjoint(sources.getOrDefault(item, Set.of()), behind)) continue;
            behind.add(item);
            Behaviour.Calculation calculation = work.plan().behaviour().calculations().get(item);
            if (calculation == null) continue;
            for (Place place : work.places(item)) {
                boolean settled = work.submitted().containsKey(place) || work.calculated().contains(place) || !work.hasInput(PlanIndex.of(work.plan()).sources().get(item), place);
                Missing missing = settled ? null : work.unknown(calculation.value(), place.row());
                if (missing != null) work.unresolved().putIfAbsent(place, missing);
            }
        }
    }

    /** Results of this save that were made with a suggestion which is not part of it. The clinician has to decide about it first. */
    List<Issue> basedOnSuggestions(Evaluation work, Set<String> held) {
        var issues = new LinkedHashMap<String, Issue>();
        if (held.isEmpty()) return List.of();
        sourcesOfResults(work.plan()).forEach((item, sources) -> {
            if (held.contains(item) || work.places(item).stream().noneMatch(place -> work.calculated().contains(place) || work.isChanged(place))) return;
            for (String source : sources) {
                if (held.contains(source) && AnswerValues.isRecorded(work.now(Place.of(source)))) {
                    issues.putIfAbsent(source, new Issue(source, null, messages.engine(work.language(), "rule.suggested",
                            messages.question(work.plan(), work.language(), source, 0), messages.question(work.plan(), work.language(), item, 0)), false));
                }
            }
        });
        return List.copyOf(issues.values());
    }

    /** Single questions behind every calculated or copied one. */
    static Map<String, Set<String>> sourcesOfResults(FormPlan plan) {
        var all = new LinkedHashMap<String, Set<String>>();
        PlanIndex.of(plan).sources().forEach((item, sources) -> sources.stream().filter(source -> source.kind() == Kind.ITEM || source.kind() == Kind.WRITTEN)
                .forEach(source -> all.computeIfAbsent(item, _ -> new LinkedHashSet<>()).add(source.name())));
        plan.behaviour().copies().forEach(copy -> all.computeIfAbsent(copy.to(), _ -> new LinkedHashSet<>()).add(copy.from()));
        return all;
    }

    /**
     * Repeating group for whose rows a rule about these questions is evaluated one by one. Null when it is evaluated once, because a question
     * outside of the group is among them or none is named: such a rule cannot read the answers of a row.
     */
    static String rowGroup(FormPlan plan, Collection<String> items) {
        var groups = new HashSet<String>();
        items.forEach(item -> groups.add(plan.questions().get(item).group()));
        return groups.size() == 1 ? groups.iterator().next() : null;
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

    /** Words of the package stand as its author wrote them. He cannot know which row it will be. */
    private String ownWords(Evaluation work, Place place, Message message) {
        String text = messages.text(work.plan(), work.language(), message, work.scope(work.current(), place));
        return place.row() == null ? text : messages.engine(work.language(), "question.row", text, work.number(place));
    }

    /** One condition for many questions: evaluated once, or once for each row. A condition without a value counts as false. */
    private static final class Condition {
        private final Evaluation work;
        private final FormContext context;
        private final Expression when;
        private final boolean otherwise;
        private final Map<String, Boolean> known = new HashMap<>();

        /** @param otherwise what counts when chart information or a stored answer that the condition needs could not be read */
        private Condition(Evaluation work, FormContext context, Expression when, boolean otherwise) {
            this.work = work;
            this.context = context;
            this.when = when;
            this.otherwise = otherwise;
        }

        private Missing unknown(Place place) {
            return work.unknown(context, when, place.row());
        }

        private boolean holds(Place place) {
            if (when == null) return true;
            String row = place.row() == null ? "" : place.row();
            Boolean value = known.get(row);
            if (value == null) {
                value = unknown(place) != null ? otherwise : Boolean.TRUE.equals(when.evaluate(work.scope(context, place)));
                known.put(row, value);
            }
            return value;
        }
    }
}
