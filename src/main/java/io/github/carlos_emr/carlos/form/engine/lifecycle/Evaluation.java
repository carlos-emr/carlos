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
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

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
    /** Results that cannot be calculated because an operation behind them was refused or failed, with its state. */
    private final Map<Place, OperationResult.State> unresolved = new LinkedHashMap<>();
    private final Set<String> renewed;
    private final boolean fresh;

    /**
     * @param submitted answers that the browser sent; they are already part of {@code current}
     * @param renewed operations that were read again while the editor was open and gave another result
     */
    Evaluation(FormContext opened, FormContext current, Map<Place, Answer> submitted, Set<String> renewed) {
        this(opened, current, submitted, renewed, false);
    }

    private Evaluation(FormContext opened, FormContext current, Map<Place, Answer> submitted, Set<String> renewed, boolean fresh) {
        this.opened = opened;
        this.current = current;
        this.submitted = submitted;
        this.renewed = renewed;
        this.fresh = fresh;
    }

    /** A new record is being filled: every automatic result is calculated, also one without any answer behind it. */
    static Evaluation ofNewRecord(FormContext empty, FormContext prefilled) {
        return new Evaluation(empty, prefilled, Map.of(), Set.of(), true);
    }

    /** Nothing was edited: for reading conditions only. */
    static Evaluation of(FormContext context) {
        return new Evaluation(context, context, Map.of(), Set.of(), false);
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

    Map<Place, OperationResult.State> unresolved() {
        return unresolved;
    }

    boolean isNewRecord() {
        return Boolean.TRUE.equals(current.record("isNew"));
    }

    /** Whether one of these sources has another value than at opening. Values are compared and not texts. */
    boolean isTouched(Set<Expression.Reference> sources, Place place) {
        return fresh || isNewRow(place) || sources.stream().anyMatch(source -> switch (source.kind()) {
            case ITEM -> !AnswerValues.same(scope(opened, place).item(source.name()), scope(current, place).item(source.name()));
            case COLUMN -> !AnswerValues.same(opened.column(source.name()), current.column(source.name()));
            case GROUP -> !AnswerValues.same(opened.rows(source.name()), current.rows(source.name()));
            case RESULT -> renewed.contains(source.name());
            default -> false;
        });
    }

    /** Whether there is any answer to calculate with. Without answers behind it, a result only depends on the chart. */
    boolean hasInput(Set<Expression.Reference> sources, Place place) {
        var inputs = sources.stream().filter(source -> source.kind() != Expression.Reference.Kind.RESULT).toList();
        return inputs.isEmpty() || inputs.stream().anyMatch(source -> switch (source.kind()) {
            case ITEM -> scope(current, place).item(source.name()) != null;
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
        return answer(opened, place);
    }

    Answer now(Place place) {
        return answer(current, place);
    }

    void set(Place place, Answer answer) {
        Answer value = answer == null ? Answer.NULL : answer;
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
        List<Answers.Row> before = opened.answers().rows(group);
        List<Answers.Row> now = current.answers().rows(group);
        if (!before.stream().map(Answers.Row::key).toList().equals(now.stream().map(Answers.Row::key).toList())) return true;
        for (int i = 0; i < now.size(); i++) {
            for (String each : question == null ? plan().groups().get(group).items() : List.of(item)) {
                if (!AnswerValues.unchanged(before.get(i).values().get(each), now.get(i).values().get(each))) return true;
            }
        }
        return false;
    }

    /** Number of a row for the clinician, 0 outside a repeating group. */
    int number(Place place) {
        return place.row() == null ? 0
                : current.answers().rows(question(place).group()).stream().map(Answers.Row::key).toList().indexOf(place.row()) + 1;
    }
}
