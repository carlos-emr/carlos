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
import io.github.carlos_emr.carlos.form.structured.service.InitialRadioChoices;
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
record RourkeSnapshot(int patient, int source, int latest, LegacyFormValues values,
                      Map<String, Integer> unusual, RourkeEdition edition) {
    private static final String FORM_CREATED = "formCreated";
    private static final String CONFIRMED_INCOMPLETE = "confirmedIncomplete";
    private static final String START_OF_GESTATION = "c_startOfGestation";

    RourkeSnapshot(int patient, int source, int latest, LegacyFormValues values, Map<String, Integer> unusual) {
        this(patient, source, latest, values, unusual, RourkeEdition.GUIDE_2017);
    }

    private static final Set<String> HEADERS = Set.of("form_class", "form_link", "demographic_no", "formId",
            FORM_CREATED, "studyID", "structuredEditor", CONFIRMED_INCOMPLETE, "submit");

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
        return Objects.toString(values.columns().get(FORM_CREATED), "");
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
        return patch(bindings, expected, posted, Map.of());
    }

    Revision patch(FormBindings bindings, String expected, Map<String, String> posted, Map<String, String> verified) {
        checkHeaders(bindings, expected, posted);
        var pending = new HashSet<>(posted.keySet());
        pending.removeAll(HEADERS);
        var edits = new ArrayList<LegacyPatchService.Edit>();
        var retained = new HashMap<>(unusual);
        var columns = new HashSet<String>();
        var flags = new HashSet<String>();
        for (var field : bindings.fields()) {
            var key = field.key();
            if (field.kind().flag()) flags.add(key);
            else if (!edition.preserved(key) && !LOCKED.contains(key) && !edition.noteKeys.contains(key)) columns.add(key);
            if (!pending.remove(key)) continue;
            var value = posted.get(key);
            edits.add(edit(field, value, columns, retained));
        }
        if (!pending.isEmpty()) throw new IllegalArgumentException("Unknown native edit");
        var policy = new LegacyPatchService(columns, flags, bindings.groups(), edition.noteKeys);
        var candidate = policy.apply(values, fingerprint(), expected, edits);
        candidate = withInitialChoices(bindings, posted.keySet(), candidate);
        if (!verified.isEmpty()) candidate = refreshed(candidate, verified, posted.keySet());
        FormSubmissionValidator.validate(bindings, values, candidate, source == 0,
                "true".equals(posted.get(CONFIRMED_INCOMPLETE)), edition.noteKeys, verified.keySet());
        String start = candidate.columns().get(START_OF_GESTATION);
        String birth = candidate.columns().get("c_birthDate");
        if (start != null && birth != null && !Objects.equals(start, values.columns().get(START_OF_GESTATION))) {
            CompletedWeeksCalculator.calculate(parseDate(start), parseDate(birth));
        }
        return new Revision(candidate, retained);
    }

    /** Only server-verified changes can supply locked columns. A later explicit postal edit wins. */
    private LegacyFormValues refreshed(LegacyFormValues candidate, Map<String, String> verified, Set<String> edits) {
        var columns = new HashMap<>(candidate.columns());
        for (var entry : verified.entrySet()) {
            String key = entry.getKey();
            if (!LOCKED.contains(key) && !RourkeDemographics.FSA.equals(key)) {
                throw new IllegalArgumentException("Unknown demographic change");
            }
            if (!edits.contains(key)) columns.put(key, normalize(edition, key, entry.getValue()));
        }
        return new LegacyFormValues(columns, candidate.flags(), candidate.extensions());
    }

    /** A first save posts each untouched Not Discussed selection as one positive child row. */
    private LegacyFormValues withInitialChoices(FormBindings bindings, Set<String> posted, LegacyFormValues candidate) {
        var initial = InitialRadioChoices.forNewRecord(bindings, source, posted,
                key -> !candidate.flags().containsKey(key));
        if (initial.isEmpty()) return candidate;
        var flags = new HashMap<>(candidate.flags());
        initial.forEach(key -> flags.put(key, true));
        return new LegacyFormValues(candidate.columns(), flags, candidate.extensions());
    }

    private void checkHeaders(FormBindings bindings, String expected, Map<String, String> posted) {
        if (!edition.year.equals(bindings.edition()) || edition.archived(values.columns())) {
            throw new IllegalArgumentException("Unavailable edition or archived record");
        }
        if (!fingerprint().equals(expected)) throw new RehabSubmission.Stale();
        if (!created().equals(posted.get(FORM_CREATED)) || !"".equals(posted.get("studyID"))
                || !("".equals(posted.get(CONFIRMED_INCOMPLETE)) || "true".equals(posted.get(CONFIRMED_INCOMPLETE)))) {
            throw new IllegalArgumentException("Invalid native headers");
        }
    }

    private LegacyPatchService.Edit edit(FormBindings.Field field, String value, Set<String> columns,
                                         Map<String, Integer> retained) {
        String key = field.key();
        if (field.kind().flag()) {
            State state = switch (value) {
                case "on" -> State.TRUE;
                case "" -> State.FALSE;
                default -> throw new IllegalArgumentException("Invalid native flag");
            };
            // A header or scalar name can also occur in imported flags. Only a flag edit replaces its raw value.
            retained.remove(key);
            return new FlagEdit(key, state);
        }
        if (edition.noteKeys.contains(key)) return new ExtensionEdit(key, normalize(edition, key, value));
        if (!columns.contains(key)) throw new IllegalArgumentException("Read-only column");
        return new ColumnEdit(key, normalize(edition, key, value));
    }

    /** Prevent unknown imported flags from shadowing report parameters or supplying image URLs. */
    Properties report(FormBindings bindings) {
        var result = new Properties();
        for (var field : bindings.fields()) {
            String key = field.key();
            if (field.kind().flag()) {
                if (Boolean.TRUE.equals(values.flags().get(key))) result.setProperty(key, "checked='checked'");
            } else {
                var sourceValues = edition.noteKeys.contains(key) ? values.extensions() : values.columns();
                result.setProperty(key, Objects.toString(sourceValues.get(key), ""));
            }
        }
        for (String key : HIDDEN) result.setProperty(key, Objects.toString(values.columns().get(key), ""));
        result.setProperty("c_gestationalAge", gestationalAge(result));
        result.setProperty("updated", "false");
        return result;
    }

    private static String gestationalAge(Properties result) {
        String start = result.getProperty(START_OF_GESTATION, "");
        String birth = result.getProperty("c_birthDate", "");
        String age = "";
        if (!start.isBlank() && !birth.isBlank()) {
            // Retain both recorded values. A historical zero, malformed or reversed date
            // cannot supply a valid derived age. Edits still pass strict validation in patch().
            try {
                var from = parseDate(start);
                var to = parseDate(birth);
                if (from.getYear() > 0 && !to.isBefore(from)) {
                    age = CompletedWeeksCalculator.calculate(from, to).orElseThrow() + " weeks";
                }
            } catch (IllegalArgumentException | ArithmeticException _) {
                age = "";
            }
        }
        return age;
    }
}
