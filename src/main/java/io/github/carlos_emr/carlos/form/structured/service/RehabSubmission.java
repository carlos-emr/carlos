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

import java.util.HashMap;
import java.util.Map;

/** Strict, full-page native submission. Only unchecked checkboxes may be omitted. */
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

    public LegacyFormValues validate(RehabSnapshot snapshot, FormBindings bindings) {
        if (!snapshot.fingerprint().equals(fingerprint)) throw new Stale();
        if (!snapshot.created().equals(posted.get("formCreated"))
                || !snapshot.studyId().equals(posted.get("studyID"))) {
            throw new IllegalArgumentException("Inconsistent form header");
        }
        String acknowledgement = posted.get("confirmedIncomplete");
        if (!"".equals(acknowledgement) && !"true".equals(acknowledgement)) {
            throw new IllegalArgumentException("Invalid acknowledgement");
        }
        var previous = snapshot.values();
        var flags = new HashMap<>(previous.flags());
        var text = new HashMap<>(previous.columns());
        for (String key : flags.keySet()) {
            String value = posted.get(key);
            if (value != null && !"on".equals(value)) throw new IllegalArgumentException("Invalid checkbox");
            boolean checked = value != null;
            if (checked != Boolean.TRUE.equals(flags.get(key))) flags.put(key, checked);
        }
        for (String key : text.keySet()) {
            String value = posted.get(key);
            if (value == null || value.codePointCount(0, value.length()) > 255 || value.indexOf(0) >= 0
                    || value.contains("\n") || value.contains("\r")) {
                throw new IllegalArgumentException("Invalid single-line input");
            }
            // A browser projects NULL to empty and strips line breaks in single-line controls.
            String stored = text.get(key);
            String displayed = stored == null ? "" : stored.replace("\r", "").replace("\n", "");
            if (!value.equals(displayed)) text.put(key, value);
        }
        var candidate = new LegacyFormValues(text, flags, Map.of());
        FormSubmissionValidator.validate(bindings, previous, candidate, snapshot.source() == 0,
                "true".equals(acknowledgement));
        return candidate;
    }
}
