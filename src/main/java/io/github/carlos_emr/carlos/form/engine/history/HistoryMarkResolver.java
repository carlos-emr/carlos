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
package io.github.carlos_emr.carlos.form.engine.history;

import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.OperationUse;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Whether a saved record still waits for its answer, for example a requisition without a report. The form names the
 * operation that knows it as {@code history.badge}: a declared operation with fixed input and the output {@code linked}. The
 * compiler makes sure that it lists only linked entries when it can, so no limit hides one.
 */
@Service
public class HistoryMarkResolver {
    /** What a list says beside the record. {@link #UNKNOWN} is not {@link #NONE}: the clinician would take it for an answer that has come. */
    public enum Mark { NONE, WAITING, UNKNOWN }

    private final FormCatalog catalog;
    private final OperationCatalogue operations;
    private final SecurityInfoManager security;
    private final Clock clock;

    @Autowired
    public HistoryMarkResolver(FormCatalog catalog, OperationCatalogue operations, SecurityInfoManager security) {
        this(catalog, operations, security, Clock.systemDefaultZone());
    }

    HistoryMarkResolver(FormCatalog catalog, OperationCatalogue operations, SecurityInfoManager security, Clock clock) {
        this.catalog = catalog;
        this.operations = operations;
        this.security = security;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** Nothing for a record that cannot be opened: the list says so already, and nobody knows whether its form has a mark. */
    public Mark mark(LoggedInInfo user, HistoryEntry entry) {
        if (entry.formId() == null || entry.problem() != null) return Mark.NONE;
        FormPlan plan = catalog.active(entry.formId()).filter(found -> found.registration().badgeOperation() != null).orElse(null);
        if (plan == null) return Mark.NONE;
        OperationUse use = plan.behaviour().operations().get(plan.registration().badgeOperation());
        if (use == null) return Mark.NONE;
        FormOperation operation = operations.find(use.operation()).orElse(null);
        if (operation == null) return Mark.UNKNOWN;
        Map<String, Object> input = new HashMap<>();
        try {
            ZoneId zone = clock.getZone();
            EvaluationContext nothing = new Nothing(zone);
            use.input().forEach((name, value) -> input.put(name, value instanceof Expression text ? text.evaluate(nothing) : value));
            String right = plan.right() != null ? plan.right() : Registration.FORM;
            var required = operation.privileges(right, input);
            if (required.isEmpty()) required = operation.privileges();
            if (required.stream().anyMatch(needed ->
                    !security.hasPrivilege(user, needed.object(), needed.right(), String.valueOf(entry.demographicNo())))) return Mark.UNKNOWN;
            OperationResult result = operation.execute(new OperationContext(user, entry.formId(), entry.demographicNo(), null, LocalDate.now(clock),
                    zone, entry.ref(), null, true, right), input);
            if (result.state() != OperationResult.State.OK) return Mark.UNKNOWN;
            return result.rows().stream().anyMatch(row -> Boolean.TRUE.equals(row.get("linked"))) ? Mark.NONE : Mark.WAITING;
        } catch (OperationFailure | RuntimeException failure) {
            MiscUtils.getLogger().warn("Saved forms: the mark of form {} could not be read: {}", entry.formId(), LogSafe.exceptionTrace(failure));
            return Mark.UNKNOWN;
        }
    }

    /** The record is not opened for a list, so an input can only be written out in the package. */
    private record Nothing(ZoneId zone) implements EvaluationContext {
        @Override
        public Object item(String linkId) {
            return null;
        }

        @Override
        public List<Object> column(String linkId) {
            return List.of();
        }

        @Override
        public String written(String linkId) {
            return null;
        }

        @Override
        public Object stored(String linkId) {
            return null;
        }

        @Override
        public Object fact(String name) {
            return null;
        }

        @Override
        public Object derived(String name) {
            return null;
        }

        @Override
        public Object result(String operation, String field) {
            return null;
        }

        @Override
        public Object parameter(String name) {
            return null;
        }

        @Override
        public Object variable(String name) {
            return null;
        }

        @Override
        public Object record(String name) {
            return null;
        }

        @Override
        public String submission() {
            return null;
        }

        @Override
        public List<Map<String, Object>> rows(String group) {
            return List.of();
        }

        @Override
        public EvaluationContext at(Map<String, Object> row) {
            return this;
        }

        @Override
        public Locale locale() {
            return Locale.ENGLISH;
        }
    }
}
