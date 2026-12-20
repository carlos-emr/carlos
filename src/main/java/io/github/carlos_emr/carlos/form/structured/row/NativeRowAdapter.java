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
import io.github.carlos_emr.carlos.form.LastVisitedPageResolver;
import io.github.carlos_emr.carlos.form.structured.row.NativeRowForm.Navigation;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.NativeOpeningDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ConcurrentModificationException;
import java.util.Map;
import java.util.Set;

/** Single-table native forms with one patient owner and one immutable revision per save. */
public final class NativeRowAdapter implements NativeFormAdapter {
    private static final String BROWSER_PRINT = "browser-print";
    private static final String CHOICE_GROUP = "choice-group";
    private static final String DATE_NORMALIZATION = "date-normalization";
    private static final String DEMOGRAPHIC_PREFILL = "demographic-prefill";

    private final Navigation navigation;

    public NativeRowAdapter() { this(Navigation.SINGLE); }
    NativeRowAdapter(Navigation navigation) { this.navigation = navigation; }
    public static NativeRowAdapter paged() { return new NativeRowAdapter(Navigation.PAGER); }
    public static NativeRowAdapter variants() { return new NativeRowAdapter(Navigation.VARIANT); }

    @Override public String family() { return navigation.family; }
    @Override public int screenCount() { return navigation.screens; }
    @Override public int screenCount(String view) {
        var form = find(view);
        if (form == null) throw new IllegalArgumentException("Unapproved native form");
        return form.pages().size();
    }
    @Override public boolean hasPageLinks() { return navigation == Navigation.PAGER; }
    @Override public boolean canFinishLegacyWindow() { return true; }
    @Override public Set<String> capabilities() {
        if (navigation == Navigation.VARIANT) {
            return Set.of("age-display", BROWSER_PRINT, CHOICE_GROUP, "conditional-layout", "consultation-launch",
                    DATE_NORMALIZATION, DEMOGRAPHIC_PREFILL, "historical-provenance");
        }
        if (navigation == Navigation.PAGER) {
            return Set.of("age-at-date", "bmi", "chart-graph", "clinical-threshold", "date-arithmetic", "exclusive-choice",
                    "gestational-age", "missing-value-policy", "range-validation", "unit-conversion", "visit-grid", "weighted-sum",
                    "contextual-help", "historical-defaults", "immunization-read", "prescription-read",
                    BROWSER_PRINT, "catalogue-slots", "print-selection", "provider-prefill", "resume-stage",
                    "roster-warning", CHOICE_GROUP, DATE_NORMALIZATION, "date-picker", DEMOGRAPHIC_PREFILL, "mirrored-fields",
                    "multi-page", "provider-signature", "repeating-rows", "shared-grid", "tab-navigation", "template-print",
                    "time-entry", "unsaved-navigation", "variant-storage");
        }
        return Set.of("clinical-threshold", "copy-fields", "derived-score", "range-validation",
                "age-at-date", "bmi", "growth-graph", "numeric-precision", "print-selection", "unit-conversion",
                "age-display", BROWSER_PRINT, CHOICE_GROUP, "clinic-prefill", "contextual-help", DATE_NORMALIZATION,
                "date-picker", "date-shortcut", "dependent-fields", "elapsed-time", "time-entry",
                DEMOGRAPHIC_PREFILL, "edition-layout", "exclusive-choice", "explicit-defaults", "helper-images", "focus-order",
                "conditional-layout", "historical-defaults", "lab-presets", "lab-results", "program-context",
                "variant-storage", "provider-prefill", "provider-signature", "referral-lookup", "repeat-groups", "repeating-rows",
                "save-and-print", "shared-grid", "signature-text", "static-fields", "template-print", "visit-grid");
    }

    @Override public Launch launch(String view) {
        return NativeOrderWorkflow.launch(NativeRowForm.find(view));
    }

    @Override public Opening initialize(Definition d, Opening base, String preset,
                                        boolean handoff, java.util.Properties draft) {
        return NativeOrderWorkflow.initialize(d, base, preset, handoff, draft);
    }

    @Override public String legacyRoute(FrmRecord formRecord) {
        for (var form : NativeRowForm.values()) {
            if (form.navigation() == navigation && form.legacy.isInstance(formRecord)) return form.view();
        }
        return null;
    }

    private NativeRowForm find(String view) {
        var form = NativeRowForm.find(view);
        return form != null && form.navigation() == navigation ? form : null;
    }

    @Override public String legacyEditorRoute(String view) {
        var form = find(view);
        return form == null ? view : form.view();
    }

    @Override public void authorizeLegacy(LoggedInInfo actor, String view) {
        if (find(view) == NativeRowForm.MENTAL_HEALTH) {
            if (actor == null) throw new SecurityException("Mental health form unavailable");
            NativeMentalHealth.authorize(actor, SpringUtils.getBean(SecurityInfoManager.class));
        }
    }

    @Override public String legacyTable(String view) {
        var form = find(view);
        return form == null ? null : form.table;
    }

    @Override public boolean supports(String view, String formClass, String table) {
        var form = find(view);
        return form != null && form.table.equals(table) && form.formClass.equals(formClass);
    }

    @Override public void verify(Definition definition) throws IOException {
        NativeRowContract.verify(find(definition.view()), definition);
    }

    @Override public Definition bindViews(Definition d) throws IOException {
        var form = find(d.view());
        if (form == null || !form.routes().equals(d.views())) throw new IOException("Incomplete native page set");
        if (navigation == Navigation.SINGLE) return d;
        return new Definition(d.family(), d.view(), d.formClass(), d.table(), d.bindings(), d.digest(),
                d.title(), d.json(), d.assets(), d.unmarked(), form.pages());
    }

    @Override public String initialView(LoggedInInfo actor, Definition d, int patient, int source) {
        if (navigation == Navigation.SINGLE || d.views().contains(d.view())) return d.view();
        if (navigation == Navigation.VARIANT) {
            return NativeRowTransaction.authorized(actor, patient, false, (_, _) ->
                    NativeAnnualWorkflow.landing(find(d.view()), NativeRowPrefill.chart(actor, patient).getSex()));
        }
        if (source == 0) return d.views().getFirst();
        return read(actor, d, patient, source, (_, snapshot) ->
                landing(snapshot.form(), snapshot.raw().get("c_lastVisited")));
    }

    static String landing(NativeRowForm form, String stored) {
        var markers = form.markers();
        String marker = LastVisitedPageResolver.resolve(stored, markers.toArray(String[]::new));
        return form.pages().get(markers.indexOf(marker));
    }

    @Override public Opening open(LoggedInInfo actor, Definition d, int patient, int source, String view)
            throws IOException {
        if (!d.view().equals(view) || !d.views().contains(view)) throw new IOException("Unexpected native screen");
        var opening = read(actor, d, patient, source, (_, snapshot) -> snapshot.opening());
        return NativeReferenceLinks.attach(find(view), opening);
    }

    @Override public int save(LoggedInInfo actor, Definition d, int patient, int source,
                              String fingerprint, Map<String, String> posted) {
        return withEditor(actor, d, patient, source, fingerprint, true, (store, snapshot) -> {
            if (snapshot.form() == NativeRowForm.LETTERHEAD && posted.containsKey(NativeRowReferral.KEY)) {
                NativeRowReferral.validateSelection(posted.get(NativeRowReferral.KEY), snapshot.referralAccess(),
                        NativeRowReferral::matches);
            }
            var candidate = snapshot.apply(d.bindings(), posted, actor.getLoggedInProviderNo());
            if (snapshot.form() == NativeRowForm.GROWTH_INFANT) {
                return NativeGrowthWorkflow.appendInfant(actor, snapshot, store, candidate);
            }
            return store.append(patient, snapshot.latest(), candidate);
        });
    }

    /** A print-and-save command leaves the editor open on the exact revision just printed. */
    @Override public Opening resumeAutosave(LoggedInInfo actor, Definition d, int patient, int savedId) {
        if (savedId <= 0 || !supportsPrint(d.view(), "printall")) {
            throw new IllegalArgumentException("Print continuation unavailable");
        }
        return read(actor, d, patient, savedId, (_, current) -> {
            if (current.source() != current.latest()) {
                throw new ConcurrentModificationException("Printed revision was superseded");
            }
            return current.opening();
        });
    }

    @Override public boolean supportsPrint(String view, String submit) {
        var form = find(view);
        return form != null && form.pages().contains(view) && submit != null && submit.equals(NativeRowPdf.action(form));
    }

    @Override public Set<String> reportSelections(String view) {
        var form = find(view);
        if (form != null && form.antenatal()) return NativeAntenatalPdf.selections(form, form.pages().indexOf(view) + 1);
        return form != null && form.growth() ? NativeGrowthWorkflow.selections(form) : Set.of();
    }

    @Override public byte[] preview(LoggedInInfo actor, Definition d, int patient, int source,
                                    String fingerprint, Map<String, String> posted) throws IOException {
        return previewSelected(actor, d, patient, source, fingerprint, posted, null);
    }

    @Override public byte[] previewSelected(LoggedInInfo actor, Definition d, int patient, int source,
                                             String fingerprint, Map<String, String> posted, String selection) throws IOException {
        if (!supportsPrint(d.view(), "preview")) throw new IllegalArgumentException("Preview unavailable");
        requireSelection(d, selection);
        var staged = withEditor(actor, d, patient, source, fingerprint, false, (_, snapshot) -> {
            var candidate = snapshot.apply(d.bindings(), posted, actor.getLoggedInProviderNo());
            return new NativeRowSnapshot(snapshot.form(), patient, source, snapshot.latest(), candidate,
                    snapshot.details(), false, false, Map.of(), snapshot.page());
        });
        if (staged.form().antenatal()) return NativeAntenatalPdf.render(staged, selection);
        return selection == null ? NativeRowPdf.render(staged) : NativeGrowthPdf.render(staged, selection);
    }

    @Override public byte[] savedReport(LoggedInInfo actor, Definition d, int patient, int savedId) throws IOException {
        return savedSelection(actor, d, patient, savedId, null);
    }

    private void requireSelection(Definition d, String selection) {
        var choices = reportSelections(d.view());
        if (selection == null ? !choices.isEmpty() : !choices.contains(selection)) {
            throw new IllegalArgumentException("Unsupported report selection");
        }
    }

    @Override public byte[] savedSelection(LoggedInInfo actor, Definition d, int patient, int savedId,
                                           String selection) throws IOException {
        requireSelection(d, selection);
        if (savedId <= 0 || !supportsPrint(d.view(), "printall") && !supportsPrint(d.view(), "preview")) {
            throw new IllegalArgumentException("Committed report unavailable");
        }
        var snapshot = read(actor, d, patient, savedId, (_, current) -> current);
        if (snapshot.form().antenatal()) return NativeAntenatalPdf.render(snapshot, selection);
        return selection == null ? NativeRowPdf.render(snapshot) : NativeGrowthPdf.render(snapshot, selection);
    }

    @FunctionalInterface
    private interface Operation<T> {
        T run(NativeRowStore store, NativeRowSnapshot snapshot) throws SQLException;
    }

    /** The native personal invoice is restricted to its author, including previews and history. */
    static void requireInvoiceAuthor(String provider, int source, String author) {
        if (provider == null || !provider.matches("\\d{1,6}")
                || source > 0 && !Integer.toString(Integer.parseInt(provider)).equals(author)) {
            throw new SecurityException("Invoice unavailable");
        }
    }

    private NativeRowForm requireIdentity(LoggedInInfo actor, Definition d, int patient, int source) {
        if (actor == null || patient <= 0 || source < 0 || !supports(d.view(), d.formClass(), d.table())
                || !family().equals(d.family())) throw new IllegalArgumentException("Invalid native identity");
        return NativeRowForm.find(d.view());
    }

    private <T> T read(LoggedInInfo actor, Definition d, int patient, int source, Operation<T> operation) {
        return transact(actor, d, patient, source, false, LocalDate.now(ZoneId.systemDefault()), operation);
    }

    /** Rebuild the defaults shown by this editor, but re-read all chart and revision data under authorization. */
    private <T> T withEditor(LoggedInInfo actor, Definition d, int patient, int source, String fingerprint,
                             boolean writing, Operation<T> operation) {
        var day = NativeOpeningDate.from(fingerprint).orElseGet(LocalDate::now);
        return transact(actor, d, patient, source, writing, day, (store, snapshot) -> {
            if (!NativeOpeningDate.matches(fingerprint, snapshot.fingerprint())) {
                throw new ConcurrentModificationException("Native history or chart changed");
            }
            return operation.run(store, snapshot);
        });
    }

    private <T> T transact(LoggedInInfo actor, Definition d, int patient, int source, boolean writing,
                           LocalDate day, Operation<T> operation) {
        var form = requireIdentity(actor, d, patient, source);
        return NativeRowTransaction.authorized(actor, patient, writing, (connection, security) -> {
            if (form == NativeRowForm.MENTAL_HEALTH) NativeMentalHealth.authorize(actor, security);
            var store = new NativeRowStore(connection, form);
            store.verify();
            int latest = store.latest(patient, writing);
            boolean referralAccess = form == NativeRowForm.LETTERHEAD
                    && security.hasPrivilege(actor, "_billing", "r", null);
            var initial = source == 0 ? prefill(form, actor, patient, referralAccess, day) : null;
            var raw = initial == null ? store.read(patient, source, writing) : initial.values();
            if (form == NativeRowForm.INVOICE) {
                requireInvoiceAuthor(actor.getLoggedInProviderNo(), source, raw.get("provider_no"));
            }
            var sync = offerDemographics(form, actor, patient, source, raw);
            var labs = form == NativeRowForm.BC_INR
                    ? NativeInrLabs.load(connection, security, actor, patient, source, latest, raw) : NativeInrLabs.NONE;
            int page = form.pages().indexOf(d.view()) + 1;
            var details = details(form, actor, security, patient, raw, initial != null, new Revision(page, source, latest, day));
            var snapshot = new NativeRowSnapshot(form, patient, source, latest, raw, details, referralAccess,
                    initial != null && initial.referralUnavailable(), sync, page, labs,
                    form == NativeRowForm.LAB_2010 ? NativeLetterheads.load() : java.util.List.of());
            return operation.run(store, snapshot);
        });
    }

    private static NativeRowPrefill.Initial prefill(NativeRowForm form, LoggedInInfo actor, int patient,
                                                    boolean referralAccess, LocalDate day) throws SQLException {
        return form.order() ? NativeOrderWorkflow.fresh(form, actor, patient, day)
                : NativeRowPrefill.load(form, actor, patient, referralAccess, day);
    }

    private static Map<String, String> offerDemographics(NativeRowForm form, LoggedInInfo actor, int patient,
                                                        int source, Map<String, String> raw) {
        if (form.antenatal() && source > 0) {
            return NativeAntenatalWorkflow.offer(form, NativeRowPrefill.chart(actor, patient), raw);
        }
        if ((form.birth() || form.newborn()) && source > 0) {
            return NativeBirthWorkflow.offer(NativeRowPrefill.chart(actor, patient), raw);
        }
        return Map.of();
    }

    private record Revision(int page, int source, int latest, LocalDate day) {}

    private static Map<String, String> details(NativeRowForm form, LoggedInInfo actor, SecurityInfoManager security,
                                                int patient, Map<String, String> raw, boolean fresh, Revision revision) {
        return switch (form) {
            case GROWTH, GROWTH_INFANT -> NativeGrowthWorkflow.details(NativeRowPrefill.chart(actor, patient));
            case HEALTH_PASSPORT -> fresh ? NativePassportWorkflow.populate(raw, actor, security, patient)
                    : Map.of();
            case MENTAL_HEALTH -> NativeMentalHealth.details(revision.page(),
                    revision.page() == 1 ? NativeRowPrefill.chart(actor, patient).getRosterStatus() : null,
                    raw, revision.source(), revision.latest(), revision.day());
            case ANNUAL, ANNUAL_V2 -> NativeAnnualWorkflow.details(form, actor, security, patient,
                    NativeRowPrefill.chart(actor, patient).getSex());
            case LAB, LAB_2007, LAB_2010 -> NativeOrderWorkflow.details(form, raw);
            default -> NativeRowPrefill.details(form, raw);
        };
    }
}
