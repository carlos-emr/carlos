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

import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Stateless with respect to patients. Construct once per validated, immutable edit
 * policy. The caller must recheck access, identity and revision under a write lock.
 */
public final class LegacyPatchService {
    public sealed interface Edit permits ColumnEdit, FlagEdit, ExtensionEdit {
        String key();
    }

    /** A null value explicitly sets SQL NULL. */
    public record ColumnEdit(String key, String value) implements Edit {
        @Override public String toString() { return "ColumnEdit[redacted]"; }
    }

    /** Creates or replaces one approved extension. Null means SQL NULL, never absence. */
    public record ExtensionEdit(String key, String value) implements Edit {
        @Override public String toString() { return "ExtensionEdit[redacted]"; }
    }

    public enum State { TRUE, FALSE, SQL_NULL, REMOVE_ROW }

    public record FlagEdit(String key, State value) implements Edit {
        public FlagEdit {
            Objects.requireNonNull(value, "Missing flag state");
        }
        @Override public String toString() { return "FlagEdit[redacted]"; }
    }

    public enum Reason { STALE, DUPLICATE, FORBIDDEN, CONFLICT, UNBOUND, PARTIAL_GROUP }

    public static final class Rejected extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        private final Reason reason;

        private Rejected(Reason reason) {
            super(reason.name());
            this.reason = reason;
        }

        public Reason reason() { return reason; }
    }

    private final Set<String> columns;
    private final Set<String> flags;
    private final Set<String> extensions;
    private final List<Set<String>> exclusiveGroups;

    /** Keys come from the approved adapter intersected with the user's writable fields. */
    public LegacyPatchService(Set<String> columns, Set<String> flags, List<Set<String>> exclusiveGroups) {
        this(columns, flags, exclusiveGroups, Set.of());
    }

    public LegacyPatchService(Set<String> columns, Set<String> flags, List<Set<String>> exclusiveGroups,
                              Set<String> extensionKeys) {
        this.columns = Set.copyOf(columns);
        this.flags = Set.copyOf(flags);
        this.extensions = Set.copyOf(extensionKeys);
        this.exclusiveGroups = exclusiveGroups.stream().map(Set::copyOf).toList();
        if (!Collections.disjoint(this.columns, this.flags)
                || !Collections.disjoint(this.extensions, this.columns)
                || !Collections.disjoint(this.extensions, this.flags)
                || this.extensions.stream().anyMatch(String::isBlank)
                || this.columns.stream().anyMatch(String::isBlank)
                || this.flags.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("Ambiguous or blank field binding");
        }
        var grouped = new HashSet<String>();
        for (var group : this.exclusiveGroups) {
            if (group.size() < 2 || !this.flags.containsAll(group)
                    || !Collections.disjoint(grouped, group)) {
                throw new IllegalArgumentException("Invalid exclusive group");
            }
            grouped.addAll(group);
        }
    }

    /**
     * Build a candidate for a single revision. Omission is always a no-op.
     * Never fold edit lists into a request map before checking duplicates.
     */
    public LegacyFormValues apply(LegacyFormValues source, String currentRevision,
                                  String expectedRevision, List<? extends Edit> edits) {
        if (currentRevision == null || currentRevision.isBlank() || !currentRevision.equals(expectedRevision)) {
            throw new Rejected(Reason.STALE);
        }
        if (!Collections.disjoint(extensions, source.columns().keySet())
                || !Collections.disjoint(extensions, source.flags().keySet())) {
            throw new Rejected(Reason.UNBOUND);
        }
        var values = new LinkedHashMap<>(source.columns());
        var choices = new LinkedHashMap<>(source.flags());
        var extra = new LinkedHashMap<>(source.extensions());
        var touched = new HashSet<String>();
        for (var edit : List.copyOf(edits)) {
            String key = edit.key();
            if (key == null || key.isBlank()) {
                throw new Rejected(Reason.FORBIDDEN);
            }
            if (!touched.add(key)) {
                throw new Rejected(Reason.DUPLICATE);
            }
            applyChange(edit, key, values, choices, extra);
        }
        checkGroups(touched, choices);
        return new LegacyFormValues(values, choices, extra);
    }

    private void applyChange(Edit edit, String key, Map<String, String> values, Map<String, Boolean> choices,
                             Map<String, String> extra) {
        switch (edit) {
            case ColumnEdit(_, var value) -> {
                if (!columns.contains(key)) {
                    throw new Rejected(Reason.FORBIDDEN);
                }
                if (!values.containsKey(key) || choices.containsKey(key)) {
                    throw new Rejected(Reason.UNBOUND);
                }
                values.put(key, value);
            }
            case ExtensionEdit(_, var value) -> {
                if (!extensions.contains(key)) throw new Rejected(Reason.FORBIDDEN);
                extra.put(key, value);
            }
            case FlagEdit(_, var state) -> {
                if (!flags.contains(key)) {
                    throw new Rejected(Reason.FORBIDDEN);
                }
                if (values.containsKey(key)) {
                    throw new Rejected(Reason.UNBOUND);
                }
                updateFlag(choices, key, state);
            }
        }
    }

    private static void updateFlag(Map<String, Boolean> choices, String key, State state) {
        switch (state) {
            case TRUE -> choices.put(key, true);
            case FALSE -> choices.put(key, false);
            case SQL_NULL -> choices.put(key, null);
            case REMOVE_ROW -> choices.remove(key);
            default -> throw new Rejected(Reason.FORBIDDEN);
        }
    }

    private void checkGroups(Set<String> touched, Map<String, Boolean> choices) {
        for (var group : exclusiveGroups) {
            if (Collections.disjoint(touched, group)) continue;
            if (!touched.containsAll(group)) throw new Rejected(Reason.PARTIAL_GROUP);
            if (group.stream().filter(key -> Boolean.TRUE.equals(choices.get(key))).count() > 1) {
                throw new Rejected(Reason.CONFLICT);
            }
        }
    }
}
