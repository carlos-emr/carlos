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
package io.github.carlos_emr.carlos.form.structured.specialized;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Action;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.form.structured.service.SubmissionFingerprint;
import jakarta.servlet.http.HttpServletRequest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;

/**
 * Bridge between a Questionnaire and the existing XML-defined measurement workflow.
 * The host owns physical column names, chart facts, value types and permissible combinations.
 * Only touched answers replace stored data. The form and clinical writes share one receipt.
 */
public final class ObservationForms {
    public static final String VIEW = "formVTForm";
    private static final String ID = "vascular-tracker";
    private static final Set<String> RETAINED = Set.of("WHR", "iEx");
    private static final Set<String> CONDITIONS = Set.of("MI", "ACS", "Ang", "RVTN", "CVD", "PVD", "DM", "HTN", "Hchl");
    private static final Set<String> COUNSELLING = Set.of("NtrC", "ExeC", "SmCC", "DiaC", "PsyC", "OthC");
    private static final Set<String> FINDINGS = Set.of("FTNe", "FTIs", "FTUl", "FTIn", "FTOt");
    private static final Set<String> RADIO = Set.of("DpSc", "StSc", "LcCt", "MedG", "MedN", "MedR", "MedA", "WHRB",
            "FTEx", "FTNe", "FTIs", "FTUl", "FTIn", "FTOt", "FTRe", "iDia", "iHyp", "iOth", "iRef");
    private static final Set<String> LABS = Set.of("HbA1", "BG", "LDL", "HDL", "TCHL", "TRIG", "UALB", "24UA");
    private static final Map<String, String> NOTES = Map.of("subjective", "Subjective", "objective", "Objective",
            "assessment", "Assessment", "plan", "Plan", "diagnosisVT", "Diagnosis");
    private static final Map<String, List<String>> GROUPS = Map.of(
            "Smk", List.of("SmkS", "SmkH", "SmkC"),
            "FT", List.of("FTEx", "FTNe", "FTIs", "FTUl", "FTIn", "FTOt", "FTRe"),
            "i", List.of("iDia", "iHyp", "iOth", "iRef"));
    private static final Set<String> TYPES = types();
    private static final Map<String, Column> FIELDS = fields();

    private ObservationForms() {}

    public static SpecializedFormAdapter vascularTracker() {
        return new SpecializedFormAdapter(ID, ID, VIEW, "VTForm", VIEW,
                Set.of("browser-print", "chart-lookup", "clear-group", "conditional-layout", "copy-fields",
                        "date-normalization", "dependent-fields", "lab-results", "measurement-read",
                        "measurement-write", "prescription-read", "range-validation"),
                Set.of("save", "exit"), Set.of("measurements"), ObservationForms::verify);
    }

    private static Set<String> types() {
        var types = new HashSet<>(Set.of("BP", "HT", "WT", "WC", "HC", "HR", "SmkS", "SmkH", "SmkC", "Exer", "Diet"));
        for (var group : List.of(CONDITIONS, COUNSELLING, RADIO, LABS, RETAINED)) types.addAll(group);
        return Set.copyOf(types);
    }

    /** Date/comments can fan out only to a single approved set of measurements. */
    private record Column(Kind kind, String display, List<String> writes, String type) {
        Column(Kind kind, String name, String type) { this(kind, name, List.of(name), type); }
    }

    private static Map<String, Column> fields() {
        Map<String, Column> fields = new HashMap<>();
        fields.put(key("visitCod"), new Column(Kind.TEXT, "visitCod", ""));
        NOTES.forEach((name, column) -> fields.put(key(name), new Column(Kind.TEXTAREA, column, "")));
        for (String type : TYPES) {
            if (RETAINED.contains(type)) continue;
            String value = type + "Value";
            if (RADIO.contains(type)) {
                fields.put(key(value), new Column(Kind.RADIO, value, type));
                fields.put(key(value) + "_2", new Column(Kind.RADIO, value, type));
            } else {
                boolean flag = CONDITIONS.contains(type) || COUNSELLING.contains(type);
                fields.put(key(value), new Column(flag ? Kind.CHECKBOX : Kind.TEXT, value, type));
            }
            if (!CONDITIONS.contains(type) && GROUPS.values().stream().noneMatch(group -> group.contains(type))) {
                fields.put(key(type + "Comments"), new Column(Kind.TEXT, type + "Comments", type));
                if (LABS.contains(type)) fields.put(key(type + "Date"), new Column(Kind.TEXT, type + "Date", type));
            }
        }
        GROUPS.forEach((group, members) -> {
            for (String suffix : List.of("Date", "Comments")) {
                var writes = members.stream().map(name -> name + suffix).toList();
                boolean multiline = "Comments".equals(suffix) && !"Smk".equals(group);
                String display = "FTDate".equals(group + suffix) ? "FTNeDate" : writes.getFirst();
                fields.put(group + suffix, new Column(multiline ? Kind.TEXTAREA : Kind.TEXT, display, writes, members.getFirst()));
            }
        });
        return Map.copyOf(fields);
    }

    private static String key(String column) { return "value_" + column + "_"; }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid measurement form contract");
    }

    private static Set<String> names(JsonNode list) throws IOException {
        var names = new HashSet<String>();
        require(list.isArray());
        for (var item : list) require(item.isTextual() && names.add(item.textValue()));
        return names;
    }

    private static void verify(Definition definition) throws IOException {
        var bindings = definition.bindings();
        var workflow = definition.asset("assets/workflow.json");
        var plan = workflow.path("worksheet");
        require("legacy".equals(bindings.edition()) && bindings.fields().size() == FIELDS.size()
                && bindings.actions().equals(List.of(Action.SAVE, Action.SAVE_EXIT, Action.EXIT, Action.BROWSER_PRINT))
                && workflow.at("/controller/readOnly").isEmpty() && "Update VT".equals(plan.path("updateLabel").textValue())
                && names(plan.path("types")).equals(TYPES) && names(plan.path("retained")).equals(RETAINED));
        for (var field : bindings.fields()) {
            Column target = FIELDS.get(field.key());
            require(target != null && target.kind == field.kind() && field.page() == 1 && !field.readOnly());
            if (field.kind() == Kind.RADIO) require(("p1_" + key(target.display)).equals(field.group()));
        }
        require(plan.path("shared").size() == GROUPS.size());
        for (var group : GROUPS.entrySet()) {
            require(names(plan.path("shared").path(group.getKey())).equals(Set.copyOf(group.getValue())));
        }
        var dates = new HashSet<>(Set.of(key("visitCod"), key("SmkCValue"), "SmkDate", "FTDate", "iDate"));
        LABS.forEach(name -> dates.add(key(name + "Date")));
        require(names(plan.path("dates")).equals(dates));
        var clear = new HashSet<String>();
        RADIO.forEach(name -> clear.add(key(name + "Value")));
        require(names(plan.path("clear")).equals(clear));
        var regions = names(plan.path("regions"));
        var visible = names(plan.path("expanded"));
        for (String name : names(plan.path("collapsed"))) require(visible.add(name));
        require(regions.containsAll(visible));
        var conditions = plan.path("conditional");
        require(conditions.isArray() && conditions.size() == 2);
        verifyCondition(conditions.get(0), "examinationFoot", Set.of("value_DMValue_", "value_PVDValue_"), true);
        verifyCondition(conditions.get(1), "examinationEye", Set.of("value_DMValue_"), false);
        var negative = plan.path("negative");
        var set = new HashSet<String>();
        var disable = new HashSet<String>();
        for (String type : FINDINGS) {
            disable.add(key(type + "Value"));
            set.add(key(type + "Value") + "_2");
        }
        disable.add("value_FTReValue_");
        require("value_FTExValue__2".equals(negative.path("when").textValue())
                && names(negative.path("set")).equals(set) && names(negative.path("disable")).equals(disable));
        var sources = new HashSet<>(Set.of("ongoingConcerns", "patient", "allergies", "drugs"));
        for (String type : TYPES) {
            for (String suffix : List.of("LastData", "Display", "Desc", "MeasuringInstrc", "LDDate")) sources.add(type + suffix);
        }
        require(sources.containsAll(names(plan.path("facts"))));
    }

    private static boolean foot(String type) { return GROUPS.get("FT").contains(type); }
    private static boolean diabetic(String type) {
        return GROUPS.get("i").contains(type) || "HbA1".equals(type) || "DiaC".equals(type);
    }

    private static void verifyCondition(JsonNode condition, String region, Set<String> controls, boolean isFoot)
            throws IOException {
        var expected = new HashSet<String>();
        FIELDS.forEach((key, field) -> {
            if (isFoot ? foot(field.type) : diabetic(field.type)) expected.add(key);
        });
        require(region.equals(condition.path("region").textValue()) && names(condition.path("keys")).equals(expected)
                && names(condition.path("any")).equals(controls));
    }

    public static void verifyMeasurements(List<?> measurements) throws IOException {
        var remaining = new HashSet<>(TYPES);
        for (var entry : measurements) {
            require(entry instanceof EctMeasurementTypesBean type && remaining.remove(type.getType())
                    && type.getValidationRules() != null && !type.getValidationRules().isEmpty()
                    && type.getValidationRules().firstElement() != null);
        }
        require(remaining.isEmpty());
    }

    private static Map<String, String> snapshot(SpecializedForms.Binding binding) {
        if (binding.source() == 0) return Map.of();
        var source = SpringUtils.getBean(EncounterFormDao.class).findPatientRecord(VIEW, binding.source(), binding.patient());
        if (source == null) throw new RehabSubmission.Stale();
        return source;
    }

    /** A refusal carries typed answers, not an alternate set of trusted record identifiers. */
    public static final class Edit {
        private final SpecializedForms.Binding binding;
        private final Map<String, String> source;
        private final Properties row = new Properties();
        private final JsonNode patch;
        private final int revision;
        private final List<String> errors = new ArrayList<>();
        private final Set<String> touched = new HashSet<>();

        private Edit(SpecializedForms.Binding binding, JsonNode patch, String today, int revision) {
            this.revision = revision;
            this.binding = binding;
            this.source = snapshot(binding);
            this.patch = patch;
            source.forEach((key, value) -> {
                if (value != null) row.setProperty(key, value);
            });
            if (binding.source() == 0) {
                row.setProperty("visitCod", today);
                for (String type : TYPES) {
                    if (!RETAINED.contains(type) && !CONDITIONS.contains(type)) row.setProperty(type + "Date", today);
                }
            }
            apply(row, patch, touched, errors);
            for (String type : touched) {
                if (!CONDITIONS.contains(type) && row.getProperty(type + "Date", "").isBlank()) {
                    row.setProperty(type + "Date", today);
                }
            }
        }

        public SpecializedForms.Binding binding() { return binding; }
        public Properties row() { return row; }
        public List<String> errors() { return List.copyOf(errors); }
        public boolean changed(String type) { return touched.contains(type); }
        public String measurement(String type) { return clinicalValue(type, row.getProperty(type + "Value")); }
        public boolean active(String type) { return enabled(type, row); }
        public void recheckSource() {
            if (revision != latest(binding.patient()) || !source.equals(snapshot(binding))) {
                throw new RehabSubmission.Stale();
            }
        }
        public Map<String, String> receipt() { return Map.of("nativePatch", patch.toString()); }
        @Override public String toString() { return "ObservationEdit[redacted]"; }
    }

    private static boolean positive(String code) { return "yes".equalsIgnoreCase(code) || "Y".equals(code); }
    private static boolean negative(String code) { return "no".equalsIgnoreCase(code) || "N".equals(code); }

    /** Historical checkbox carriers are accepted as chart data, never as a submitted flag type. */
    static String clinicalValue(String type, String stored) {
        if (stored == null || !(CONDITIONS.contains(type) || COUNSELLING.contains(type))) return stored;
        if ("1".equals(stored) || "true".equalsIgnoreCase(stored) || "on".equalsIgnoreCase(stored)) return "yes";
        if ("0".equals(stored) || "false".equalsIgnoreCase(stored) || "off".equalsIgnoreCase(stored)) return "no";
        return stored;
    }

    static boolean enabled(String type, Properties row) {
        if (positive(clinicalValue("DM", row.getProperty("DMValue")))) return true;
        if (diabetic(type)) return false;
        return !foot(type) || positive(clinicalValue("PVD", row.getProperty("PVDValue")));
    }

    /** Decode an explicit answer patch, preserving untouched blanks, whitespace and SQL NULLs. */
    static void apply(Properties row, JsonNode patch, Set<String> touched, List<String> errors) {
        for (var entry : patch.properties()) {
            String key = entry.getKey();
            var field = FIELDS.get(key);
            var input = entry.getValue();
            if (field == null || !(field.kind.flag() ? input.isBoolean() : input.isTextual())) {
                throw new IllegalArgumentException("Invalid observation answer");
            }
            if (!field.type.isEmpty()) touched.add(field.type);
            if (field.kind == Kind.RADIO) {
                String first = key(field.display);
                var yes = patch.path(first);
                var no = patch.path(first + "_2");
                if (!yes.isBoolean() || !no.isBoolean() || yes.booleanValue() && no.booleanValue()) {
                    throw new IllegalArgumentException("Select one answer per observation");
                }
                if (yes.booleanValue()) row.setProperty(field.display, "yes");
                else if (no.booleanValue()) row.setProperty(field.display, "no");
                else row.remove(field.display);
            } else if (field.kind == Kind.CHECKBOX) {
                if (input.booleanValue()) row.setProperty(field.display, "yes");
                else row.remove(field.display);
            } else {
                String value = input.textValue();
                if (value.indexOf('\0') >= 0 || field.kind == Kind.TEXT && (value.contains("\r") || value.contains("\n"))) {
                    throw new IllegalArgumentException("Invalid observation text");
                }
                if (NOTES.containsValue(field.display)) {
                    if (value.getBytes(StandardCharsets.UTF_8).length > 65_535) errors.add("Shorten the " + field.display + " entry.");
                } else if (value.codePointCount(0, value.length()) > (field.display.endsWith("Comments") ? 255 : 10)) {
                    errors.add("Shorten the entry for " + field.display + ".");
                }
                if (field.display.equals("visitCod") && value.isEmpty()) errors.add("Enter the date of the visit.");
                if ((field.display.endsWith("Date") || field.display.equals("visitCod") || field.display.equals("SmkCValue"))
                        && !value.isEmpty() && !date(value)) {
                    errors.add("Enter a valid date (yyyy-MM-dd) for " + field.display + ".");
                }
                for (String column : field.writes) row.setProperty(column, value);
                if (field.writes.size() > 1) touched.addAll(GROUPS.get(key.startsWith("Smk") ? "Smk" : key.startsWith("FT") ? "FT" : "i"));
            }
        }
        if (touched.stream().anyMatch(type -> !enabled(type, row))) {
            throw new IllegalArgumentException("Inactive observation");
        }
        if (negative(row.getProperty("FTExValue"))) {
            for (String type : GROUPS.get("FT")) {
                if (!"FTEx".equals(type) && (touched.contains("FTEx") || touched.contains(type))
                        && positive(row.getProperty(type + "Value"))) {
                    errors.add("Review the foot findings against the significant pathology selection.");
                    break;
                }
            }
        }
    }

    public static boolean date(String value) {
        if (value == null || !value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return false;
        try {
            return LocalDate.parse(value).getYear() > 0;
        } catch (DateTimeParseException invalid) {
            return false;
        }
    }

    private static int latest(int patient) {
        var row = SpringUtils.getBean(EncounterFormDao.class).findNewestPatientHistory(VIEW, Integer.toString(patient));
        return row == null ? 0 : row.id();
    }

    private static int revision(HttpServletRequest request) {
        var values = request.getParameterValues("nativeRevision");
        if (values == null || values.length != 1 || !values[0].matches("[0-9]{1,10}")) {
            throw new IllegalArgumentException("Invalid observation revision");
        }
        return Integer.parseInt(values[0]);
    }

    public static String scope(HttpServletRequest request, int patient, int record) {
        var source = record == 0 ? Map.<String, String>of()
                : SpringUtils.getBean(EncounterFormDao.class).findPatientRecord(VIEW, record, patient);
        if (source == null) throw new RehabSubmission.Stale();
        return scope(source, revision(request));
    }

    private static String scope(Map<String, String> source, int revision) {
        return revision + "/" + SubmissionFingerprint.snapshot(new LegacyFormValues(source, Map.of(), Map.of()));
    }

    public static Edit submit(HttpServletRequest request, SpecializedForms.Binding binding, String today) {
        var operations = request.getParameterValues("submit");
        if (operations == null || operations.length != 1 || !Set.of("save", "exit").contains(operations[0])) {
            throw new IllegalArgumentException("Invalid worksheet action");
        }
        var values = request.getParameterValues("nativePatch");
        if (values == null || values.length != 1) throw new IllegalArgumentException("Expected observation patch");
        return new Edit(binding, FormBindingParser.parseChanges(values[0]), today, revision(request));
    }

    private static List<String> fact(HttpServletRequest request, Demographic patient, String key) {
        if ("patient".equals(key)) {
            return List.of(String.join(" ", Objects.toString(patient.getLastName(), ""),
                    Objects.toString(patient.getFirstName(), ""), Objects.toString(patient.getSex(), ""),
                    Objects.toString(patient.getAge(), "")));
        }
        Object value = request.getAttribute(key);
        if (value instanceof List<?> list) return list.stream().map(item -> Objects.toString(item, "")).toList();
        if (value == null || value.toString().isEmpty()) return List.of();
        return List.of(value.toString());
    }

    public static Opening open(HttpServletRequest request, SpecializedForms.Binding binding, Demographic patient, Edit retry,
                                boolean readOnly) {
        String today = (String) request.getAttribute("today");
        var edit = retry == null ? new Edit(binding, FormBindingParser.parseChanges("{}"), today, latest(binding.patient())) : retry;
        var flags = new HashMap<String, Boolean>();
        var columns = new HashMap<String, String>();
        var warnings = new HashMap<String, String>();
        FIELDS.forEach((key, field) -> {
            String stored = edit.row.getProperty(field.display);
            if (field.kind.flag()) {
                stored = clinicalValue(field.type, stored);
                boolean second = key.endsWith("_2");
                flags.put(key, second ? negative(stored) : positive(stored));
                if (!second && stored != null && !stored.isBlank() && !negative(stored) && !positive(stored)) {
                    warnings.put(key, "Unrecognized " + field.type + " selection retained. Review before posting.");
                }
            } else {
                if ("iComments".equals(key) && (stored == null || stored.isEmpty()) && !edit.patch.has(key)) {
                    stored = edit.row.getProperty("iExComments");
                }
                columns.put(key, stored);
            }
        });
        var plan = (ObjectNode) binding.definition().asset("assets/workflow.json").path("worksheet");
        var facts = plan.withObjectProperty("clinicalValues");
        for (var name : plan.path("facts")) {
            var values = facts.putArray(name.textValue());
            for (var value : fact(request, patient, name.textValue())) values.add(value);
        }
        plan.set("facts", plan.remove("clinicalValues"));
        var context = new HashMap<String, Object>();
        context.put("worksheet", plan);
        context.put("reportAction", "browser");
        if (retry != null) {
            context.put("initialPatchKeys", retry.patch.propertyStream().map(Map.Entry::getKey).toList());
            context.put("validationErrors", request.getAttribute("actionErrors"));
        }
        if (binding.source() == 0 && !readOnly) {
            var keys = new HashSet<String>();
            keys.add("value_visitCod_");
            keys.add("SmkDate");
            for (String type : LABS) if (enabled(type, edit.row)) keys.add(key(type + "Date"));
            if (retry != null) keys.addAll(retry.patch.properties().stream().map(Map.Entry::getKey).toList());
            context.put("initialPatchKeys", keys);
        }
        context.put("revision", edit.revision);
        return new Opening("", "", scope(edit.source, edit.revision), new LegacyFormValues(columns, flags, Map.of()), Set.of(), context, warnings, readOnly);
    }
}
