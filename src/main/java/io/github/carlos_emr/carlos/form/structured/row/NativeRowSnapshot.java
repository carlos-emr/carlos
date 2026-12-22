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

import io.github.carlos_emr.carlos.form.structured.model.FieldValueRules;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.LabCoverage;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.NativeOpeningDate;
import io.github.carlos_emr.carlos.form.structured.service.SubmissionFingerprint;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel.Issue;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** The fingerprint includes hidden columns and raw noncanonical flags in addition to the visible answers. */
record NativeRowSnapshot(NativeRowForm form, int patient, int source, int latest, Map<String, String> raw,
                         Map<String, String> details, boolean referralAccess, boolean referralUnavailable,
                         Map<String, String> demographicSync, int page, NativeInrLabs labs,
                         java.util.List<NativeLetterheads.Entry> letterheads) {
    NativeRowSnapshot(NativeRowForm form, int patient, int source, int latest, Map<String, String> raw,
                      Map<String, String> details, boolean referralAccess, boolean referralUnavailable,
                      Map<String, String> demographicSync, int page, NativeInrLabs labs) {
        this(form, patient, source, latest, raw, details, referralAccess, referralUnavailable, demographicSync,
                page, labs, java.util.List.of());
    }

    NativeRowSnapshot(NativeRowForm form, int patient, int source, int latest, Map<String, String> raw,
                      Map<String, String> details, boolean referralAccess, boolean referralUnavailable,
                      Map<String, String> demographicSync, int page) {
        this(form, patient, source, latest, raw, details, referralAccess, referralUnavailable, demographicSync,
                page, NativeInrLabs.NONE);
    }

    NativeRowSnapshot(NativeRowForm form, int patient, int source, int latest, Map<String, String> raw,
                      Map<String, String> details, boolean referralAccess, boolean referralUnavailable,
                      Map<String, String> demographicSync) {
        this(form, patient, source, latest, raw, details, referralAccess, referralUnavailable, demographicSync, 1);
    }

    NativeRowSnapshot(NativeRowForm form, int patient, int source, int latest, Map<String, String> raw,
                      Map<String, String> details, boolean referralAccess, boolean referralUnavailable) {
        this(form, patient, source, latest, raw, details, referralAccess, referralUnavailable, Map.of());
    }

    NativeRowSnapshot(NativeRowForm form, int patient, int source, int latest, Map<String, String> raw,
                      Map<String, String> details) {
        this(form, patient, source, latest, raw, details, false, false);
    }

    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);

    NativeRowSnapshot {
        if (page < 0 || page > form.pages().size() || page == 0 && !form.paged()
                || patient <= 0 || source < 0 || source > latest || !raw.keySet().equals(form.columns.keySet())
                || !Integer.toString(patient).equals(raw.get("demographic_no"))
                || (source == 0 ? raw.get(form.primary) != null
                    : !Integer.toString(source).equals(raw.get(form.primary)))) {
            throw new IllegalArgumentException("Wrong native record identity");
        }
        raw = Collections.unmodifiableMap(new HashMap<>(raw)); // SQL NULL is distinct from empty.
        details = Map.copyOf(details);
        demographicSync = Map.copyOf(demographicSync);
        letterheads = java.util.List.copyOf(letterheads);
    }

    @Override public String toString() { return "NativeRowSnapshot[redacted]"; }

    String fingerprint() {
        var metadata = new HashMap<>(details);
        metadata.put("table", form.table);
        if (form == NativeRowForm.BC_INR) labs.fingerprint(metadata);
        if (form.paged() || form.annual()) metadata.put("page", Integer.toString(page));
        demographicSync.forEach((field, value) -> metadata.put("sync." + field, value));
        if (form == NativeRowForm.LETTERHEAD) {
            metadata.put("referralAccess", Boolean.toString(referralAccess));
            metadata.put("referralUnavailable", Boolean.toString(referralUnavailable));
        }
        NativeLetterheads.fingerprint(metadata, letterheads);
        metadata.put("latest", Integer.toString(latest));
        metadata.put("source", Integer.toString(source));
        String digest = SubmissionFingerprint.snapshot(new LegacyFormValues(raw, Map.of(), metadata));
        // Keep the server day that supplied defaults. A saved referral can still start a new assessment.
        String day = source == 0 ? raw.get("formCreated") : null;
        if (source > 0 && form == NativeRowForm.MENTAL_HEALTH) day = details.get(NativeMentalHealth.INITIAL_DATE);
        return day == null ? digest : NativeOpeningDate.bind(LocalDate.parse(day.replace('/', '-')), digest);
    }

    private static boolean validAmount(NativeRowForm form, String key, String value) {
        return form != NativeRowForm.INVOICE || !"amountBilled".equals(key) || value == null || value.isEmpty()
                || value.matches("\\d{1,10}(?:[.]\\d{1,2})?") && value.length() <= 10;
    }

    String created() {
        return displayDate(raw.get("formCreated"));
    }

    String displayDate(String value) {
        if (value == null || value.startsWith("0000-")) return value == null ? "" : value;
        try {
            var date = LocalDate.parse(value);
            return form.dayFirst() ? DISPLAY.format(date) : value.replace('-', '/');
        } catch (DateTimeException _) {
            return value;
        }
    }

    Opening opening() {
        var values = new HashMap<String, String>();
        var flags = new HashMap<String, Boolean>();
        var issues = new HashMap<String, String>();
        for (var control : form.controls.entrySet()) {
            var column = control.getValue();
            String key = control.getKey();
            String rawValue = raw.get(column.name());
            if (column.flag()) {
                displayFlag(key, column, rawValue, flags, issues);
            } else {
                String shown = displayValue(key, column, rawValue, issues);
                values.put(key, shown);
                checkDisplay(key, column, shown, issues);
            }
        }
        var context = openingContext(issues);
        return new Opening(created(), "", fingerprint(), new LegacyFormValues(values, flags, Map.of()), Set.of(),
                context, issues, false);
    }

    private void displayFlag(String key, NativeRowForm.Column column, String rawValue,
                             Map<String, Boolean> flags, Map<String, String> issues) {
        if (form.screening() && column.kind() == FormBindings.Kind.RADIO) {
            flags.put(key, rawValue == null ? null : rawValue.equals(NativeAntenatalScreening.CODES.get(key)));
            if (rawValue != null && !rawValue.matches("[0-3]")) issues.put(key, Issue.UNRECOGNIZED.code());
        } else {
            flags.put(key, rawValue == null ? null : "1".equals(rawValue));
            if (rawValue != null && !"1".equals(rawValue) && !"0".equals(rawValue)) {
                issues.put(key, Issue.UNRECOGNIZED.code());
            }
        }
    }

    private String displayValue(String key, NativeRowForm.Column column, String rawValue,
                                Map<String, String> issues) {
        String shown = rawValue;
        if ("date".equals(column.type()) && rawValue != null) {
            shown = form.order() && source == 0 ? rawValue : displayDate(rawValue);
        } else if (column.kind() == FormBindings.Kind.SELECT && rawValue != null) {
            var choice = form.choices(key).stream().filter(rawValue::equalsIgnoreCase).findFirst();
            if (choice.isPresent()) shown = choice.get();
            else issues.put(key, Issue.UNRECOGNIZED.code());
        }
        return shown;
    }

    private void checkDisplay(String key, NativeRowForm.Column column, String shown, Map<String, String> issues) {
        if (!validAmount(form, key, shown)
                || form.antenatal() && !NativeAntenatalWorkflow.validHeight(key, shown)
                || form.screening() && !NativeAntenatalScreening.validStored(key, shown, raw)
                || form.growth() && !NativeGrowthWorkflow.valid(key, shown)
                || form == NativeRowForm.MENTAL_HEALTH && !NativeMentalHealth.valid(key, shown)
                || "time".equals(column.type()) && !NativeNewbornWorkflow.validClock(shown)
                || form.birth() && !NativeBirthWorkflow.valid(form, key, shown)) {
            issues.put(key, Issue.UNRECOGNIZED.code());
        }
        if (invalidDisplayDate(key, shown)) issues.put(key, Issue.UNRECOGNIZED.code());
    }

    private boolean invalidDisplayDate(String key, String shown) {
        return form.dates.containsKey(key) && shown != null && !shown.isEmpty()
                && date(shown, iso(shown) ? "year-first" : form.dates.get(key), form.maxYear()) == null;
    }

    private Map<String, Object> openingContext(Map<String, String> issues) {
        var context = new HashMap<String, Object>();
        context.put("sparse", true);
        if (form == NativeRowForm.CHF) {
            context.put("referenceUrl", "/form/chf?demographic_no=" + patient);
            context.put("orderUrl", "/form/formlabreq07?demographic_no=" + patient + "&formId=0&labType=CHF");
            context.put("today", LocalDate.now().toString());
        }
        if (form.growth()) NativeGrowthWorkflow.project(context, this);
        if (form.antenatal()) NativeAntenatalWorkflow.project(context, this);
        projectDetails(context);
        projectOrders(context, issues);
        projectNavigation(context);
        String report = reportAction();
        if (report != null) context.put("reportAction", report);
        return context;
    }

    private void projectDetails(Map<String, Object> context) {
        context.put("rowDetails", form == NativeRowForm.MENTAL_HEALTH || form == NativeRowForm.HEALTH_PASSPORT
                || form.growth() || form.annual() ? Map.of() : details);
        if (form == NativeRowForm.HEALTH_PASSPORT) {
            // The original TEXT columns can hold longer chart directions than the manual entry boxes.
            context.put("preservePrefilledText", true);
            if (!details.isEmpty()) context.put("launchWarnings", details.values().stream().sorted().toList());
        }
        if (form.annual()) NativeAnnualWorkflow.project(context, this);
        if (form == NativeRowForm.MENTAL_HEALTH) NativeMentalHealth.project(context, details);
        if (form == NativeRowForm.BC_INR) labs.project(context);
        if (form.newborn() || form.birth()) {
            context.put("providerLookupUrl", NativeBirthWorkflow.PROVIDER + "&demographic_no=" + patient);
        }
        if (form.newborn()) NativeNewbornWorkflow.project(context, form, demographicSync);
    }

    private void projectOrders(Map<String, Object> context, Map<String, String> issues) {
        if (form.order()) {
            // The verified workflow permits both yyyy-M-d and yyyy/M/d in these text controls.
            context.put("yearFirstDates", Map.of("fields", form.dates.keySet().stream().sorted().toList(),
                    "minYear", 1900, "maxYear", form.maxYear()));
            var coverage = LabCoverage.forEdition(form.formClass);
            if (!coverage.isEmpty()) context.put("exclusiveGroups", coverage.stream().map(LabCoverage::fields).toList());
            var warnings = NativeOrderWorkflow.warnings(form, raw);
            if (!warnings.isEmpty()) context.put("launchWarnings", warnings);
        }
        if (!letterheads.isEmpty()) {
            context.put("choiceLists", Map.of(NativeLetterheads.FIELD, letterheads));
            var current = raw.get(NativeLetterheads.FIELD);
            if (letterheads.stream().noneMatch(option -> option.code().equals(current))) {
                issues.put(NativeLetterheads.FIELD, Issue.UNRECOGNIZED.code());
            }
        }
    }

    private void projectNavigation(Map<String, Object> context) {
        if (form.birth()) {
            context.put("today", LocalDate.now().toString());
            context.put("timing", NativeBirthWorkflow.timing(form));
            context.put("providerTarget", NativeBirthWorkflow.PROVIDER_TARGET);
            context.put("syncTargets", NativeBirthWorkflow.SYNC_TARGETS);
            if (!demographicSync.isEmpty()) context.put("demographicSync", demographicSync);
        }
        if (form == NativeRowForm.ADF_V2 || form.annual()) {
            context.put("plannerUrl", "/decision/annualreview/annualreviewplanner?demographic_no=" + patient + "&formId=" + source);
        }
        if (form == NativeRowForm.LETTERHEAD) {
            if (referralAccess) context.put("referralUrl", NativeRowReferral.URL);
            if (referralUnavailable) context.put("referralUnavailable", true);
        }
    }

    private String reportAction() {
        if (form == NativeRowForm.MENTAL_HEALTH) return "catalogue";
        return form.browserPrint() ? "browser" : NativeRowPdf.action(form);
    }

    Map<String, String> apply(FormBindings bindings, Map<String, String> edits, String provider) {
        var candidate = revision(provider);
        var fields = new HashMap<String, FormBindings.Field>();
        bindings.fields().forEach(f -> fields.put(f.key(), f));
        for (var entry : edits.entrySet()) {
            applyEdit(candidate, fields, entry);
        }
        checkRevision(edits, candidate);
        return candidate;
    }

    private Map<String, String> revision(String provider) {
        if (provider == null || provider.isBlank() || provider.length() > 6) {
            throw new IllegalArgumentException("Missing native author");
        }
        var candidate = new HashMap<>(raw);
        if (form.paged()) {
            if (page == 0) throw new IllegalArgumentException("Select an approved native page");
            candidate.put("c_lastVisited", form.markers().get(page - 1));
        }
        // The letter's signatory is part of the historical heading. The ledger records the editing actor.
        if (form.columns.containsKey("provider_no") && (form != NativeRowForm.LETTERHEAD || source == 0)) {
            if (!provider.matches("\\d{1,6}")) throw new IllegalArgumentException("Numeric provider required");
            candidate.put("provider_no", Integer.toString(Integer.parseInt(provider)));
        }
        if (form.columns.containsKey("formCreatedBy") && source == 0) candidate.put("formCreatedBy", provider);
        return candidate;
    }

    private void applyEdit(Map<String, String> candidate, Map<String, FormBindings.Field> fields,
                           Map.Entry<String, String> entry) {
        String key = entry.getKey();
        if (FormBindingParser.SUBMISSION_HEADERS.contains(key)) return;
        var column = form.controls.get(key);
        var field = fields.get(key);
        String value = entry.getValue();
        if (form.screening() && page == 2 && NativeAntenatalScreening.OUTPUTS.contains(key)) return;
        if (column == null || field == null || column.kind() != field.kind() || value == null
                || field.page() != page || form.controlPages.get(key) != page
                || field.readOnly() || form.readOnly(key)) throw new IllegalArgumentException("Unexpected native edit");
        if (form.screening() && column.kind() == FormBindings.Kind.RADIO) return;
        if (column.flag()) {
            value = switch (value) {
                case "on" -> "1";
                case "" -> "0";
                default -> throw new IllegalArgumentException("Unexpected checkbox value");
            };
        } else {
            validateText(key, field, value);
            value = storageValue(key, column, field, value);
        }
        candidate.put(column.name(), value);
    }

    private void validateText(String key, FormBindings.Field field, String value) {
        if (form.antenatal() && !NativeAntenatalWorkflow.validHeight(key, value)) {
            throw new IllegalArgumentException("Invalid fundal height");
        }
        if (form.growth() && !NativeGrowthWorkflow.valid(key, value)) {
            throw new IllegalArgumentException("Invalid growth measurement");
        }
        if (form == NativeRowForm.MENTAL_HEALTH && !NativeMentalHealth.valid(key, value)) {
            throw new IllegalArgumentException("Unknown catalogue answer");
        }
        if (form.birth() && !NativeBirthWorkflow.valid(form, key, value)) {
            throw new IllegalArgumentException("Invalid native time");
        }
        if (!validAmount(form, key, value) || !FieldValueRules.valid(field, value) || value.indexOf(0) >= 0
                || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            throw new IllegalArgumentException("Invalid native text");
        }
    }

    private String storageValue(String key, NativeRowForm.Column column, FormBindings.Field field, String value) {
        if (form == NativeRowForm.LETTERHEAD && NativeRowReferral.KEY.equals(key)) {
            if (!referralAccess) throw new SecurityException("Referral picker unavailable");
            value = NativeRowReferral.number(value);
        }
        if ("time".equals(column.type())) value = NativeNewbornWorkflow.time(value);
        String rule = form.dates.get(key);
        if (rule != null) return storageDate(column, field, value, rule);
        // Leave over-width input intact for the ordinary rejection during validation.
        return column.type().startsWith("char(") && column.fits(value)
                ? FieldValueRules.withoutFixedPadding(value) : value;
    }

    private String storageDate(NativeRowForm.Column column, FormBindings.Field field, String value, String rule) {
        // The browser date control can also post ISO. FieldValueRules has already
        // checked the calendar bounds and year range of this typed date.
        boolean iso = field.semantics().valueType() == FormBindings.ValueType.DATE && iso(value);
        var parsed = iso ? LocalDate.parse(value) : date(value, rule, form.maxYear());
        if (!value.isEmpty() && parsed == null) throw new IllegalArgumentException("Invalid native date");
        // Only DATE columns are normalized. An approved date in a varchar keeps the user's spelling.
        if (!"date".equals(column.type())) return value;
        return parsed == null ? null : parsed.toString();
    }

    private void checkRevision(Map<String, String> edits, Map<String, String> candidate) {
        if (form == NativeRowForm.CHF) NativeObservationWorkflow.checkRevisions(edits, candidate);
        if (form.order()) LabCoverage.validateEdits(form.formClass, edits.keySet(), candidate);
        if (form.screening()) {
            NativeAntenatalScreening.apply(edits, raw, candidate);
        } else {
            checkChoices(edits, candidate);
        }
        if (form == NativeRowForm.LAB_2010 && edits.containsKey(NativeLetterheads.FIELD)) {
            NativeLetterheads.apply(candidate, letterheads, edits.get(NativeLetterheads.FIELD));
        }
        if (form.antenatal()) {
            String warning = NativeAntenatalWorkflow.chartWarning(form, candidate, source == 0);
            if (warning != null) throw new IllegalArgumentException(warning);
        }
        for (var column : form.insert) {
            String text = candidate.get(column.name());
            // The table can be wider than the package declares. A stored value came out of it, so it goes back in unchanged.
            boolean stored = source != 0 && Objects.equals(text, raw.get(column.name()));
            if (!stored && !column.fits(text)) {
                throw new IllegalArgumentException("Value exceeds native storage");
            }
        }
    }

    private void checkChoices(Map<String, String> edits, Map<String, String> candidate) {
        for (var group : form.groups()) {
            if (group.stream().anyMatch(edits::containsKey)
                    && group.stream().filter(k -> "1".equals(candidate.get(k))).count() > 1) {
                throw new IllegalArgumentException("Conflicting native choices");
            }
        }
    }

    private static boolean iso(String value) {
        return value.matches("\\d{4}-\\d{2}-\\d{2}");
    }

    static LocalDate date(String value, String order) {
        return date(value, order, 3100);
    }

    static LocalDate date(String value, String order, int maxYear) {
        boolean yearFirst = value.matches("\\d{4}([/-])\\d{1,2}\\1\\d{1,2}");
        boolean dayFirst = value.matches("\\d{1,2}([/-])\\d{1,2}\\1\\d{4}");
        if (!yearFirst && !dayFirst || yearFirst && "day-first".equals(order) || dayFirst && "year-first".equals(order)) {
            return null;
        }
        var parts = value.split("[/-]");
        int year = Integer.parseInt(parts[yearFirst ? 0 : 2]);
        if (year < 1900 || year > maxYear) return null;
        try {
            return LocalDate.of(year, Integer.parseInt(parts[1]), Integer.parseInt(parts[yearFirst ? 2 : 0]));
        } catch (DateTimeException _) {
            return null;
        }
    }
}
