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
package io.github.carlos_emr.carlos.form.structured.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.structured.assembler.NativeFormPageAssembler;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Action;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.ArchiveTimeMismatch;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.NativeReportIssue;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.report.ReportPdfResponse;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/** Bridge to the existing patient-authorized chart and CSRF-protected formname actions. */
public final class NativeFormController {
    public static final String VIEW = "/WEB-INF/jsp/form/structured/native.jsp";
    private static final Set<String> HEADERS = FormBindingParser.SUBMISSION_HEADERS;
    private static final ObjectMapper JSON = new ObjectMapper();
    private NativeFormController() {}

    public static boolean open(HttpServletRequest request, HttpServletResponse response, LoggedInInfo actor,
            String view, String patient) throws IOException {
        String id = request.getParameter("formId");
        var installed = route(request, view, patient, id);
        if (installed.isEmpty()) {
            NativeFormRegistry.authorizeLegacy(actor, view);
            if (request.getParameter("nativeNotes") != null || request.getParameter("nativeReport") != null
                    || request.getParameter("nativeSelection") != null)
                throw new IOException("Missing reference");
            if (NativeFormRegistry.supportsLegacy(view)
                    && actor != null && actor.getLoggedInSecurity() != null && request.getSession(false) != null
                    && id != null && id.matches("-?[0-9]{1,9}") && patient != null && patient.matches("[0-9]{1,9}")
                    && !"1".equals(request.getParameter("view"))) {
                NativeEditors.forSession(request.getSession(false)).legacy(actor, NativeFormRegistry.legacyEditorRoute(view),
                        Integer.parseInt(patient), Math.max(0, Integer.parseInt(id)), false);
            }
            return false;
        }
        for (String key : Set.of("demographic_no", "demographicNo", "formId", "view", "appointmentNo", "nativeNotes", "nativeReport", "nativeAll", "nativeSelection")) {
            String[] values = request.getParameterValues(key);
            if (values != null && values.length != 1) throw new IllegalArgumentException("Ambiguous form request");
        }
        String mode = request.getParameter("view");
        if (mode != null && !Set.of("", "0", "1").contains(mode)) throw new IllegalArgumentException("Invalid view");
        if (id == null || request.getParameter("ID") != null) throw new IllegalArgumentException("Missing version");
        int source = Integer.parseInt(id);
        if (source < -1) throw new IllegalArgumentException("Invalid version");
        source = Math.max(0, source);
        int chart = Integer.parseInt(patient.trim());
        var d = installed.get();
        if (source > 0) d = NativeFormRegistry.historical(d, SpringUtils.getBean(NativeFormLedger.class)
                .provenance(actor, d.table(), chart, source));
        d = NativeFormRegistry.initialView(actor, d, chart, source);
        view = d.view();
        var base = d.adapter().open(actor, d, chart, source, view);
        var snapshot = source == 0 ? initialize(request, d, chart, base) : base;
        String notes = request.getParameter("nativeNotes");
        String report = request.getParameter("nativeReport");
        String all = request.getParameter("nativeAll");
        String selection = request.getParameter("nativeSelection");
        if (selection != null && (report == null || all != null || !d.adapter().reportSelections(view).contains(selection))) {
            throw new IllegalArgumentException("Unexpected report selection");
        }
        if (all != null && (!"1".equals(all) || report == null || !d.adapter().supportsPrint(view, "previewall"))) {
            throw new IllegalArgumentException("Invalid complete report command");
        }
        if (report != null) {
            if (source <= 0 || !"1".equals(mode) || notes != null || !report.equals(d.digest())
                    || !canPrint(d)) throw new RehabSubmission.Stale();
            if (selection != null) {
                writeReport(response, d.adapter().savedSelection(actor, d, chart, source, selection));
            } else {
                if (!d.adapter().reportSelections(view).isEmpty()) throw new IllegalArgumentException("Choose a report");
                writeReport(response, all == null ? d.adapter().savedReport(actor, d, chart, source)
                        : d.adapter().savedReport(actor, d, chart, source, true));
            }
            return true;
        }
        if (notes != null) {
            response.setHeader("Cache-Control", "no-store");
            String pdf = d.assets().get("assets/notes.pdf");
            if (!notes.equals(d.digest()) || pdf == null) throw new RehabSubmission.Stale();
            response.setHeader("X-Content-Type-Options", "nosniff");
            ReportPdfResponse.write(response, "inline; filename=\"notes.pdf\"",
                    output -> output.write(Base64.getDecoder().decode(pdf)));
            response.flushBuffer();
            return true;
        }
        var launch = d.adapter().launch(view);
        boolean readOnly = "1".equals(mode) || snapshot.readOnly()
                || (launch != null && request.getParameter(launch.readOnlyParameter()) != null)
                || d.bindings().actions().stream().noneMatch(a -> a == Action.SAVE || a == Action.SAVE_EXIT);
        if (!readOnly) {
            var security = SpringUtils.getBean(SecurityInfoManager.class);
            readOnly = !security.hasPrivilege(actor, "_form", "w", Integer.toString(chart))
                    || (d.adapter().needsDemographicWrite()
                    && !security.hasPrivilege(actor, "_demographic", "w", Integer.toString(chart)));
        }
        var links = links(request, snapshot);
        if (readOnly && source > 0 && canPrint(d)) {
            links.put("printUrl", request.getContextPath() + "/form/" + d.view() + "?demographic_no=" + chart
                    + "&formId=" + source + "&view=1&nativeReport=" + d.digest());
            if (d.adapter().supportsPrint(view, "previewall")) {
                links.put("fullReportUrl", links.get("printUrl") + "&nativeAll=1");
            }
        }
        String editor = readOnly ? "" : NativeEditors.forSession(request.getSession(false))
                .issue(actor, d, chart, source, snapshot.fingerprint(), links.getOrDefault("appointmentNo", "").toString());
        if (d.views().size() > 1) {
            final int version = source;
            String suffix = (readOnly ? "&view=1" : "") + (links.containsKey("appointmentNo")
                    ? "&appointmentNo=" + links.get("appointmentNo") : "");
            if (d.adapter().hasPageLinks()) {
                links.put("pageUrls", d.views().stream().map(route -> request.getContextPath() + "/form/"
                        + route + "?demographic_no=" + chart + "&formId=" + version + suffix).toList());
            } else if (links.get("alternateUrl") instanceof String alternate) {
                links.put("alternateUrl", alternate + suffix);
            }
            links.put("pageNumber", d.views().indexOf(view) + 1);
        }
        if (d.assets().containsKey("assets/notes.pdf")) {
            links.put("notesUrl", request.getContextPath() + "/form/" + d.view() + "?demographic_no=" + chart
                    + "&formId=" + source + "&nativeNotes=" + d.digest());
        }
        request.setAttribute("structuredForm", new NativeFormPageAssembler().assemble(
                d, snapshot, chart, source, editor, actor.getLocale(), links));
        response.addHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                "script-src 'self'; script-src-attr 'none'");
        response.setHeader("Cache-Control", "no-store");
        return true;
    }

    private static boolean canPrint(Definition d) {
        return d.bindings().actions().contains(Action.BROWSER_PRINT)
                && (d.adapter().supportsPrint(d.view(), "printall") || d.adapter().supportsPrint(d.view(), "preview"));
    }

    private static void writeReport(HttpServletResponse response, byte[] pdf) throws IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        ReportPdfResponse.write(response, "inline; filename=\"form.pdf\"", output -> output.write(pdf));
        response.flushBuffer();
    }

    private static Opening initialize(HttpServletRequest request, Definition definition, int patient, Opening base) {
        var launch = definition.adapter().launch(definition.view());
        if (launch == null) return base;
        for (String name : List.of(launch.parameter(), "fromSession")) {
            var values = request.getParameterValues(name);
            if (values != null && values.length != 1) throw new IllegalArgumentException("Ambiguous form launch");
        }
        var preset = request.getParameter(launch.parameter());
        boolean handoff = launch.sessionPrefix() != null && "true".equals(request.getParameter("fromSession"));
        if (!handoff && preset == null) return base;
        var session = request.getSession(false);
        Object draft = handoff && session != null ? session.getAttribute(launch.sessionPrefix() + patient) : null;
        return definition.adapter().initialize(definition, base, preset, handoff,
                draft instanceof java.util.Properties data ? (java.util.Properties) data.clone() : null);
    }

    private static Map<String, Object> links(HttpServletRequest request, Opening snapshot) {
        var result = new HashMap<String, Object>();
        snapshot.context().forEach((key, value) -> {
            if (key.endsWith("Url") && value instanceof String path && path.startsWith("/")) {
                result.put(key, request.getContextPath() + path);
            } else if (key.equals("pageUrls") && value instanceof List<?> urls) {
                result.put(key, urls.stream().map(url -> request.getContextPath() + url).toList());
            }
        });
        String appointment = request.getParameter("appointmentNo");
        if (appointment != null && appointment.matches("[1-9][0-9]{0,8}")) {
            result.put("appointmentNo", Integer.parseInt(appointment));
        }
        return result;
    }

    private static java.util.Optional<Definition> route(HttpServletRequest request, String view,
                                                       String patient, String id) throws IOException {
        if (view == null) return java.util.Optional.empty();
        if (patient == null || !patient.matches("[0-9]{1,9}") || id == null || !id.matches("-?[0-9]{1,9}")
                || request.getParameter("ID") != null) return NativeFormRegistry.resolve(view);
        for (String key : List.of("demographic_no", "demographicNo", "formId")) {
            var values = request.getParameterValues(key);
            if (values != null && (values.length != 1 || !("formId".equals(key) ? id : patient).equals(values[0]))) {
                return NativeFormRegistry.resolve(view);
            }
        }
        return NativeFormRegistry.resolve(view, Integer.parseInt(patient), Integer.parseInt(id));
    }

    /** A legacy window opened before installation may still complete its authorized request. */
    public static void checkLegacy(HttpServletRequest request, LoggedInInfo actor, FrmRecord record) throws IOException {
        String previous = NativeFormRegistry.previousView(record);
        NativeFormRegistry.authorizeLegacy(actor, previous);
        String patient = request.getParameter("demographic_no");
        String id = request.getParameter("formId");
        var installed = route(request, previous, patient, id);
        if (installed.isEmpty()) {
            if (previous != null && "POST".equals(request.getMethod())
                    && patient != null && patient.matches("[0-9]{1,9}") && id != null && id.matches("-?[0-9]{1,9}")) {
                finishIfOpen(request, actor, previous, Integer.parseInt(patient), Integer.parseInt(id));
            }
            return;
        }
        var adapter = installed.get().adapter();
        String view = installed.get().view();
        for (String key : Set.of("demographic_no", "form_class", "formId", "submit")) {
            var values = request.getParameterValues(key);
            if (values == null || values.length != 1) throw new IllegalArgumentException("Ambiguous legacy route");
        }
        int chart = Integer.parseInt(request.getParameter("demographic_no"));
        int source = Integer.parseInt(request.getParameter("formId"));
        if (chart > 0 && source > 0
                && adapter.legacyReports().contains(request.getParameter("submit"))) return;
        // A pre-installation visit-grid writer cannot persist the two supplemental notes.
        if (!adapter.canFinishLegacyWindow() || request.getParameter("nativePatch") != null) {
            throw new RehabSubmission.Stale();
        }
        NativeEditors.forSession(request.getSession(false)).legacy(actor, view, chart, Math.max(0, source), true);
    }

    private static void finishIfOpen(HttpServletRequest request, LoggedInInfo actor, String view, int patient, int source) {
        if (actor != null && actor.getLoggedInSecurity() != null && request.getSession(false) != null) {
            NativeEditors.forSession(request.getSession(false)).legacy(actor, view, patient, Math.max(0, source), true, false);
        }
    }

    /**
     * Reserves a previously opened legacy screen until its transactional save returns successfully.
     *
     * @param request authenticated legacy form request
     * @param actor signed-in provider who opened the screen
     * @param view legacy route
     * @param patient chart identifier
     * @param source opened revision, or zero for a new form
     * @param save proxied save callback receiving whether a native package now owns the route
     * @param <T> saved record type
     * @return the committed record
     * @throws IOException if the applicable package is unavailable
     * @throws RehabSubmission.Stale if the required opening is missing, consumed or in flight
     */
    public static <T> T saveLegacyWindow(HttpServletRequest request, LoggedInInfo actor, String view,
                                         int patient, int source, Function<Boolean, T> save) throws IOException {
        var installed = NativeFormRegistry.resolve(view, patient, source);
        if (installed.isPresent() && !installed.get().adapter().canFinishLegacyWindow()) {
            throw new RehabSubmission.Stale();
        }
        var session = request.getSession(false);
        if (actor == null || actor.getLoggedInSecurity() == null || session == null) {
            if (installed.isPresent()) throw new RehabSubmission.Stale();
            return save.apply(false);
        }
        return NativeEditors.forSession(session).saveLegacy(actor, view, patient, Math.max(0, source),
                installed.isPresent(), () -> save.apply(installed.isPresent()));
    }

    public record Saved(int id, int patient, String link, boolean exit, boolean appended, boolean responseWritten,
                        String appointment) {
        @Override public String toString() { return "Saved[redacted]"; }
        public String appointmentQuery() {
            return appointment.isEmpty() ? "" : "&appointmentNo=" + appointment;
        }
    }

    public static Saved submit(HttpServletRequest request, HttpServletResponse response, LoggedInInfo actor)
            throws IOException {
        response.setHeader("Cache-Control", "no-store");
        var raw = posted(request);
        int patient = Integer.parseInt(raw.get("demographic_no"));
        int source = Integer.parseInt(raw.get("formId"));
        if (patient <= 0 || source < 0) throw new IllegalArgumentException("Invalid identifiers");
        String token = raw.get("structuredEditor");
        UUID editor = UUID.fromString(token);
        if (!editor.toString().equals(token)) throw new IllegalArgumentException("Invalid editor");
        boolean autosave = "1".equals(request.getHeader("X-Native-Autosave"));
        boolean print = "printall".equals(raw.get("submit"));
        boolean preview = "preview".equals(raw.get("submit")) || "previewall".equals(raw.get("submit"));
        if (autosave && (print || preview)) throw new IllegalArgumentException("Invalid report command");
        var ledger = SpringUtils.getBean(NativeFormLedger.class);
        var receipt = new HashMap<>(raw);
        if (raw.containsKey("@autosave")) throw new IllegalArgumentException("Invalid command metadata");
        if (autosave) receipt.put("@autosave", "1");
        var editors = NativeEditors.forSession(request.getSession(false));
        var pending = editors.pending(token, actor, patient, source);
        String appointment = raw.getOrDefault("appointmentNo", "");
        if ((!appointment.isEmpty() && !appointment.matches("[1-9][0-9]{0,8}"))
                || (pending != null && !pending.appointment().equals(appointment))) {
            throw new IllegalArgumentException("Inconsistent appointment");
        }
        if (preview) {
            if (pending == null) throw new RehabSubmission.Stale();
            var form = NativeFormRegistry.pinned(pending.key());
            var fields = parameters(raw, form);
            String selection = raw.get("nativeSelection");
            writeReport(response, selection == null
                    ? form.adapter().preview(actor, form, patient, source, pending.fingerprint(), fields)
                    : form.adapter().previewSelected(actor, form, patient, source, pending.fingerprint(), fields, selection));
            return new Saved(source, patient, raw.get("form_link"), false, false, true, appointment);
        }
        int result;
        Definition d;
        var appended = new AtomicBoolean();
        if (pending == null) {
            result = ledger.replay(actor, editor, patient, source, receipt).orElseThrow(RehabSubmission.Stale::new);
            d = null;
        } else {
            d = NativeFormRegistry.pinned(pending.key());
            var fields = parameters(raw, d);
            if (autosave && (!"save".equals(raw.get("submit")) || !d.adapter().autosave())) {
                throw new IllegalArgumentException("Invalid autosave");
            }
            Definition pinned = d;
            String fingerprint = pending.fingerprint();
            var command = new NativeFormLedger.Command(editor, d.table(), patient, source, d.release(), receipt);
            result = ledger.save(actor, command, d.adapter().childTables(), () -> {
                int saved = pinned.adapter().save(actor, pinned, patient, source, fingerprint, fields);
                appended.set(true);
                return saved;
            });
            editors.committed(token);
        }
        String link = raw.get("form_link");
        if (!autosave && raw.containsKey("nextPage")) {
            if (d == null) d = replayDefinition(actor, ledger, link, patient, result);
            link = d.pageLink(raw.get("nextPage"));
        }
        if (print) {
            try {
                var current = d != null ? d : replayDefinition(actor, ledger, link, patient, result);
                var next = committedAutosave(result, () -> {
                    var opened = current.adapter().resumeAutosave(actor, current, patient, result);
                    if (opened.readOnly()) throw new RehabSubmission.Stale();
                    return Map.of("structuredEditor",
                            editors.issue(actor, current, patient, result, opened.fingerprint(), appointment));
                });
                reportReceipt(response, result, next);
                writeReport(response, current.adapter().savedReport(actor, current, patient, result));
            } catch (IOException | RuntimeException failure) {
                // The append is durable. A renderer or archive failure cannot turn it into a failed save.
                MiscUtils.getLogger().warn("Native report failed after save ({})", failure.getClass().getSimpleName());
                if (!response.isCommitted()) {
                    if (!response.containsHeader("X-Native-Form-Id")) reportReceipt(response, result, Map.of());
                    response.resetBuffer();
                    if (failure instanceof NativeReportIssue issue) {
                        response.setHeader("X-Native-Report-Issue", issue.reason().name());
                        response.setStatus(422);
                    } else {
                        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                    }
                    response.setContentType("text/plain;charset=UTF-8");
                    response.setContentLength(0);
                }
            }
        } else if (autosave) {
            Definition saved = d;
            var data = committedAutosave(result, () -> {
                var current = saved != null ? saved
                        : replayDefinition(actor, ledger, raw.get("form_link"), patient, result);
                if (!current.adapter().autosave()) throw new RehabSubmission.Stale();
                var opened = current.adapter().resumeAutosave(actor, current, patient, result);
                if (opened.readOnly()) throw new RehabSubmission.Stale();
                var next = links(request, opened);
                if (opened.context().containsKey("printOmissions")) {
                    next.put("printOmissions", opened.context().get("printOmissions"));
                }
                next.put("structuredEditor", editors.issue(actor, current, patient, result, opened.fingerprint(), appointment));
                return next;
            });
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), data);
        }
        return new Saved(result, patient, link, "exit".equals(raw.get("submit")), appended.get(), autosave || print, appointment);
    }

    static void reportReceipt(HttpServletResponse response, int result, Map<String, Object> next) {
        response.setHeader("X-Native-Form-Id", Integer.toString(result));
        if (next.get("structuredEditor") instanceof String editor && !editor.isBlank()) {
            response.setHeader("X-Native-Editor", editor);
        } else {
            response.setHeader("X-Native-Reopen", "1");
        }
    }

    private static Definition replayDefinition(LoggedInInfo actor, NativeFormLedger ledger, String link,
                                               int patient, int result) throws IOException {
        var current = NativeFormRegistry.resolve(link.substring(0, link.length() - 4), patient, result)
                .orElseThrow(RehabSubmission.Stale::new);
        return NativeFormRegistry.historical(current, ledger.provenance(actor, current.table(), patient, result));
    }

    @FunctionalInterface
    interface ResumeEditor {
        Map<String, Object> open() throws IOException;
    }

    // Invoke only after an append or an exact authenticated replay has returned a durable revision.
    static Map<String, Object> committedAutosave(int result, ResumeEditor resume) {
        if (result <= 0) throw new IllegalArgumentException("Invalid saved revision");
        try {
            var data = new HashMap<>(resume.open());
            data.put("formId", result);
            return data;
        } catch (IOException | RuntimeException failure) {
            MiscUtils.getLogger().warn("Committed native autosave requires reopening ({})",
                    failure.getClass().getSimpleName());
            return Map.of("formId", result, "reopenRequired", true);
        }
    }

    private static Map<String, String> posted(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod())) throw new IllegalArgumentException("POST required");
        var values = new HashMap<String, String>();
        request.getParameterMap().forEach((key, supplied) -> {
            if ("CSRF-TOKEN".equals(key)) return;
            if (supplied.length != 1 || supplied[0] == null) throw new IllegalArgumentException("Ambiguous field");
            values.put(key, supplied[0]);
        });
        if (!values.keySet().containsAll(HEADERS)) throw new IllegalArgumentException("Incomplete headers");
        return Map.copyOf(values);
    }

    static Map<String, String> parameters(HttpServletRequest request, Definition definition) {
        return parameters(posted(request), definition);
    }

    private static Map<String, String> parameters(Map<String, String> raw, Definition d) {
        if (!d.formClass().equals(raw.get("form_class")) || !(d.view() + ".jsp").equals(raw.get("form_link"))) {
            throw new IllegalArgumentException("Invalid native form route");
        }
        Action action = switch (raw.get("submit")) {
            case "save" -> Action.SAVE;
            case "exit" -> Action.SAVE_EXIT;
            case "preview", "previewall", "printall" -> {
                if (!d.adapter().supportsPrint(d.view(), raw.get("submit"))
                        || ("printall".equals(raw.get("submit")) && !d.bindings().actions().contains(Action.SAVE))) {
                    throw new IllegalArgumentException("Unavailable report");
                }
                yield Action.BROWSER_PRINT;
            }
            default -> throw new IllegalArgumentException("Unsupported native form operation");
        };
        if (!d.bindings().actions().contains(action)) throw new IllegalArgumentException("Unavailable action");
        var allowed = new HashSet<String>();
        d.bindings().fields().forEach(field -> allowed.add(field.key()));
        var values = new HashMap<>(raw);
        values.remove("appointmentNo");
        String selection = values.remove("nativeSelection");
        if ("preview".equals(raw.get("submit"))) {
            var choices = d.adapter().reportSelections(d.view());
            if (selection == null ? !choices.isEmpty() : !choices.contains(selection)) {
                throw new IllegalArgumentException("Invalid report selection");
            }
        } else if (selection != null) throw new IllegalArgumentException("Unexpected report selection");
        String page = values.remove("nextPage");
        if (page != null) {
            if (action != Action.SAVE) throw new IllegalArgumentException("Invalid page action");
            d.pageLink(page);
        }
        if (d.adapter().sparse()) {
            String payload = values.remove("nativePatch");
            if (payload == null || !values.keySet().equals(HEADERS)) throw new IllegalArgumentException("Invalid headers");
            var patch = FormBindingParser.parseChanges(payload);
            if (!patch.isObject()) throw new IllegalArgumentException("Patch must be an object");
            var flags = new HashSet<String>();
            d.bindings().fields().forEach(field -> { if (field.kind().flag()) flags.add(field.key()); });
            for (var entry : patch.properties()) {
                String key = entry.getKey();
                var value = entry.getValue();
                boolean flag = flags.contains(key);
                if (!allowed.contains(key) || values.containsKey(key)
                        || (flag ? !value.isBoolean() : !value.isTextual())) {
                    throw new IllegalArgumentException("Invalid native change");
                }
                values.put(key, flag ? (value.booleanValue() ? "on" : "") : value.textValue());
            }
        } else {
            allowed.addAll(HEADERS);
            if ("rehab".equals(d.family()) && values.containsKey("confirmedRanges")) {
                var workflow = d.asset("assets/workflow.json");
                if (workflow != null && workflow.path("ranges").valueStream().anyMatch(rule -> rule.has("confirmation")))
                    allowed.add("confirmedRanges");
            }
            if (!allowed.containsAll(values.keySet())) throw new IllegalArgumentException("Unknown form field");
        }
        return Map.copyOf(values);
    }

    /** Never log submitted values, exception messages, identifiers or potentially sensitive paths. */
    public static void reject(HttpServletRequest request, HttpServletResponse response, Exception failure) {
        int status;
        if (failure instanceof RehabSubmission.Stale || failure instanceof NativeFormLedger.Conflict
                || failure instanceof java.util.ConcurrentModificationException) {
            status = HttpServletResponse.SC_CONFLICT;
        } else if (failure instanceof IllegalArgumentException) {
            status = HttpServletResponse.SC_BAD_REQUEST;
        } else if (failure instanceof ArchiveTimeMismatch) {
            request.setAttribute("nativeFormArchiveTimeMismatch", Boolean.TRUE);
            status = HttpServletResponse.SC_SERVICE_UNAVAILABLE;
        } else if (failure instanceof StorageUnavailable) {
            request.setAttribute("nativeFormStorageUnavailable", Boolean.TRUE);
            status = HttpServletResponse.SC_SERVICE_UNAVAILABLE;
        } else if (failure instanceof IOException) {
            status = HttpServletResponse.SC_SERVICE_UNAVAILABLE;
        } else {
            status = HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        }
        MiscUtils.getLogger().warn("Native form request refused (HTTP {}, {})", status,
                failure.getClass().getSimpleName());
        try {
            response.sendError(status);
        } catch (IOException _) {
            MiscUtils.getLogger().error("Could not send native form error response");
        }
    }
}
