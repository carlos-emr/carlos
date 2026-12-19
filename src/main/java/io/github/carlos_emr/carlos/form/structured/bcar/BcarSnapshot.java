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
package io.github.carlos_emr.carlos.form.structured.bcar;

import io.github.carlos_emr.carlos.form.structured.bcar.BcarLayout.Binding;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarLayout.Coordinate;
import io.github.carlos_emr.carlos.form.structured.model.FieldValueRules;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.SubmissionFingerprint;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel.Issue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** The open snapshot includes every page and both child tables, including unrendered imported fields. */
record BcarSnapshot(int patient, int source, int latest, String created, String author, Map<Key, Stored> raw,
                    LegacyFormValues values, Map<String, String> issues) {
    private static final int TEXT_BYTES = 65_535;
    private static final int SHORT_CHARACTERS = 255;
    private static final Set<String> HEADERS = Set.of("form_class", "form_link", "demographic_no", "formId",
            "formCreated", "studyID", "structuredEditor", "confirmedIncomplete", "submit");
    private static final DateTimeFormatter DOB = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    record Key(Coordinate at, boolean longText) {
        String tag() { return (longText ? "long" : "short") + "/" + at.page() + "/" + at.name(); }
    }

    /** Source is set only for a historical zero or null timestamp. New edits get the current timestamp. */
    record Stored(String provider, Instant edited, String text, int undatedSource) {
        Stored(String provider, Instant edited, String text) {
            this(provider, edited, text, 0);
        }

        Stored {
            if (undatedSource < 0 || undatedSource > 0 && edited != null) {
                throw new IllegalArgumentException("Invalid BC-AR timestamp origin");
            }
        }

        static Stored imported(int source, String provider, java.util.Date edited, String text) {
            return edited == null ? new Stored(provider, null, text, source)
                    : new Stored(provider, edited.toInstant(), text);
        }

        @Override public String toString() { return "Stored[redacted]"; }
    }

    BcarSnapshot {
        raw = Map.copyOf(raw);
        issues = Map.copyOf(issues);
    }

    @Override public String toString() { return "BcarSnapshot[redacted]"; }

    static BcarSnapshot project(BcarLayout layout, int patient, int source, int latest, String created,
                                String author, Map<Key, Stored> raw, Properties chart) {
        if (!Integer.toString(patient).equals(chart.getProperty("demographic_no"))) {
            throw new SecurityException("BC-AR patient mismatch");
        }
        var text = new HashMap<String, String>();
        var flags = new HashMap<String, Boolean>();
        var issues = new HashMap<String, String>();
        var projection = new Projection(text, flags, issues);
        for (Binding binding : layout.bindings().values()) {
            if (!binding.name().equals(BcarLayout.COPY)) projection.add(binding, layout, raw, source, chart);
        }
        projectCopyFlags(layout, text, flags);
        markConflicts(layout, flags, issues);
        return new BcarSnapshot(patient, source, latest, created, author, raw,
                new LegacyFormValues(text, flags, Map.of()), issues);
    }

    private static void projectCopyFlags(BcarLayout layout, Map<String, String> text, Map<String, Boolean> flags) {
        for (var binding : layout.bindings().values()) {
            if (!BcarLayout.COPY.equals(binding.name())) continue;
            int page = binding.field().page();
            String partner = text.get(layout.displayKey(page, "t_partnerName"));
            String father = text.get(layout.displayKey(page, "t_biologicalFatherName"));
            flags.put(binding.field().key(), partner != null && partner.equals(father));
        }
    }

    private static void markConflicts(BcarLayout layout, Map<String, Boolean> flags, Map<String, String> issues) {
        for (var groups : layout.groups().values()) {
            for (var group : groups) {
                if (group.stream().filter(k -> Boolean.TRUE.equals(flags.get(k))).count() > 1) {
                    for (String key : group) issues.put(key, Issue.CONFLICT.code());
                }
            }
        }
    }

    private record Projection(Map<String, String> text, Map<String, Boolean> flags, Map<String, String> issues) {
        void add(Binding binding, BcarLayout layout, Map<Key, Stored> raw, int source, Properties chart) {
            var field = binding.field();
            String key = field.key();
            String name = binding.name();
            Stored shortRow = raw.get(new Key(binding.coordinate(), false));
            Stored longRow = raw.get(new Key(binding.coordinate(), true));
            Stored row = longRow == null ? shortRow : longRow;
            if (shortRow != null && longRow != null) issues.put(key, Issue.CONFLICT.code());
            String shown = row == null ? layout.workflow().defaults().getOrDefault(key, "") : row.text();
            // The original form always displays current chart identity. A historical row remains immutable.
            if (source == 0 || field.readOnly()) shown = chart.getProperty(name, shown);
            if (field.kind().flag()) {
                flags.put(key, "X".equals(shown));
                if (!"X".equals(shown) && !"".equals(shown)) issues.putIfAbsent(key, Issue.UNRECOGNIZED.code());
            } else {
                text.put(key, shown);
                if ("t_patientDOB".equals(name) && !shown.isEmpty() && birthDate(shown) == null) {
                    issues.putIfAbsent(key, Issue.UNRECOGNIZED.code());
                }
            }
        }

        @Override public String toString() { return "Projection[redacted]"; }
    }

    String fingerprint(int page) {
        var metadata = new HashMap<String, String>();
        metadata.put("patient", Integer.toString(patient));
        metadata.put("source", Integer.toString(source));
        metadata.put("latest", Integer.toString(latest));
        metadata.put("page", Integer.toString(page));
        metadata.put("author", author);
        metadata.put("created", created);
        raw.forEach((key, row) -> {
            metadata.put("author/" + key.tag(), row.provider());
            metadata.put("edited/" + key.tag(), row.edited() == null ? "undated" : row.edited().toString());
            metadata.put("text/" + key.tag(), row.text());
        });
        return SubmissionFingerprint.snapshot(new LegacyFormValues(values.columns(), values.flags(), metadata));
    }

    private static LocalDate birthDate(String value) {
        if (value.isEmpty()) return null;
        try {
            var parsed = LocalDate.parse(value, DOB);
            return parsed.getYear() > 0 && !parsed.isAfter(LocalDate.now()) ? parsed : null;
        } catch (DateTimeParseException _) {
            return null; // Keep the original visible and flagged, without calculating a misleading age.
        }
    }

    Opening opening(BcarLayout layout, int page) {
        var context = new HashMap<>(layout.context(page));
        // Use the existing row's table even when an imported attachment used the short table.
        var limits = new HashMap<String, Map<String, Integer>>();
        layout.bindings().forEach((key, binding) -> {
            var field = binding.field();
            if (field.page() == page && !field.readOnly() && (field.kind() == Kind.TEXTAREA || field.kind() == Kind.TEXT)) {
                limits.put(key, storageKey(raw, binding).longText()
                        ? Map.of("bytes", TEXT_BYTES) : Map.of("characters", SHORT_CHARACTERS));
            }
        });
        context.put("textLimits", Map.copyOf(limits));
        if (page == 1) {
            context.put("demographicNo", patient);
            context.put("measurementsUrl", "/encounter/MeasurementData");
            context.put("today", LocalDate.now().toString());
            layout.bindings().values().stream()
                    .filter(b -> b.field().page() == 1 && "t_patientDOB".equals(b.name()))
                    .map(b -> values.columns().getOrDefault(b.field().key(), ""))
                    .findFirst().map(BcarSnapshot::birthDate)
                    .ifPresent(dob -> context.put("birthDate", dob.toString()));
        }
        return new Opening(created, "", fingerprint(page), values, Set.of(), context, issues, false);
    }

    /** A patch is explicit. Absence, whitespace, and setting a flag false have distinct meanings. */
    Map<Key, Stored> apply(BcarLayout layout, int page, Map<String, String> posted, String provider) {
        var candidate = new HashMap<>(raw);
        var touched = new HashSet<String>();
        var flags = new HashMap<>(values.flags());
        for (var entry : posted.entrySet()) {
            var key = entry.getKey();
            if (HEADERS.contains(key)) continue;
            var binding = editableBinding(layout, page, key);
            String value = submittedValue(binding, key, entry.getValue(), flags);
            touched.add(key);
            change(candidate, binding, value, provider);
        }
        BcarInteractions.validateChoices(layout.workflow().screens().get(page), flags, values.columns(), posted);
        for (var group : layout.groups().get(page)) {
            if (group.stream().anyMatch(touched::contains)
                    && group.stream().filter(k -> Boolean.TRUE.equals(flags.get(k))).count() > 1) {
                throw new IllegalArgumentException("Conflicting BC-AR choices");
            }
        }
        if (source == 0) applyPrefill(layout, page, touched, candidate, provider);
        return Map.copyOf(candidate);
    }

    private static Binding editableBinding(BcarLayout layout, int page, String key) {
        var binding = layout.bindings().get(key);
        if (binding == null || binding.field().page() != page || binding.field().readOnly()
                || binding.name().equals(BcarLayout.COPY)) {
            throw new IllegalArgumentException("Unexpected BC-AR field");
        }
        return binding;
    }

    private static String submittedValue(Binding binding, String key, String value, Map<String, Boolean> flags) {
        if (value == null) throw new IllegalArgumentException("Missing BC-AR field value");
        if (binding.field().kind().flag()) {
            value = switch (value) {
                case "on" -> "X";
                case "" -> "";
                default -> throw new IllegalArgumentException("Invalid BC-AR checkbox");
            };
            flags.put(key, !value.isEmpty());
        } else if (!FieldValueRules.valid(binding.field(), value)
                || binding.name().startsWith("d_") && !value.isEmpty() && !value.contains("/")) {
            throw new IllegalArgumentException("Invalid BC-AR field value");
        }
        return value;
    }

    private void applyPrefill(BcarLayout layout, int page, Set<String> touched, Map<Key, Stored> candidate, String provider) {
        for (var binding : layout.bindings().values()) {
            var field = binding.field();
            if (field.page() == page && !field.kind().flag() && !touched.contains(field.key())) {
                var prefill = values.columns().get(field.key());
                if (prefill != null && !prefill.isEmpty()) change(candidate, binding, prefill, provider);
            }
        }
    }

    private static Key storageKey(Map<Key, Stored> candidate, Binding binding) {
        var shortKey = new Key(binding.coordinate(), false);
        var longKey = new Key(binding.coordinate(), true);
        return candidate.containsKey(longKey) || !candidate.containsKey(shortKey)
                && binding.longText() ? longKey : shortKey;
    }

    private static void change(Map<Key, Stored> candidate, Binding binding, String value, String provider) {
        // Retain a lone historical row in its original table. A split coordinate stays flagged
        // and read-only until reconciled, without preventing edits to unrelated fields.
        var key = storageKey(candidate, binding);
        if (candidate.containsKey(new Key(binding.coordinate(), !key.longText()))) {
            throw new IllegalStateException("BC-AR field is stored twice");
        }
        var prior = candidate.get(key);
        if (prior != null && prior.text().equals(value)) return;
        // Both native writers keep a cleared existing page-zero row as an
        // explicit blank. Page-local clears remove the row from the new revision.
        if (value.isEmpty() && (prior == null || binding.coordinate().page() != 0)) {
            candidate.remove(key);
        } else {
            if (value.contains("\0") || !StandardCharsets.UTF_8.newEncoder().canEncode(value)
                    || (key.longText() ? value.getBytes(StandardCharsets.UTF_8).length > TEXT_BYTES
                                       : value.codePointCount(0, value.length()) > SHORT_CHARACTERS)) {
                throw new IllegalArgumentException("BC-AR field exceeds native storage");
            }
            candidate.put(key, new Stored(provider, null, value));
        }
    }
}
