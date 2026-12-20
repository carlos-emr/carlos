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

import io.github.carlos_emr.carlos.form.RehabStudyFormType;
import io.github.carlos_emr.carlos.form.RehabStudyFormType.Prefill;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyAssessment;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyColumn.Checkbox;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyColumn.Day;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyColumn.Text;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.HashMap;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * A lossless read of one legacy questionnaire, before any HTML conversion. Never trim imported
 * strings, turn SQL NULL into false, or silently standardize an unexpected tinyint on re-save.
 * @param patient authorized chart number
 * @param source selected saved row, zero for an initial snapshot
 * @param latest latest row seen at opening, zero if none exists
 * @param created form creation day or an empty string for a missing date
 * @param studyId original enrolment identifier or the new-form default
 * @param values original nullable answers
 * @param nonstandard unrecognized stored flag bytes to preserve until explicitly changed
 * @since 2026-12-19
 */
public record RehabSnapshot(int patient, int source, int latest, String created, String studyId,
                            LegacyFormValues values, Map<String, Byte> nonstandard) {
    private static final String DATE_FORMAT = "yyyy/MM/dd";
    static final String REVIEWED_UNCHECKED = "off";

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("uuuu/MM/dd", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    public RehabSnapshot {
        Objects.requireNonNull(created);
        Objects.requireNonNull(studyId);
        nonstandard = Map.copyOf(nonstandard);
    }

    @Override public String toString() { return "RehabSnapshot[redacted]"; }

    /**
     * Build an opening with source ID zero without reading a saved version.
     * @param <E> native assessment entity
     * @param type approved column mapping
     * @param patient authorized patient number
     * @param latest latest persisted row number for the patient or zero
     * @param defaults authoritative demographic and enrolment prefill
     * @return unsaved snapshot with unchecked choices
     * @throws SecurityException for missing or mismatched patient identity
     * @throws IllegalArgumentException for a populated invalid date
     * @throws NullPointerException for missing required headers
     */
    public static <E extends RehabStudyAssessment> RehabSnapshot initial(RehabStudyFormType<E> type,
            int patient, int latest, Properties defaults) {
        if (!Integer.toString(patient).equals(defaults.getProperty("demographic_no"))) {
            throw new SecurityException("Missing or inconsistent patient record");
        }
        var text = new LinkedHashMap<String, String>();
        var flags = new LinkedHashMap<String, Boolean>();
        for (var column : type.columns()) {
            switch (column) {
                case Text<E> item -> text.put(item.name(), defaults.getProperty(item.name(), ""));
                case Checkbox<E> item -> flags.put(item.name(), false);
                case Day<E> item -> {
                    String day = defaults.getProperty(item.name(), "");
                    parseDay(day);
                    text.put(item.name(), day);
                }
            }
        }
        return new RehabSnapshot(patient, 0, latest, defaults.getProperty("formCreated"),
                defaults.getProperty("studyID"), new LegacyFormValues(text, flags, Map.of()), Map.of());
    }

    /**
     * Verify the identity of an already loaded revision and read its values without current defaults.
     * @param <E> native assessment entity
     * @param type approved column mapping
     * @param patient authorized patient number
     * @param source requested positive native record ID
     * @param latest latest row number seen during this read
     * @param form persisted row
     * @return snapshot retaining nullable values and nonstandard flag bytes
     * @throws SecurityException if either the patient or the record identity differs
     * @throws NullPointerException if the stored study identifier is missing
     */
    public static <E extends RehabStudyAssessment> RehabSnapshot saved(RehabStudyFormType<E> type,
            int patient, int source, int latest, E form) {
        if (!Integer.valueOf(patient).equals(form.getDemographicNo()) || !Integer.valueOf(source).equals(form.getId())) {
            throw new SecurityException("Inconsistent source version");
        }
        var text = new LinkedHashMap<String, String>();
        var flags = new LinkedHashMap<String, Boolean>();
        var nonstandard = new HashMap<String, Byte>();
        for (var column : type.columns()) {
            switch (column) {
                case Text<E> item -> text.put(item.name(), item.reader().apply(form));
                case Checkbox<E> item -> readFlag(item.name(), item.reader().apply(form), flags, nonstandard);
                case Day<E> item -> {
                    var day = item.reader().apply(form);
                    text.put(item.name(), day == null ? null : UtilDateUtilities.DateToString(day, DATE_FORMAT));
                }
            }
        }
        String created = form.getFormCreated() == null ? ""
                : UtilDateUtilities.DateToString(form.getFormCreated(), DATE_FORMAT);
        return new RehabSnapshot(patient, source, latest, created, form.getStudyId(),
                new LegacyFormValues(text, flags, Map.of()), nonstandard);
    }

    private static void readFlag(String column, Byte value, Map<String, Boolean> flags, Map<String, Byte> nonstandard) {
        if (value != null && value != 0 && value != 1) nonstandard.put(column, value);
        flags.put(column, value == null ? null : value == 1);
    }

    /** Clinical demographic copies come from the server snapshot, including on historical append. */
    static boolean immutable(RehabStudyFormType<?> type, String column) {
        return switch (column) {
            case "sex" -> type.prefill().contains(Prefill.SEX);
            case "dob" -> type.prefill().contains(Prefill.BIRTH_DATE);
            case "phone" -> type.prefill().contains(Prefill.PHONE);
            default -> false;
        };
    }

    /**
     * @param year numeric calendar year from the chart
     * @param month numeric calendar month
     * @param day numeric day of month
     * @return yyyy/MM/dd or empty text if a component is absent
     * @throws IllegalArgumentException if the supplied components do not form a real calendar day
     */
    public static String birthDate(String year, String month, String day) {
        if (year.isEmpty() || month.isEmpty() || day.isEmpty()) return "";
        try {
            int y = Integer.parseInt(year);
            if (y < 1 || y > 9999) throw new IllegalArgumentException("Invalid demographic birth year");
            return LocalDate.of(y, Integer.parseInt(month), Integer.parseInt(day)).format(DAY);
        } catch (DateTimeException | NumberFormatException _) {
            throw new IllegalArgumentException("Invalid demographic birth date");
        }
    }

    private static java.sql.Date parseDay(String day) {
        if (day == null || day.isEmpty()) return null;
        try {
            var date = LocalDate.parse(day, DAY);
            var sqlDate = java.sql.Date.valueOf(date);
            if (date.getYear() < 1 || date.getYear() > 9999 || !date.equals(sqlDate.toLocalDate())) {
                throw new IllegalArgumentException("Unsupported questionnaire date");
            }
            return sqlDate;
        } catch (DateTimeException _) {
            // Parser diagnostics may contain the patient's birth date.
            throw new IllegalArgumentException("Invalid questionnaire date");
        }
    }

    /** @return server-side comparison token covering the stored answers, headers and latest revision */
    public String fingerprint() {
        var headers = new HashMap<String, String>();
        headers.put("created", created);
        headers.put("study", studyId);
        headers.put("latest", Integer.toString(latest));
        nonstandard.forEach((name, value) -> headers.put("raw." + name, value.toString()));
        String digest = SubmissionFingerprint.snapshot(new LegacyFormValues(values.columns(), values.flags(), headers));
        return source == 0 ? NativeOpeningDate.bind(LocalDate.parse(created, DAY), digest) : digest;
    }

    RehabSnapshot openedOn(LocalDate day) {
        String original = day.format(DAY);
        return created.equals(original) ? this
                : new RehabSnapshot(patient, source, latest, original, studyId, values, nonstandard);
    }

    /**
     * Build a new row without mutating the managed source. Preserve null answers, unchanged
     * nonstandard flags, original creation date and chart copies. Empty numeric answers map to null.
     * @param <E> native assessment entity
     * @param type approved native mapping
     * @param candidate complete validated proposed answers
     * @return unsaved entity awaiting patient, provider and edit metadata
     * @throws IllegalArgumentException for missing or changed immutable demographic copies or invalid dates
     */
    public <E extends RehabStudyAssessment> E version(RehabStudyFormType<E> type, LegacyFormValues candidate) {
        E target = type.factory().get();
        target.setStudyId(studyId);
        target.setFormCreated(parseDay(created));
        for (var column : type.columns()) {
            if (immutable(type, column.name()) && (!candidate.columns().containsKey(column.name())
                    || !Objects.equals(values.columns().get(column.name()), candidate.columns().get(column.name())))) {
                throw new IllegalArgumentException("Changed questionnaire demographic copy");
            }
            switch (column) {
                case Text<E> item -> item.writer().accept(target, candidate.columns().get(item.name()));
                case Checkbox<E> item -> item.writer().accept(target, rawFlag(item.name(), candidate));
                case Day<E> item -> item.writer().accept(target, parseDay(values.columns().get(item.name())));
            }
        }
        return target;
    }

    // A historical nonstandard byte displays as unchecked. Only an explicit review can
    // distinguish a confirmed negative from the same untouched display on a full post.
    boolean changedFlag(String column, LegacyFormValues candidate) {
        return !Objects.equals(values.flags().get(column), candidate.flags().get(column))
                || nonstandard.containsKey(column) && REVIEWED_UNCHECKED.equals(candidate.extensions().get(column));
    }

    private Byte rawFlag(String column, LegacyFormValues candidate) {
        Boolean value = candidate.flags().get(column);
        Byte raw = nonstandard.get(column);
        if (raw != null && !changedFlag(column, candidate)) return raw;
        if (value == null) return null;
        return (byte) (Boolean.TRUE.equals(value) ? 1 : 0);
    }
}
