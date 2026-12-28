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
import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** What the expressions of one form can read: its answers, and everything that was known when the editor was opened. */
final class FormContext implements EvaluationContext {
    private static final String TODAY = "today";
    private final Known known;
    private final AnswerState answers;
    private final Map<String, Object> row;
    /** Key of the row when it is one of this form, so that its opened answers can be found. */
    private final String rowKey;
    private final Derived derived;

    /**
     * Everything except the answers.
     *
     * @param opened answers of the saved revision, empty for a new record
     * @param record fields of {@code {"record": …}}
     * @param submission name of the submission that is checked, null everywhere else
     * @param unavailable questions without a place for an answer at this site. Nothing can be concluded from them
     * @param today day of the request that this belongs to, null where the day of the opening counts
     * @param variables rows with a name: the result of a write for the answers that take it, or a row of a lookup
     */
    record Known(FormPlan plan, Answers opened, Map<String, Object> facts, Map<String, OperationResult> results, Map<String, String> parameters,
                 Map<String, Object> record, String submission, ZoneId zone, String language, Set<String> unavailable,
                 WorkLimit work, LocalDate today, Map<String, Map<String, Object>> variables) {
        Known(FormPlan plan, Answers opened, Map<String, Object> facts, Map<String, OperationResult> results, Map<String, String> parameters,
              Map<String, Object> record, String submission, ZoneId zone, String language, Set<String> unavailable, WorkLimit work) {
            this(plan, opened, facts, results, parameters, record, submission, zone, language, unavailable, work, null, Map.of());
        }

        /** For the checks and the entries of one submission. Nothing that decides an answer knows it, because the browser cannot know it earlier. */
        Known submitted(String name) {
            return new Known(plan, opened, facts, results, parameters, record, name, zone, language, unavailable, work, today, variables);
        }

        /** For what a request does. What the page shows keeps the day on which it was opened. */
        Known on(LocalDate day) {
            return new Known(plan, opened, facts, results, parameters, record, submission, zone, language, unavailable, work, day, variables);
        }

        Known with(String variable, Map<String, Object> row) {
            return new Known(plan, opened, facts, results, parameters, record, submission, zone, language, unavailable, work, today, Map.of(variable, row));
        }

        /** @param now operation results, which can still change */
        Known reading(Map<String, OperationResult> now) {
            return new Known(plan, opened, facts, now, parameters, record, submission, zone, language, unavailable, work, today, variables);
        }
    }

    /** Derived values of one version of the answers, shared with the contexts of the rows. */
    private static final class Derived {
        private final Map<String, Object> values = new HashMap<>();
        private int version;
    }

    FormContext(Known known, AnswerState answers) {
        this(known, answers, null, null, new Derived());
    }

    private FormContext(Known known, AnswerState answers, Map<String, Object> row, String rowKey, Derived derived) {
        this.known = known;
        this.answers = answers;
        this.row = row;
        this.rowKey = rowKey;
        this.derived = derived;
    }

    /** Fields of the record for expressions, the same as in the page. {@code saved} is null before the first save. */
    static Map<String, Object> record(FormPlan plan, StoredRecord saved, boolean readOnly, String page) {
        var fields = fields(saved, readOnly, page);
        // An empty text stands for the earlier program, which had no releases.
        fields.put("firstRelease", saved == null ? plan.release() : Objects.requireNonNullElse(saved.beginning().release(), ""));
        return fields;
    }

    /** Captured records have no chain of earlier revisions. The first release stays unknown. */
    static Map<String, Object> fields(StoredRecord saved, boolean readOnly, String page) {
        var fields = new HashMap<String, Object>();
        fields.put("isNew", saved == null);
        fields.put("isReadOnly", readOnly);
        fields.put("isLatest", saved == null || saved.latest());
        fields.put("page", page);
        // Of the first revision. An edited record of the earlier program stays one of that program.
        fields.put("origin", saved == null ? "carlos" : saved.origin());
        if (saved != null) {
            fields.put("id", Integer.toString(saved.ref().id()));
            fields.put("created", saved.created() == null ? null : saved.created().toLocalDate());
            fields.put("edited", saved.edited() == null ? null : saved.edited().toLocalDate());
            fields.put("author", saved.author());
        }
        return fields;
    }

    AnswerState answers() {
        return answers;
    }

    /** Called when something other than an answer has changed. */
    void forgetDerived() {
        derived.values.clear();
    }

    Known known() {
        return known;
    }

    /**
     * What an expression needs and does not have, null when nothing is missing. Chart information that could not be read is
     * not an empty chart, so nothing may be concluded from such an expression. An operation that was never loaded is a
     * missing value and not a failure.
     *
     * @param ofAnswers the same for a reference to an answer, a column or a group
     */
    Missing unavailable(Expression expression, Function<Expression.Reference, Missing> ofAnswers) {
        if (expression == null) return null;
        return Missing.worst(expression.references().stream().map(reference -> switch (reference.kind()) {
            case RESULT -> {
                OperationResult result = known.results.get(reference.name());
                yield result == null ? null : Missing.of(result.state());
            }
            case DERIVED -> unavailable(known.plan.behaviour().derived().get(reference.name()), ofAnswers);
            case ITEM, WRITTEN, COLUMN, GROUP -> isPlaced(reference) ? ofAnswers.apply(reference) : Missing.FAILED;
            default -> null;
        }));
    }

    private boolean isPlaced(Expression.Reference reference) {
        FormPlan.Group group = known.plan.groups().get(reference.name());
        if (reference.kind() != Expression.Reference.Kind.GROUP) return !known.unavailable.contains(reference.name());
        // One missing column hides an answer, but not the rows.
        return group == null || !known.unavailable.containsAll(group.items());
    }

    /** The same without the results behind the answers. */
    Missing unavailable(Expression expression) {
        return unavailable(expression, _ -> null);
    }

    /**
     * Questions behind an expression whose stored answers nobody can read. In the expression they look like empty ones. A rule
     * that reads the written text can read it all the same.
     */
    Set<String> unreadable(Expression expression) {
        var found = new LinkedHashSet<String>();
        unavailable(expression, reference -> {
            if (isUnreadable(reference)) found.add(reference.name());
            return null;
        });
        return found;
    }

    boolean isUnreadable(Expression.Reference reference) {
        Question question = known.plan.questions().get(reference.name());
        if (question == null || reference.kind() != Expression.Reference.Kind.ITEM && reference.kind() != Expression.Reference.Kind.COLUMN) return false;
        return question.group() == null ? AnswerValues.isUnreadable(answers.get(reference.name()))
                : answers.rows(question.group()).stream().filter(each -> reference.kind() == Expression.Reference.Kind.COLUMN || each.key().equals(rowKey))
                .anyMatch(each -> AnswerValues.isUnreadable(each.values().get(reference.name())));
    }

    /** The answers of one row in front; the context itself when the row does not exist. */
    FormContext inRow(String group, String key) {
        Answers.Row found = key == null ? null : answers.row(group, key);
        return new FormContext(known, answers, typed(group, found == null ? new Answers.Row("", Map.of()) : found), key, derived);
    }

    @Override
    public Object item(String linkId) {
        if (row != null && row.containsKey(linkId)) return row.get(linkId);
        Question question = known.plan.questions().get(linkId);
        return question == null || question.group() != null ? null : AnswerValues.value(question, answers.get(linkId));
    }

    @Override
    public String written(String linkId) {
        Question question = known.plan.questions().get(linkId);
        Answer answer = question == null || question.group() != null ? null : answers.get(linkId);
        return answer != null && (answer.state() == Answer.State.VALUE || AnswerValues.isUnreadable(answer)) ? answer.text() : null;
    }

    @Override
    public List<Object> column(String linkId) {
        Question question = known.plan.questions().get(linkId);
        if (question == null || question.group() == null) return List.of();
        var column = new ArrayList<>();
        for (Answers.Row each : answers.rows(question.group())) column.add(AnswerValues.value(question, each.values().get(linkId)));
        return Collections.unmodifiableList(column);
    }

    @Override
    public Object stored(String linkId) {
        Question question = known.plan.questions().get(linkId);
        if (question == null) return null;
        if (question.group() == null) return AnswerValues.value(question, known.opened.values().get(linkId));
        return known.opened.rows().getOrDefault(question.group(), List.of()).stream().filter(each -> each.key().equals(rowKey)).findFirst()
                .map(each -> AnswerValues.value(question, each.values().get(linkId))).orElse(null);
    }

    @Override
    public Object fact(String name) {
        return known.today != null && TODAY.equals(name) ? known.today : known.facts.get(name);
    }

    @Override
    public Object derived(String name) {
        if (derived.version != answers.version()) {
            derived.values.clear();
            derived.version = answers.version();
        }
        if (!derived.values.containsKey(name)) {
            var expression = known.plan.behaviour().derived().get(name);
            // A derived value is what the page shows, also where the rule that reads it belongs to a request.
            var shown = row == null && known.today == null ? this : new FormContext(known.on(null), answers, null, null, derived);
            derived.values.put(name, expression == null ? null : expression.evaluate(shown));
        }
        return derived.values.get(name);
    }

    @Override
    public Object result(String operation, String field) {
        OperationResult result = known.results.get(operation);
        if (result == null || result.state() != OperationResult.State.OK) return null;
        if (field == null) return result.rows();
        return result.rows().isEmpty() ? null : result.rows().getFirst().get(field);
    }

    @Override
    public Object parameter(String name) {
        String text = known.parameters.get(name);
        var declared = known.plan.registration().parameters().get(name);
        return text == null || declared == null ? null : LaunchParameters.value(declared, text);
    }

    @Override
    public Object variable(String name) {
        return known.variables.get(name);
    }

    @Override
    public Object record(String name) {
        return known.record.get(name);
    }

    @Override
    public String submission() {
        return known.submission;
    }

    @Override
    public List<Map<String, Object>> rows(String group) {
        return answers.rows(group).stream().map(each -> typed(group, each)).toList();
    }

    @Override
    public EvaluationContext at(Map<String, Object> values) {
        if (row == null) return new FormContext(known, answers, values, null, derived);
        var both = new HashMap<>(row);
        both.putAll(values);
        return new FormContext(known, answers, both, rowKey, derived);
    }

    @Override
    public ZoneId zone() {
        return known.zone;
    }

    @Override
    public Locale locale() {
        return Locale.forLanguageTag(known.language);
    }

    @Override
    public WorkLimit work() {
        return known.work;
    }

    private Map<String, Object> typed(String group, Answers.Row source) {
        var typed = new LinkedHashMap<String, Object>();
        var definition = known.plan.groups().get(group);
        for (String item : definition == null ? List.<String>of() : definition.items()) {
            Answer answer = source.values().get(item);
            typed.put(item, AnswerValues.value(known.plan.questions().get(item), answer));
        }
        return Collections.unmodifiableMap(typed);
    }
}
