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
package io.github.carlos_emr.carlos.form.structured.assembler;

import io.github.carlos_emr.carlos.form.structured.model.FieldValueRules;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel.Control;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel.Issue;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel.Presence;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Project approved fields only. No raw HTML, automatic defaults or implicit writes. */
public final class StructuredFormViewModelAssembler {
    public StructuredFormViewModel assemble(FormBindings bindings, LegacyFormValues row, Set<String> readableKeys) {
        return assemble(bindings, row, readableKeys, Set.of());
    }

    /** Only the trusted adapter can select an extension as a field's active storage. */
    public StructuredFormViewModel assemble(FormBindings bindings, LegacyFormValues row, Set<String> readableKeys,
                                            Set<String> extensionKeys) {
        var pending = new HashSet<>(Set.copyOf(extensionKeys));
        var controls = new ArrayList<Control>();
        var conflicts = new HashSet<String>();
        var untouched = new HashSet<String>();
        for (var group : bindings.groups()) {
            if (group.stream().noneMatch(row.flags()::containsKey)) {
                untouched.addAll(group);
            } else if (group.stream().filter(k -> Boolean.TRUE.equals(row.flags().get(k))).count() > 1) {
                conflicts.addAll(group);
            }
        }
        for (var field : bindings.fields()) {
            String key = field.key();
            boolean flag = field.kind().flag();
            boolean extension = pending.remove(key);
            checkBinding(row, readableKeys, key, flag, extension);
            var scalars = extension ? row.extensions() : row.columns();
            var source = flag ? row.flags() : scalars;
            Presence presence = presence(source, key);
            Issue issue = issue(field, presence, scalars, flag, conflicts.contains(key));
            boolean suggested = field.semantics().emptyHint() && untouched.contains(key);
            controls.add(new Control(field, presence, scalars.get(key), row.flags().get(key), issue, suggested));
        }
        if (!pending.isEmpty()) throw new IllegalArgumentException("Unknown extension binding");
        return new StructuredFormViewModel(bindings.id(), bindings.edition(), controls);
    }

    private static void checkBinding(LegacyFormValues row, Set<String> readableKeys, String key, boolean flag, boolean extension) {
        if (!readableKeys.contains(key) || (flag ? row.columns() : row.flags()).containsKey(key)) {
            throw new IllegalArgumentException("Unauthorized or mismatched binding");
        }
        if (extension && (flag || row.columns().containsKey(key))) {
            throw new IllegalArgumentException("Ambiguous extension binding");
        }
        if (!flag && !extension && !row.columns().containsKey(key)) {
            throw new IllegalArgumentException("Missing native column");
        }
    }

    private static Presence presence(Map<String, ?> source, String key) {
        if (!source.containsKey(key)) return Presence.ABSENT;
        return source.get(key) == null ? Presence.SQL_NULL : Presence.PRESENT;
    }

    private static Issue issue(FormBindings.Field field, Presence presence, Map<String, String> scalars,
                               boolean flag, boolean conflict) {
        if (conflict) return Issue.CONFLICT;
        if (presence == Presence.SQL_NULL) return Issue.SQL_NULL;
        if (!flag && presence == Presence.PRESENT && !FieldValueRules.valid(field, scalars.get(field.key()))) {
            return Issue.UNRECOGNIZED;
        }
        return Issue.NONE;
    }
}
