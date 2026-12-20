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
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Action;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Validate an already authorized candidate after applying an explicit patch.
 * The adapter resolves native types and names, handles scope and ownership,
 * and must bind any incomplete-form acknowledgement to this exact submission.
 * @since 2026-12-19
 */
public final class FormSubmissionValidator {
    private FormSubmissionValidator() {}

    /**
     * Distinguishes unsupported historical writes, mismatched field sets, changed protected
     * answers, invalid scalars, competing choices, inconsistent visits and missing confirmations.
     */
    public enum Reason {
        HISTORICAL_ONLY, INVALID_BINDING, READ_ONLY, INVALID_VALUE, CONFLICT, INVALID_VISIT, INCOMPLETE
    }

    /** A handler can distinguish a confirmation prompt from a hard failure without echoing submitted values. */
    public static final class Rejected extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        private final Reason reason;
        private final String field;

        private Rejected(Reason reason) {
            this(reason, null);
        }

        private Rejected(Reason reason, String field) {
            super(reason.name());
            this.reason = reason;
            this.field = field;
        }

        public Reason reason() { return reason; }
        public Optional<String> field() { return Optional.ofNullable(field); }
    }

    /**
     * Validate an authorized complete candidate after applying its patch. First saves check all
     * scalar and choice constraints. Existing versions preserve untouched legacy values and check
     * changes and their dependent visits. Completion always considers the whole candidate.
     * @param bindings selected edition and storage mappings
     * @param previous trusted opening values
     * @param candidate proposed complete values
     * @param firstSave true when the chart has no source revision for this submission
     * @param confirmedIncomplete true only when completion is waived or this exact edit was acknowledged
     * @throws Rejected on a binding, value, permission, consistency or completion failure
     */
    public static void validate(FormBindings bindings, LegacyFormValues previous, LegacyFormValues candidate,
                                boolean firstSave, boolean confirmedIncomplete) {
        validate(bindings, previous, candidate, firstSave, confirmedIncomplete, Set.of());
    }

    /**
     * Apply the same revision and completion checks with a separate supplemental store.
     * @param bindings authorized edition
     * @param previous trusted opening values
     * @param candidate complete values after applying the submitted patch
     * @param firstSave true to validate all values, false to preserve unchanged history
     * @param confirmedIncomplete true when waived or acknowledged for this exact submission
     * @param extensionKeys keys that must bind to supplemental storage instead of native columns
     * @throws Rejected on any validation failure, including an unused supplemental key
     */
    public static void validate(FormBindings bindings, LegacyFormValues previous, LegacyFormValues candidate,
                                boolean firstSave, boolean confirmedIncomplete, Set<String> extensionKeys) {
        validate(bindings, previous, candidate, firstSave, confirmedIncomplete, extensionKeys, Set.of());
    }

    /**
     * Validates the candidate, including independently recomputed server outputs.
     * @param bindings verified package bindings
     * @param previous exact source revision
     * @param candidate prepared append
     * @param firstSave whether this creates a new record
     * @param confirmedIncomplete whether incomplete answers were acknowledged
     * @param extensionKeys separately persisted fields
     * @param verifiedOutputs read-only keys recomputed by the server after excluding client edits
     */
    public static void validate(FormBindings bindings, LegacyFormValues previous, LegacyFormValues candidate,
                                boolean firstSave, boolean confirmedIncomplete, Set<String> extensionKeys,
                                Set<String> verifiedOutputs) {
        if (bindings.schema() != 2 || (!bindings.actions().isEmpty()
                && !bindings.actions().contains(Action.SAVE) && !bindings.actions().contains(Action.SAVE_EXIT))) {
            throw new Rejected(Reason.HISTORICAL_ONLY);
        }
        var pending = new HashSet<>(Set.copyOf(extensionKeys));
        var validation = new Validation(previous, candidate, firstSave, verifiedOutputs);
        for (var field : bindings.fields()) {
            validation.checkField(field, pending.remove(field.key()));
        }
        if (!pending.isEmpty()) throw new Rejected(Reason.INVALID_BINDING);
        validation.checkGroups(bindings);
        validation.checkVisits(bindings);
        if (!confirmedIncomplete) validation.checkCompletion(bindings);
    }

    /** Counts and normalized visit inputs belong to one validation pass, never a session. */
    private static final class Validation {
        private final LegacyFormValues previous;
        private final LegacyFormValues candidate;
        private final boolean firstSave;
        private final Set<String> verifiedOutputs;
        private final Map<String, String> before = new HashMap<>();
        private final Map<String, String> after = new HashMap<>();
        private final Counts totals = new Counts();
        private final Map<Integer, Counts> pages = new HashMap<>();
        private final Map<String, Counts> grouped = new HashMap<>();

        private Validation(LegacyFormValues previous, LegacyFormValues candidate, boolean firstSave, Set<String> verifiedOutputs) {
            this.previous = previous;
            this.candidate = candidate;
            this.firstSave = firstSave;
            this.verifiedOutputs = verifiedOutputs;
        }

        private void checkField(FormBindings.Field field, boolean extension) {
            Counts local = pages.computeIfAbsent(field.page(), _ -> new Counts());
            if (field.kind().flag()) checkFlag(field, extension, local);
            else checkText(field, extension, local);
        }

        private void checkFlag(FormBindings.Field field, boolean extension, Counts local) {
            String key = field.key();
            if (extension || previous.columns().containsKey(key) || candidate.columns().containsKey(key)) {
                throw new Rejected(Reason.INVALID_BINDING, key);
            }
            if (field.group() != null) {
                grouped.put(key, local);
            } else if (Boolean.TRUE.equals(candidate.flags().get(key))) {
                totals.checks++;
                local.checks++;
            }
        }

        private void checkText(FormBindings.Field field, boolean extension, Counts local) {
            String key = field.key();
            var old = extension ? previous.extensions() : previous.columns();
            var current = extension ? candidate.extensions() : candidate.columns();
            checkTextBinding(key, extension, old, current);
            String value = current.get(key);
            boolean changed = old.containsKey(key) != current.containsKey(key) || !Objects.equals(old.get(key), value);
            if (changed && field.readOnly() && field.semantics().valueType() != FormBindings.ValueType.DATE
                    && !verifiedOutputs.contains(key)) {
                throw new Rejected(Reason.READ_ONLY, key);
            }
            if ((firstSave || changed) && !FieldValueRules.valid(field, value)) {
                throw new Rejected(Reason.INVALID_VALUE, key);
            }
            if ((field.kind() == Kind.TEXT || field.kind() == Kind.TEXTAREA) && FieldValueRules.hasText(value)) {
                totals.texts++;
                local.texts++;
            }
            before.put(key, firstSave ? null : old.get(key));
            after.put(key, value);
        }

        private void checkTextBinding(String key, boolean extension, Map<String, String> old, Map<String, String> current) {
            if (previous.flags().containsKey(key) || candidate.flags().containsKey(key)
                    || (extension && (previous.columns().containsKey(key) || candidate.columns().containsKey(key)))
                    || (!extension && (!old.containsKey(key) || !current.containsKey(key)))
                    || (old.containsKey(key) && !current.containsKey(key))) {
                throw new Rejected(Reason.INVALID_BINDING, key);
            }
        }

        private void checkGroups(FormBindings bindings) {
            for (var group : bindings.groups()) {
                long count = group.stream().filter(key -> Boolean.TRUE.equals(candidate.flags().get(key))).count();
                if (count == 1) {
                    totals.checks++;
                    var local = grouped.get(group.iterator().next());
                    if (local == null) throw new Rejected(Reason.INVALID_BINDING);
                    local.checks++;
                }
                if (count > 1 && (firstSave || group.stream().anyMatch(key ->
                        previous.flags().containsKey(key) != candidate.flags().containsKey(key)
                        || !Objects.equals(previous.flags().get(key), candidate.flags().get(key))))) {
                    throw new Rejected(Reason.CONFLICT);
                }
            }
        }

        private void checkVisits(FormBindings bindings) {
            try {
                VisitValidator.validateReferences(bindings, before, after);
            } catch (IllegalArgumentException _) {
                throw new Rejected(Reason.INVALID_VISIT);
            }
        }

        private void checkCompletion(FormBindings bindings) {
            totals.verify(bindings.completion(), after);
            for (var entry : bindings.pageCompletion().entrySet()) {
                var local = pages.get(entry.getKey());
                if (local == null) throw new Rejected(Reason.INVALID_BINDING);
                local.verify(entry.getValue(), after);
            }
        }
    }

    /** Count one canonical answer per field or group. Layout mirrors do not contribute. */
    private static final class Counts {
        private int checks;
        private int texts;

        private void verify(FormBindings.Completion rule, Map<String, String> values) {
            if (checks < rule.minimumChecks() || texts < rule.minimumTexts()
                    || rule.expectedTextKeys().stream().anyMatch(key -> !FieldValueRules.hasText(values.get(key)))) {
                throw new Rejected(Reason.INCOMPLETE);
            }
        }
    }
}
