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
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Context of a report: the answers and chart values of the request, or one row of an operation result as the variable
 * {@code name}. It notices when an expression asks for something that could not be read, because the missing value that it gets
 * then does not mean "none".
 */
record ReportContext(EvaluationContext outer, Unread unread, String name, Map<String, Object> row) implements EvaluationContext {
    /** Operations that could not be read. */
    static final class Unread {
        private final Set<String> operations;
        private final Map<String, Expression> derived;
        private final Set<String> asked = new LinkedHashSet<>();
        private boolean met;

        Unread(Set<String> operations, Map<String, Expression> derived) {
            this.operations = operations;
            this.derived = derived;
        }

        /** Whether an expression has asked for one of them since the last call. */
        boolean met() {
            boolean result = met;
            met = false;
            return result;
        }

        /** Those that the report needed. */
        Set<String> asked() {
            return asked;
        }

        private void ask(String operation) {
            if (!operations.contains(operation)) return;
            met = true;
            asked.add(operation);
        }

        private void behind(Expression expression) {
            for (Expression.Reference reference : expression.references()) {
                if (reference.kind() == Kind.RESULT) ask(reference.name());
                else if (reference.kind() == Kind.DERIVED && derived.containsKey(reference.name())) behind(derived.get(reference.name()));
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
        if (!unread.operations.isEmpty() && unread.derived.containsKey(wanted)) unread.behind(unread.derived.get(wanted));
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
        return outer.item(linkId);
    }

    @Override
    public List<Object> column(String linkId) {
        return outer.column(linkId);
    }

    @Override
    public Object stored(String linkId) {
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
        return outer.record(wanted);
    }

    @Override
    public String submission() {
        return outer.submission();
    }

    @Override
    public List<Map<String, Object>> rows(String group) {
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
