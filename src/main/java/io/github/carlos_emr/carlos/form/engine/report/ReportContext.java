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
package io.github.carlos_emr.carlos.form.engine.report;

import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Context of a report: the answers and chart values of the request, or one row of an operation result as the variable
 * {@code name}. It notices when an expression asks for something that could not be read, because the missing value that it gets
 * then does not mean "none".
 */
record ReportContext(EvaluationContext outer, Unread unread, String name, Map<String, Object> row) implements EvaluationContext {
    /** Stands beside the operations for the release that saved the first revision. No operation can have this name. */
    static final String ORIGIN = "record.firstRelease";

    /** What could not be read. */
    static final class Unread {
        private final Map<String, String> reasons;
        private final FormPlan plan;
        private final Map<String, Set<String>> behind = new HashMap<>();
        private final Set<String> asked = new LinkedHashSet<>();
        private boolean met;

        /** @param reasons why, by operation, {@link #ORIGIN} or {@link ReportRequest#stored} */
        Unread(Map<String, String> reasons, FormPlan plan) {
            this.reasons = reasons;
            this.plan = plan;
        }

        /** Whether an expression has asked for one of them since the last call. */
        boolean met() {
            boolean result = met;
            met = false;
            return result;
        }

        /** Reasons for everything that the report needed so far. */
        List<String> asked() {
            return asked.stream().map(reasons::get).distinct().toList();
        }

        /** Whether the paper already says that this could not be read. */
        boolean isAsked(String name) {
            return asked.contains(name);
        }

        /** What the operations behind these expressions say about entries that they do not give, or null. */
        String unshown(Collection<Expression> drawn) {
            var told = behind(drawn).stream().map(name -> reasons.get(ReportRequest.unshown(name))).filter(Objects::nonNull).distinct().collect(Collectors.joining(" "));
            return told.isEmpty() ? null : told;
        }

        /** Whether one of them could not be read, and {@link #unshown} does not say so. */
        boolean isUntold(Collection<Expression> drawn) {
            return behind(drawn).stream().anyMatch(name -> reasons.containsKey(name) && !reasons.containsKey(ReportRequest.unshown(name)));
        }

        /** In one order for every plot, so that a plot inside another one says the same words and they are printed once. */
        private Set<String> behind(Collection<Expression> expressions) {
            var found = new TreeSet<String>();
            expressions.forEach(expression -> collect(expression, found));
            return found;
        }

        private void ask(String name) {
            if (!reasons.containsKey(name)) return;
            met = true;
            asked.add(name);
        }

        /** An answer, or all answers of a repeating group. */
        private void askStored(String linkId) {
            ask(ReportRequest.stored(linkId));
            Question question = plan.questions().get(linkId);
            if (question != null && question.group() != null) ask(ReportRequest.stored(question.group()));
        }

        private Expression derived(String name) {
            return plan.behaviour() == null ? null : plan.behaviour().derived().get(name);
        }

        /** What a derived value is calculated from. */
        private Set<String> behind(String name) {
            if (!behind.containsKey(name)) {
                var found = new LinkedHashSet<String>();
                collect(derived(name), found);
                behind.put(name, found);
            }
            return behind.get(name);
        }

        private void collect(Expression expression, Set<String> found) {
            if (expression == null) return;
            for (Expression.Reference reference : expression.references()) {
                switch (reference.kind()) {
                    case RESULT -> found.add(reference.name());
                    case RECORD -> { if (reference.name().equals("savedBefore")) found.add(ORIGIN); }
                    case DERIVED -> collect(derived(reference.name()), found);
                    case ITEM, WRITTEN, STORED, COLUMN, GROUP -> {
                        found.add(ReportRequest.stored(reference.name()));
                        Question question = plan.questions().get(reference.name());
                        if (question != null && question.group() != null) found.add(ReportRequest.stored(question.group()));
                    }
                    default -> { }
                }
            }
        }
    }

    ReportContext(EvaluationContext outer, Unread unread) {
        this(outer, unread, null, null);
    }

    /** One row of a list as the variable {@code variable}. The answers of a repeating group can also be read as items of the same row. */
    ReportContext inRow(Map<String, Object> values, String variable, boolean answers) {
        return answers ? at(values).with(variable, values) : with(variable, values);
    }

    ReportContext with(String variable, Map<String, Object> values) {
        return new ReportContext(this, unread, variable, values);
    }

    @Override
    public Object result(String operation, String field) {
        unread.ask(operation);
        return outer.result(operation, field);
    }

    /** A derived value may have been calculated before, so what stands behind it is looked up. */
    @Override
    public Object derived(String wanted) {
        unread.behind(wanted).forEach(name -> {
            if (name.equals(ORIGIN)) record("firstRelease");
            else unread.ask(name);
        });
        return outer.derived(wanted);
    }

    @Override
    public Object variable(String wanted) {
        return wanted.equals(name) ? row : outer.variable(wanted);
    }

    @Override
    public ReportContext at(Map<String, Object> answers) {
        return new ReportContext(outer.at(answers), unread, name, row);
    }

    @Override
    public Object item(String linkId) {
        unread.askStored(linkId);
        return outer.item(linkId);
    }

    /** A text that is no value of its question could be read. A database date without a day says nothing, in expressions as well. */
    @Override
    public String written(String linkId) {
        String text = outer.written(linkId);
        if (text == null) unread.askStored(linkId);
        return text == null || text.startsWith("0000-00-00") ? null : text;
    }

    @Override
    public List<Object> column(String linkId) {
        unread.askStored(linkId);
        return outer.column(linkId);
    }

    @Override
    public Object stored(String linkId) {
        unread.askStored(linkId);
        return outer.stored(linkId);
    }

    @Override
    public Object fact(String wanted) {
        return outer.fact(wanted);
    }

    @Override
    public Object parameter(String wanted) {
        return outer.parameter(wanted);
    }

    @Override
    public Object record(String wanted) {
        Object value = outer.record(wanted);
        if (value == null && wanted.equals("firstRelease")) unread.ask(ORIGIN);
        return value;
    }

    @Override
    public String submission() {
        return outer.submission();
    }

    @Override
    public List<Map<String, Object>> rows(String group) {
        unread.askStored(group);
        return outer.rows(group);
    }

    @Override
    public ZoneId zone() {
        return outer.zone();
    }

    @Override
    public Locale locale() {
        return outer.locale();
    }

    @Override
    public WorkLimit work() {
        return outer.work();
    }
}
