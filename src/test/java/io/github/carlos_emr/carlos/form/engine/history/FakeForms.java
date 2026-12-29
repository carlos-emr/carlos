/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.history;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.availability.FormAvailability;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.RecordSummary;
import io.github.carlos_emr.carlos.form.engine.store.Revision;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** A site with FAKE forms for tests: catalogue, saved records, privileges, registered forms and merged charts. */
public class FakeForms implements FormCatalog, RecordDirectory, FormBackend {
    public static final int CHART = 7;
    public static final HistorySource.Access OPEN = new HistorySource.Access(List.of(), Set.of(), false);
    public static final Registration.Access FREE = new Registration.Access(List.of(), Set.of(), false);

    public final Map<String, FormPlan> active = new LinkedHashMap<>();
    public final Map<String, FormPlan> releases = new HashMap<>();
    /** The release that opens the records of another manifest. */
    public final Map<String, FormPlan> presenters = new HashMap<>();
    public final Map<String, FormPlan> printCorrections = new HashMap<>();
    public final Map<String, HandlerProblem> formProblems = new LinkedHashMap<>();
    public final Map<String, HandlerProblem> releaseProblems = new HashMap<>();
    public final Map<String, HandlerProblem> sourceProblems = new HashMap<>();
    public final Map<String, HandlerProblem> nameProblems = new HashMap<>();
    public final Map<String, HandlerProblem> routeProblems = new HashMap<>();
    public final Map<String, Set<String>> granted = new HashMap<>();
    /** Sources that a form claims without storing in them. */
    public final Map<String, FormPlan> readers = new HashMap<>();
    public final List<Installed> installed = new ArrayList<>();
    public String generation = "one";

    public final List<HistorySource> inventory = new ArrayList<>();
    /** Sources that the site has described itself. */
    public final Set<String> siteSources = new HashSet<>();
    public final Map<String, List<RecordSummary>> rows = new HashMap<>();
    public final Map<Integer, List<RecordSummary>> engine = new HashMap<>();
    /** What the ledger knows as the latest revisions. Records of a source without any have only their dates. */
    public final Set<RecordRef> latest = new HashSet<>();
    public final Map<String, StorageMismatch> failures = new HashMap<>();
    public final Map<String, HistorySource.Access> releaseAccess = new HashMap<>();
    public final Map<String, HistorySource.Access> releaseAccessByManifest = new HashMap<>();
    public boolean releaseAccessFails;
    public final Map<String, String> labels = new HashMap<>();
    public final Map<String, StorageMismatch> unverified = new HashMap<>();
    /** By the title of an older presentation. What cannot be read cannot be written either. */
    public final Map<String, StorageMismatch> unreadable = new HashMap<>();
    /** By the title of an older presentation whose records can still be read. */
    public final Map<String, StorageMismatch> unwritable = new HashMap<>();
    public final Map<String, Usage> usage = new HashMap<>();
    public final Map<String, Usage> releaseUsage = new HashMap<>();
    public final Map<String, SavedRelease> savedReleases = new HashMap<>();
    public final Map<String, Long> deliveries = new HashMap<>();
    public final List<Set<String>> asked = new ArrayList<>();
    public boolean inventoryFails;
    public boolean engineFails;
    public boolean countFails;

    public final List<EncounterForm> registered = new ArrayList<>();
    public final Map<Integer, List<Integer>> merged = new HashMap<>();
    /** "object" or "object$patient" with the right, for example {@code _form:r}. */
    public final Set<String> grants = new HashSet<>(Set.of("_form:r", "_form:w", "_demographic:r"));
    public final Set<Integer> locked = new HashSet<>();
    public final List<PrivilegeRow> privileges = new ArrayList<>();
    public String province = "ON";

    public final SecurityInfoManager security = mock(SecurityInfoManager.class);
    public final EncounterFormDao registry = mock(EncounterFormDao.class);
    public final DemographicMergeResolver merges = mock(DemographicMergeResolver.class);
    public final LoggedInInfo user = new LoggedInInfo();

    public FakeForms() {
        user.setLoggedInProvider(new Provider("101"));
        when(security.readOnlySnapshot(any(), any())).thenReturn(new SecurityInfoManager.PrivilegeSnapshot() {
            @Override
            public boolean hasPrivilege(String object, String right, String patient) {
                return grants.contains(object + ':' + right) && !locked.contains(Integer.valueOf(patient));
            }

            @Override
            public boolean isAllowedAccessToPatientRecord(Integer patient) {
                return !locked.contains(patient);
            }
        });
        when(registry.findAll()).thenAnswer(_ -> List.copyOf(registered));
        when(merges.getTail(anyInt())).thenAnswer(call -> new ArrayList<>(merged.getOrDefault(call.<Integer>getArgument(0), List.of()).stream()
                .map(String::valueOf).toList()));
    }

    public FormAccess access() {
        return new FormAccess(security, object -> privileges.stream().filter(row -> row.objectName().equals(object)).toList());
    }

    public FormAvailability availability() {
        return new FormAvailability(this, List.of(this));
    }

    public ChartHistory history() {
        return history(availability(), this);
    }

    /** The history of a site whose records are somewhere else, for example in a database. */
    public ChartHistory history(FormAvailability available, RecordDirectory directory) {
        return new ChartHistory(this, available, directory, access(), registry, merges, () -> province);
    }

    public ChartForms chart() {
        return history().chart(user, CHART);
    }

    // What the site has

    /** A generic form that the chart offers. */
    public FormPlan install(String id) {
        return install(id, null, FREE, entry(id, "FAKE " + id, true, 10));
    }

    /** {@code source} is null for a generic form. */
    public FormPlan install(String id, String source, Registration.Access access, Registration.Entry... entries) {
        FormPlan plan = plan(id, "m-" + id, source, access, entries);
        activate(plan);
        if (source != null) granted.put(plan.manifest(), Set.of(source));
        return plan;
    }

    /** A form that is continued rather than repeated. */
    public void continued(String id) {
        activate(plan(id, "m-" + id, null, FREE, true, null, Registration.FORM, entry(id, "FAKE " + id, true, 10)));
    }

    /** A form whose records can be attached with this report. */
    public void attachable(String id, String report) {
        activate(plan(id, "m-" + id, null, FREE, false, report, Registration.FORM, entry(id, "FAKE " + id, true, 10)));
    }

    /** A form that another right opens. {@code source} is null for a generic one. */
    public FormPlan installFor(String right, String id, String source) {
        FormPlan plan = plan(id, "m-" + id, source, FREE, false, null, right, entry(id, "FAKE " + id, true, 10));
        activate(plan);
        if (source != null) granted.put(plan.manifest(), Set.of(source));
        return plan;
    }

    /** The same form with older presentations, whose title is their key. */
    public FormPlan presents(FormPlan plan, String... older) {
        var alternates = new LinkedHashMap<String, FormPlan>();
        for (String key : older) alternates.put(key, with(plan, key, Map.of()));
        FormPlan result = with(plan, plan.title(), alternates);
        activate(result);
        return result;
    }

    private static FormPlan with(FormPlan plan, String title, Map<String, FormPlan> alternates) {
        return new FormPlan(plan.id(), plan.edition(), plan.release(), plan.specification(), title, plan.language(), plan.region(), plan.manifest(), plan.questions(), plan.groups(), plan.pages(),
                plan.layout(), plan.layoutExpressions(), plan.registration(), plan.behaviour(), plan.storage(), plan.reports(), plan.locales(), alternates, plan.operations(), plan.assets());
    }

    private void activate(FormPlan plan) {
        active.put(plan.id(), plan);
        releases.put(plan.manifest(), plan);
    }

    public static Registration.Entry entry(String id, String label, boolean offerNew, int order) {
        return new Registration.Entry(id, label, Set.of(), new Registration.Menu(offerNew, order), Map.of(), null, Map.of());
    }

    public static FormPlan plan(String id, String manifest, String source, Registration.Access access, Registration.Entry... entries) {
        return plan(id, manifest, source, access, false, null, Registration.FORM, entries);
    }

    private static FormPlan plan(String id, String manifest, String source, Registration.Access access, boolean continued,
                                 String attachable, String right, Registration.Entry... entries) {
        Registration registration = new Registration(Map.of("en", "FAKE " + id), List.of(entries), Set.of(id + "-alias"), Set.of(), List.of(), Map.of(),
                access, continued, List.of(), source == null ? Set.of() : Set.of(source), null, attachable, right);
        Storage storage = new Storage(source == null ? Storage.Backend.GENERIC : Storage.Backend.MAPPED, source, null, Map.of(), Map.of(), Map.of(),
                List.of(), false);
        return new FormPlan(id, "1", "1.0.0", "1.0.0", "FAKE " + id, "en", null, manifest, Map.of(), Map.of(), List.of(), null, Map.of(), registration,
                null, storage, null, Map.of(), Map.of(), Set.of(), Map.of());
    }

    public HistorySource describe(String key) {
        return describe(key, OPEN, HistorySource.Listing.LISTED);
    }

    public HistorySource describe(String key, HistorySource.Access access, HistorySource.Listing listing) {
        HistorySource source = new HistorySource(key, "FAKE history " + key, Set.of("name-" + key), "carlos",
                Map.of("record", new HistorySource.Relation("form_" + key, "ID", "demographic_no", null, "formCreated", "formEdited", "provider_no", Map.of())),
                true, access, listing, HistorySource.Write.NONE, 0);
        inventory.add(source);
        return source;
    }

    public void register(String name, String address, String table, int order) {
        EncounterForm row = new EncounterForm();
        row.setFormName(name);
        row.setFormValue(address);
        row.setFormTable(table);
        row.setDisplayOrder(order);
        registered.add(row);
    }

    /** Row of a historical relation, written by provider 101 in the chart {@link #CHART}. */
    public void row(String source, int id, String edited) {
        row(CHART, source, id, edited, "101", null);
    }

    public void row(int chart, String source, int id, String edited, String author, String manifest) {
        rows.computeIfAbsent(source + '/' + chart, _ -> new ArrayList<>()).add(new RecordSummary(new RecordRef(source, id), null, day(edited), day(edited),
                author, manifest, "carlos", null, false));
    }

    /** Record in the engine tables. */
    public void saved(String form, String manifest, int id, String edited) {
        saved(new RecordRef(form, id), form, manifest, edited, "101");
    }

    public void saved(RecordRef ref, String form, String manifest, String edited, String author) {
        engine.computeIfAbsent(CHART, _ -> new ArrayList<>()).add(new RecordSummary(ref, form, day(edited), day(edited), author, manifest, "carlos", true, false));
        releaseAccess.putIfAbsent(form, OPEN);
    }

    /** Record that the engine wrote with the numbers of a source. The store lists it with that source and nowhere else. */
    public void savedInSource(RecordRef ref, String form, String manifest, String edited, String author) {
        rows.computeIfAbsent(ref.source() + '/' + CHART, _ -> new ArrayList<>()).add(new RecordSummary(ref, form, day(edited), day(edited), author, manifest, "carlos", true, false));
    }

    /** Takes back what a transaction has written. */
    public void undo(Set<RecordRef> records) {
        Stream.concat(rows.values().stream(), engine.values().stream()).forEach(list -> list.removeIf(record -> records.contains(record.ref())));
    }

    public static LocalDateTime day(String date) {
        return date == null ? null : LocalDateTime.parse(date.length() == 10 ? date + "T09:00:00" : date);
    }

    // FormCatalog

    @Override
    public String generation() {
        return generation;
    }

    @Override
    public Map<String, FormPlan> active() {
        return active;
    }

    @Override
    public Optional<FormPlan> active(String formId) {
        return Optional.ofNullable(active.get(formId));
    }

    @Override
    public Optional<FormPlan> release(String manifest) {
        return Optional.ofNullable(releases.get(manifest));
    }

    @Override
    public Optional<HandlerProblem> problem(String formId) {
        return Optional.ofNullable(formProblems.get(formId));
    }

    @Override
    public Optional<HandlerProblem> releaseProblem(String manifest) {
        return Optional.ofNullable(releaseProblems.get(manifest));
    }

    @Override
    public List<HandlerProblem> problems() {
        return List.copyOf(formProblems.values());
    }

    @Override
    public Optional<FormPlan> reader(String source) {
        return Optional.ofNullable(readers.get(source)).or(() -> FormCatalog.super.reader(source));
    }

    @Override
    public Optional<HandlerProblem> sourceProblem(String source) {
        return Optional.ofNullable(sourceProblems.get(source));
    }

    @Override
    public List<Installed> installed() {
        return installed;
    }

    /** An entry has the address {@code /form/<entry id>}. */
    @Override
    public Optional<Route> route(String path, Map<String, String[]> parameters) {
        return active.values().stream().flatMap(plan -> plan.registration().entries().stream().filter(entry -> path.equals("/form/" + entry.id()))
                .map(entry -> new Route(plan, entry.id(), null, null, null, null))).findFirst();
    }

    @Override
    public Optional<FormPlan> byName(String name) {
        return active.values().stream().filter(plan -> plan.registration().aliasNames().contains(name)
                || plan.registration().entries().stream().anyMatch(entry -> entry.label().equals(name))).findFirst();
    }

    @Override
    public Optional<HandlerProblem> nameProblem(String name) {
        return Optional.ofNullable(nameProblems.get(name));
    }

    @Override
    public Optional<HandlerProblem> routeProblem(String path) {
        return Optional.ofNullable(routeProblems.get(path));
    }

    @Override
    public Optional<FormPlan> presenter(String manifest) {
        return Optional.ofNullable(presenters.get(manifest));
    }

    @Override
    public Optional<FormPlan> printCorrection(String manifest) {
        return Optional.ofNullable(printCorrections.get(manifest));
    }

    @Override
    public Set<String> grantedSources(String manifest) {
        return granted.getOrDefault(manifest, Set.of());
    }

    // RecordDirectory

    @Override
    public List<HistorySource> sources() {
        if (inventoryFails) throw new IllegalStateException("FAKE inventory failure");
        return inventory;
    }

    @Override
    public Optional<HistorySource> source(String key) {
        return inventory.stream().filter(source -> source.key().equals(key)).findFirst();
    }

    @Override
    public Set<String> siteSources() {
        return siteSources;
    }

    @Override
    public List<RecordSummary> engineRecords(int demographicNo) {
        if (engineFails) throw new IllegalStateException("FAKE engine failure");
        return known(engine.getOrDefault(demographicNo, List.of()));
    }

    @Override
    public List<RecordSummary> sourceRecords(HistorySource source, int demographicNo) throws StorageMismatch {
        if (failures.containsKey(source.key())) throw failures.get(source.key());
        return known(rows.getOrDefault(source.key() + '/' + demographicNo, List.of()));
    }

    private List<RecordSummary> known(List<RecordSummary> records) {
        return records.stream().map(record -> new RecordSummary(record.ref(), record.formKey(), record.created(), record.edited(), record.author(),
                record.manifest(), record.origin(), record.complete(), latest.contains(record.ref()))).toList();
    }

    @Override
    public Map<String, SourceRecords> chartRecords(Collection<HistorySource> sources, int demographicNo) {
        asked.add(new HashSet<>(sources.stream().map(HistorySource::key).toList()));
        return RecordDirectory.super.chartRecords(sources, demographicNo);
    }

    @Override
    public Optional<String> releaseLabel(String formKey) {
        return Optional.ofNullable(labels.get(formKey));
    }

    @Override
    public Optional<HistorySource.Access> releaseAccess(String formKey) {
        if (releaseAccessFails) throw new IllegalStateException("FAKE release access failure");
        return Optional.ofNullable(releaseAccess.get(formKey));
    }

    @Override
    public Optional<HistorySource.Access> releaseAccess(String formKey, String manifest) {
        if (releaseAccessFails) throw new IllegalStateException("FAKE release access failure");
        return Optional.ofNullable(manifest == null ? null : releaseAccessByManifest.get(manifest)).or(() -> releaseAccess(formKey));
    }

    @Override
    public Usage usage(HistorySource source) throws StorageMismatch {
        if (failures.containsKey(source.key())) throw failures.get(source.key());
        return usage.getOrDefault(source.key(), new Usage(0, null));
    }

    @Override
    public Map<String, Usage> releaseUsage() {
        if (countFails) throw new IllegalStateException("FAKE count failure");
        return releaseUsage;
    }

    @Override
    public Map<String, SavedRelease> savedReleases() {
        return savedReleases;
    }

    @Override
    public Map<String, Long> deliveries() {
        return deliveries;
    }

    // FormBackend

    @Override
    public boolean supports(FormPlan plan) {
        return true;
    }

    @Override
    public void verify(FormPlan plan) throws StorageMismatch {
        if (unverified.containsKey(plan.id())) throw unverified.get(plan.id());
        verifyReadable(plan);
        if (unwritable.containsKey(plan.title())) throw unwritable.get(plan.title());
    }

    @Override
    public void verifyReadable(FormPlan plan) throws StorageMismatch {
        if (unreadable.containsKey(plan.title())) throw unreadable.get(plan.title());
    }

    @Override
    public Optional<StoredRecord> latest(FormPlan plan, int demographicNo) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<StoredRecord> read(FormPlan plan, int demographicNo, RecordRef ref) {
        throw new UnsupportedOperationException();
    }

    @Override
    public RecordRef newest(FormPlan plan, int demographicNo, RecordRef ref) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<StoredRecord> lock(FormPlan plan, int demographicNo, RecordRef ref) {
        throw new UnsupportedOperationException();
    }

    @Override
    public StoredRecord append(FormPlan plan, Revision revision) {
        throw new UnsupportedOperationException();
    }
}
