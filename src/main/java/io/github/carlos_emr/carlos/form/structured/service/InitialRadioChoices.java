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

import io.github.carlos_emr.carlos.form.structured.model.FormBindings;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Opt-in for adapters whose original editor submitted the initial radio selection.
 * A display hint alone never authorizes an update to a stored answer.
 */
public final class InitialRadioChoices {
    private InitialRadioChoices() {}

    /**
     * Resolve approved hints without modifying the opening or the request.
     *
     * @param bindings verified controls with at most one initial choice per group
     * @param source source record ID, zero only for a new record
     * @param submitted sparse edits, including every member of a cleared group
     * @param empty storage-specific check for a pristine new control
     * @return keys initially checked in untouched, writable groups
     */
    public static Set<String> forNewRecord(FormBindings bindings, int source, Set<String> submitted,
                                           Predicate<String> empty) {
        if (source != 0) return Set.of();
        var choices = new HashMap<String, String>();
        var excluded = new HashSet<String>();
        for (var field : bindings.fields()) {
            if (field.kind() != FormBindings.Kind.RADIO || field.group() == null) continue;
            String key = field.key();
            if (field.readOnly() || submitted.contains(key) || !empty.test(key)) {
                excluded.add(field.group());
            }
            if (field.semantics().emptyHint() && choices.putIfAbsent(field.group(), key) != null) {
                throw new IllegalArgumentException("Ambiguous initial radio selection");
            }
        }
        choices.keySet().removeAll(excluded);
        return Set.copyOf(choices.values());
    }
}
