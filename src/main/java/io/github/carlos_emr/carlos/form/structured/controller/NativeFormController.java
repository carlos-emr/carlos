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
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.ChartRefresh;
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
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Properties;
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
    private static final String FORM_ID = "formId";
    private static final String NATIVE_REPORT = "nativeReport";
    private static final String NATIVE_NOTES = "nativeNotes";
    private static final String NATIVE_SELECTION = "nativeSelection";
    private static final String NATIVE_PATCH = "nativePatch";
    private static final String APPOINTMENT_NO = "appointmentNo";
    private static final String DEMOGRAPHIC_NO = "demographic_no";
    private static final String STRUCTURED_EDITOR = "structuredEditor";
    private static final String FORM_LINK = "form_link";
    private static final String NEXT_PAGE = "nextPage";
    private static final String PRINT_OMISSIONS = "printOmissions";
    private static final String SUBMIT = "submit";
    private static final String PREVIEW_ALL = "previewall";
    private static final String PRINT_ALL = "printall";
    private static final String PREVIEW = "preview";
    private static final String RECORD_NUMBER = "-?\\d{1,9}";
    private static final String PATIENT_NUMBER = "\\d{1,9}";
    private static final String NO_STORE = "no-store";
    private static final String CACHE_CONTROL = "Cache-Control";
    private static final String FORM_PATH = "/form/";
    private static final String PATIENT_QUERY = "?demographic_no=";
    private static final String RECORD_QUERY = "&formId=";

    public static final String VIEW = "/WEB-INF/jsp/form/structured/native.jsp";
    private static final Set<String> HEADERS = FormBindingParser.SUBMISSION_HEADERS;
    private static final ObjectMapper JSON = new ObjectMapper();
    private NativeFormController() {}

    public static boolean open(HttpServletRequest request, HttpServletResponse response, LoggedInInfo actor,
            String view, String patient) throws IOException {
        String id = request.getParameter(FORM_ID);
        var installed = route(request, view, patient, id);
        if (installed.isEmpty()) {
            prepareLegacy(request, actor, view, id, patient);
            return false;
        }
        String mode = openingMode(request);
        int source = openingSource(request, id);
        int chart = Integer.parseInt(patient.trim());
        var d = installed.get();
        if (source > 0) d = NativeFormRegistry.historical(d, SpringUtils.getBean(NativeFormLedger.class)
                .provenance(actor, d.table(), chart, source));
        d = NativeFormRegistry.initialView(actor, d, chart, source);
        view = d.view();
        var base = d.adapter().open(actor, d, chart, source, view);
        var snapshot = source == 0 ? initialize(request, d, chart, base) : base;
        if (writeReference(request, response, actor, d, chart, source, mode)) return true;
        boolean readOnly = readOnly(request, actor, d, chart, mode, snapshot);
        var links = links(request, snapshot);
        if (!readOnly && source > 0 && d.adapter() instanceof ChartRefresh refresh) {
            var proposal = refresh.chartRefresh(actor, d, chart, source, snapshot);
            if (!proposal.isEmpty()) links.put("chartRefresh", proposal);
        }
        if (readOnly && source > 0 && canPrint(d)) {
            links.put("printUrl", request.getContextPath() + FORM_PATH + d.view() + PATIENT_QUERY + chart
                    + RECORD_QUERY + source + "&view=1&nativeReport=" + d.digest());
            if (d.adapter().supportsPrint(view, PREVIEW_ALL)) {
                links.put("fullReportUrl", links.get("printUrl") + "&nativeAll=1");
            }
        }
        String editor = readOnly ? "" : NativeEditors.forSession(request.getSession(false))
                .issue(actor, d, chart, source, snapshot.fingerprint(), links.getOrDefault(APPOINTMENT_NO, "").toString());
        if (d.views().size() > 1) addPageLinks(request, d, links, chart, source, readOnly);
        if (d.assets().containsKey("assets/notes.pdf")) {
            links.put("notesUrl", request.getContextPath() + FORM_PATH + d.view() + PATIENT_QUERY + chart
                    + RECORD_QUERY + source + "&nativeNotes=" + d.digest());
        }
        request.setAttribute("structuredForm", new NativeFormPageAssembler().assemble(
                d, snapshot, chart, source, editor, actor.getLocale(), links));
        response.addHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                "script-src 'self'; script-src-attr 'none'");
        response.setHeader(CACHE_CONTROL, NO_STORE);
        return true;
    }

    private static void prepareLegacy(HttpServletRequest request, LoggedInInfo actor, String view,
                                      String id, String patient) throws IOException {
        NativeFormRegistry.authorizeLegacy(actor, view);
        if (request.getParameter(NATIVE_NOTES) != null || request.getParameter(NATIVE_REPORT) != null
                || request.getParameter(NATIVE_SELECTION) != null)
            throw new IOException("Missing reference");
        if (NativeFormRegistry.supportsLegacy(view)
                && actor != null && actor.getLoggedInSecurity() != null && request.getSession(false) != null
                && id != null && id.matches(RECORD_NUMBER) && patient != null && patient.matches(PATIENT_NUMBER)
                && !"1".equals(request.getParameter("view"))) {
            NativeEditors.forSession(request.getSession(false)).openLegacy(actor, NativeFormRegistry.legacyEditorRoute(view),
                    Integer.parseInt(patient), Math.max(0, Integer.parseInt(id)));
        }
    }

    private static String openingMode(HttpServletRequest request) {
        for (String key : Set.of(DEMOGRAPHIC_NO, "demographicNo", FORM_ID, "view", APPOINTMENT_NO, NATIVE_NOTES, NATIVE_REPORT, "nativeAll", NATIVE_SELECTION)) {
            String[] values = request.getParameterValues(key);
            if (values != null && values.length != 1) throw new IllegalArgumentException("Ambiguous form request");
        }
        String mode = request.getParameter("view");
        if (mode != null && !Set.of("", "0", "1").contains(mode)) throw new IllegalArgumentException("Invalid view");
        return mode;
    }

    private static int openingSource(HttpServletRequest request, String id) {
        if (id == null || request.getParameter("ID") != null) throw new IllegalArgumentException("Missing version");
        int source = Integer.parseInt(id);
        if (source < -1) throw new IllegalArgumentException("Invalid version");
        return Math.max(0, source);
    }

    private static boolean writeReference(HttpServletRequest request, HttpServletResponse response, LoggedInInfo actor,
                                          Definition d, int chart, int source, String mode) throws IOException {
        String view = d.view();
        String notes = request.getParameter(NATIVE_NOTES);
        String report = request.getParameter(NATIVE_REPORT);
        String all = request.getParameter("nativeAll");
        String selection = request.getParameter(NATIVE_SELECTION);
        if (selection != null && (report == null || all != null || !d.adapter().reportSelections(view).contains(selection))) {
            throw new IllegalArgumentException("Unexpected report selection");
        }
        if (all != null && (!"1".equals(all) || report == null || !d.adapter().supportsPrint(view, PREVIEW_ALL))) {
            throw new IllegalArgumentException("Invalid complete report command");
        }
        if (report != null) {
            if (source <= 0 || !"1".equals(mode) || notes != null || !report.equals(d.digest())
                    || !canPrint(d)) throw new RehabSubmission.Stale();
            writeSavedReport(response, actor, d, chart, source, selection, all != null);
            return true;
        }
        if (notes != null) {
            response.setHeader(CACHE_CONTROL, NO_STORE);
            String pdf = d.assets().get("assets/notes.pdf");
            if (!notes.equals(d.digest()) || pdf == null) throw new RehabSubmission.Stale();
            response.setHeader("X-Content-Type-Options", "nosniff");
            ReportPdfResponse.write(response, "inline; filename=\"notes.pdf\"",
                    output -> output.write(Base64.getDecoder().decode(pdf)));
            response.flushBuffer();
            return true;
        }
        return false;
    }

    private static void writeSavedReport(HttpServletResponse response, LoggedInInfo actor, Definition d,
                                          int chart, int source, String selection, boolean all) throws IOException {
        if (selection != null) {
            writeReport(response, d.adapter().savedSelection(actor, d, chart, source, selection));
        } else {
            if (!d.adapter().reportSelections(d.view()).isEmpty()) throw new IllegalArgumentException("Choose a report");
            writeReport(response, all ? d.adapter().savedReport(actor, d, chart, source, true)
                    : d.adapter().savedReport(actor, d, chart, source));
        }
    }

    private static boolean readOnly(HttpServletRequest request, LoggedInInfo actor, Definition d,
                                    int chart, String mode, Opening snapshot) {
        var launch = d.adapter().launch(d.view());
        boolean readOnly = "1".equals(mode) || snapshot.readOnly()
                || (launch != null && request.getParameter(launch.readOnlyParameter()) != null)
                || d.bindings().actions().stream().noneMatch(a -> a == Action.SAVE || a == Action.SAVE_EXIT);
        if (!readOnly) {
            var security = SpringUtils.getBean(SecurityInfoManager.class);
            readOnly = !security.hasPrivilege(actor, "_form", "w", Integer.toString(chart))
                    || (d.adapter().needsDemographicWrite()
                    && !security.hasPrivilege(actor, "_demographic", "w", Integer.toString(chart)));
        }
        return readOnly;
    }

    private static void addPageLinks(HttpServletRequest request, Definition d, Map<String, Object> links,
                                     int chart, int version, boolean readOnly) {
        String suffix = (readOnly ? "&view=1" : "") + (links.containsKey(APPOINTMENT_NO)
                ? "&appointmentNo=" + links.get(APPOINTMENT_NO) : "");
        if (d.adapter().hasPageLinks()) {
            links.put("pageUrls", d.views().stream().map(route -> request.getContextPath() + FORM_PATH
                    + route + PATIENT_QUERY + chart + RECORD_QUERY + version + suffix).toList());
        } else if (links.get("alternateUrl") instanceof String alternate) {
            links.put("alternateUrl", alternate + suffix);
        }
        links.put("pageNumber", d.views().indexOf(d.view()) + 1);
    }

    private static boolean canPrint(Definition d) {
        return d.bindings().actions().contains(Action.BROWSER_PRINT)
                && (d.adapter().supportsPrint(d.view(), PRINT_ALL) || d.adapter().supportsPrint(d.view(), PREVIEW));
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
        String appointment = request.getParameter(APPOINTMENT_NO);
        if (appointment != null && appointment.matches("[1-9]\\d{0,8}")) {
            result.put(APPOINTMENT_NO, Integer.parseInt(appointment));
        }
        return result;
    }

    private static java.util.Optional<Definition> route(HttpServletRequest request, String view,
                                                       String patient, String id) throws IOException {
        if (view == null) return java.util.Optional.empty();
        if (patient == null || !patient.matches(PATIENT_NUMBER) || id == null || !id.matches(RECORD_NUMBER)
                || request.getParameter("ID") != null) return NativeFormRegistry.resolve(view);
        for (String key : List.of(DEMOGRAPHIC_NO, "demographicNo", FORM_ID)) {
            var values = request.getParameterValues(key);
            if (values != null && (values.length != 1 || !(FORM_ID.equals(key) ? id : patient).equals(values[0]))) {
                return NativeFormRegistry.resolve(view);
            }
        }
        return NativeFormRegistry.resolve(view, Integer.parseInt(patient), Integer.parseInt(id));
    }

    /** The authorized record writer for a single request, including any legacy editor reservation. */
    @FunctionalInterface
    public interface LegacyWriter {
        int save(Properties properties) throws SQLException;
    }

    /** Validate before reading the form. Reserve the opening only around the actual write. */
    public static LegacyWriter checkLegacy(HttpServletRequest request, LoggedInInfo actor, FrmRecord legacyRecord)
            throws IOException {
        String previous = NativeFormRegistry.previousView(legacyRecord);
        NativeFormRegistry.authorizeLegacy(actor, previous);
        LegacyWriter writer = properties -> {
            int saved = legacyRecord.saveFormRecord(actor, properties);
            if (saved <= 0) throw new SQLException("Form writer returned no saved record ID");
            return saved;
        };
        String patient = request.getParameter(DEMOGRAPHIC_NO);
        String id = request.getParameter(FORM_ID);
        var installed = route(request, previous, patient, id);
        if (installed.isEmpty()) {
            if (previous == null || !"POST".equals(request.getMethod()) || actor == null
                    || actor.getLoggedInSecurity() == null || request.getSession(false) == null
                    || patient == null || !patient.matches(PATIENT_NUMBER) || id == null || !id.matches(RECORD_NUMBER)) {
                return writer;
            }
            return trackedWriter(request, actor, previous, Integer.parseInt(patient), Integer.parseInt(id), false, writer);
        }
        var adapter = installed.get().adapter();
        String view = installed.get().view();
        for (String key : Set.of(DEMOGRAPHIC_NO, "form_class", FORM_ID, SUBMIT)) {
            var values = request.getParameterValues(key);
            if (values == null || values.length != 1) throw new IllegalArgumentException("Ambiguous legacy route");
        }
        int chart = Integer.parseInt(request.getParameter(DEMOGRAPHIC_NO));
        int source = Integer.parseInt(request.getParameter(FORM_ID));
        if (chart > 0 && source > 0
                && adapter.legacyReports().contains(request.getParameter(SUBMIT))) {
            return _ -> { throw new RehabSubmission.Stale(); };
        }
        // An editor opened before installation has no mounted release pin for this visit grid.
        if (!adapter.canFinishLegacyWindow() || request.getParameter(NATIVE_PATCH) != null) {
            throw new RehabSubmission.Stale();
        }
        return trackedWriter(request, actor, view, chart, source, true, writer);
    }

    private static LegacyWriter trackedWriter(HttpServletRequest request, LoggedInInfo actor, String view,
                                               int patient, int source, boolean required, LegacyWriter writer) {
        var editors = NativeEditors.forSession(request.getSession(false));
        int revision = Math.max(0, source);
        if (required) editors.requireOpening(actor, view, patient, revision);
        return properties -> editors.saveLegacy(actor, view, patient, revision, required, () -> writer.save(properties));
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
        response.setHeader(CACHE_CONTROL, NO_STORE);
        var raw = posted(request);
        var command = decodeCommand(request, raw);
        int patient = command.patient();
        int source = command.source();
        String token = raw.get(STRUCTURED_EDITOR);
        boolean autosave = command.autosave();
        boolean print = command.print();
        var ledger = SpringUtils.getBean(NativeFormLedger.class);
        var receipt = receiptFields(raw, autosave);
        var editors = NativeEditors.forSession(request.getSession(false));
        var pending = editors.pending(token, actor, patient, source);
        String appointment = appointment(raw, pending);
        if (command.preview()) {
            return preview(response, actor, raw, command, pending, appointment);
        }
        int result;
        Definition d;
        var appended = new AtomicBoolean();
        if (pending == null) {
            result = ledger.replay(actor, command.editor(), patient, source, receipt).orElseThrow(RehabSubmission.Stale::new);
            d = null;
        } else {
            d = NativeFormRegistry.pinned(pending.key());
            var fields = saveFields(raw, d, autosave, "1".equals(request.getHeader("X-Native-Manual")));
            var write = new NativeFormLedger.Command(command.editor(), d.table(), patient, source, d.release(), receipt);
            result = append(ledger, actor, d, write, pending.fingerprint(), fields, appended);
            editors.committed(token);
        }
        String link = raw.get(FORM_LINK);
        if (!autosave && raw.containsKey(NEXT_PAGE)) {
            if (d == null) d = replayDefinition(actor, ledger, link, patient, result);
            link = d.pageLink(raw.get(NEXT_PAGE));
        }
        if (print || autosave) {
            var committed = new Committed(actor, ledger, editors, patient, result, appointment);
            if (print) committed.print(response, d, link);
            else committed.autosave(request, response, d, raw);
        }
        return new Saved(result, patient, link, "exit".equals(raw.get(SUBMIT)), appended.get(), autosave || print, appointment);
    }

    private record Submission(int patient, int source, UUID editor, boolean autosave, boolean print, boolean preview) {}

    private static Submission decodeCommand(HttpServletRequest request, Map<String, String> raw) {
        int patient = Integer.parseInt(raw.get(DEMOGRAPHIC_NO));
        int source = Integer.parseInt(raw.get(FORM_ID));
        if (patient <= 0 || source < 0) throw new IllegalArgumentException("Invalid identifiers");
        String token = raw.get(STRUCTURED_EDITOR);
        UUID editor = UUID.fromString(token);
        if (!editor.toString().equals(token)) throw new IllegalArgumentException("Invalid editor");
        boolean autosave = "1".equals(request.getHeader("X-Native-Autosave"));
        boolean print = PRINT_ALL.equals(raw.get(SUBMIT));
        boolean preview = PREVIEW.equals(raw.get(SUBMIT)) || PREVIEW_ALL.equals(raw.get(SUBMIT));
        if (autosave && (print || preview)) throw new IllegalArgumentException("Invalid report command");
        return new Submission(patient, source, editor, autosave, print, preview);
    }

    private static String appointment(Map<String, String> raw, NativeEditors.Pending pending) {
        String appointment = raw.getOrDefault(APPOINTMENT_NO, "");
        if ((!appointment.isEmpty() && !appointment.matches("[1-9]\\d{0,8}"))
                || (pending != null && !pending.appointment().equals(appointment))) {
            throw new IllegalArgumentException("Inconsistent appointment");
        }
        return appointment;
    }

    private static Saved preview(HttpServletResponse response, LoggedInInfo actor, Map<String, String> raw,
                                 Submission command, NativeEditors.Pending pending, String appointment) throws IOException {
        int patient = command.patient();
        int source = command.source();
        if (pending == null) throw new RehabSubmission.Stale();
        var form = NativeFormRegistry.pinned(pending.key());
        var fields = parameters(raw, form);
        String selection = raw.get(NATIVE_SELECTION);
        writeReport(response, selection == null
                ? form.adapter().preview(actor, form, patient, source, pending.fingerprint(), fields)
                : form.adapter().previewSelected(actor, form, patient, source, pending.fingerprint(), fields, selection));
        return new Saved(source, patient, raw.get(FORM_LINK), false, false, true, appointment);
    }

    private static int append(NativeFormLedger ledger, LoggedInInfo actor, Definition pinned,
                              NativeFormLedger.Command command, String fingerprint,
                              Map<String, String> fields, AtomicBoolean appended) {
        return ledger.save(actor, command, pinned.adapter().childTables(), () -> {
            int saved = pinned.adapter().save(actor, pinned, command.patient(), command.source(), fingerprint, fields);
            appended.set(true);
            return saved;
        });
    }

    /** Report and editor responses refer to the committed revision, including an exact replay. */
    private record Committed(LoggedInInfo actor, NativeFormLedger ledger, NativeEditors editors,
                             int patient, int result, String appointment) {
        void print(HttpServletResponse response, Definition d, String link) {
            try {
                var current = d != null ? d : replayDefinition(actor, ledger, link, patient, result);
                var next = committedAutosave(result, () -> {
                    var opened = current.adapter().resumeAutosave(actor, current, patient, result);
                    if (opened.readOnly()) throw new RehabSubmission.Stale();
                    return Map.of(STRUCTURED_EDITOR,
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
        }

        void autosave(HttpServletRequest request, HttpServletResponse response, Definition saved,
                      Map<String, String> raw) throws IOException {
            var data = committedAutosave(result, () -> {
                var current = saved != null ? saved
                        : replayDefinition(actor, ledger, raw.get(FORM_LINK), patient, result);
                if (!current.adapter().autosave()) throw new RehabSubmission.Stale();
                var opened = current.adapter().resumeAutosave(actor, current, patient, result);
                if (opened.readOnly()) throw new RehabSubmission.Stale();
                var next = links(request, opened);
                for (String key : List.of(PRINT_OMISSIONS, "printDisclosure", "printCorrectionUnavailable")) {
                    if (opened.context().containsKey(key)) next.put(key, opened.context().get(key));
                }
                next.put(STRUCTURED_EDITOR, editors.issue(actor, current, patient, result, opened.fingerprint(), appointment));
                return next;
            });
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), data);
        }
    }

    static void reportReceipt(HttpServletResponse response, int result, Map<String, Object> next) {
        response.setHeader("X-Native-Form-Id", Integer.toString(result));
        if (next.get(STRUCTURED_EDITOR) instanceof String editor && !editor.isBlank()) {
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
            data.put(FORM_ID, result);
            return data;
        } catch (IOException | RuntimeException failure) {
            MiscUtils.getLogger().warn("Committed native autosave requires reopening ({})",
                    failure.getClass().getSimpleName());
            return Map.of(FORM_ID, result, "reopenRequired", true);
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
        if (!d.formClass().equals(raw.get("form_class")) || !(d.view() + ".jsp").equals(raw.get(FORM_LINK))) {
            throw new IllegalArgumentException("Invalid native form route");
        }
        Action action = submittedAction(raw, d);
        var allowed = new HashSet<String>();
        d.bindings().fields().forEach(field -> allowed.add(field.key()));
        var values = new HashMap<>(raw);
        values.remove(APPOINTMENT_NO);
        validatePageAndSelection(raw, d, values, action);
        if (d.adapter().sparse()) applyChanges(d, values, allowed);
        else validateFullPost(d, values, allowed);
        return Map.copyOf(values);
    }

    private static Action submittedAction(Map<String, String> raw, Definition d) {
        Action action = switch (raw.get(SUBMIT)) {
            case "save" -> Action.SAVE;
            case "exit" -> Action.SAVE_EXIT;
            case PREVIEW, PREVIEW_ALL, PRINT_ALL -> {
                if (!d.adapter().supportsPrint(d.view(), raw.get(SUBMIT))
                        || (PRINT_ALL.equals(raw.get(SUBMIT)) && !d.bindings().actions().contains(Action.SAVE))) {
                    throw new IllegalArgumentException("Unavailable report");
                }
                yield Action.BROWSER_PRINT;
            }
            default -> throw new IllegalArgumentException("Unsupported native form operation");
        };
        if (!d.bindings().actions().contains(action)) throw new IllegalArgumentException("Unavailable action");
        return action;
    }

    private static void validatePageAndSelection(Map<String, String> raw, Definition d, Map<String, String> values,
                                                 Action action) {
        String selection = values.remove(NATIVE_SELECTION);
        if (PREVIEW.equals(raw.get(SUBMIT))) {
            var choices = d.adapter().reportSelections(d.view());
            if (selection == null ? !choices.isEmpty() : !choices.contains(selection)) {
                throw new IllegalArgumentException("Invalid report selection");
            }
        } else if (selection != null) throw new IllegalArgumentException("Unexpected report selection");
        String page = values.remove(NEXT_PAGE);
        if (page != null) {
            if (action != Action.SAVE) throw new IllegalArgumentException("Invalid page action");
            d.pageLink(page);
        }
    }

    private static void applyChanges(Definition d, Map<String, String> values, Set<String> allowed) {
        String payload = values.remove(NATIVE_PATCH);
        if (payload == null || !values.keySet().equals(HEADERS)) throw new IllegalArgumentException("Invalid headers");
        var patch = FormBindingParser.parseChanges(payload);
        if (!patch.isObject()) throw new IllegalArgumentException("Patch must be an object");
        var flags = flags(d);
        for (var entry : patch.properties()) {
            String key = entry.getKey();
            var value = entry.getValue();
            boolean flag = flags.contains(key);
            if (!allowed.contains(key) || values.containsKey(key)
                    || (flag ? !value.isBoolean() : !value.isTextual())) {
                throw new IllegalArgumentException("Invalid native change");
            }
            String submitted = flag ? checkboxValue(value.booleanValue()) : value.textValue();
            values.put(key, submitted);
        }
    }

    private static String checkboxValue(boolean selected) {
        return selected ? "on" : "";
    }

    private static void validateFullPost(Definition d, Map<String, String> values, Set<String> allowed) {
        allowed.addAll(HEADERS);
        if ("rehab".equals(d.family()) && values.containsKey("confirmedRanges")) {
            var workflow = d.asset("assets/workflow.json");
            if (workflow != null && workflow.path("ranges").valueStream().anyMatch(rule -> rule.has("confirmation")))
                allowed.add("confirmedRanges");
        }
        if (!allowed.containsAll(values.keySet())) throw new IllegalArgumentException("Unknown form field");
    }

    private static boolean legacyEditorSave(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod()) || request.getParameter(STRUCTURED_EDITOR) != null
                || request.getParameter(NATIVE_PATCH) != null) return false;
        return switch (request.getParameter(SUBMIT)) {
            case "save", "exit", "autosaveAjax" -> true;
            case null, default -> false;
        };
    }

    /** Never log submitted values, exception messages, identifiers or potentially sensitive paths. */
    public static void reject(HttpServletRequest request, HttpServletResponse response, Exception failure) {
        int status;
        if (failure instanceof RehabSubmission.Stale || failure instanceof NativeFormLedger.Conflict
                || failure instanceof java.util.ConcurrentModificationException) {
            if (failure instanceof RehabSubmission.Stale && legacyEditorSave(request)) {
                request.setAttribute(RefusalNotice.KEY_ATTRIBUTE, "error.nativeForm.staleEditor");
                response.setHeader("X-Native-Reopen", "1");
            }
            status = HttpServletResponse.SC_CONFLICT;
        } else if (failure instanceof IllegalArgumentException) {
            status = HttpServletResponse.SC_BAD_REQUEST;
        } else if (failure instanceof ArchiveTimeMismatch) {
            request.setAttribute("nativeFormArchiveTimeMismatch", Boolean.TRUE);
            status = HttpServletResponse.SC_SERVICE_UNAVAILABLE;
        } else if (failure instanceof StorageUnavailable) {
            request.setAttribute("nativeFormStorageUnavailable", Boolean.TRUE);
            status = HttpServletResponse.SC_SERVICE_UNAVAILABLE;
        } else if (failure instanceof NativeReportIssue issue) {
            response.setHeader("X-Native-Report-Issue", issue.reason().name());
            request.setAttribute(RefusalNotice.KEY_ATTRIBUTE, switch (issue.reason()) {
                case CONTENT_TOO_LONG -> "error.nativeForm.report.contentTooLong";
                case AMBIGUOUS_ORDER -> "error.nativeForm.report.ambiguousOrder";
                case HISTORICAL_FIELDS -> "error.nativeForm.report.historicalFields";
            });
            status = 422;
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

    private static Map<String, String> receiptFields(Map<String, String> raw, boolean autosave) {
        var receipt = new HashMap<>(raw);
        if (raw.containsKey("@autosave")) throw new IllegalArgumentException("Invalid command metadata");
        if (autosave) receipt.put("@autosave", "1");
        return receipt;
    }

    static Map<String, String> saveFields(Map<String, String> raw, Definition d, boolean autosave, boolean manual) {
        if (autosave && (!"save".equals(raw.get(SUBMIT)) || !d.adapter().autosave())) {
            throw new IllegalArgumentException("Invalid autosave");
        }
        String version = raw.get(ChartRefresh.VERSION);
        if (version == null) return parameters(raw, d);
        String action = raw.get(SUBMIT);
        boolean saving = "save".equals(action) || "exit".equals(action);
        if (!manual || autosave || !saving || !(d.adapter() instanceof ChartRefresh) || !d.adapter().sparse()
                || !version.matches("[a-f0-9]{64}") || HEADERS.stream().anyMatch(key -> raw.get(key) == null)) {
            throw new IllegalArgumentException("Invalid chart refresh");
        }
        var ordinary = new HashMap<>(raw);
        ordinary.remove(ChartRefresh.VERSION);
        var fields = new HashMap<>(parameters(ordinary, d));
        fields.put(ChartRefresh.VERSION, version);
        return Map.copyOf(fields);
    }

    private static Set<String> flags(Definition d) {
        var flags = new HashSet<String>();
        d.bindings().fields().forEach(field -> { if (field.kind().flag()) flags.add(field.key()); });
        return flags;
    }
}
