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
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.row.PregnancyRecord;
import io.github.carlos_emr.carlos.form.structured.row.PregnancyRecord.Active;
import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionSubmissionGuard;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/** Longitudinal record and event editor. The prevention controller owns event writes and audits. */
public final class RhForm {
    private static final String NATIVE_BASELINE = "nativeBaseline";
    private static final String FORM_ID = "formId";
    private static final String WORKFLOW_ID = "workflowId";
    private static final String NATIVE_PATCH = "nativePatch";
    private static final String PARENT_PREFIX = "parent/";
    private static final String PREVENTION = "prevention";
    private static final String PREVENTION_DATE = "prevDate";
    private static final String PROVIDER = "provider";
    private static final String PROVIDER_NAME = "providerName";
    private static final String GIVEN = "given";
    private static final String DOSAGE = "dosage";
    private static final String REASON_CHECK = "reason_check";
    private static final String REASON_OTHER_TEXT = "reasonOtherText";
    private static final String LOCATION = "location";
    private static final String PRODUCT = "product";
    private static final String REASON = "reason";
    private static final String WEEKS = "weeks";
    private static final String REFUSED = "refused";
    private static final String DELETE = "delete";
    private static final String REASON_VALUES = "reasonValues";
    private static final String OTHER_REASON = "Other";
    private static final String STATE = "state";
    private static final String INELIGIBLE = "ineligible";
    private static final String UNKNOWN = "unknown";
    private static final String PREVENTION_TEXTS = "oscarprevention.addpreventiondata.";

    public static final String VIEW = "formRhImmuneGlobulin";
    private static final String INJECTION = "addRhInjection";
    private static final String HISTORY = "RhInjectionDisplay";
    private static final String PROGRAM = "assets/workflow.json";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> COMMON = Set.of("CSRF-TOKEN", "structuredEditor", NATIVE_BASELINE,
            "demographic_no", FORM_ID, WORKFLOW_ID);
    private static final Set<String> EVENT = Set.of(PREVENTION, PREVENTION_DATE, PROVIDER, PROVIDER_NAME, GIVEN,
            LOCATION, "route", "lot", PRODUCT, "manufacture", DOSAGE, REASON_CHECK, REASON_OTHER_TEXT,
            REASON, PreventionSubmissionGuard.PARAMETER);
    private static final Set<String> LABELS = Set.of("title", "date", WEEKS, REFUSED, GIVEN, LOCATION,
            "lot", PRODUCT, DOSAGE, REASON);

    private RhForm() {}

    public static SpecializedFormAdapter adapter() {
        return new SpecializedFormAdapter("pregnancy-prevention", "rh-immune-globulin", VIEW,
                "RhImmuneGlobulin", VIEW, Set.of("choice-group", "date-picker", "demographic-prefill",
                "dependent-fields", "immunization-write", "multi-page", "parent-children", "provider-prefill",
                "workflow-state"), Set.of("save", "inject", DELETE), Set.of("workflow"), RhForm::verify);
    }

    static void verify(Definition d) throws IOException {
        PregnancyRecord.verify(d);
        var program = d.asset(PROGRAM);
        var panels = program.path("panels");
        var labels = program.path("historyLabels");
        if (!panels.isArray() || panels.size() != 2 || !program.at("/controller/readOnly").isEmpty()
                || !labels.isObject() || labels.size() != LABELS.size() || !LABELS.stream().allMatch(labels::has)
                || labels.valueStream().anyMatch(n -> !n.isTextual() || n.textValue().isBlank())
                || !program.path("dates").equals(JSON.valueToTree(List.of("dateOfReferral", "edd", "dob", PREVENTION_DATE)))
                || !PROVIDER.equals(program.at("/providerOverride/key").textValue())
                || !"-1".equals(program.at("/providerOverride/value").textValue())
                || !PROVIDER_NAME.equals(program.at("/providerOverride/show").textValue())
                || !program.path(REASON_VALUES).isArray() || program.path(REASON_VALUES).size() != 9
                || program.path(REASON_VALUES).valueStream().anyMatch(n -> !n.isTextual() || n.textValue().isBlank())
                || program.path(REASON_VALUES).valueStream().distinct().count() != 9
                || !OTHER_REASON.equals(program.at("/reasonValues/8").textValue())) {
            throw new IOException("Invalid prevention workflow");
        }
        var expected = new HashMap<String, Kind>();
        for (var key : List.of(PREVENTION_DATE, PROVIDER_NAME, LOCATION, "route", "lot", PRODUCT, "manufacture",
                DOSAGE, REASON_OTHER_TEXT)) expected.put(key, Kind.TEXT);
        expected.put(PROVIDER, Kind.SELECT);
        expected.put(GIVEN, Kind.RADIO);
        expected.put("given_2", Kind.RADIO);
        expected.put(REASON_CHECK, Kind.RADIO);
        for (int i = 2; i <= 9; i++) expected.put("reason_check_" + i, Kind.RADIO);
        var fields = new HashMap<String, Integer>();
        var pairs = new HashSet<String>();
        verifyFieldKinds(d, expected, fields, pairs);
        verifyHistoryChoices(program, fields, pairs);
        for (int page = 1; page <= 2; page++) {
            for (var key : panels.get(page - 1).findParents("key")) {
                if (!"calendar".equals(key.path("type").textValue())
                        && !fields.remove(key.path("key").textValue(), page)) throw new IOException("Unknown panel field");
            }
        }
        if (!fields.isEmpty() || !expected.isEmpty() || !pairs.isEmpty()) throw new IOException("Incomplete event layout");
    }

    public enum Response { UNINSTALLED, VIEW, JSON }

    /** Called by both authorized view paths. AJAX history returns only this patient's linked events. */
    public static Response open(HttpServletRequest request, HttpServletResponse response, LoggedInInfo actor,
                               String view, String chart) throws IOException {
        if (!VIEW.equals(view) && !HISTORY.equals(view) && !INJECTION.equals(view)) return Response.UNINSTALLED;
        int patient = Integer.parseInt(chart);
        int source = source(request);
        var binding = SpecializedForms.select(request, actor, VIEW, patient, source, "open").orElse(null);
        if (binding == null) return Response.UNINSTALLED;
        boolean child = INJECTION.equals(view);
        boolean history = HISTORY.equals(view);
        String workflow = workflow(request);
        if (history) workflow = historyId(request, workflow);
        var snapshot = PregnancyRecord.load(actor, patient, source, workflow);
        var active = snapshot.active();
        verifyOpening(snapshot, history, child, workflow);
        boolean readOnly = history || snapshot.readOnly() || "1".equals(single(request, "view"));
        response.setHeader("Cache-Control", "no-store");
        requirePreventionAccess(active, actor, chart, child);
        var events = child ? List.of() : events(patient, active);
        if (history && "native".equals(single(request, "format"))) {
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(JSON.writeValueAsString(events));
            response.flushBuffer();
            return Response.JSON;
        }
        var context = new HashMap<String, Object>();
        context.put("program", binding.definition().asset(PROGRAM));
        context.put("screen", screen(child, history));
        context.put("pregnancy", Map.of("id", active.id(), STATE, active.state(), "edd", active.edd(),
                WEEKS, active.weeks()));
        context.put("injections", events);
        context.put("eventLabels", Map.of(PROVIDER, label(request.getLocale(), PREVENTION_TEXTS + PROVIDER),
                INELIGIBLE, label(request.getLocale(), PREVENTION_TEXTS + INELIGIBLE),
                "external", label(request.getLocale(), PREVENTION_TEXTS + "completedexternally"),
                UNKNOWN, label(request.getLocale(), "prevention.statusUnknown")));
        context.put("root", request.getContextPath());
        context.put("baseline", snapshot.baseline());
        String today = LocalDate.now().toString();
        context.put("today", today);
        if (child) {
            includeProviders(context, actor, readOnly, request, chart);
        }
        var values = project(binding.definition(), history
                ? new PregnancyRecord.Snapshot(Map.of(), active, snapshot.baseline(), true)
                : snapshot, child, today);
        var warnings = new HashMap<String, String>();
        if (!child && !history) {
            checkSavedChoices(binding.definition(), snapshot, warnings);
        }
        var opening = new Opening(Objects.toString(snapshot.raw().get("formCreated"), ""), "",
                snapshot.baseline(), values, Set.of(), context, warnings, readOnly);
        request.setAttribute("nativePage", binding.project(opening, request.getLocale(),
                child ? "prevention/AddPrevention" : "form/RHPrevention",
                (child ? "injection/" : PARENT_PREFIX) + snapshot.baseline()));
        return Response.VIEW;
    }

    private static String label(java.util.Locale locale, String key) {
        var english = java.util.ResourceBundle.getBundle("oscarResources", java.util.Locale.ENGLISH);
        try {
            return java.util.ResourceBundle.getBundle("oscarResources", locale).getString(key);
        } catch (java.util.MissingResourceException _) {
            return english.getString(key);
        }
    }

    static LegacyFormValues project(Definition d, PregnancyRecord.Snapshot snapshot, boolean child,
                                    String today) {
        var scalars = new HashMap<String, String>();
        var flags = new HashMap<String, Boolean>();
        for (var field : d.bindings().fields()) {
            String key = field.key();
            String value = field.page() == 1 && !child ? snapshot.raw().get(key) : null;
            if (field.kind().flag()) {
                Boolean checked = value == null ? null : Boolean.valueOf("1".equals(value));
                if (child && field.page() == 2) checked = GIVEN.equals(key) || REASON_CHECK.equals(key);
                flags.put(key, checked);
            } else {
                value = projectedText(snapshot, child, today, key, value);
                scalars.put(key, value);
            }
        }
        return new LegacyFormValues(scalars, flags, Map.of());
    }

    private static List<List<String>> providers() {
        var result = new ArrayList<List<String>>();
        for (var entry : ProviderData.getProviderList()) {
            String id = entry.get("providerNo");
            if ("-1".equals(id)) continue;
            result.add(List.of(id, (Objects.toString(entry.get("lastName"), "") + " "
                    + Objects.toString(entry.get("firstName"), "")).trim()));
        }
        result.add(List.of("-1", OTHER_REASON));
        return result;
    }

    static List<Map<String, Object>> events(int patient, Active active) {
        var result = new ArrayList<Map<String, Object>>();
        if (!active.present()) return result;
        var seen = new HashSet<String>();
        for (var row : PreventionData.getPreventionDataFromExt(WORKFLOW_ID, active.id())) {
            if (!Integer.toString(patient).equals(String.valueOf(row.get("demographicNo")))
                    || !"RH".equals(row.get("preventionType"))) continue;
            String id = Objects.requireNonNull(row.get("id")).toString();
            if (seen.add(id)) {
                var details = PreventionData.getPreventionKeyValues(id);
                if (!active.id().equals(details.get(WORKFLOW_ID))) throw new ConcurrentModificationException();
                var date = (Date) row.get("prevention_date_asDate");
                String weeks = gestation(date, active);
                String status = switch (Objects.toString(row.get(REFUSED), "")) {
                    case "0" -> GIVEN;
                    case "1" -> REFUSED;
                    case "2" -> INELIGIBLE;
                    case "3" -> "external";
                    // An imported or older record can lack it. The entry is listed, so that it can be corrected or removed.
                    case "" -> UNKNOWN;
                    default -> throw new IllegalStateException("Unsupported prevention status");
                };
                var item = new HashMap<String, Object>();
                item.put("id", id);
                item.put("date", Objects.requireNonNull(row.get("preventionDate")));
                item.put(WEEKS, weeks);
                item.put("status", status);
                item.put(PROVIDER, Objects.toString(row.get(PROVIDER_NAME), ""));
                for (String key : List.of(LOCATION, "lot", PRODUCT, DOSAGE, REASON)) {
                    item.put(key, Objects.toString(details.get(key), ""));
                }
                result.add(Map.copyOf(item));
            }
        }
        return List.copyOf(result);
    }

    /** The existing RH action supplies the writable transaction, authorization and audit. */
    public static Optional<Integer> save(HttpServletRequest request, LoggedInInfo actor, int patient) throws IOException {
        int source = source(request);
        String baseline = single(request, NATIVE_BASELINE);
        var binding = SpecializedForms.select(request, actor, VIEW, patient, source, "save",
                PARENT_PREFIX + baseline).orElse(null);
        if (binding == null) return Optional.empty();
        validateParameters(request, Set.of(NATIVE_PATCH));
        String patch = required(request, NATIVE_PATCH);
        String workflow = workflow(request);
        var edits = FormBindingParser.parseChanges(patch);
        int saved = binding.save(Map.of(NATIVE_PATCH, patch, "baseline", baseline,
                WORKFLOW_ID, Objects.toString(workflow, "")), () -> PregnancyRecord.append(actor, patient, source,
                workflow, baseline, binding.definition(), edits));
        request.setAttribute("savedRhState", PregnancyRecord.load(actor, patient, saved, null).raw().get(STATE));
        return Optional.of(saved);
    }

    /** Request-scoped. Validate membership again under the same lock as the prevention write. */
    public record Event(LoggedInInfo actor, int patient, int source, String workflow, String baseline,
                        String deletedId, String date) {
        public void lock() {
            var active = PregnancyRecord.lockEvent(actor, patient, source, workflow, baseline);
            if (deletedId != null && events(patient, active).stream().noneMatch(item ->
                    deletedId.equals(item.get("id")) && date.equals(item.get("date")))) {
                throw new ConcurrentModificationException();
            }
        }
        @Override public String toString() { return "PreventionEvent[redacted]"; }
    }

    /** Bind the existing prevention add/delete controller to the parent chart and exact workflow. */
    public static Optional<Event> authorizeEvent(HttpServletRequest request, LoggedInInfo actor, int patient, boolean delete)
            throws IOException {
        int source = source(request);
        String baseline = single(request, NATIVE_BASELINE);
        var binding = SpecializedForms.select(request, actor, VIEW, patient, source, delete ? DELETE : "inject",
                (delete ? PARENT_PREFIX : "injection/") + baseline).orElse(null);
        if (binding == null) return Optional.empty();
        validateParameters(request, delete ? Set.of(PREVENTION, DELETE, PREVENTION_DATE, "id") : EVENT);
        String id = required(request, WORKFLOW_ID);
        var current = PregnancyRecord.load(actor, patient, source, workflow(request));
        var active = current.active();
        if (!"RH".equals(required(request, PREVENTION)) || !current.baseline().equals(baseline)
                || !id.equals(active.id()) || current.readOnly()) throw new ConcurrentModificationException();
        String date = required(request, PREVENTION_DATE);
        if (delete) {
            String event = verifiedEvent(request, patient, active, date);
            return Optional.of(new Event(actor, patient, source, id, baseline, event, date));
        }
        verifySubmission(request, binding, date);
        return Optional.of(new Event(actor, patient, source, id, baseline, null, date));
    }

    private static void validateParameters(HttpServletRequest request, Set<String> allowed) {
        request.getParameterMap().forEach((name, values) -> {
            if (values.length != 1 || !(COMMON.contains(name) || allowed.contains(name))) {
                throw new IllegalArgumentException("Ambiguous event request");
            }
        });
        required(request, "demographic_no");
        required(request, FORM_ID);
    }

    private static int source(HttpServletRequest request) {
        String value = single(request, FORM_ID);
        if (value == null || value.isBlank() || "-1".equals(value)) return 0;
        if (!value.matches("0|[1-9]\\d{0,9}")) throw new IllegalArgumentException("Invalid form identifier");
        return Integer.parseInt(value);
    }

    private static String workflow(HttpServletRequest request) {
        String id = single(request, WORKFLOW_ID);
        if (id == null || id.isEmpty()) return null;
        if (!id.matches("[1-9]\\d{0,9}")) throw new IllegalArgumentException("Invalid workflow identifier");
        return id;
    }

    private static String required(HttpServletRequest request, String key) {
        var value = single(request, key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Missing event field");
        return value;
    }

    private static String single(HttpServletRequest request, String key) {
        var values = request.getParameterValues(key);
        if (values != null && values.length != 1) throw new IllegalArgumentException("Ambiguous pregnancy request");
        return request.getParameter(key);
    }

    private static void verifyFieldKinds(Definition d, Map<String, Kind> expected, Map<String, Integer> fields,
                                         Set<String> pairs) throws IOException {
        for (var f : d.bindings().fields()) {
            if (f.readOnly() || f.page() != 1 && (f.page() != 2 || expected.remove(f.key()) != f.kind())) {
                throw new IOException("Unknown event field");
            }
            if (f.key().endsWith("Yes")) pairs.add(f.key());
            fields.put(f.key(), f.page());
        }
    }

    private static void verifyHistoryChoices(JsonNode program, Map<String, Integer> fields, Set<String> pairs)
            throws IOException {
        for (var pair : program.path("choicePairs")) {
            if (!pair.isArray() || pair.size() != 2 || !pairs.remove(pair.get(0).textValue())
                    || !pair.get(0).asText().replaceFirst("Yes$", "No").equals(pair.get(1).textValue())
                    || !fields.containsKey(pair.get(1).textValue())) throw new IOException("Invalid history choices");
        }
    }

    private static String historyId(HttpServletRequest request, String workflow) {
        String id = required(request, "id");
        if (!id.matches("[1-9]\\d{0,9}") || workflow != null && !id.equals(workflow)) {
            throw new IllegalArgumentException("Invalid pregnancy");
        }
        return id;
    }

    private static void verifyOpening(PregnancyRecord.Snapshot snapshot, boolean history, boolean child, String workflow) {
        if ((history || child) && !snapshot.active().present() || child && (snapshot.readOnly() || workflow == null)) {
            throw new ConcurrentModificationException();
        }
    }

    private static void includeProviders(Map<String, Object> context, LoggedInInfo actor, boolean readOnly,
                                         HttpServletRequest request, String chart) {
        var choices = providers();
        if (choices.stream().noneMatch(v -> actor.getLoggedInProviderNo().equals(v.getFirst()))) {
            throw new IllegalStateException("Unavailable clinical provider");
        }
        context.put("providers", choices);
        context.put("defaultProvider", actor.getLoggedInProviderNo());
        if (!readOnly) context.put("submissionToken", PreventionSubmissionGuard.issue(request.getSession(false), chart, null));
    }

    private static void checkSavedChoices(Definition definition, PregnancyRecord.Snapshot snapshot, Map<String, String> warnings) {
        for (var field : definition.bindings().fields()) {
            if (field.page() != 1 || !field.kind().flag()) continue;
            String raw = snapshot.raw().get(field.key());
            if (raw != null && !Set.of("0", "1").contains(raw)) {
                warnings.put(field.key(), "Unrecognized saved choice. Check the source before editing.");
            }
        }
    }

    private static String projectedText(PregnancyRecord.Snapshot snapshot, boolean child, String today,
                                        String key, String value) {
        if (STATE.equals(key) && !child) value = snapshot.active().present() ? snapshot.active().state() : null;
        if (("edd".equals(key) || "dateOfReferral".equals(key)) && value != null && value.length() >= 10) {
            value = value.substring(0, 10);
        }
        if (("fatherABO".equals(key) || "motherABO".equals(key)) && "O".equals(value)) value = "o";
        // The authorized provider list is supplied by the controller, outside static choices.
        if (child && PROVIDER.equals(key)) value = null;
        if (child && PREVENTION_DATE.equals(key)) value = today;
        return value;
    }

    private static String verifiedEvent(HttpServletRequest request, int patient, Active active, String date) {
        String event = required(request, "id");
        if (!DELETE.equals(required(request, DELETE)) || events(patient, active).stream()
                .noneMatch(item -> event.equals(item.get("id")) && date.equals(item.get("date")))) {
            throw new SecurityException("Unrelated event");
        }
        return event;
    }

    private static void verifySubmission(HttpServletRequest request, SpecializedForms.Binding binding, String date) {
        required(request, PreventionSubmissionGuard.PARAMETER);
        PregnancyRecord.date(date, false);
        String provider = required(request, PROVIDER);
        String reason = required(request, REASON_CHECK);
        var reasons = binding.definition().asset(PROGRAM).path(REASON_VALUES);
        if (!Set.of(GIVEN, REFUSED).contains(required(request, GIVEN))
                || providers().stream().noneMatch(option -> option.getFirst().equals(provider))
                || "-1".equals(provider) && required(request, PROVIDER_NAME).isBlank()
                || reasons.valueStream().noneMatch(n -> reason.equals(n.textValue()))
                || !required(request, REASON).equals(OTHER_REASON.equals(reason) ? required(request, REASON_OTHER_TEXT) : reason)) {
            throw new IllegalArgumentException("Invalid event");
        }
    }

    private static void requirePreventionAccess(Active active, LoggedInInfo actor, String chart, boolean child) {
        if (active.present()) PatientRecordAccess.require(SpringUtils.getBean(SecurityInfoManager.class),
                actor, chart, "_prevention", child ? "w" : "r");
    }

    private static String screen(boolean child, boolean history) {
        String screen = history ? "history" : "parent";
        return child ? "injection" : screen;
    }

    private static String gestation(Date date, Active active) {
        return date == null || active.edd().isEmpty() ? "Unknown" :
                PregnancyRecord.weeks(new java.sql.Date(date.getTime()).toLocalDate().toString(), active.edd());
    }
}
