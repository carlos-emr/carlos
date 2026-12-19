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

import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRourke2006Record;
import io.github.carlos_emr.carlos.form.FrmRourkeRecord;
import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Connects one registered visit guide to its patient-owned, append-only clinical table.
 * All routes in a guide share the same revision chain, including alternate historical layouts.
 *
 * @since 2026-12-19
 */
public final class NativeVisitRowAdapter implements NativeFormAdapter {
    private static final String WORKFLOW_PATH = "assets/workflow.json";
    private static final String PREVIEW = "preview";
    private static final String PREVIEW_ALL = "previewall";
    private static final String INTRODUCTION_PATH = "assets/introduction.json";
    private static final String PARAGRAPHS = "paragraphs";
    private static final String TO_CENTIMETRES = "toCentimetres";
    private static final String TO_KILOGRAMS = "toKilograms";
    private static final String FEMALE = "Female";

    private final NativeVisitTable table;

    private NativeVisitRowAdapter(NativeVisitTable table) { this.table = table; }

    /**
     * Select the original, undated three-page guide.
     *
     * @return NativeVisitRowAdapter for both its default and numeric page routes
     */
    public static NativeVisitRowAdapter original() { return new NativeVisitRowAdapter(NativeVisitTable.ORIGINAL); }
    /**
     * Select the four-page 2006 guide.
     *
     * @return NativeVisitRowAdapter for the guide and its individual page reports
     */
    public static NativeVisitRowAdapter fourGuide() { return new NativeVisitRowAdapter(NativeVisitTable.FOUR_GUIDE); }

    @Override public String family() { return "native-visit-row"; }
    @Override public int screenCount() { return table.pageCount; }
    @Override public Set<String> capabilities() {
        if (table == NativeVisitTable.FOUR_GUIDE) {
            return Set.of("character-count", "choice-group", "clear-group", "conditional-requirement",
                    "date-normalization", "date-picker", "date-shortcut", "demographic-prefill", "edition-layout",
                    "growth-graph", "multi-page", "print-selection", "reference-document", "signature-text",
                    "template-print", "unit-conversion", "visit-grid");
        }
        return Set.of("browser-print", "date-normalization", "demographic-prefill", "edition-layout",
                "historical-provenance", "multi-page", "signature-text", "visit-grid", "growth-graph");
    }

    @Override public String legacyRoute(FrmRecord record) {
        return switch (table) {
            case ORIGINAL -> record instanceof FrmRourkeRecord ? table.entry : null;
            case FOUR_GUIDE -> record instanceof FrmRourke2006Record ? table.entry : null;
        };
    }

    @Override public String legacyTable(String view) {
        return table.routes.contains(view) ? table.schema.table() : null;
    }

    @Override public boolean supports(String view, String formClass, String name) {
        return table.schema.table().equals(name) && table.formClass.equals(formClass) && table.routes.contains(view);
    }

    /**
     * Bind a verified guide to the selected family of routes. Numeric routes use the alternate
     * answer definitions and layout together, preserving the original clinical table and release.
     *
     * @param d Definition installed for the requested route
     * @return Definition with ordered navigation targets for this route family only
     * @throws IOException if the routes differ from the registered order or alternate assets are unavailable
     */
    @Override public Definition bindViews(Definition d) throws IOException {
        if (!table.routes.equals(d.views())) throw new IOException("Incomplete or reordered visit routes");
        boolean numeric = table.alternate.contains(d.view());
        var assets = new HashMap<>(d.assets());
        String json = d.json();
        var bindings = d.bindings();
        if (numeric) {
            json = assets.get("assets/numeric-pages.json");
            String layout = assets.get("assets/geometry-numeric.json");
            if (json == null || layout == null) throw new IOException("Missing alternate guide");
            assets.put("assets/geometry.json", layout);
            bindings = new FormBindingParser().load(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
        }
        return new Definition(d.family(), d.view(), d.formClass(), d.table(), bindings, d.digest(),
                d.title(), json, assets, d.unmarked(), numeric ? table.alternate : table.pages);
    }

    /**
     * Resolve the guide entry to its saved page or the first page of a new guide.
     * An explicit page route always takes precedence.
     *
     * @param actor LoggedInInfo authenticated clinician
     * @param d Definition installed
     * @param patient int chart number
     * @param source int saved revision or zero for a new visit
     * @return String naming a registered clinical page
     * @throws SecurityException if the saved visit or chart is inaccessible
     */
    @Override public String initialView(LoggedInInfo actor, Definition d, int patient, int source) {
        if (!table.entry.equals(d.view())) return d.view();
        if (source == 0) return table.pages.getFirst();
        return transact(actor, d, patient, source, false,
                (_, snapshot) -> table.page(snapshot.raw().get("c_lastVisited")));
    }

    /**
     * Check the field, navigation, report and physical storage contracts against the selected edition.
     *
     * @param d Definition bound to its ordered clinical pages
     * @throws IOException if a required contract does not match
     */
    @Override public void verify(Definition d) throws IOException {
        boolean numeric = table.alternate.contains(d.view());
        table.validate(d.bindings(), numeric);
        var expected = numeric ? table.alternate : table.pages;
        var workflow = d.asset(WORKFLOW_PATH);
        var geometry = d.asset("assets/geometry.json");
        if (!expected.equals(d.views()) || geometry == null || workflow == null
                || !"links".equals(geometry.at("/navigation/mode").asText())
                || geometry.path("pages").size() != table.pageCount || workflow.path("storedPages").size() != table.routes.size() - 1
                || workflow.path("browserPrint").asBoolean() != (table == NativeVisitTable.ORIGINAL)) {
            throw new IOException("Incomplete visit screen contract");
        }
        for (var route : table.routes) {
            if (route.equals(table.entry)) continue;
            String expectedFile = table.alternate.contains(route) ? "assets/numeric-pages.json" : "form.json";
            if (!expectedFile.equals(workflow.path("storedPages").path(table.marker(route)).textValue())) {
                throw new IOException("Unbound visit screen");
            }
        }
        boolean secondary = geometry.at("/navigation/secondary").isArray();
        if (secondary != (table == NativeVisitTable.FOUR_GUIDE)) throw new IOException("Unexpected guide reports");
        if (table == NativeVisitTable.FOUR_GUIDE) verifySupport(d);
        NativeRowContract.visitStorage(d.bindings().id(), table.schema, d.asset("assets/storage.json"));
    }

    /**
     * Open one mounted page against a consistent chart and record. Superseded revisions are read-only.
     *
     * @param actor LoggedInInfo authenticated clinician
     * @param d Definition bound to the selected page
     * @param patient int chart number
     * @param source int saved revision or zero for a new visit
     * @param view String requested route, which must match the mounted definition
     * @return Opening with the displayed values, contextual warnings and server-side editor version
     * @throws IOException if the route is not a mounted clinical page
     * @throws SecurityException if chart or record access is denied
     */
    @Override public Opening open(LoggedInInfo actor, Definition d, int patient, int source, String view) throws IOException {
        if (!d.view().equals(view) || !d.views().contains(view)) throw new IOException("Not a mounted visit page");
        return transact(actor, d, patient, source, false, (_, snapshot) -> {
            var opening = snapshot.opening(d.bindings());
            return table == NativeVisitTable.FOUR_GUIDE ? guideSupport(d, snapshot, opening) : opening;
        });
    }

    /**
     * Append the mounted page's authorized edits in the caller's ledger transaction.
     * If the source has been superseded or its opening no longer matches, reopen the latest visit.
     *
     * @param actor LoggedInInfo authenticated clinician
     * @param d Definition bound to the selected page
     * @param patient int chart number
     * @param source int saved revision or zero for a new visit
     * @param fingerprint String server-held version from the opening
     * @param posted {@code Map<String, String>} submitted answer changes and allowed headers
     * @return int ID of the appended revision
     * @throws IllegalStateException if the caller has no active write transaction or storage is unavailable
     * @throws java.util.ConcurrentModificationException if the chart or current revision changed
     * @throws SecurityException if the chart is inaccessible or the actor may not write
     * @throws IllegalArgumentException if an answer is invalid or outside the selected page
     */
    @Override public int save(LoggedInInfo actor, Definition d, int patient, int source,
                              String fingerprint, Map<String, String> posted) {
        return transact(actor, d, patient, source, true, (store, snapshot) -> {
            var candidate = snapshot.forEdit(fingerprint).apply(d.bindings(), posted, actor.getLoggedInProviderNo());
            return store.append(patient, snapshot.latest(), candidate);
        });
    }

    @Override public Set<String> legacyReports() {
        return table == NativeVisitTable.FOUR_GUIDE ? Set.of("graph") : Set.of();
    }

    @Override public boolean supportsPrint(String view, String submit) {
        return table == NativeVisitTable.FOUR_GUIDE && table.pages.contains(view)
                && (PREVIEW.equals(submit) || PREVIEW_ALL.equals(submit));
    }

    /**
     * Apply unsaved edits to a checked snapshot to preview the selected page or all guides.
     * This request does not append a revision.
     *
     * @param actor LoggedInInfo authenticated clinician
     * @param d Definition bound to the requested page
     * @param patient int chart number
     * @param source int opened revision ID or zero for a new visit
     * @param fingerprint String server-held version from the opening
     * @param posted {@code Map<String, String>} of submitted edits and the preview command
     * @return {@code byte[]} containing the preview PDF
     * @throws IllegalArgumentException if the request or edits are invalid
     * @throws java.util.ConcurrentModificationException if the opening has been superseded
     * @throws SecurityException if chart or record access is denied
     * @throws IOException if the report cannot be rendered
     */
    @Override public byte[] preview(LoggedInInfo actor, Definition d, int patient, int source,
                                    String fingerprint, Map<String, String> posted) throws IOException {
        String command = posted.get("submit");
        if (!supportsPrint(d.view(), command)) throw new IllegalArgumentException("Preview unavailable");
        var staged = transact(actor, d, patient, source, false, (_, snapshot) -> {
            var candidate = snapshot.forEdit(fingerprint).apply(d.bindings(), posted, actor.getLoggedInProviderNo());
            return new NativeVisitSnapshot(table, snapshot.view(), patient, source, snapshot.latest(), candidate, snapshot.sex());
        });
        return NativeVisitPdf.render(d, staged, PREVIEW_ALL.equals(command));
    }

    /**
     * Render the mounted guide page from an existing revision.
     *
     * @param actor LoggedInInfo authenticated clinician
     * @param d Definition bound to the requested page
     * @param patient int chart number
     * @param savedId int positive saved revision ID
     * @return {@code byte[]} containing the saved report PDF
     * @throws IllegalArgumentException if the revision ID or report selection is invalid
     * @throws SecurityException if chart or record access is denied
     * @throws IOException if the report cannot be rendered
     */
    @Override public byte[] savedReport(LoggedInInfo actor, Definition d, int patient, int savedId) throws IOException {
        return savedReport(actor, d, patient, savedId, false);
    }

    /**
     * Render the requested guide selection from an existing revision.
     *
     * @param actor LoggedInInfo authenticated clinician
     * @param d Definition bound to the requested page
     * @param patient int chart number
     * @param savedId int positive saved revision ID
     * @param all boolean selecting every guide when true or the mounted page when false
     * @return {@code byte[]} containing the saved report PDF
     * @throws IllegalArgumentException if the revision ID or report selection is invalid
     * @throws SecurityException if chart or record access is denied
     * @throws IOException if the report cannot be rendered
     */
    @Override public byte[] savedReport(LoggedInInfo actor, Definition d, int patient, int savedId, boolean all)
            throws IOException {
        if (savedId <= 0 || !supportsPrint(d.view(), all ? PREVIEW_ALL : PREVIEW)) {
            throw new IllegalArgumentException("Saved guide unavailable");
        }
        var snapshot = transact(actor, d, patient, savedId, false, (_, current) -> current);
        return NativeVisitPdf.render(d, snapshot, all);
    }

    private static void verifySupport(Definition d) throws IOException {
        var workflow = d.asset(WORKFLOW_PATH);
        if (!"assets/print.json".equals(workflow.path("reports").textValue())
                || !"assets/notes.pdf".equals(workflow.path("referenceNotes").textValue())
                || !INTRODUCTION_PATH.equals(workflow.path("introduction").textValue())) {
            throw new IOException("Incomplete guide reports");
        }
        verifyIntroduction(d.asset(INTRODUCTION_PATH));
        verifyConversions(d, workflow);
        NativeVisitPdf.verify(d);
    }

    private static void verifyIntroduction(JsonNode note) throws IOException {
        if (note == null || note.path("format").asInt() != 1 || !note.path(PARAGRAPHS).isArray()
                || note.get(PARAGRAPHS).isEmpty() || note.get(PARAGRAPHS).size() > 100) {
            throw new IOException("Invalid introduction");
        }
        for (var paragraph : note.get(PARAGRAPHS)) {
            if (!Set.of("h2", "p", "li").contains(paragraph.path("kind").asText())
                    || !paragraph.path("text").isTextual() || paragraph.get("text").asText().isBlank()
                    || paragraph.get("text").asText().length() > 4096) throw new IOException("Invalid guide text");
        }
    }

    private static void verifyConversions(Definition d, JsonNode workflow) throws IOException {
        var lengths = new java.util.HashSet<>(Set.of("c_length", "c_headCirc"));
        var weights = new java.util.HashSet<>(Set.of("c_birthWeight", "c_dischargeWeight"));
        for (var field : d.bindings().fields()) {
            if (field.key().matches("p[1-4]_(?:ht|hc)\\d+[wm]")) lengths.add(field.key());
            if (field.key().matches("p[1-4]_wt\\d+[wm]")) weights.add(field.key());
        }
        for (var key : Set.of(TO_CENTIMETRES, TO_KILOGRAMS)) {
            verifyTargets(workflow, key, key.equals(TO_CENTIMETRES) ? lengths : weights);
        }
    }

    private static void verifyTargets(JsonNode workflow, String key, Set<String> targets) throws IOException {
        if (!workflow.path(key).isArray()) throw new IOException("Missing conversion");
        for (var target : workflow.get(key)) {
            if (!targets.remove(target.textValue())) throw new IOException("Incompatible conversion");
        }
        if (!targets.isEmpty()) throw new IOException("Incomplete conversions");
    }

    static Opening guideSupport(Definition d, NativeVisitSnapshot snapshot, Opening opening) {
        var context = new HashMap<>(opening.context());
        var workflow = d.asset(WORKFLOW_PATH);
        context.put("introduction", d.asset(INTRODUCTION_PATH).get(PARAGRAPHS));
        context.put("reportAction", PREVIEW);
        context.put(TO_CENTIMETRES, workflow.get(TO_CENTIMETRES));
        context.put(TO_KILOGRAMS, workflow.get(TO_KILOGRAMS));
        context.put("graphs", java.util.List.of(Map.of("label", "Graph Length and Weight", "urlKey", "lengthUrl"),
                Map.of("label", "Graph Head Circumference", "urlKey", "headUrl")));
        context.put("graphRequiresRecord", true);
        context.put("showGraphs", snapshot.source() > 0);
        if (snapshot.source() > 0 && Set.of("Male", FEMALE).contains(snapshot.sex())) {
            String prefix = "GrowthChartRourke2006" + (FEMALE.equals(snapshot.sex()) ? "Girl" : "Boy");
            String graph = "/form/formname?form_class=" + d.formClass() + "&demographic_no=" + snapshot.patient()
                    + "&formId=" + snapshot.source() + "&submit=graph&__cfgfile=" + prefix + "s";
            String data = "&__cfgGraphicFile=" + prefix + "Graphic";
            context.put("lengthUrl", graph + data + data + "2&__template=" + prefix + "s");
            context.put("headUrl", graph + "2" + data + "3" + data + "4&__template=" + prefix + "spg2");
        }
        return new Opening(opening.created(), opening.studyId(), opening.fingerprint(), opening.values(),
                opening.extensionKeys(), context, opening.issues(), opening.readOnly());
    }

    @FunctionalInterface
    private interface Operation<T> {
        T run(NativeRowStore store, NativeVisitSnapshot snapshot) throws SQLException;
    }

    private <T> T transact(LoggedInInfo actor, Definition d, int patient, int source, boolean writing,
                           Operation<T> operation) {
        if (actor == null || patient <= 0 || source < 0 || !supports(d.view(), d.formClass(), d.table())
                || !family().equals(d.family())) throw new IllegalArgumentException("Invalid visit identity");
        return NativeRowTransaction.authorized(actor, patient, writing, (connection, _) -> {
            var store = new NativeRowStore(connection, table.schema);
            store.verify();
            int latest = store.latest(patient, writing);
            var chart = SpringUtils.getBean(DemographicManager.class).getDemographic(actor, patient);
            if (chart == null || !Integer.valueOf(patient).equals(chart.getDemographicNo())) {
                throw new SecurityException("Chart not available");
            }
            var raw = source == 0 ? NativeVisitSnapshot.fresh(table, chart, LocalDate.now())
                    : store.read(patient, source, writing);
            String sex = displaySex(chart);
            // Older guides substituted the current chart values on open. Retain the signed
            // identity and alert the user when either field no longer matches the chart.
            boolean mismatch = false;
            if (table == NativeVisitTable.FOUR_GUIDE && source > 0) {
                var current = NativeVisitSnapshot.fresh(table, chart, LocalDate.now());
                mismatch = !Objects.equals(NativeVisitSnapshot.storedName(table, current.get("c_pName")), raw.get("c_pName"))
                        || !Objects.equals(current.get("c_birthDate"), raw.get("c_birthDate"));
            }
            var snapshot = new NativeVisitSnapshot(table, d.view(), patient, source, latest, raw, sex, mismatch);
            return operation.run(store, snapshot);
        });
    }

    private static String displaySex(Demographic chart) {
        if ("F".equalsIgnoreCase(chart.getSex())) return FEMALE;
        return "M".equalsIgnoreCase(chart.getSex()) ? "Male" : "Unknown";
    }
}
