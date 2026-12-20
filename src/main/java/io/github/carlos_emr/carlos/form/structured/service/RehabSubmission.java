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
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;

import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Strict full submission. Only unchecked checkboxes may be omitted.
 * @param fingerprint server-held opening fingerprint
 * @param posted unique, scoped request parameters including form metadata
 * @since 2026-12-19
 */
public record RehabSubmission(String fingerprint, Map<String, String> posted) {
    public RehabSubmission {
        posted = Map.copyOf(posted);
    }

    @Override public String toString() { return "RehabSubmission[redacted]"; }

    /** Another committed save, changed demographics or a replay requires a fresh page. */
    public static final class Stale extends IllegalStateException {
        private static final long serialVersionUID = 1L;
        public Stale() { super("Reopen this form from the chart"); }
    }

    /**
     * Apply completion validation unless the exact submission was acknowledged.
     * @param snapshot freshly loaded source
     * @param bindings approved native fields
     * @return complete answers ready for a new version
     * @throws Stale if the opening no longer matches the source
     * @throws IllegalArgumentException for invalid input or an unconfirmed incomplete form
     */
    public LegacyFormValues validate(RehabSnapshot snapshot, FormBindings bindings) {
        return validate(snapshot, bindings, true);
    }

    /**
     * @param snapshot freshly loaded source
     * @param bindings approved native fields
     * @param checkCompletion true to require completion or an explicit acknowledgement
     * @return validated complete answer map, retaining untouched nulls
     * @throws Stale for an obsolete opening
     * @throws IllegalArgumentException for invalid input or an unmet completion policy
     */
    public LegacyFormValues validate(RehabSnapshot snapshot, FormBindings bindings, boolean checkCompletion) {
        return validate(snapshot, bindings, _ -> checkCompletion);
    }

    /**
     * @param snapshot freshly loaded source
     * @param bindings approved native fields
     * @param completion policy returning true to request a completion check. The validator
     *        determines completeness and accepts an acknowledgement for an incomplete candidate.
     * @return validated complete answers
     * @throws Stale if the source changed after opening
     * @throws IllegalArgumentException for invalid input or missing required confirmation
     */
    public LegacyFormValues validate(RehabSnapshot snapshot, FormBindings bindings,
                                     java.util.function.Predicate<LegacyFormValues> completion) {
        return validate(snapshot, bindings, completion, null);
    }

    /**
     * Also verify the package's action policy, ranges and dependent calculations.
     * @param snapshot source loaded under the write lock
     * @param definition pinned package used at opening
     * @return validated complete answers
     * @throws Stale for an obsolete opening
     * @throws IllegalArgumentException for inconsistent inputs, calculations or acknowledgements
     * @throws IllegalStateException when the pinned workflow cannot be loaded
     */
    public LegacyFormValues validate(RehabSnapshot snapshot, NativeFormRegistry.Definition definition) {
        try {
            String action = switch (posted.get("submit")) {
                case "save" -> "save";
                case "exit" -> "saveExit";
                case null, default -> throw new IllegalArgumentException("Unknown rehabilitation action");
            };
            return validate(snapshot, definition.bindings(),
                    values -> definition.requiresCompletion(action, values), RehabWorkflow.read(definition));
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("Cannot load questionnaire rules", ex);
        }
    }

    private LegacyFormValues validate(RehabSnapshot snapshot, FormBindings bindings,
                                      java.util.function.Predicate<LegacyFormValues> completion,
                                      RehabWorkflow workflow) {
        String acknowledgement = validateHeader(snapshot);
        var previous = snapshot.values();
        var flags = new HashMap<>(previous.flags());
        var text = new HashMap<>(previous.columns());
        var confirmed = applyFlags(snapshot, flags);
        applyText(bindings, text);
        var candidate = new LegacyFormValues(text, flags, confirmed);
        var verified = workflow == null ? Set.<String>of()
                : workflow.validate(snapshot, candidate, posted.get("confirmedRanges"));
        FormSubmissionValidator.validate(bindings, previous, candidate, snapshot.source() == 0,
                !completion.test(candidate) || "true".equals(acknowledgement), Set.of(), verified);
        return candidate;
    }

    /**
     * Restore only the opening day from the server ticket. Validation still compares the
     * full snapshot rebuilt under the patient lock, including demographics and latest revision.
     *
     * @param current freshly reloaded questionnaire
     * @return current answers with the original creation date for an unsaved form
     * @throws Stale if the ticket does not carry a valid fingerprint
     */
    public RehabSnapshot atOpening(RehabSnapshot current) {
        if (current.source() != 0) return current;
        try {
            return NativeOpeningDate.from(fingerprint).map(current::openedOn).orElse(current);
        } catch (ConcurrentModificationException _) {
            throw new Stale();
        }
    }

    private String validateHeader(RehabSnapshot snapshot) {
        if (!NativeOpeningDate.matches(fingerprint, snapshot.fingerprint())) throw new Stale();
        if (!snapshot.created().equals(posted.get("formCreated"))
                || !snapshot.studyId().equals(posted.get("studyID"))) {
            throw new IllegalArgumentException("Inconsistent form header");
        }
        String acknowledgement = posted.get("confirmedIncomplete");
        if (!"".equals(acknowledgement) && !"true".equals(acknowledgement)) {
            throw new IllegalArgumentException("Invalid acknowledgement");
        }
        return acknowledgement;
    }

    // Keep confirmations as request-only metadata on the validated answers. An omitted
    // checkbox never confirms an unrecognized byte, even if another choice was edited.
    private Map<String, String> applyFlags(RehabSnapshot snapshot, Map<String, Boolean> flags) {
        var confirmed = new HashMap<String, String>();
        for (var entry : flags.entrySet()) {
            String key = entry.getKey();
            String value = posted.get(key);
            if (RehabSnapshot.REVIEWED_UNCHECKED.equals(value)
                    && snapshot.source() > 0 && snapshot.nonstandard().containsKey(key)) {
                confirmed.put(key, value);
                entry.setValue(false);
                continue;
            }
            if (value != null && !"on".equals(value)) throw new IllegalArgumentException("Invalid checkbox");
            boolean checked = value != null;
            if (checked != Boolean.TRUE.equals(entry.getValue())) entry.setValue(checked);
        }
        return confirmed;
    }

    private void applyText(FormBindings bindings, Map<String, String> text) {
        var multiline = bindings.fields().stream().filter(field -> field.kind() == FormBindings.Kind.TEXTAREA)
                .map(FormBindings.Field::key).collect(Collectors.toUnmodifiableSet());
        for (var entry : text.entrySet()) {
            applyTextEntry(entry, multiline);
        }
    }

    private void applyTextEntry(Map.Entry<String, String> entry, Set<String> multiline) {
        String key = entry.getKey();
        String value = posted.get(key);
        if (value == null || value.indexOf(0) >= 0) throw new IllegalArgumentException("Invalid text input");
        // Browsers submit a textarea with CRLF. Compare its rendered lines without rewriting
        // untouched imported text, including mixed endings, single-line projections and SQL NULL.
        String stored = entry.getValue();
        String displayed = stored == null ? "" : stored;
        if (multiline.contains(key)) {
            value = lines(value);
            displayed = lines(displayed);
        } else {
            if (value.contains("\n") || value.contains("\r")) {
                throw new IllegalArgumentException("Invalid single-line input");
            }
            displayed = displayed.replace("\r", "").replace("\n", "");
        }
        if (!value.equals(displayed)) {
            if (value.codePointCount(0, value.length()) > 255) throw new IllegalArgumentException("Text too long");
            entry.setValue(value);
        }
    }

    private static String lines(String value) {
        return value.replace("\r\n", "\n").replace('\r', '\n');
    }
}
