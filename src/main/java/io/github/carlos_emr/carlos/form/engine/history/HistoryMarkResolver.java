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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour.OperationUse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Whether a saved record still waits for its answer, for example a requisition without a report. The form names the
 * operation that knows it as {@code history.badge}: a declared operation with fixed input and the output {@code linked}.
 */
@Service
public class HistoryMarkResolver {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final FormCatalog catalog;
    private final OperationCatalogue operations;
    private final SecurityInfoManager security;

    public HistoryMarkResolver(FormCatalog catalog, OperationCatalogue operations, SecurityInfoManager security) {
        this.catalog = catalog;
        this.operations = operations;
        this.security = security;
    }

    /** False as well when it is not known: an unavailable operation must not look like a missing answer. */
    public boolean waiting(LoggedInInfo user, HistoryEntry entry) {
        if (entry.formId() == null || entry.problem() != null) return false;
        OperationUse use = catalog.active(entry.formId()).filter(plan -> plan.registration().badgeOperation() != null)
                .map(plan -> plan.behaviour().operations().get(plan.registration().badgeOperation())).orElse(null);
        FormOperation operation = use == null ? null : operations.find(use.operation()).orElse(null);
        if (operation == null || operation.privileges().stream().anyMatch(needed ->
                !security.hasPrivilege(user, needed.object(), needed.right(), String.valueOf(entry.demographicNo())))) return false;
        Map<String, Object> input = new HashMap<>();
        use.input().forEach((name, value) -> {
            if (!(value instanceof Expression)) input.put(name, value instanceof JsonNode fixed ? JSON.convertValue(fixed, Object.class) : value);
        });
        try {
            OperationResult result = operation.execute(new OperationContext(user, entry.formId(), entry.demographicNo(), null, LocalDate.now(),
                    ZoneId.systemDefault(), entry.ref(), null), input);
            return result.state() == OperationResult.State.OK && result.rows().stream().noneMatch(row -> Boolean.TRUE.equals(row.get("linked")));
        } catch (OperationFailure | RuntimeException failure) {
            MiscUtils.getLogger().warn("Saved forms: the mark of form {} could not be read", entry.formId(), failure);
            return false;
        }
    }
}
