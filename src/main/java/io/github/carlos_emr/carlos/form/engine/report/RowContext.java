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
import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Context of one row of an operation result: the row is the variable {@code name}, everything else is unchanged. */
record RowContext(EvaluationContext outer, String name, Map<String, Object> row) implements EvaluationContext {
    @Override
    public Object variable(String wanted) {
        return name.equals(wanted) ? row : outer.variable(wanted);
    }

    @Override
    public EvaluationContext at(Map<String, Object> answers) {
        return new RowContext(outer.at(answers), name, row);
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
    public Object derived(String wanted) {
        return outer.derived(wanted);
    }

    @Override
    public Object result(String operation, String field) {
        return outer.result(operation, field);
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
