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
package io.github.carlos_emr.carlos.form.structured.service;

import io.github.carlos_emr.carlos.form.structured.model.FieldValueRules;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Validate two complete, trusted scalar projections before accepting a candidate revision.
 * The adapter must separately enforce field lengths, authorization, units and clinical rules.
 * Never turn a missing key into a cleared answer or normalize an untouched historical value.
 */
public final class VisitValidator {
    private VisitValidator() {}

    public static void validate(FormBindings bindings, Map<String, String> previous,
                                Map<String, String> candidate) {
        for (var field : bindings.fields()) {
            if (field.semantics().valueType() != FormBindings.ValueType.PLAIN
                    && changed(previous, candidate, field.key())
                    && !FieldValueRules.valid(field, candidate.get(field.key()))) {
                throw new IllegalArgumentException("Invalid date or decimal");
            }
        }
        validateReferences(bindings, previous, candidate);
    }

    /** Scalar validation has run. A changed date also requires checking unchanged observations. */
    static void validateReferences(FormBindings bindings, Map<String, String> previous,
                                   Map<String, String> candidate) {
        if (bindings.visits().isEmpty()) return;
        var formats = new HashMap<String, FormBindings.Semantics>();
        for (var field : bindings.fields()) {
            if (field.semantics().valueType() != FormBindings.ValueType.PLAIN) {
                formats.put(field.key(), field.semantics());
            }
        }
        for (var visit : bindings.visits()) {
            validateVisit(visit, formats, previous, candidate);
        }
    }

    private static void validateVisit(FormBindings.Visit visit, Map<String, FormBindings.Semantics> formats,
                                      Map<String, String> previous, Map<String, String> candidate) {
        var date = visit.date();
        boolean dateChanged = changed(previous, candidate, date);
        String when = candidate.get(date);
        boolean validDate = FieldValueRules.date(formats.getOrDefault(date, FormBindings.Semantics.PLAIN), when);
        if (dateChanged && present(when) && !validDate) {
            throw new IllegalArgumentException("Invalid visit date");
        }
        for (String key : visit.measurements()) {
            boolean valueChanged = changed(previous, candidate, key);
            String value = candidate.get(key);
            if ((!dateChanged && !valueChanged) || !present(value)) continue;
            if (!validDate) throw new IllegalArgumentException("Valid visit date required");
            // Reassigning a historical observation to another date must respect its decimal format.
            if (!FieldValueRules.decimal(formats.getOrDefault(key, FormBindings.Semantics.PLAIN), value)) {
                throw new IllegalArgumentException("Invalid measurement");
            }
        }
    }

    private static boolean changed(Map<String, String> previous, Map<String, String> candidate, String key) {
        if (!previous.containsKey(key) || !candidate.containsKey(key)) {
            throw new IllegalArgumentException("Incomplete visit snapshot");
        }
        return !Objects.equals(previous.get(key), candidate.get(key));
    }

    private static boolean present(String value) {
        return value != null && !value.isEmpty();
    }
}
