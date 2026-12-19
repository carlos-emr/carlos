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
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Explicit native page groups sharing a patient-owned, append-only visit row. */
public final class NativeVisitRowAdapter implements NativeFormAdapter {
    private final NativeVisitTable table;

    private NativeVisitRowAdapter(NativeVisitTable table) { this.table = table; }

    public static NativeVisitRowAdapter original() { return new NativeVisitRowAdapter(NativeVisitTable.ORIGINAL); }
    public static NativeVisitRowAdapter fourGuide() { return new NativeVisitRowAdapter(NativeVisitTable.FOUR_GUIDE); }

    @Override public String family() { return "native-visit-row"; }
    @Override public int screenCount() { return table.pageCount; }
    @Override public Set<String> capabilities() {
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

    @Override public String initialView(LoggedInInfo actor, Definition d, int patient, int source) {
        if (!table.entry.equals(d.view())) return d.view();
        if (source == 0) return table.pages.getFirst();
        return transact(actor, d, patient, source, false,
                (_, snapshot) -> table.page(snapshot.raw().get("c_lastVisited")));
    }

    @Override public void verify(Definition d) throws IOException {
        boolean numeric = table.alternate.contains(d.view());
        table.validate(d.bindings(), numeric);
        var expected = numeric ? table.alternate : table.pages;
        var workflow = d.asset("assets/workflow.json");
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
        NativeRowContract.visitStorage(d.bindings().id(), table.schema, d.asset("assets/storage.json"));
    }

    @Override public Opening open(LoggedInInfo actor, Definition d, int patient, int source, String view) throws IOException {
        if (!d.view().equals(view) || !d.views().contains(view)) throw new IOException("Not a mounted visit page");
        return transact(actor, d, patient, source, false, (_, snapshot) -> snapshot.opening(d.bindings()));
    }

    @Override public int save(LoggedInInfo actor, Definition d, int patient, int source,
                              String fingerprint, Map<String, String> posted) {
        return transact(actor, d, patient, source, true, (store, snapshot) -> {
            if (!snapshot.fingerprint().equals(fingerprint)) {
                throw new ConcurrentModificationException("The visit or chart has changed");
            }
            var candidate = snapshot.apply(d.bindings(), posted, actor.getLoggedInProviderNo());
            return store.append(patient, snapshot.latest(), candidate);
        });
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
            String sex = "F".equalsIgnoreCase(chart.getSex()) ? "Female"
                    : "M".equalsIgnoreCase(chart.getSex()) ? "Male" : "Unknown";
            var snapshot = new NativeVisitSnapshot(table, d.view(), patient, source, latest, raw, sex);
            return operation.run(store, snapshot);
        });
    }
}
