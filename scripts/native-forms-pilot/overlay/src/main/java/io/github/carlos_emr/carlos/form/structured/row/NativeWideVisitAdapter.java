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

import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRourke2009Record;
import io.github.carlos_emr.carlos.form.NativeFormArchive;
import io.github.carlos_emr.carlos.form.structured.persistence.NativePartition;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Four simultaneous guides sharing an immutable legacy archive and an append-only
 * partitioned store. No adapter is installed by this class itself.
 *
 * @since 2026-12-19
 */
public final class NativeWideVisitAdapter implements NativeFormAdapter, NativeFormAdapter.ChartRefresh {
    static final String VIEW = "formrourke2009complete";
    private static final NativePartition PARTITION = NativePartition.FOUR_VISITS;
    static final NativePartitionedStore.Contract CONTRACT = NativePartitionedStore.Contract.load(PARTITION,
            "/native-forms/rourke2009-columns.tsv", "22e129ae8cf9562382509ec5b2a7d9db364380509b2f6e6d64debb8cb079b68a");
    private static final NativeWideVisitPresentation PRESENTATION = NativeWideVisitPresentation.load();
    private static final Set<String> HIDDEN = Set.of("ID", "demographic_no", "provider_no", "formCreated",
            "formEdited", "c_lastVisited", "c_famHistory", "p3_reachesOk", "p3_reachesNo", "p2_liquids6mNo");

    /** @return true if a superseded route must never reach the old writer */
    public static boolean ownsRoute(String view) { return VIEW.equals(view) || view != null && PRESENTATION.aliases().contains(view); }
    @Override public OptionalInt initialSpreadPanel(String view) { return PRESENTATION.initialPanel(view); }
    /** @return the single combined view that displays all four guides */
    public static String canonicalView() { return VIEW; }
    @Override public String family() { return "native-wide-visit"; }
    @Override public String legacyTable(String view) { return ownsRoute(view) ? PARTITION.projection() : null; }
    @Override public String legacyRoute(FrmRecord record) { return record instanceof FrmRourke2009Record ? VIEW : null; }
    @Override public boolean supports(String view, String formClass, String table) {
        return VIEW.equals(view) && "Rourke2009".equals(formClass) && PARTITION.projection().equals(table);
    }
    @Override public Set<String> childTables() { return Set.copyOf(PARTITION.tables()); }
    @Override public Set<String> legacyReports() { return Set.of("graph"); }
    @Override public void authorizeLegacyReport(LoggedInInfo actor, Definition d, int chart, int source) {
        var snapshot = transact(actor, d, chart, source, false, State::snapshot);
        if (source <= 0 || "Unknown".equals(snapshot.sex())) throw new SecurityException("Unavailable growth reference");
    }

    @Override public Set<String> capabilities() {
        return Set.of("age-display", "character-count", "choice-group", "conditional-requirement", "date-normalization",
                "date-picker", "date-shortcut", "demographic-prefill", "edition-layout", "explicit-defaults", "growth-graph",
                "historical-provenance", "multi-page", "signature-text", "reference-document", "side-by-side-pages",
                "template-print", "unit-conversion", "visit-grid");
    }

    @Override public void verify(Definition definition) throws IOException {
        var bindings = definition.bindings();
        var layout = definition.asset("assets/geometry.json");
        var workflow = definition.asset("assets/workflow.json");
        if (!"7a66fcd1d8f9ad9ea6b2216c973c41d6ed059b2ad9648bbf82608f5e70a7c03b".equals(definition.digest())
                || !"rourke-2009".equals(bindings.id()) || !"2009".equals(bindings.edition())
                || !List.of(VIEW).equals(definition.views()) || layout == null || workflow == null
                || !"spread".equals(layout.at("/navigation/mode").asText()) || layout.path("pages").size() != 4
                || !"assets/banner.png".equals(workflow.path("banner").asText())
                || !"assets/notes.pdf".equals(workflow.path("referenceNotes").asText()))
            throw new IOException("Incompatible guide profile");
        var expected = new java.util.HashSet<>(CONTRACT.columns().keySet());
        expected.removeAll(HIDDEN);
        var dimensions = new java.util.HashSet<>(Set.of("c_length", "c_headCirc"));
        var weights = new java.util.HashSet<>(Set.of("c_birthWeight", "c_dischargeWeight"));
        for (var field : bindings.fields()) {
            String key = field.key();
            if (!expected.remove(key)) throw new IOException("Unexpected guide binding");
            String type = CONTRACT.columns().get(key).type();
            if (field.kind().flag() != "tinyint(1)".equals(type)
                    || field.readOnly() != ("date".equals(type) || "c_pName".equals(key))
                    || key.startsWith("p") && field.page() != key.charAt(1) - '0')
                throw new IOException("Incorrect guide binding");
            if (key.matches("p[1-4]_(?:ht|hc)[0-9]+[wm]")) dimensions.add(key);
            if (key.matches("p[1-4]_wt[0-9]+[wm]")) weights.add(key);
        }
        if (!expected.isEmpty()) throw new IOException("Incomplete guide inventory");
        for (var key : List.of("toCentimetres", "toKilograms")) {
            var targets = key.equals("toCentimetres") ? dimensions : weights;
            if (!workflow.path(key).isArray()) throw new IOException("Missing conversion");
            for (var target : workflow.get(key)) {
                if (!targets.remove(target.textValue())) throw new IOException("Incompatible conversion");
            }
            if (!targets.isEmpty()) throw new IOException("Incomplete conversions");
        }
        PRESENTATION.verify(bindings, layout.path("pages").size());
        NativeWideVisitPdf.verify(definition);
    }

    private record State(NativePartitionedStore store, NativeWideVisitSnapshot snapshot, int high) {}

    @FunctionalInterface
    private interface Operation<T> { T execute(State state) throws java.sql.SQLException; }

    private <T> T transact(LoggedInInfo actor, Definition d, int patient, int source, boolean writing, Operation<T> task) {
        if (actor == null || patient <= 0 || source < 0 || !supports(d.view(), d.formClass(), d.table())
                || !family().equals(d.family())) throw new IllegalArgumentException("Invalid clinical record identity");
        return NativeRowTransaction.authorized(actor, patient, writing, (connection, _) -> {
            // A single legacy XML row cannot represent the archive, source link and four guides.
            if (writing && NativeFormArchive.enabled()) throw new StorageUnavailable();
            var store = new NativePartitionedStore(connection, CONTRACT, d.digest());
            int high = store.verify();
            int latest = store.latest(patient, writing, high);
            var chart = SpringUtils.getBean(DemographicManager.class).getDemographic(actor, patient);
            if (chart == null || !Integer.valueOf(patient).equals(chart.getDemographicNo()))
                throw new SecurityException("Chart not available");
            var current = NativeWideVisitSnapshot.newChart(chart, LocalDate.now());
            var selected = source == 0 ? new NativePartitionedStore.Source(current, false) : store.read(patient, source, high);
            var snapshot = new NativeWideVisitSnapshot(patient, source, latest, selected, current,
                    "F".equalsIgnoreCase(chart.getSex()) ? "Female" : "M".equalsIgnoreCase(chart.getSex()) ? "Male" : "Unknown");
            return task.execute(new State(store, snapshot, high));
        });
    }

    @Override public Opening open(LoggedInInfo actor, Definition d, int patient, int source, String view) {
        if (!VIEW.equals(view)) throw new IllegalArgumentException("Invalid guide route");
        var context = new HashMap<String, Object>();
        var snapshot = transact(actor, d, patient, source, false, state -> {
            // Same patient-scoped version query as the encounter's Growth 0–36m shortcut.
            var history = SpringUtils.getBean(FormGrowth0To36Dao.class).findHistory(patient);
            PRESENTATION.addShortcut(context, actor.getLocale(), patient, history);
            return state.snapshot();
        });
        context.put("physicalWrap", PRESENTATION.physicalWrap());
        var workflow = d.asset("assets/workflow.json");
        var history = snapshot.selected().supplement();
        if (history.ancestor() > 0) context.put("historicalAnswers", history.entries(d.asset(NativeWideVisitPdf.LEGEND)));
        context.put("sex", snapshot.sex());
        context.put("today", LocalDate.now().toString());
        context.put("initialAgeUnit", "day");
        context.put("reportAction", "preview");
        context.put("toCentimetres", workflow.get("toCentimetres"));
        context.put("toKilograms", workflow.get("toKilograms"));
        context.put("aboutUrl", "https://www.rourkebabyrecord.ca/");
        context.put("graphs", List.of(Map.of("label", "Graph Length and Weight", "urlKey", "lengthUrl"),
                Map.of("label", "Graph Head Circumference", "urlKey", "headUrl")));
        context.put("graphRequiresRecord", true);
        context.put("showGraphs", source > 0);
        if (source > 0 && !"Unknown".equals(snapshot.sex())) {
            String prefix = "GrowthChartRourke2009" + ("Female".equals(snapshot.sex()) ? "Girl" : "Boy");
            String graph = "/form/formname?form_class=" + d.formClass() + "&demographic_no=" + patient
                    + "&formId=" + source + "&submit=graph&__cfgfile=" + prefix + "s";
            String data = "&__cfgGraphicFile=" + prefix + "Graphic";
            String second = "&__cfgGraphicFile1=" + prefix + "Graphic";
            context.put("lengthUrl", graph + "&__cfgfile=" + prefix + "s3" + data + data + "2"
                    + second + "5" + second + "6&__numPages=2&__graphType=LENGTH&__template=" + prefix + "s");
            context.put("headUrl", graph + "2" + data + "3" + data + "4&__graphType=HEAD_CIRC&__template=" + prefix + "spg2");
        }
        return snapshot.opening(d.bindings(), context, NativeFormArchive.enabled());
    }

    @Override public Map<String, Object> chartRefresh(LoggedInInfo actor, Definition d, int patient, int source,
                                                       Opening opening) {
        if (source <= 0 || opening.readOnly()) return Map.of();
        return transact(actor, d, patient, source, false, state ->
                state.snapshot().proposal(state.store().chartIdentity(patient, false)));
    }

    @Override public int save(LoggedInInfo actor, Definition d, int patient, int source, String fingerprint,
                              Map<String, String> posted) {
        return transact(actor, d, patient, source, true, state -> {
            var provider = actor.getLoggedInProviderNo();
            var update = posted.containsKey(ChartRefresh.VERSION)
                    ? state.snapshot().applyConfirmed(d.bindings(), fingerprint, provider, posted,
                            state.store().chartIdentity(patient, true))
                    : state.snapshot().apply(d.bindings(), fingerprint, provider, posted);
            return state.store().append(patient, Math.max(state.high(), state.snapshot().latest()), update);
        });
    }

    @Override public boolean supportsPrint(String view, String command) {
        return VIEW.equals(view) && ("previewall".equals(command) || "preview".equals(command));
    }

    @Override public byte[] preview(LoggedInInfo actor, Definition d, int patient, int source, String fingerprint,
                                    Map<String, String> posted) throws IOException {
        if (!supportsPrint(d.view(), posted.get("submit"))) throw new IllegalArgumentException("Invalid guide preview");
        var snapshot = transact(actor, d, patient, source, false, State::snapshot);
        var pending = snapshot.apply(d.bindings(), fingerprint, actor.getLoggedInProviderNo(), posted);
        return NativeWideVisitPdf.render(d, pending, snapshot.sex(), false, snapshot.selected().supplement());
    }

    @Override public byte[] savedReport(LoggedInInfo actor, Definition d, int patient, int source) throws IOException {
        if (source <= 0) throw new IllegalArgumentException("Missing guide revision");
        var snapshot = transact(actor, d, patient, source, false, State::snapshot);
        return NativeWideVisitPdf.render(d, snapshot.selected().raw(), snapshot.sex(),
                snapshot.selected().oscar(), snapshot.selected().supplement());
    }

    @Override public byte[] savedReport(LoggedInInfo actor, Definition d, int patient, int source, boolean all)
            throws IOException {
        return savedReport(actor, d, patient, source);
    }
}
