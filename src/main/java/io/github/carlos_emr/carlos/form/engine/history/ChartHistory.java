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

import io.github.carlos_emr.carlos.form.engine.catalog.SiteForms;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.availability.FormAvailability;
import io.github.carlos_emr.carlos.form.engine.availability.FormAvailability.Handler;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.RecordSummary;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Saved forms of a chart from the engine tables, the site inventory and the registered relations, whether or not a package
 * is installed. A source that fails is reported and does not hide the others. A source or form that the user may not see
 * is neither shown nor mentioned. Records under another number of a merged patient are mentioned, without their form, when only
 * that chart is closed to the user.
 */
@Service
public class ChartHistory implements FormHistory {
    /** Newest edit first. The records of one form are put right afterwards, because a clock can be wrong. */
    private static final Comparator<HistoryEntry> NEWEST_FIRST = Comparator
            .comparing(HistoryEntry::edited, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(HistoryEntry::label, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(entry -> entry.ref().source())
            .thenComparing(entry -> entry.ref().id(), Comparator.reverseOrder());

    private final ChartOpening.Scans scans = new ChartOpening.Scans();
    private final FormCatalog catalog;
    private final FormAvailability availability;
    private final RecordDirectory directory;
    private final FormAccess access;
    private final EncounterFormDao registry;
    private final DemographicMergeResolver merges;
    private final Supplier<String> province;

    @Autowired
    public ChartHistory(FormCatalog catalog, FormAvailability availability, RecordDirectory directory, FormAccess access,
                        EncounterFormDao registry, DemographicMergeResolver merges) {
        this(catalog, availability, directory, access, registry, merges,
                () -> CarlosProperties.getInstance().getProperty("billregion", "").trim().toUpperCase(Locale.ROOT));
    }

    ChartHistory(FormCatalog catalog, FormAvailability availability, RecordDirectory directory, FormAccess access,
                 EncounterFormDao registry, DemographicMergeResolver merges, Supplier<String> province) {
        this.catalog = catalog;
        this.availability = availability;
        this.directory = directory;
        this.access = access;
        this.registry = registry;
        this.merges = merges;
        this.province = province;
    }

    @Override
    public ChartForms chart(LoggedInInfo user, int demographicNo) {
        Reading reading = new Reading(user, demographicNo);
        reading.read(null);
        return new ChartForms(reading.offers(), reading.records(), reading.problems);
    }

    @Override
    public ChartForms form(LoggedInInfo user, int demographicNo, String formOrSource) {
        Reading reading = new Reading(user, demographicNo);
        reading.read(reading.selection(formOrSource));
        return new ChartForms(List.of(), reading.records(), reading.problems);
    }

    @Override
    public Set<Integer> withheld(LoggedInInfo user, int demographicNo, String formOrSource) {
        Reading reading = new Reading(user, demographicNo);
        reading.withheld = new TreeSet<>();
        reading.read(reading.selection(formOrSource));
        if (!reading.problems.isEmpty()) throw new HistoryUnavailable(reading.problems.getFirst());
        return reading.withheld;
    }

    /** Forms and sources that a request names. */
    private record Selection(Set<String> forms, Set<String> sources) { }

    /** A missing historical release permits legacy fallback. A failed lookup must deny access. */
    private record ReleasePolicy(boolean available, Optional<HistorySource.Access> access) {
        private static final ReleasePolicy FAILED = new ReleasePolicy(false, Optional.empty());
    }

    /** One request: every list is read once. */
    private final class Reading {
        private final int demographicNo;
        private final Locale locale;
        private final LoggedInInfo user;
        private final FormAccess.Chart rights;
        private final SiteForms site;
        private final Map<String, HistorySource> sources = new LinkedHashMap<>();
        private final Map<String, Handler> handlers = new HashMap<>();
        private final Map<String, ReleasePolicy> releasePolicies = new HashMap<>();
        private final Map<String, Optional<String>> releaseLabels = new HashMap<>();
        private final Set<List<Object>> unclear = new HashSet<>();
        private final Map<RecordRef, HistoryEntry> found = new LinkedHashMap<>();
        private final List<HandlerProblem> problems = new ArrayList<>();
        /** Charts with records that this user may not see, null when nobody asks: restricted relations are not read then. */
        private Set<Integer> withheld;

        private Reading(LoggedInInfo user, int demographicNo) {
            this.user = user;
            this.demographicNo = demographicNo;
            this.rights = access.chart(user, demographicNo);
            // Nothing is read for somebody who has no right of any form.
            requireAny(Registration.RIGHTS);
            this.locale = user.getLocale();
            this.site = new SiteForms(attempt("registered forms", registry::findAll, List.of()));
            // Without the inventory nobody knows which relations are restricted, so then none of them is read.
            List<HistorySource> inventory = attempt("history inventory", directory::sources, null);
            if (inventory != null) {
                inventory.forEach(source -> sources.put(source.key(), source));
                site.undescribed(inventory).forEach(source -> sources.putIfAbsent(source.key(), source));
            }
        }

        private <T> T attempt(String what, Supplier<T> query, T otherwise) {
            try {
                return query.get();
            } catch (RuntimeException failure) {
                MiscUtils.getLogger().error("Saved forms: {} could not be read: {}", what, LogSafe.exceptionTrace(failure));
                report(HandlerProblem.of(HandlerState.STORAGE_UNAVAILABLE, null, null, what).in(locale, null));
                return otherwise;
            }
        }

        private void report(HandlerProblem problem) {
            if (!problems.contains(problem)) problems.add(problem);
        }

        private Selection selection(String name) {
            Set<String> forms = new HashSet<>();
            Set<String> keys = new HashSet<>();
            if (sources.containsKey(name)) {
                keys.add(name);
            } else {
                forms.add(name);
                if (catalog.active(name).isEmpty()) {
                    catalog.byName(name).ifPresent(plan -> forms.add(plan.id()));
                    String table = site.named(name).map(SiteForms.Row::table).orElse(name);
                    sources.values().stream().filter(source -> SiteForms.covers(source, table) || source.names().stream().anyMatch(name::equalsIgnoreCase))
                            .forEach(source -> keys.add(source.key()));
                }
                for (HistorySource source : sources.values()) {
                    if (forms.contains(formOf(handler(source)))) keys.add(source.key());
                }
            }
            // The form that opens a source may keep newer records in a storage of its own, where the form is the source. Who asks
            // for the old relation must not take the older ones for all. Rows of its other sources stay out.
            for (String key : List.copyOf(keys)) {
                String opener = formOf(handler(sources.get(key)));
                if (opener != null) keys.add(opener);
            }
            return new Selection(forms, keys);
        }

        private void requireAny(Set<String> needed) {
            if (needed.stream().anyMatch(rights::readable)) return;
            String missing = needed.contains(Registration.FORM) ? Registration.FORM : needed.iterator().next();
            throw new SecurityException("missing required sec object (" + missing + ")");
        }

        /** Rights of the forms in question, all forms of the site for null. */
        private Set<String> needed(Selection only) {
            Set<String> needed = new HashSet<>();
            (only == null ? catalog.active().keySet() : only.forms()).stream().flatMap(form -> catalog.current(form).stream()).forEach(plan -> needed.add(plan.right()));
            if (only != null) {
                for (String form : only.forms()) {
                    if (catalog.current(form).isEmpty()) {
                        releaseAccess(form, null).access().map(HistorySource.Access::right).ifPresent(needed::add);
                    }
                }
            }
            (only == null ? sources.keySet() : only.sources()).stream().filter(sources::containsKey)
                    .forEach(source -> needed.add(right(handler(sources.get(source)).plan())));
            if (only == null || needed.isEmpty()) needed.add(Registration.FORM);
            return needed;
        }

        /** Reads the chart and the charts merged into it, as the other lists of a merged chart do. */
        private void read(Selection only) {
            // An empty list would say that this patient has no such form.
            requireAny(needed(only));
            read(demographicNo, rights, only);
            for (String merged : attempt("merged charts", () -> merges.getTail(demographicNo), new ArrayList<String>())) {
                int other;
                try {
                    other = Integer.parseInt(merged);
                } catch (NumberFormatException malformed) {
                    MiscUtils.getLogger().error("Saved forms: merged charts contained a non-numeric demographic identifier: {}", LogSafe.exceptionTrace(malformed));
                    report(HandlerProblem.of(HandlerState.STORAGE_UNAVAILABLE, null, null, "merged charts").in(locale, null));
                    continue;
                }
                read(other, access.chart(user, other), only);
            }
        }

        private void read(int chart, FormAccess.Chart chartRights, Selection only) {
            List<HistorySource> readable = sources.values().stream()
                    .filter(source -> only == null ? listed(source) : only.sources().contains(source.key()))
                    .filter(source -> withheld != null || mayList(source, chartRights) || mayList(source, rights))
                    .toList();
            attempt("form relations", () -> only == null
                    ? scans.read(user, demographicNo, chart, readable, directory)
                    : directory.chartRecords(readable, chart), Map.<String, RecordDirectory.SourceRecords>of()).forEach((key, records) -> {
                HistorySource source = sources.get(key);
                if (records.latestUnclear()) unclear.add(List.of(chart, key));
                records.records().forEach(record -> add(record, source, chart, chartRights));
                if (records.failure() != null && matters(records.failure(), source, only)) {
                    FormPlan plan = handler(source).plan();
                    report(FormAvailability.failure(records.failure(), formOf(handler(source)), label(source, plan), key).in(locale, null));
                }
            });
            for (RecordSummary record : attempt("engine records", () -> directory.engineRecords(chart), List.<RecordSummary>of())) {
                String key = record.ref().source();
                HistorySource source = key.equals(record.formKey()) ? null : sources.get(key);
                // Without its source nobody knows who may see it. The missing inventory is already reported.
                if (source == null && !key.equals(record.formKey()) || only == null && source != null && !listed(source)) continue;
                if (only == null || only.sources().contains(key) || only.forms().contains(record.formKey())) add(record, source, chart, chartRights);
            }
        }

        private boolean mayList(HistorySource source, FormAccess.Chart chartRights) {
            FormPlan plan = handler(source).plan();
            return chartRights.mayList(source.access(), right(plan)) && (plan == null || chartRights.mayList(plan));
        }

        private boolean listed(HistorySource source) {
            return switch (source.listing()) {
                case LISTED -> true;
                // A clinic that has the relation in its own list of forms has always seen the records in the chart.
                case DIRECT -> registered(source).isPresent();
                // What clinicians save in an installed form must appear, also in a source that was hidden before.
                case SUPPRESSED -> handler(source).plan() != null;
            };
        }

        /**
         * A relation that this site does not have holds no records. It is a fault only when the site registered it, an
         * installed form needs it or somebody asks for it. The administration report lists every one.
         */
        private boolean matters(StorageMismatch failure, HistorySource source, Selection only) {
            if (failure.reason() != StorageMismatch.Reason.RELATION_MISSING) return true;
            // A granted historical reader beside a shared writer may have no table in this province.
            var reader = handler(source).plan();
            if (reader != null && reader.historical() != null && handler(source).problem() == null
                    && catalog.active(reader.id()).isPresent() && directory.confirmedAbsent(source)) return false;
            // Nothing can be withheld from a relation that is not there.
            return withheld == null && (only != null || handler(source).plan() != null || registered(source).isPresent());
        }

        private Optional<SiteForms.Row> registered(HistorySource source) {
            return site.ofTable(source.relations().get("record").table());
        }

        private Handler handler(HistorySource source) {
            Handler known = handlers.get(source.key());
            if (known == null) handlers.put(source.key(), known = availability.toRead(source.key(), null));
            return known;
        }

        private Handler handler(RecordSummary record, HistorySource source) {
            if (record.manifest() == null && source != null) return handler(source);
            String key = record.ref().source() + '/' + record.manifest();
            Handler known = handlers.get(key);
            if (known == null) handlers.put(key, known = availability.toRead(record.ref(), record.formKey(), record.manifest()));
            return known;
        }

        private void add(RecordSummary record, HistorySource source, int chart, FormAccess.Chart chartRights) {
            RecordRef ref = record.ref();
            if (found.containsKey(ref) && record.manifest() == null) return;
            Handler handler = handler(record, source);
            FormPlan plan = handler.plan();
            if (!mayRead(record, source, plan, chartRights)) {
                // When the user could read it in the open chart, not a rule of the form hides it but the earlier number of the patient.
                if (withheld != null) withheld.add(chart);
                else if (mayRead(record, source, plan, rights)) report(HandlerProblem.of(HandlerState.WITHHELD, null, null, "merged chart").in(locale, null));
                return;
            }
            String label = source != null ? label(source, plan) : plan != null ? title(plan) : releaseLabel(record.formKey()).orElse(record.formKey());
            HandlerProblem problem = handler.problem();
            // CARLOS itself still has a reader for some registered relations.
            Optional<SiteForms.Row> builtIn = problem != null && problem.state() == HandlerState.MISSING && record.manifest() == null && source != null
                    ? registered(source).filter(row -> row.builtIn() != null) : Optional.empty();
            if (builtIn.isPresent()) problem = null;
            String url = builtIn.map(row -> "/form/forwardshortcutname?formname=" + encoded(row.name()) + "&demographic_no=" + chart + "&formId=" + ref.id())
                    .orElse(address(ref, plan == null ? record.formKey() : plan.id(), chart));
            found.put(ref, new HistoryEntry(ref, chart, problem == null && plan != null ? plan.id() : null, label, record.created(), record.edited(),
                    record.author(), record.latest(), record.complete(), problem == null ? null : problem.in(locale, label), url, record.manifest()));
        }

        private Optional<String> releaseLabel(String formKey) {
            if (formKey == null) return Optional.empty();
            return releaseLabels.computeIfAbsent(formKey, key -> attempt("release label", () -> directory.releaseLabel(key), Optional.empty()));
        }

        private boolean mayRead(RecordSummary record, HistorySource source, FormPlan plan, FormAccess.Chart chartRights) {
            if (plan != null) {
                return chartRights.mayRead(source == null ? null : source.access(), right(plan), record.author())
                        && chartRights.mayRead(plan, record.author());
            }
            if (record.formKey() == null) {
                return chartRights.mayRead(source == null ? null : source.access(), Registration.FORM, record.author());
            }
            ReleasePolicy policy = releaseAccess(record.formKey(), record.manifest());
            if (!policy.available()) return false;
            Optional<HistorySource.Access> release = policy.access();
            if (release.isEmpty()) {
                // Historical rows can carry a ledger entry from an earlier CARLOS release without a native_form_release row.
                // Engine-owned records (source == null) always have a release row and fail closed if it cannot be found.
                return source != null && chartRights.mayRead(source.access(), Registration.FORM, record.author());
            }
            String releaseRight = release.get().right() != null ? release.get().right() : Registration.FORM;
            return chartRights.mayRead(source == null ? null : source.access(), releaseRight, record.author())
                    && chartRights.mayRead(release.get(), releaseRight, record.author());
        }

        private ReleasePolicy releaseAccess(String formKey, String manifest) {
            String key = formKey + '\0' + Objects.toString(manifest, "");
            return releasePolicies.computeIfAbsent(key, unused -> attempt("release access",
                    () -> new ReleasePolicy(true, directory.releaseAccess(formKey, manifest)), ReleasePolicy.FAILED));
        }

        /** The site's own name first, because clinicians know it from the menu. */
        private String label(HistorySource source, FormPlan plan) {
            return registered(source).map(SiteForms.Row::name)
                    .orElseGet(() -> plan != null && source.key().equals(plan.storage().source()) ? title(plan) : source.label());
        }

        private String title(FormPlan plan) {
            Map<String, String> names = plan.registration().names();
            String own = locale == null ? null : names.get(locale.getLanguage());
            return own != null ? own : names.getOrDefault(plan.language(), plan.title());
        }

        /** Newest first, with the latest record of each form and chart number marked and before the others of that form. */
        private List<HistoryEntry> records() {
            List<HistoryEntry> sorted = found.values().stream().sorted(NEWEST_FIRST).toList();
            Map<List<Object>, HistoryEntry> latest = new HashMap<>();
            Set<List<Object>> answered = new HashSet<>();
            // The directory knows which revision continues which one. A superseded revision can have a later date.
            for (HistoryEntry entry : sorted) {
                if (!entry.latest()) continue;
                latest.putIfAbsent(List.of(entry.demographicNo(), entry.form()), entry);
                answered.add(List.of(entry.demographicNo(), entry.ref().source()));
            }
            // The latest of an author who may see only the own records is the one with the last date,
            // unless damaged ledger rows made the source's latest revision unclear.
            for (HistoryEntry entry : sorted) {
                List<Object> sourceKey = List.of(entry.demographicNo(), entry.ref().source());
                if (!answered.contains(sourceKey) && !unclear.contains(sourceKey)) {
                    latest.putIfAbsent(List.of(entry.demographicNo(), entry.form()), entry);
                }
            }
            // Delay superseded rows that sort ahead of their successor. Moving the successor up instead
            // would let a bad date outrank a newer current record from a different merged chart.
            Map<HistoryEntry, List<HistoryEntry>> delayed = new HashMap<>();
            List<HistoryEntry> ordered = new ArrayList<>(sorted.size());
            for (HistoryEntry entry : sorted) {
                HistoryEntry newest = latest.get(List.of(entry.demographicNo(), entry.form()));
                if (newest != null && NEWEST_FIRST.compare(entry, newest) < 0) {
                    delayed.computeIfAbsent(newest, ignored -> new ArrayList<>()).add(entry.latest(false));
                } else {
                    ordered.add(entry.latest(entry == newest));
                    if (entry == newest && delayed.containsKey(entry)) ordered.addAll(delayed.remove(entry));
                }
            }
            return List.copyOf(ordered);
        }

        private List<ChartForms.Offer> offers() {
            List<ChartForms.Offer> offers = new ArrayList<>();
            String here = province.get();
            Map<String, SiteForms.Row> placed = site.placed(catalog, here);
            for (FormPlan plan : catalog.active().values()) {
                Registration registration = plan.registration();
                if (!rights.mayList(plan)) continue;
                List<ChartForms.Offer> entries = new ArrayList<>();
                for (Registration.Entry entry : registration.entries()) {
                    SiteForms.Row row = placed.get(SiteForms.key(plan.id(), entry.id()));
                    // What the site has put into its own list counts in every province.
                    if (row == null && !SiteForms.isFor(entry, here)) continue;
                    Registration.Menu menu = row != null ? new Registration.Menu(row.order() > 0, row.order()) : entry.menuByProvince().getOrDefault(here, entry.menu());
                    if (menu != null && !menu.offerNew()) continue;
                    entries.add(new ChartForms.Offer(plan.id(), entry.id(), row != null ? row.name() : entry.label(), menu == null ? 0 : menu.order(),
                            "/form/native?form=" + encoded(plan.id()) + "&entry=" + encoded(entry.id()) + "&demographic_no=" + demographicNo + "&formId=new",
                            rights.mayWrite(plan, null)));
                }
                HandlerProblem problem = entries.isEmpty() ? null : availability.toStart(plan.id()).problem();
                if (problem == null) offers.addAll(entries);
                else report(problem.in(locale, title(plan)));
            }
            Set<SiteForms.Row> installed = new HashSet<>(placed.values());
            for (SiteForms.Row row : site.rows()) {
                if (row.order() <= 0 || installed.contains(row)) continue;
                Optional<HistorySource> source = row.table() == null ? Optional.empty()
                        : sources.values().stream().filter(candidate -> SiteForms.covers(candidate, row.table())).findFirst();
                if (source.isPresent() && source.get().listing() == HistorySource.Listing.SUPPRESSED && !listed(source.get())) continue;
                String right = source.map(found -> right(handler(found).plan())).orElse(Registration.FORM);
                if (!rights.mayList(source.map(HistorySource::access).orElse(null), right)) continue;
                HandlerProblem problem = source.map(found -> handler(found).problem()).orElse(null);
                if (problem != null && problem.state() != HandlerState.MISSING) {
                    report(problem.in(locale, row.name()));
                } else if (row.builtIn() != null || row.external()) {
                    String address = row.builtIn() != null ? row.builtIn() : row.address();
                    offers.add(new ChartForms.Offer(null, null, row.name(), row.order(), address + demographicNo + "&formId=0", rights.writable(right)));
                }
            }
            offers.sort(Comparator.comparingInt(ChartForms.Offer::order).thenComparing(ChartForms.Offer::label, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(ChartForms.Offer::url));
            return offers;
        }
    }

    /** Right that opens the records which {@code plan} shows, the usual one without a plan. */
    private static String right(FormPlan plan) {
        return plan == null ? Registration.FORM : plan.right();
    }

    private static String formOf(Handler handler) {
        return handler.plan() != null ? handler.plan().id() : handler.problem().formId();
    }

    private static String address(RecordRef ref, String formId, int demographicNo) {
        return "/form/native?" + (formId == null ? "" : "form=" + encoded(formId) + "&") + "source=" + encoded(ref.source())
                + "&demographic_no=" + demographicNo + "&formId=" + ref.id();
    }

    private static String encoded(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
