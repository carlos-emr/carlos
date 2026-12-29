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
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Two states of the answers in one request: as the clinician saw them when the editor was opened, and as they are now.
 * What differs between them is what happened in this editor.
 */
final class Evaluation {
    private final FormContext opened;
    private final FormContext current;
    private final Map<Place, Answer> submitted;
    /** Answers that a rule of the package decided, with the engine text that explains it. */
    private final Map<Place, String> decided = new HashMap<>();
    private final Set<Place> calculated = new HashSet<>();
    /** Results that cannot be calculated, with what is missing behind them. */
    private final Map<Place, Missing> unresolved = new LinkedHashMap<>();
    private final Set<String> renewed;
    /** Results that did not belong to the answers beside them when the record was opened. */
    private final Map<Place, Missing> outdated;
    private final Map<Place, Answer> given;
    private final boolean fresh;

    /**
     * @param submitted answers that the browser sent; they are already part of {@code current}
     * @param renewed operations whose results count as new, see {@link Opening#isRenewed}
     * @param outdated results of the saved record that were not calculated from the answers beside them
     */
    Evaluation(FormContext opened, FormContext current, Map<Place, Answer> submitted, Set<String> renewed, Map<Place, Missing> outdated) {
        this(opened, current, submitted, renewed, outdated, Map.of(), false);
    }

    private Evaluation(FormContext opened, FormContext current, Map<Place, Answer> submitted, Set<String> renewed, Map<Place, Missing> outdated,
                       Map<Place, Answer> given, boolean fresh) {
        this.opened = opened;
        this.current = current;
        this.submitted = submitted;
        this.renewed = renewed;
        this.outdated = outdated;
        this.given = given;
        this.fresh = fresh;
    }

    /** A new record is being filled: every automatic result is calculated, also one without any answer behind it. */
    static Evaluation ofNewRecord(FormContext empty, FormContext prefilled) {
        return new Evaluation(empty, prefilled, Map.of(), Set.of(), Map.of(), Map.of(), true);
    }

    /** Nothing was edited: for reading conditions only. */
    static Evaluation of(FormContext context) {
        return new Evaluation(context, context, Map.of(), Set.of(), Map.of(), Map.of(), false);
    }

    /**
     * The same answers compared with earlier ones, for rules about what was edited since then.
     *
     * @param ownAnswers what the record holds by itself in rows that were not there yet
     */
    Evaluation since(Answers earlier, Map<Place, Answer> ownAnswers) {
        return new Evaluation(new FormContext(opened.known(), new AnswerState(earlier)), current, submitted, renewed, Map.of(), ownAnswers, false);
    }

    /** Other contents for the same edits, with everything that was found out about the results. */
    Evaluation with(FormContext otherOpened, FormContext otherCurrent) {
        var other = new Evaluation(otherOpened, otherCurrent, submitted, renewed, outdated, Map.of(), false);
        other.decided.putAll(decided);
        other.calculated.addAll(calculated);
        other.unresolved.putAll(unresolved);
        return other;
    }

    /** The same answers on the day of a request, for the checks and for everything that the request writes. */
    Evaluation on(LocalDate day) {
        return with(opened, new FormContext(current.known().on(day), current.answers()));
    }

    FormPlan plan() {
        return current.known().plan();
    }

    String language() {
        return current.known().language();
    }

    FormContext opened() {
        return opened;
    }

    FormContext current() {
        return current;
    }

    Map<Place, Answer> submitted() {
        return submitted;
    }

    Map<Place, String> decided() {
        return decided;
    }

    Set<Place> calculated() {
        return calculated;
    }

    Map<Place, Missing> unresolved() {
        return unresolved;
    }

    /** Why the result at this place does not belong to the answers beside it, null when it does or when it is no result. */
    Missing outdated(Place place) {
        Missing now = unresolved.get(place);
        return now != null ? now : isRenewed(place) ? null : outdated.get(place);
    }

    /** Every place for which {@link #outdated(Place)} has an answer. */
    Map<Place, Missing> outdated() {
        var all = new LinkedHashMap<>(unresolved);
        outdated.forEach((place, state) -> {
            if (places(place.item()).contains(place) && !isRenewed(place)) all.putIfAbsent(place, state);
        });
        return all;
    }

    /** The clinician or the form has decided this answer in this editor. */
    private boolean isRenewed(Place place) {
        return submitted.containsKey(place) || calculated.contains(place) || isChanged(place);
    }

    /**
     * What an expression needs and does not have, null when it can be evaluated. It can be missing behind an answer that the
     * form could not calculate.
     *
     * @param row key of the row for which it is evaluated, null for none
     */
    Missing unavailable(FormContext context, Expression expression, String row) {
        return context.unavailable(expression, reference -> outdated(reference, row));
    }

    /** The same for the answers as they are now, when a stored answer that nobody can read counts as missing too. */
    Missing unknown(Expression expression, String row) {
        return unknown(current, expression, row);
    }

    /**
     * Nothing is calculated, approved, hidden or copied because of a stored answer that nobody can read. Read as an empty one,
     * it would make a score too low and could keep a question out of sight.
     */
    Missing unknown(FormContext context, Expression expression, String row) {
        return context.unavailable(expression, reference -> isUnreadable(context, reference, row)
                ? Missing.worst(Stream.of(Missing.UNREADABLE, outdated(reference, row))) : outdated(reference, row));
    }

    private Missing outdated(Expression.Reference reference, String row) {
        FormPlan.Group group = plan().groups().get(reference.name());
        return Missing.worst(group == null ? places(reference, row).map(this::outdated)
                : group.items().stream().flatMap(item -> places(item).stream()).map(this::outdated));
    }

    /** Whether there is a stored answer behind a reference that its question cannot express. Its text can be read all the same. */
    private boolean isUnreadable(FormContext context, Expression.Reference reference, String row) {
        return reference.kind() != Expression.Reference.Kind.WRITTEN && places(reference, row).map(place -> answer(context, place)).anyMatch(AnswerValues::isUnreadable);
    }

    /** What an expression in this row reads of a question. */
    private Stream<Place> places(Expression.Reference reference, String row) {
        return switch (reference.kind()) {
            case ITEM, WRITTEN -> Stream.ofNullable(plan().questions().get(reference.name()))
                    .map(question -> new Place(question.linkId(), question.group() == null ? null : row));
            case COLUMN -> places(reference.name()).stream();
            default -> Stream.empty();
        };
    }

    boolean isNewRecord() {
        return Boolean.TRUE.equals(current.record("isNew"));
    }

    /** Whether one of these sources has another value than at opening. Values are compared and not texts, except where a rule reads the text. */
    boolean isTouched(Set<Expression.Reference> sources, Place place) {
        return fresh || isNewRow(place) || sources.stream().anyMatch(source -> isUnreadable(opened, source, place.row()) != isUnreadable(current, source, place.row())
                || switch (source.kind()) {
            case ITEM -> !AnswerValues.same(scope(opened, place).item(source.name()), scope(current, place).item(source.name()));
            case WRITTEN -> !Objects.equals(opened.written(source.name()), current.written(source.name()));
            case COLUMN -> !AnswerValues.same(opened.column(source.name()), current.column(source.name()));
            // Only the rows themselves. Each column that a rule reads is a source of its own.
            case GROUP -> !keys(opened, source.name()).equals(keys(current, source.name()));
            case RESULT -> renewed.contains(source.name());
            default -> false;
        });
    }

    /** Whether there is any answer to calculate with. Without answers behind it, a result only depends on the chart. */
    boolean hasInput(Set<Expression.Reference> sources, Place place) {
        var inputs = sources.stream().filter(source -> source.kind() != Expression.Reference.Kind.RESULT).toList();
        return inputs.isEmpty() || inputs.stream().anyMatch(source -> isUnreadable(current, source, place.row()) || switch (source.kind()) {
            case ITEM -> scope(current, place).item(source.name()) != null;
            case WRITTEN -> current.written(source.name()) != null;
            case COLUMN -> current.column(source.name()).stream().anyMatch(Objects::nonNull);
            default -> !current.rows(source.name()).isEmpty();
        });
    }

    Question question(Place place) {
        return plan().questions().get(place.item());
    }

    /** One place for a single question, one for each present row otherwise. */
    List<Place> places(String item) {
        Question question = plan().questions().get(item);
        if (question == null) return List.of();
        return question.group() == null ? List.of(Place.of(item))
                : current.answers().rows(question.group()).stream().map(row -> new Place(item, row.key())).toList();
    }

    /** The place of another question that belongs to the same row, or its only place. */
    Place beside(Place place, String item) {
        return new Place(item, plan().questions().get(item).group() == null ? null : place.row());
    }

    Answer answer(FormContext context, Place place) {
        return place.row() == null ? context.answers().get(place.item())
                : context.answers().get(question(place).group(), place.row(), place.item());
    }

    Answer before(Place place) {
        return given.containsKey(place) && isNewRow(place) ? given.get(place) : answer(opened, place);
    }

    Answer now(Place place) {
        return answer(current, place);
    }

    void set(Place place, Answer answer) {
        Answer value = answer == null ? Answer.NULL : AnswerValues.written(question(place), before(place), answer);
        if (place.row() == null) current.answers().set(place.item(), value);
        else current.answers().set(question(place).group(), place.row(), place.item(), value);
    }

    boolean isNewRow(Place place) {
        return place.row() != null && opened.answers().row(question(place).group(), place.row()) == null;
    }

    EvaluationContext scope(FormContext context, Place place) {
        return place.row() == null ? context : context.inRow(question(place).group(), place.row());
    }

    /** Whether the answer differs from the one that the clinician opened. */
    boolean isChanged(Place place) {
        return !AnswerValues.unchanged(before(place), now(place));
    }

    /** The same for a question in any row, or for a whole repeating group. */
    boolean isChanged(String item) {
        Question question = plan().questions().get(item);
        if (question != null && question.group() == null) return isChanged(Place.of(item));
        String group = question == null ? item : question.group();
        if (!keys(opened, group).equals(keys(current, group))) return true;
        List<Answers.Row> before = opened.answers().rows(group);
        List<Answers.Row> now = current.answers().rows(group);
        for (int i = 0; i < now.size(); i++) {
            for (String each : question == null ? plan().groups().get(group).items() : List.of(item)) {
                if (!AnswerValues.unchanged(before.get(i).values().get(each), now.get(i).values().get(each))) return true;
            }
        }
        return false;
    }

    /** Whether anything at all is different. */
    boolean isChanged() {
        return plan().questions().values().stream().filter(question -> question.group() == null).anyMatch(question -> isChanged(question.linkId()))
                || plan().groups().keySet().stream().anyMatch(this::isChanged);
    }

    private static List<String> keys(FormContext context, String group) {
        return context.answers().rows(group).stream().map(Answers.Row::key).toList();
    }

    /** Number of a row for the clinician, 0 outside a repeating group. */
    int number(Place place) {
        return place.row() == null ? 0 : keys(current, question(place).group()).indexOf(place.row()) + 1;
    }
}
