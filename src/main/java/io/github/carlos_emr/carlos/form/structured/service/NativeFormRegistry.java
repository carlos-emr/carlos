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

import io.github.carlos_emr.carlos.form.structured.specialized.ObservationForms;
import io.github.carlos_emr.carlos.form.structured.specialized.RhForm;
import io.github.carlos_emr.carlos.form.structured.specialized.WcbFormAdapter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.assembler.NativeFormLabels;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarAdapter;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Release;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeAdapter;
import io.github.carlos_emr.carlos.form.structured.row.NativeRowAdapter;
import io.github.carlos_emr.carlos.form.structured.row.NativeVisitRowAdapter;

import io.github.carlos_emr.carlos.form.structured.specialized.MedicationReview;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Host catalogue and exact edition selection. Only compiled adapters can touch clinical storage. */
public final class NativeFormRegistry {
    private static final String WORKFLOW_ASSET = "assets/workflow.json";
    private static final String PRESENTATION_ASSET = "assets/presentation.json";
    private static final String COMPLETION_ACTIONS = "completionActions";
    private static final String SOURCE_SPECIFIC_HISTORY = "sourceSpecificHistory";
    private static final String ROOT_PROPERTY = "carlos.forms.root";
    private static final String ROOT_SETTING = "structured_forms_root";
    private static final String CATALOG_PROPERTY = "carlos.forms.catalog";
    private static final String CATALOG_SETTING = "structured_forms_catalog";

    private static final NativeFormRegistry INSTANCE = new NativeFormRegistry();
    private static final List<NativeFormAdapter> ADAPTERS =
            List.of(new RehabAdapter(), new RourkeAdapter(), RourkeAdapter.for2020(), new BcarAdapter(), new NativeRowAdapter(),
                    NativeRowAdapter.paged(), NativeRowAdapter.variants(), NativeVisitRowAdapter.original(), NativeVisitRowAdapter.fourGuide(),
                    MedicationReview.adapter(), ObservationForms.vascularTracker(), RhForm.adapter(), WcbFormAdapter.adapter());
    private final InstalledFormService packages = new InstalledFormService();
    private enum Lookup { CURRENT, EXACT_RECORD, CAPTURED }
    private final Set<String> installed = ConcurrentHashMap.newKeySet();
    private final LinkedHashMap<String, Definition> pinned = new LinkedHashMap<>(64, .75f, true);

    public record Definition(String family, String view, String formClass, String table, FormBindings bindings,
                             String digest, String title, String json, Map<String, String> assets, String unmarked, List<String> views) {
        public Definition { assets = Map.copyOf(assets); views = List.copyOf(views); }

        public JsonNode asset(String name) {
            if (!name.endsWith(".json")) throw new IllegalArgumentException("Expected JSON");
            String value = assets.get(name);
            return value == null ? null : FormBindingParser.parse(value.getBytes(StandardCharsets.UTF_8));
        }

        /**
         * Resolve controls, title and display assets together using the same component paths as the
         * verified Questionnaire. Presentation belongs to the selected edition. A shared geometry
         * is usable only because the loader checked it against that edition's bindings as well.
         *
         * @param path verified form asset selected by the workflow or the route adapter
         * @param targets ordered chart routes approved for this layout
         * @return an immutable view of the selected layout, retaining the original table and digest
         * @throws IOException if the selected layout or its required geometry is missing
         */
        public Definition alternateLayout(String path, List<String> targets) throws IOException {
            String suffix = NativeQuestionnaire.layoutSuffix(assets, path);
            var data = asset(path);
            if (data == null) throw new IOException("Missing alternate layout");
            var selected = new HashMap<>(assets);
            String presentation = assets.get(NativeQuestionnaire.componentPath(assets, "presentation", suffix));
            if (presentation == null) selected.remove(PRESENTATION_ASSET);
            else selected.put(PRESENTATION_ASSET, presentation);
            String geometry = assets.get(NativeQuestionnaire.componentPath(assets, "geometry", suffix));
            if (geometry != null) selected.put(NativeGeometry.ASSET, geometry);
            return new Definition(family, view, formClass, table, new FormBindingParser().project(data),
                    digest, data.required("title").textValue(), data.toString(), selected,
                    NativeQuestionnaire.NUMERIC_PAGES.equals(path) ? unmarked : null, targets);
        }

        public Set<String> completionActions() {
            var workflow = asset(WORKFLOW_ASSET);
            if (workflow == null || !workflow.has(COMPLETION_ACTIONS)) return Set.of("save", "saveExit");
            var actions = workflow.get(COMPLETION_ACTIONS);
            if (!actions.isArray()) throw new IllegalArgumentException("Invalid completion policy");
            var result = new LinkedHashSet<String>();
            for (var action : actions) {
                if (!action.isTextual() || !Set.of("save", "saveExit").contains(action.textValue())
                        || !result.add(action.textValue())) throw new IllegalArgumentException("Invalid completion action");
            }
            return Set.copyOf(result);
        }

        public boolean requiresCompletion(String action, LegacyFormValues values) {
            var rules = asset("assets/rules.json");
            return rules == null ? completionActions().contains(action)
                    : NativeFormRules.compile(rules, bindings).applies(action, values);
        }

        public NativeFormAdapter adapter() {
            return ADAPTERS.stream().filter(a -> a.family().equals(family) && a.supports(view, formClass, table))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("Unsupported storage adapter"));
        }

        /** Page targets come exclusively from the ordered host-approved routes. */
        public String pageLink(String number) {
            if (views.size() < 2 || !number.matches("[1-9]\\d{0,2}")) {
                throw new IllegalArgumentException("Invalid page");
            }
            int target = Integer.parseInt(number);
            if (target > views.size()) throw new IllegalArgumentException("Missing page");
            return views.get(target - 1) + ".jsp";
        }

        public Release release() { return new Release(bindings.id(), bindings.edition(), digest); }
        public String key() { return view + "/" + digest + "/" + bindings.id() + "/" + bindings.edition()
                + "/" + family + "/" + table + "/" + String.join(",", views); }
        @Override public String toString() { return "Definition[" + key() + "]"; }
    }

    private static String config(String property, String key) {
        var value = System.getProperty(property);
        if (value == null && CarlosProperties.getInstance() != null) {
            value = CarlosProperties.getInstance().getProperty(key);
        }
        return value;
    }

    /**
     * Installer entry point. Validate all staged routes and every declared historical layout
     * against the actual host adapters, without a servlet, database or logged-in user.
     */
    public static int preflight(Path stage, Path catalog) throws IOException {
        var routes = NativeFormCatalog.read(stage, catalog.toString());
        var registry = new NativeFormRegistry();
        var ids = new java.util.HashSet<String>();
        int count = 0;
        for (var entry : routes.entrySet()) {
            var installed = registry.lookup(entry.getKey(), stage.toString(), catalog.toString(), null);
            if (installed.isEmpty()) continue;
            Definition current = installed.get();
            ids.add(entry.getValue().id());
            registry.verifyVariants(current);
            count++;
        }
        var actual = registry.packages.discover(stage).keySet();
        if (!ids.equals(actual)) throw new IOException("Unexpected or missing native packages");
        return count;
    }

    public static String previousView(FrmRecord record) {
        for (var adapter : ADAPTERS) {
            var view = adapter.legacyRoute(record);
            if (view != null) return view;
        }
        return null;
    }

    /** Check the native route's additional access restrictions independently of package availability. */
    public static void authorizeLegacy(io.github.carlos_emr.carlos.utility.LoggedInInfo actor, String view) {
        if (view == null) return;
        for (var adapter : ADAPTERS) {
            if (adapter.legacyView(view)) adapter.authorizeLegacy(actor, view);
        }
    }

    /** Direct subpages and routed entry pages share one pre-installation handler per legacy record class. */
    public static String legacyEditorRoute(String view) {
        for (var adapter : ADAPTERS) {
            if (adapter.legacyView(view)) return adapter.legacyEditorRoute(view);
        }
        return view;
    }

    public static boolean supportsLegacy(String view) {
        return ADAPTERS.stream().anyMatch(adapter -> adapter.legacyView(view));
    }

    /**
     * Resolve a route outside a specific chart. An unknown or uninstalled optional view without
     * ledger references returns empty. Missing required releases and invalid installations throw.
     */
    public static Optional<Definition> resolve(String view) throws IOException {
        return resolve(view, 0, 0);
    }

    /**
     * Resolve a route after chart authorization. For an uninstalled optional route, allow fallback
     * only when the specified record has no provenance. A nonpositive record may select the latest
     * revision, so check the entire chart. Unknown chart selectors retain the table-wide safeguard.
     *
     * @return the verified current release or an empty result for a safe legacy route
     * @throws IOException when a required or referenced release, or an unscoped previous installation, is unavailable
     */
    public static Optional<Definition> resolve(String view, int patient, int record) throws IOException {
        // An unavailable deployment must not take unrelated native handlers offline.
        if (view == null || !supportsLegacy(view)) return Optional.empty();
        return INSTANCE.chartLookup(view, patient, record, config(ROOT_PROPERTY, ROOT_SETTING),
                config(CATALOG_PROPERTY, CATALOG_SETTING));
    }

    Optional<Definition> chartLookup(String view, int patient, int recordId, String root, String catalog)
            throws IOException {
        var mode = patient > 0 && recordId > 0 ? Lookup.EXACT_RECORD : Lookup.CURRENT;
        var selected = lookup(view, root, catalog, null, mode);
        if (selected.isEmpty()) {
            // A removed catalogue must not make an existing implementation appear uninstalled on restart.
            var ledger = SpringUtils.getBean(NativeFormLedger.class);
            for (var adapter : ADAPTERS) {
                String table = adapter.legacyTable(view);
                if (table != null && (patient > 0 ? ledger.hasReferences(table, patient, Math.max(0, recordId))
                        : ledger.hasReferences(table))) {
                    throw new IOException("Referenced native form unavailable");
                }
            }
        }
        return selected;
    }

    /**
     * Select the recorded edition. A pin with a different digest requires the exact approved
     * archived release. Missing archives or unknown editions fail without substituting the current one.
     * An unmarked row uses the adapter's explicitly configured import policy.
     */
    public static Definition historical(Definition current, Optional<Release> origin) throws IOException {
        if (origin.isPresent() && !current.digest().equals(origin.get().digest())) {
            return INSTANCE.lookup(current.view(), config(ROOT_PROPERTY, ROOT_SETTING),
                    config(CATALOG_PROPERTY, CATALOG_SETTING), origin.get())
                    .orElseThrow(() -> new IOException("Historical native release missing"));
        }
        return INSTANCE.select(current, origin.orElse(null));
    }

    /** Resolve an entry page to the pinned release, even if the installation changed while opening. */
    public static Definition initialView(io.github.carlos_emr.carlos.utility.LoggedInInfo actor,
                                         Definition current, int patient, int source) throws IOException {
        String view = current.adapter().initialView(actor, current, patient, source);
        if (current.view().equals(view)) return current;
        if (!current.adapter().supports(view, current.formClass(), current.table())) {
            throw new IOException("Unapproved landing page");
        }
        var selected = resolve(view, patient, source).orElseThrow(() -> new IOException("Missing landing page"));
        if (!current.family().equals(selected.family()) || !current.table().equals(selected.table())) {
            throw new IOException("Inconsistent landing page");
        }
        return historical(selected, Optional.of(current.release()));
    }

    /**
     * Resolve a previously captured report directly from its approved release. The caller has
     * verified the patient, table and revision from a consistent export snapshot. Do not query
     * the live chart or require a working active installation to print a preserved edition.
     *
     * @param view approved chart entry point
     * @param release exact, non-null edition and manifest recorded with the row
     * @return the matching definition from the archive or an identical installed release
     * @throws IOException if the release cannot be verified
     */
    public static Definition captured(String view, Release release) throws IOException {
        if (release == null || view == null || !supportsLegacy(view)) throw new IOException("Invalid native report pin");
        return INSTANCE.lookup(view, config(ROOT_PROPERTY, ROOT_SETTING),
                config(CATALOG_PROPERTY, CATALOG_SETTING), release, Lookup.CAPTURED)
                .orElseThrow(() -> new IOException("Historical native release missing"));
    }

    /** Recover the definition used to open this editor. An expired or evicted key requires reopening. */
    public static Definition pinned(String key) {
        synchronized (INSTANCE.pinned) {
            var d = INSTANCE.pinned.get(key);
            if (d == null) throw new RehabSubmission.Stale();
            return d;
        }
    }

    Optional<Definition> lookup(String view, String root) throws IOException {
        return lookup(view, root, null, null);
    }

    Optional<Definition> lookup(String view, String root, String catalog, Release historical) throws IOException {
        return lookup(view, root, catalog, historical, Lookup.CURRENT);
    }

    private Optional<Definition> lookup(String view, String root, String catalog, Release historical,
                                        Lookup mode) throws IOException {
        try {
            Path base = root == null ? null : Path.of(root);
            var route = NativeFormCatalog.read(base, catalog).get(view);
            if (route != null && historical != null) {
                base = archive(base, route, historical, mode);
            }
            String requestedDigest = historical == null ? null : historical.digest();
            var verified = route == null || base == null ? null : packages.load(base, route, requestedDigest);
            if (verified == null) {
                checkMissing(view, route, historical, mode, base);
                return Optional.empty();
            }
            if (!route.manifests().contains(verified.manifestDigest())) {
                throw new IOException("Unreviewed native form release");
            }
            // An approved historical digest never authorizes a downgrade of a pinned active release.
            String expected = requestedDigest == null ? route.active() : requestedDigest;
            if (expected != null && !expected.equals(verified.manifestDigest())) {
                throw new IOException("Native form release does not match the expected digest");
            }
            var form = verified.form();
            var current = new Definition(route.family(), view, route.formClass(), route.table(), form.bindings(),
                    verified.manifestDigest(), verified.definition().required("title").textValue(),
                    verified.definition().toString(), verified.assets(), route.unmarked(), route.views());
            current = current.adapter().bindViews(current);
            verify(current, false);
            NativeFormRequirements.verify(current, historical == null && route.active() != null);
            installed.add(view);
            return Optional.of(historical == null ? current : select(current, historical));
        } catch (IllegalArgumentException ex) {
            throw new IOException("Invalid native form configuration", ex);
        }
    }

    private void verifyVariants(Definition current) throws IOException {
        var workflow = current.asset(WORKFLOW_ASSET);
        if (workflow != null && workflow.has(SOURCE_SPECIFIC_HISTORY)) {
            var variants = workflow.get(SOURCE_SPECIFIC_HISTORY);
            if (!variants.isObject() || variants.isEmpty()) throw new IOException("Invalid historical inventory");
            var editions = new java.util.HashSet<Release>();
            editions.add(current.release());
            for (var variant : variants.properties()) {
                var data = current.asset(variant.getValue().asText());
                if (data == null) throw new IOException("Missing historical layout");
                var release = new Release(data.path("id").asText(), data.path("edition").asText(), current.digest());
                if (!editions.add(release)) throw new IOException("Ambiguous historical release");
                select(current, release);
            }
            if (current.unmarked() != null) select(current, null);
        }
    }

    private static Path archive(Path base, NativeFormCatalog.Route route, Release historical, Lookup mode) throws IOException {
        if (!route.manifests().contains(historical.digest()) || base == null) {
            throw new IOException("Unreviewed historical release");
        }
        var archive = base.resolveSibling(base.getFileName() + ".archive").resolve(historical.digest());
        // An absent archive may use the same bytes from the installed directory. A
        // present but incomplete or damaged archive must still fail verification.
        if (mode != Lookup.CAPTURED || !historical.digest().equals(route.active())
                || !java.nio.file.Files.notExists(archive, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            base = archive;
        }
        return base;
    }

    private void checkMissing(String view, NativeFormCatalog.Route route, Release historical, Lookup mode, Path base)
            throws IOException {
        if (historical != null || route != null && route.required()) {
            throw new IOException("Required native release missing");
        }
        if (installed.contains(view)) {
            // A missing optional directory may affect an unrelated, never-mounted row.
            // Only chartLookup can request this mode, and it still checks the ledger.
            if (mode != Lookup.EXACT_RECORD || route == null || base == null) {
                throw new IOException("Previously installed native release missing");
            }
            MiscUtils.getLogger().warn("Missing optional native package {}, checking record provenance", route.id());
        }
    }

    private static Definition historicalDefinition(Definition current, JsonNode variant) throws IOException {
        String name = variant.textValue();
        if (name == null || !name.matches("assets/history-[A-Za-z0-9_-]+[.]json")) {
            throw new IOException("Invalid historical release");
        }
        return current.alternateLayout(name, current.views());
    }

    private Definition select(Definition current, Release origin) throws IOException {
        if (current.release().equals(origin)) return current;
        var workflow = current.asset(WORKFLOW_ASSET);
        var variants = workflow == null ? null : workflow.get(SOURCE_SPECIFIC_HISTORY);
        if (origin == null && (variants == null || "current".equals(current.unmarked()))) return current;
        if (variants == null || !variants.isObject()) throw missingSource();
        for (var entry : variants.properties()) {
            if (origin == null && !entry.getKey().equals(current.unmarked())) continue;
            var candidate = historicalDefinition(current, entry.getValue());
            if (origin == null || candidate.release().equals(origin)) {
                verify(candidate, true);
                return candidate;
            }
        }
        throw missingSource();
    }

    private static IOException missingSource() {
        return new IOException("Missing verified source or edition");
    }

    private void verify(Definition d, boolean historicalLayout) throws IOException {
        var adapter = d.adapter();
        if (d.views().size() != adapter.screenCount(d.view())) throw new IOException("Invalid number of routes");
        for (var view : d.views()) {
            if (!adapter.supports(view, d.formClass(), d.table())) throw new IOException("Unapproved page");
        }
        if (historicalLayout) adapter.verifyHistorical(d);
        else adapter.verify(d);
        d.completionActions();
        var rules = d.asset("assets/rules.json");
        if (rules != null) {
            var workflow = d.asset(WORKFLOW_ASSET);
            if (!d.adapter().supportsCompletionRules() || (workflow != null && workflow.has(COMPLETION_ACTIONS))) {
                throw new IOException("Unsupported or conflicting completion policy");
            }
            NativeFormRules.compile(rules, d.bindings());
        }
        if (!d.assets().keySet().containsAll(d.bindings().imageKeys())) throw new IOException("Missing image");
        NativeFormLabels.validate((ObjectNode) FormBindingParser.parse(d.json().getBytes(StandardCharsets.UTF_8)),
                d.asset(PRESENTATION_ASSET));
        synchronized (pinned) {
            pinned.put(d.key(), d);
            while (pinned.size() > 128) pinned.pollFirstEntry();
        }
    }

}
