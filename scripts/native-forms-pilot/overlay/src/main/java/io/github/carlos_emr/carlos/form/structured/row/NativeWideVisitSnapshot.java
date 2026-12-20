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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.structured.model.FieldValueRules;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeDemographics;
import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.InitialRadioChoices;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.ChartRefresh;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.SubmissionFingerprint;
import io.github.carlos_emr.carlos.form.structured.service.VisitValidator;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel.Issue;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** An immutable, patient-bound snapshot across the full guide, including unmounted source columns. */
record NativeWideVisitSnapshot(int patient, int source, int latest, NativePartitionedStore.Source selected,
                               Map<String, String> current, String sex) {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final String NAME = "c_pName";
    private static final String BIRTH = "c_birthDate";
    private static final String FSA = "c_fsa";
    private static final Map<String, String> LABELS = Map.of(NAME, "Name", BIRTH, "Birth date", FSA, "Forward sorting area");

    NativeWideVisitSnapshot {
        if (patient <= 0 || source < 0 || source > latest
                || !NativeWideVisitAdapter.CONTRACT.columns().keySet().equals(selected.raw().keySet())
                || !Integer.toString(patient).equals(selected.raw().get("demographic_no"))
                || !Objects.equals(source == 0 ? null : Integer.toString(source), selected.raw().get("ID"))) {
            throw new IllegalArgumentException("Invalid wide visit");
        }
        current = Collections.unmodifiableMap(new HashMap<>(current));
    }

    @Override public String toString() { return "WideVisit[redacted]"; }

    private static String boundedName(String name) {
        return name == null || name.codePointCount(0, name.length()) <= 60
                ? name : name.substring(0, name.offsetByCodePoints(0, 59)) + "…";
    }

    /** Only an edited CHAR(3) prefix loses its right padding on MariaDB readback. */
    private static String postalPrefix(String value) {
        if (value.codePointCount(0, value.length()) > 3) throw new IllegalArgumentException("Postal prefix too long");
        return FieldValueRules.withoutFixedPadding(value);
    }

    static Map<String, String> newChart(Demographic chart, LocalDate today) {
        var raw = new LinkedHashMap<String, String>();
        for (var c : NativeWideVisitAdapter.CONTRACT.columns().values()) {
            raw.put(c.name(), switch (c.type()) {
                case "int(11)" -> "-1";
                case "tinyint(1)" -> "0";
                default -> null;
            });
        }
        raw.put("formCreated", today.toString());
        raw.put("demographic_no", chart.getDemographicNo().toString());
        raw.put(NAME, chart.getFirstName() != null && chart.getLastName() != null ? chart.getFormattedName()
                : Objects.toString(chart.getLastName(), "") + ", " + Objects.toString(chart.getFirstName(), ""));
        String postal = Objects.toString(chart.getPostal(), "").replaceAll("\\s+", "");
        raw.put(FSA, postal.length() >= 6 ? postal.substring(0, 3) : "");
        try {
            var dob = LocalDate.of(Integer.parseInt(chart.getYearOfBirth()), Integer.parseInt(chart.getMonthOfBirth()),
                    Integer.parseInt(chart.getDateOfBirth()));
            if (dob.getYear() >= 1000 && !dob.isAfter(today)) raw.put(BIRTH, dob.toString());
        } catch (NumberFormatException | DateTimeException invalid) {
            // The opening presents a missing birth date for clinical review.
        }
        return raw;
    }

    private String fingerprint() {
        var chart = new HashMap<>(current);
        chart.remove("formCreated");
        chart.put("source", Integer.toString(source));
        chart.put("latest", Integer.toString(latest));
        chart.put("sex", sex);
        chart.put("oscar", Boolean.toString(selected.oscar()));
        if (selected.supplement().ancestor() > 0) {
            chart.put("archiveSource", Integer.toString(selected.supplement().ancestor()));
            selected.supplement().values().forEach((k, v) -> chart.put("archive." + k, v));
        }
        return SubmissionFingerprint.snapshot(new LegacyFormValues(selected.raw(), Map.of(), chart));
    }

    private String scalar(String key, String value) {
        if (NAME.equals(key) && source == 0) return boundedName(value);
        if (value == null || !"date".equals(NativeWideVisitAdapter.CONTRACT.columns().get(key).type())) return value;
        try {
            return DATE.format(LocalDate.parse(value));
        } catch (DateTimeException unrecognized) {
            return value;
        }
    }

    Opening opening(FormBindings bindings, Map<String, Object> context) {
        return opening(bindings, context, false);
    }

    Opening opening(FormBindings bindings, Map<String, Object> context, boolean xmlRequired) {
        var columns = new LinkedHashMap<String, String>();
        var flags = new LinkedHashMap<String, Boolean>();
        var issues = new HashMap<String, String>();
        var raw = selected.raw();
        for (var field : bindings.fields()) {
            String key = field.key(), value = raw.get(key);
            if (field.kind().flag()) {
                // Only an unsaved visit may show the pinned edition's initial radio choices.
                // Represent every historical key, including SQL NULL, so it cannot receive a hint.
                if (source > 0) flags.put(key, value == null ? null : "1".equals(value));
                if (value != null && !"1".equals(value) && !"0".equals(value)) issues.put(key, Issue.UNRECOGNIZED.code());
            } else columns.put(key, scalar(key, value));
        }
        for (var group : bindings.groups()) {
            if (group.stream().filter(key -> Boolean.TRUE.equals(flags.get(key))).count() > 1)
                group.forEach(key -> issues.put(key, "conflict"));
        }
        var warnings = new java.util.ArrayList<String>();
        if (xmlRequired) warnings.add("Read only. This trial cannot create the required XML archive for a partitioned record.");
        if (selected.supplement().ancestor() > 0) warnings.add(selected.supplement().disclosure());
        if (source == 0 && !Objects.equals(raw.get(NAME), boundedName(raw.get(NAME)))) {
            warnings.add("The full name exceeds the original form length. Verify the chart and the shortened name before saving.");
        }
        if (!warnings.isEmpty()) context.put("launchWarnings", List.copyOf(warnings));
        String birth = raw.get(BIRTH);
        try {
            if (birth == null || LocalDate.parse(birth).getYear() < 1000) throw new DateTimeException("Missing birth date");
            context.put("birthDate", birth);
        } catch (DateTimeException invalid) {
            context.put("birthDateUnavailable", true);
            issues.put(BIRTH, Issue.UNRECOGNIZED.code());
        }
        if (source > 0 && (!Objects.equals(boundedName(current.get(NAME)), raw.get(NAME))
                || !Objects.equals(current.get(BIRTH), birth))) context.put("identityMismatch", true);
        return new Opening(Objects.toString(scalar("formCreated", raw.get("formCreated")), ""), "", fingerprint(),
                new LegacyFormValues(columns, flags, Map.of()), Set.of(), context, issues, xmlRequired || source > 0 && source != latest);
    }

    private String recorded(String key) {
        return scalar(key, selected.raw().get(key));
    }

    /** Only an editable, latest revision can offer a change. Its original values still drive all reports. */
    Map<String, Object> proposal(Demographic chart) {
        if (source == 0 || source != latest) return Map.of();
        if (!Integer.valueOf(patient).equals(chart.getDemographicNo())) throw new SecurityException("Unknown chart");
        var changes = RourkeDemographics.changes(chart, this::recorded);
        if (changes.isEmpty()) return Map.of();
        var display = new HashMap<String, Object>();
        if (changes.containsKey(BIRTH)) {
            display.put("birthDate", LocalDate.parse(changes.get(BIRTH), DATE).toString());
            display.put("initialAgeUnit", "day");
            display.put("birthDateUnavailable", false);
        }
        display.put("identityMismatch",
                !Objects.equals(changes.getOrDefault(NAME, recorded(NAME)), boundedName(current.get(NAME)))
                || !Objects.equals(changes.getOrDefault(BIRTH, recorded(BIRTH)), scalar(BIRTH, current.get(BIRTH))));
        return Map.of("changes", changes, "display", display, "labels", LABELS,
                "version", RourkeDemographics.version(patient, source, changes));
    }

    /** Recompute the proposal under the patient lock. Client fields cannot supply the name or birth date. */
    Map<String, String> applyConfirmed(FormBindings bindings, String version, String provider,
                                       Map<String, String> posted, Demographic chart) {
        var edits = new HashMap<>(posted);
        String accepted = edits.remove(ChartRefresh.VERSION);
        var changes = RourkeDemographics.verified(patient, source, latest, this::recorded, chart, accepted);
        var row = apply(bindings, version, provider, edits);
        for (var entry : changes.entrySet()) {
            String key = entry.getKey();
            if (!LABELS.containsKey(key)) throw new IllegalArgumentException("Unknown chart field");
            if (FSA.equals(key) && edits.containsKey(key)) continue;
            String value = entry.getValue();
            row.put(key, BIRTH.equals(key) ? LocalDate.parse(value, DATE).toString() : value);
        }
        return row;
    }

    Map<String, String> apply(FormBindings bindings, String version, String provider, Map<String, String> patch) {
        if (source > 0 && latest != source || !fingerprint().equals(version))
            throw new ConcurrentModificationException("Clinical guide changed");
        if (provider == null || provider.isBlank() || provider.length() > 6)
            throw new IllegalArgumentException("Invalid provider");
        if (patch.containsKey(ChartRefresh.VERSION) || patch.containsKey(NAME) || patch.containsKey(BIRTH))
            throw new IllegalArgumentException("Protected identity field");
        var row = new LinkedHashMap<>(selected.raw());
        var fields = new HashMap<String, FormBindings.Field>();
        for (var field : bindings.fields()) fields.put(field.key(), field);
        var before = new HashMap<String, String>();
        for (var field : fields.values()) if (!field.kind().flag()) before.put(field.key(), scalar(field.key(), row.get(field.key())));
        var after = new HashMap<>(before);
        for (var edit : patch.entrySet()) {
            String key = edit.getKey(), value = edit.getValue();
            if (FormBindingParser.SUBMISSION_HEADERS.contains(key)) continue;
            var field = fields.get(key);
            boolean date = field != null && field.semantics().valueType() == FormBindings.ValueType.DATE;
            if (field == null || value == null || field.readOnly() && !date)
                throw new IllegalArgumentException("Unknown or protected visit answer");
            if (field.kind().flag()) {
                value = switch (value) {
                    case "on" -> "1";
                    case "" -> "0";
                    default -> throw new IllegalArgumentException("Invalid selection");
                };
            } else {
                if (!FieldValueRules.valid(field, value) || value.indexOf(0) >= 0
                        || !StandardCharsets.UTF_8.newEncoder().canEncode(value) || value.getBytes(StandardCharsets.UTF_8).length > 100000)
                    throw new IllegalArgumentException("Invalid answer");
                if (FSA.equals(key)) value = postalPrefix(value);
                after.put(key, value);
                if (date) {
                    if (value.isEmpty()) value = null;
                    else {
                        var parsed = LocalDate.parse(value, DATE);
                        if (parsed.getYear() < 1000 || parsed.getYear() > 9999) throw new IllegalArgumentException("Date out of range");
                        value = parsed.toString();
                    }
                }
            }
            row.put(key, value);
        }
        VisitValidator.validate(bindings, before, after);
        InitialRadioChoices.forNewRecord(bindings, source, patch.keySet(), key -> "0".equals(row.get(key)))
                .forEach(key -> row.put(key, "1"));
        for (var group : bindings.groups()) {
            if (Collections.disjoint(group, patch.keySet())) continue;
            int count = 0;
            for (String key : group) {
                String value = row.get(key);
                if ("1".equals(value)) ++count;
                else if (value != null && !"0".equals(value)) throw new IllegalArgumentException("Unrecognized stored choice");
            }
            if (count > 1) throw new IllegalArgumentException("Conflicting selections");
        }
        row.put("provider_no", provider);
        if (source == 0) row.put(NAME, boundedName(row.get(NAME)));
        return row;
    }

}
