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
package io.github.carlos_emr.carlos.form.engine.availability;

import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport.Kind;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReport.Line;
import io.github.carlos_emr.carlos.form.engine.availability.FormAvailability.Handler;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog.Installed;
import io.github.carlos_emr.carlos.form.engine.catalog.SiteForms;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory.SavedRelease;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory.Usage;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Compares the installed forms with everything the clinic has saved. It only reads. A part that cannot be read becomes a
 * line of the report, so the report never says less than it knows and never looks complete when it is not.
 */
@Service
public class AvailabilityReportLoader {
    /** Every record of every form is counted. Sorting and filtering on the page must not repeat that. */
    private static final Duration REUSED_FOR = Duration.ofMinutes(5);
    private static final Comparator<Line> ORDER = Comparator.comparing((Line line) -> !line.needsAttention()).thenComparing(Line::kind)
            .thenComparing(Line::label, String.CASE_INSENSITIVE_ORDER).thenComparing(Line::key)
            .thenComparing(Line::release, Comparator.nullsFirst(Comparator.naturalOrder()));

    private final FormCatalog catalog;
    private final FormAvailability availability;
    private final RecordDirectory directory;
    private final EncounterFormDao registry;
    private final Clock clock;
    private final AtomicReference<AvailabilityReport> last = new AtomicReference<>();

    @Autowired
    public AvailabilityReportLoader(FormCatalog catalog, FormAvailability availability, RecordDirectory directory, EncounterFormDao registry) {
        this(catalog, availability, directory, registry, Clock.systemDefaultZone());
    }

    AvailabilityReportLoader(FormCatalog catalog, FormAvailability availability, RecordDirectory directory, EncounterFormDao registry, Clock clock) {
        this.catalog = catalog;
        this.availability = availability;
        this.directory = directory;
        this.registry = registry;
        this.clock = clock;
    }

    /** @param again read everything again, although the last report is only minutes old */
    public AvailabilityReport load(boolean again) {
        AvailabilityReport known = last.get();
        if (!again && known != null && known.generation().equals(catalog.generation())
                && known.created().plus(REUSED_FOR).isAfter(LocalDateTime.now(clock))) return known;
        AvailabilityReport next = new Reading().report();
        last.set(next);
        return next;
    }

    private final class Reading {
        private final List<Line> lines = new ArrayList<>();
        /** Null when they could not be counted. */
        private final Map<String, Usage> releases = attempt("the records of each release", directory::releaseUsage, null);
        private final Map<String, SavedRelease> saved = attempt("the releases that saved records", directory::savedReleases, Map.of());
        private final Map<String, Usage> sources = new HashMap<>();
        private Set<String> siteSources = Set.of();

        private AvailabilityReport report() {
            String generation = catalog.generation();
            SiteForms site = new SiteForms(attempt("the registered forms", registry::findAll, List.of()));
            List<HistorySource> inventory = attempt("the inventory of saved forms", directory::sources, null);
            if (inventory != null) {
                siteSources = attempt("the site inventory", directory::siteSources, Set.of());
                inventory.forEach(source -> source(source, site, true));
                site.undescribed(inventory).forEach(source -> source(source, site, false));
            }
            List<Installed> installed = catalog.installed();
            installed.forEach(this::form);
            missingReleases(installed);
            otherProblems(installed);
            for (SiteForms.Row row : site.unanswered(catalog)) {
                add(Kind.MENU, row.name(), row.address(), HandlerState.MISSING.name(), true, null, null, "the menu does not show this entry");
            }
            attempt("unfinished work", directory::deliveries, Map.<String, Long>of()).forEach((state, number) ->
                    add(Kind.DELIVERY, state, state, state, state.equals("FAILED"), number, null, null));
            lines.sort(ORDER);
            return new AvailabilityReport(generation, LocalDateTime.now(clock), lines);
        }

        private <T> T attempt(String what, Supplier<T> query, T otherwise) {
            try {
                return query.get();
            } catch (RuntimeException failure) {
                MiscUtils.getLogger().error("Report on forms: {} could not be read: {}", what, LogSafe.exceptionTrace(failure));
                add(Kind.SYSTEM, what, what, HandlerState.STORAGE_UNAVAILABLE.name(), true, null, null, "could not be read");
                return otherwise;
            }
        }

        private void add(Kind kind, String label, String key, String state, boolean attention, Long records, LocalDateTime lastSaved, String detail) {
            lines.add(new Line(kind, label, key, null, null, false, state, attention, records, lastSaved, null, detail));
        }

        private void source(HistorySource source, SiteForms site, boolean described) {
            Handler handler = availability.toRead(source.key(), null);
            Optional<SiteForms.Row> registered = site.ofTable(source.relations().get("record").table());
            HandlerProblem problem = handler.problem();
            Usage usage = null;
            StorageMismatch failure = null;
            try {
                usage = directory.usage(source);
                sources.put(source.key(), usage);
            } catch (StorageMismatch mismatch) {
                failure = mismatch;
                if (mismatch.reason() == StorageMismatch.Reason.RELATION_MISSING) sources.put(source.key(), new Usage(0, null));
            } catch (RuntimeException unexpected) {
                MiscUtils.getLogger().error("Report on forms: a source could not be counted: {}", LogSafe.exceptionTrace(unexpected));
                failure = new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "cannot be read");
            }
            String state = HandlerState.AVAILABLE.name();
            String detail = problem == null ? null : problem.detail();
            boolean attention = true;
            if (failure != null) {
                boolean needed = failure.reason() != StorageMismatch.Reason.RELATION_MISSING || handler.plan() != null
                        || registered.isPresent() && source.listing() != HistorySource.Listing.SUPPRESSED;
                HandlerProblem fault = FormAvailability.failure(failure, null, null, null);
                state = needed ? fault.state().name() : AvailabilityReport.NOT_PRESENT;
                detail = fault.detail();
                attention = needed;
            } else if (!described) {
                state = AvailabilityReport.UNDESCRIBED;
                detail = "registered relation " + source.relations().get("record").table();
            } else if (source.listing() == HistorySource.Listing.SUPPRESSED && handler.plan() == null) {
                state = AvailabilityReport.NOT_LISTED;
                attention = false;
            } else if (source.listing() == HistorySource.Listing.SUPPRESSED && usage.records() > 0) {
                // What CARLOS had left out itself is meant to come back this way. The clinic must hear that its own choice did not hold.
                state = AvailabilityReport.SHOWN_AGAIN;
                attention = siteSources.contains(source.key());
            } else if (problem == null) {
                attention = false;
            } else if (problem.state() == HandlerState.MISSING && registered.map(SiteForms.Row::builtIn).isPresent()) {
                state = AvailabilityReport.BUILT_IN;
                detail = registered.get().builtIn();
                attention = false;
            } else if (problem.state() == HandlerState.MISSING && usage.records() == 0) {
                state = AvailabilityReport.EMPTY;
                attention = false;
            } else {
                state = problem.state().name();
            }
            if (described && source.listing() != HistorySource.Listing.LISTED) {
                detail = (detail == null ? "" : detail + "; ") + "listed = '" + source.listing().name().toLowerCase(Locale.ROOT) + "'"
                        + (siteSources.contains(source.key()) ? " by the site inventory" : "")
                        + (source.listing() == HistorySource.Listing.DIRECT && registered.isPresent() ? ", shown because the site registered it" : "");
            }
            lines.add(new Line(Kind.SOURCE, registered.map(SiteForms.Row::name).orElse(source.label()), source.key(), null, null, false, state, attention,
                    usage == null ? null : usage.records(), usage == null ? null : usage.lastSaved(), problem == null ? handler.plan().id() : null, detail));
        }

        private void form(Installed form) {
            Handler active = form.problem() == null && form.state().equals("active") ? availability.toStart(form.formId()) : null;
            HandlerProblem problem = active == null ? form.problem() : active.problem();
            Usage usage = releases == null ? null : releases.getOrDefault(form.manifest(), new Usage(0, null));
            // What could not be counted may be in use.
            boolean used = usage == null || usage.records() > 0
                    || form.sources().stream().anyMatch(source -> !sources.containsKey(source) || sources.get(source).records() > 0);
            String state = problem != null ? problem.state().name() : used ? HandlerState.AVAILABLE.name() : AvailabilityReport.UNUSED;
            // Nobody misses a form that is not here, or that was withdrawn, until the site requires it or a record needs it.
            boolean absent = problem != null && (problem.state() == HandlerState.MISSING || problem.state() == HandlerState.REVOKED);
            String label = catalog.release(form.manifest()).or(() -> catalog.current(form.formId())).map(FormPlan::title)
                    .or(() -> Optional.ofNullable(problem == null ? null : problem.label()))
                    .or(() -> Optional.ofNullable(saved.get(form.manifest())).map(SavedRelease::label)).orElse(form.formId());
            lines.add(new Line(Kind.FORM, label, form.formId(), form.release(), form.state(), form.required(), state,
                    problem != null && (!absent || form.required() || used), usage == null ? null : usage.records(),
                    usage == null ? null : usage.lastSaved(), null, problem == null ? null : problem.detail()));
            if (active == null || problem != null) return;
            for (HandlerProblem older : availability.olderPresentations(active.plan())) {
                lines.add(new Line(Kind.FORM, label, form.formId(), form.release(), form.state(), form.required(), older.state().name(),
                        older.state() != HandlerState.AVAILABLE, null, null, null, older.detail()));
            }
        }

        /** Releases that saved records and that the site policy does not name any more. */
        private void missingReleases(List<Installed> installed) {
            if (releases == null) return;
            var known = installed.stream().map(Installed::manifest).collect(Collectors.toSet());
            releases.forEach((manifest, usage) -> {
                if (known.contains(manifest)) return;
                SavedRelease release = saved.getOrDefault(manifest, new SavedRelease(null, null, manifest));
                Handler handler = availability.toReadRelease(release.formKey(), manifest);
                HandlerProblem problem = handler.problem();
                lines.add(new Line(Kind.RELEASE, release.label(), release.formKey() == null ? manifest : release.formKey(), release.release(), null, false,
                        handler.state().name(), problem != null, usage.records(), usage.lastSaved(), problem == null ? handler.plan().id() : null,
                        problem == null ? null : problem.detail()));
            });
        }

        /** Faults of the installation itself, for example a policy that cannot be read. */
        private void otherProblems(List<Installed> installed) {
            for (HandlerProblem problem : catalog.problems()) {
                if (installed.stream().anyMatch(form -> problem.equals(form.problem()))) continue;
                if (problem.formId() == null && problem.label() != null) {
                    // Only a refused entry of the site inventory has a name but no form: the name is its key.
                    add(Kind.SYSTEM, problem.label(), "inventory.json", AvailabilityReport.NOT_APPLIED, true, null, null, problem.detail());
                    continue;
                }
                String name = problem.formId() == null ? "installed forms" : problem.formId();
                add(Kind.SYSTEM, problem.label() == null ? name : problem.label(), name, problem.state().name(), true, null, null, problem.detail());
            }
        }
    }
}
