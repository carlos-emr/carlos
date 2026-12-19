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
import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.SubmissionFingerprint;
import io.github.carlos_emr.carlos.form.structured.service.VisitValidator;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel.Issue;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A visit guide is one append-only revision across all pages. Every physical column participates
 * in identity and copy-forward. Only a changed answer on the mounted page can replace its raw value.
 */
record NativeVisitSnapshot(NativeVisitTable table, String view, int patient, int source, int latest,
                           Map<String, String> raw, String sex, boolean identityMismatch) {
    private static final String FORM_CREATED = "formCreated";
    private static final String PATIENT_NAME = "c_pName";
    private static final String BIRTH_DATE = "c_birthDate";

    NativeVisitSnapshot(NativeVisitTable table, String view, int patient, int source, int latest,
                        Map<String, String> raw, String sex) {
        this(table, view, patient, source, latest, raw, sex, false);
    }

    private static final DateTimeFormatter DAY_FIRST = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);

    NativeVisitSnapshot {
        if (!table.routes.contains(view) || patient <= 0 || source < 0 || latest < source
                || !raw.keySet().equals(table.schema.columns().keySet())
                || !Integer.toString(patient).equals(raw.get("demographic_no"))
                || !Objects.equals(raw.get(table.schema.primary()), source == 0 ? null : Integer.toString(source))) {
            throw new IllegalArgumentException("Wrong native visit record identity");
        }
        raw = Collections.unmodifiableMap(new HashMap<>(raw));
    }

    @Override public String toString() { return "NativeVisitSnapshot[redacted]"; }

    static Map<String, String> fresh(NativeVisitTable table, Demographic chart, LocalDate today) {
        var row = new HashMap<String, String>();
        for (var column : table.schema.columns().values()) {
            boolean empty = column.kind() != null && !"date".equals(column.type());
            String initial = empty ? "" : null;
            row.put(column.name(), "tinyint(1)".equals(column.type()) ? "0" : initial);
        }
        row.put("demographic_no", chart.getDemographicNo().toString());
        row.put(FORM_CREATED, today.toString());
        row.put(PATIENT_NAME, Objects.toString(chart.getLastName(), "") + ", "
                + Objects.toString(chart.getFirstName(), ""));
        try {
            int year = Integer.parseInt(chart.getYearOfBirth());
            var birthday = LocalDate.of(year, Integer.parseInt(chart.getMonthOfBirth()), Integer.parseInt(chart.getDateOfBirth()));
            if (year < 1000 || year > 9999 || birthday.isAfter(today)) throw new DateTimeException("Invalid birth date");
            row.put(BIRTH_DATE, birthday.toString());
        } catch (DateTimeException | NumberFormatException _) {
            // A missing chart birth date cannot be invented. opening() presents the missing value explicitly.
            row.put(BIRTH_DATE, null);
        }
        return row;
    }

    String fingerprint() {
        var metadata = Map.of("table", table.schema.table(), "source", Integer.toString(source), "view", view,
                "latest", Integer.toString(latest), "sex", sex);
        if (identityMismatch) {
            metadata = new HashMap<>(metadata);
            metadata.put("identityMismatch", "true");
        }
        String digest = SubmissionFingerprint.snapshot(new LegacyFormValues(raw, Map.of(), metadata));
        // The editor stores this opaque version server-side. Bind the initial day into
        // its digest too, so we never have to trust a posted creation date.
        return source == 0 ? raw.get(FORM_CREATED) + ":" + digest : digest;
    }

    /** Reapply only the server-selected creation date, then check all chart and revision data. */
    NativeVisitSnapshot forEdit(String version) {
        if (source > 0 && source != latest) throw stale();
        var current = this;
        if (source == 0) {
            if (version == null || version.length() <= 11 || version.charAt(10) != ':') throw stale();
            var initial = new HashMap<>(raw);
            try {
                initial.put(FORM_CREATED, LocalDate.parse(version.substring(0, 10)).toString());
            } catch (DateTimeException _) {
                throw stale();
            }
            current = new NativeVisitSnapshot(table, view, patient, source, latest, initial, sex, identityMismatch);
        }
        if (!current.fingerprint().equals(version)) throw stale();
        return current;
    }

    private static ConcurrentModificationException stale() {
        return new ConcurrentModificationException("The visit or chart has changed. Reopen the latest visit.");
    }

    /** Only the four-page guide stores a bounded name. Retain the full chart name in the opening digest. */
    static String storedName(NativeVisitTable table, String name) {
        if (table != NativeVisitTable.FOUR_GUIDE || name == null || table.schema.columns().get(PATIENT_NAME).fits(name)) {
            return name;
        }
        return name.substring(0, name.offsetByCodePoints(0, 59)) + "…";
    }

    String display(String key, String text) {
        if (source == 0 && PATIENT_NAME.equals(key)) return storedName(table, text);
        if (text == null || !"date".equals(table.schema.columns().get(key).type())) return text;
        try {
            var date = LocalDate.parse(text);
            return table == NativeVisitTable.ORIGINAL ? date.toString().replace('-', '/') : DAY_FIRST.format(date);
        } catch (DateTimeException _) {
            return text;
        }
    }

    Opening opening(FormBindings bindings) {
        var columns = new HashMap<String, String>();
        var flags = new HashMap<String, Boolean>();
        var issues = new HashMap<String, String>();
        for (var field : bindings.fields()) {
            String key = field.key();
            String value = raw.get(key);
            if (field.kind().flag()) {
                flags.put(key, value == null ? null : "1".equals(value));
                if (value != null && !"1".equals(value) && !"0".equals(value)) issues.put(key, Issue.UNRECOGNIZED.code());
            } else {
                columns.put(key, display(key, value));
            }
        }
        if (raw.get(BIRTH_DATE) == null || raw.get(BIRTH_DATE).startsWith("0000-")) {
            issues.put(BIRTH_DATE, Issue.UNRECOGNIZED.code());
        }
        var context = visitContext();
        String created = display(FORM_CREATED, raw.get(FORM_CREATED));
        return new Opening(Objects.toString(created, ""), "", fingerprint(),
                new LegacyFormValues(columns, flags, Map.of()), Set.of(), context, issues, source > 0 && source < latest);
    }

    private Map<String, Object> visitContext() {
        var context = new HashMap<String, Object>();
        context.put("sex", sex);
        if (identityMismatch) context.put("identityMismatch", true);
        context.put("today", LocalDate.now().toString());
        if (table == NativeVisitTable.ORIGINAL) {
            String suffix = "?demographic_no=" + patient + "&formId=" + source;
            context.put("lengthUrl", "/form/graphLengthWeight" + suffix);
            context.put("headUrl", "/form/graphHeadCirc" + suffix);
            context.put("graphs", List.of(Map.of("label", "Graph Length and Weight", "urlKey", "lengthUrl"),
                    Map.of("label", "Graph Head Circumference", "urlKey", "headUrl")));
        }
        return context;
    }

    Map<String, String> apply(FormBindings bindings, Map<String, String> posted, String provider) {
        if (provider == null || !provider.matches("\\d{1,6}")) throw new IllegalArgumentException("Invalid visit author");
        String marker = table.marker(view);
        int page = marker.charAt(marker.length() - 1) - '0';
        boolean numeric = table.alternate.contains(view);
        var candidate = new HashMap<>(raw);
        if (source == 0) candidate.put(PATIENT_NAME, storedName(table, raw.get(PATIENT_NAME)));
        var mapped = new HashMap<String, FormBindings.Field>();
        var before = new HashMap<String, String>();
        for (var field : bindings.fields()) {
            mapped.put(field.key(), field);
            before.put(field.key(), display(field.key(), raw.get(field.key())));
        }
        var after = new HashMap<>(before);
        for (var edit : posted.entrySet()) {
            String key = edit.getKey();
            if (FormBindingParser.SUBMISSION_HEADERS.contains(key)) continue;
            var field = mapped.get(key);
            String text = edit.getValue();
            if (field == null || !table.editable(key, page, numeric) || text == null) {
                throw new IllegalArgumentException("Unapproved visit answer");
            }
            candidate.put(key, storedAnswer(field, key, text, after));
        }
        VisitValidator.validate(bindings, before, after);
        for (var group : bindings.groups()) {
            if (group.stream().anyMatch(posted::containsKey)
                    && group.stream().filter(key -> "1".equals(candidate.get(key))).count() > 1) {
                throw new IllegalArgumentException("Conflicting visit selections");
            }
        }
        candidate.put("provider_no", Integer.toString(Integer.parseInt(provider)));
        candidate.put("c_lastVisited", marker);
        return candidate;
    }

    private String storedAnswer(FormBindings.Field field, String key, String text, Map<String, String> after) {
        if (field.kind().flag()) {
            return switch (text) {
                case "on" -> "1";
                case "" -> "0";
                default -> throw new IllegalArgumentException("Invalid visit selection");
            };
        }
        if (!FieldValueRules.valid(field, text) || text.indexOf(0) >= 0
                || !StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            throw new IllegalArgumentException("Invalid visit answer");
        }
        after.put(key, text);
        var column = table.schema.columns().get(key);
        if ("date".equals(column.type())) {
            String order = table == NativeVisitTable.ORIGINAL ? "year-first" : "day-first";
            var date = NativeRowSnapshot.date(text, order);
            if (!text.isEmpty() && date == null) throw new IllegalArgumentException("Invalid visit date");
            text = date == null ? null : date.toString();
        }
        return text;
    }
}
