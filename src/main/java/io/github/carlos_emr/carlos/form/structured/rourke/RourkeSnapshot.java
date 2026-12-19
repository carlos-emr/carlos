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
package io.github.carlos_emr.carlos.form.structured.rourke;

import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.CompletedWeeksCalculator;
import io.github.carlos_emr.carlos.form.structured.service.FormSubmissionValidator;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.ColumnEdit;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.ExtensionEdit;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.FlagEdit;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.State;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.form.structured.service.SubmissionFingerprint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;

import static io.github.carlos_emr.carlos.form.structured.rourke.RourkeSchema.*;

/** One authorized version, including columns that have no corresponding screen control. */
record RourkeSnapshot(int patient, int source, int latest, LegacyFormValues values, Map<String, Integer> unusual) {
    private static final Set<String> HEADERS = Set.of("form_class", "form_link", "demographic_no", "formId",
            "formCreated", "studyID", "structuredEditor", "confirmedIncomplete", "submit");

    RourkeSnapshot {
        unusual = Map.copyOf(unusual);
    }

    @Override public String toString() { return "RourkeSnapshot[redacted]"; }

    /** Keep non-boolean database values with the validated row until the append is verified. */
    record Revision(LegacyFormValues values, Map<String, Integer> unusual) {
        Revision {
            unusual = Map.copyOf(unusual);
        }

        @Override public String toString() { return "Revision[redacted]"; }
    }

    String created() {
        return Objects.toString(values.columns().get("formCreated"), "");
    }

    String fingerprint() {
        var metadata = new HashMap<>(values.extensions());
        metadata.put("patient", Integer.toString(patient));
        metadata.put("source", Integer.toString(source));
        metadata.put("latest", Integer.toString(latest));
        unusual.forEach((key, raw) -> metadata.put("raw." + key, raw.toString()));
        return SubmissionFingerprint.snapshot(new LegacyFormValues(values.columns(), values.flags(), metadata));
    }

    /** The host decoded duplicate-free sparse edits. An unchecked member of a touched group is explicit. */
    Revision patch(FormBindings bindings, String expected, Map<String, String> posted) {
        if (!fingerprint().equals(expected)) throw new RehabSubmission.Stale();
        if (!created().equals(posted.get("formCreated")) || !"".equals(posted.get("studyID"))
                || !Set.of("", "true").contains(posted.get("confirmedIncomplete"))) {
            throw new IllegalArgumentException("Invalid native headers");
        }
        var pending = new HashSet<>(posted.keySet());
        pending.removeAll(HEADERS);
        var edits = new ArrayList<LegacyPatchService.Edit>();
        var retained = new HashMap<>(unusual);
        var columns = new HashSet<String>();
        var flags = new HashSet<String>();
        for (var field : bindings.fields()) {
            var key = field.key();
            if (field.kind().flag()) flags.add(key);
            else if (!LOCKED.contains(key) && !NOTES.contains(key)) columns.add(key);
            if (!pending.remove(key)) continue;
            var value = posted.get(key);
            if (field.kind().flag()) {
                State state = switch (value) {
                    case "on" -> State.TRUE;
                    case "" -> State.FALSE;
                    default -> throw new IllegalArgumentException("Invalid native flag");
                };
                edits.add(new FlagEdit(key, state));
                // A header or scalar name can also occur in imported flags. Only a flag edit replaces its raw value.
                retained.remove(key);
            } else if (NOTES.contains(key)) {
                edits.add(new ExtensionEdit(key, normalize(key, value)));
            } else {
                if (!columns.contains(key)) throw new IllegalArgumentException("Read-only column");
                edits.add(new ColumnEdit(key, normalize(key, value)));
            }
        }
        if (!pending.isEmpty()) throw new IllegalArgumentException("Unknown native edit");
        var policy = new LegacyPatchService(columns, flags, bindings.groups(), NOTES);
        var candidate = policy.apply(values, fingerprint(), expected, edits);
        FormSubmissionValidator.validate(bindings, values, candidate, source == 0,
                "true".equals(posted.get("confirmedIncomplete")), NOTES);
        String start = candidate.columns().get("c_startOfGestation");
        String birth = candidate.columns().get("c_birthDate");
        if (start != null && birth != null && !Objects.equals(start, values.columns().get("c_startOfGestation"))) {
            CompletedWeeksCalculator.calculate(parseDate(start), parseDate(birth));
        }
        return new Revision(candidate, retained);
    }

    /** Prevent unknown imported flags from shadowing report parameters or supplying image URLs. */
    Properties report(FormBindings bindings) {
        var result = new Properties();
        for (var field : bindings.fields()) {
            String key = field.key();
            if (field.kind().flag()) {
                if (Boolean.TRUE.equals(values.flags().get(key))) result.setProperty(key, "checked='checked'");
            } else {
                var sourceValues = NOTES.contains(key) ? values.extensions() : values.columns();
                result.setProperty(key, Objects.toString(sourceValues.get(key), ""));
            }
        }
        for (String key : HIDDEN) result.setProperty(key, Objects.toString(values.columns().get(key), ""));
        String start = result.getProperty("c_startOfGestation", "");
        String birth = result.getProperty("c_birthDate", "");
        String age = "";
        if (!start.isBlank() && !birth.isBlank()) {
            int weeks = CompletedWeeksCalculator.calculate(parseDate(start), parseDate(birth)).orElseThrow();
            age = weeks + " weeks";
        }
        result.setProperty("c_gestationalAge", age);
        result.setProperty("updated", "false");
        return result;
    }
}
