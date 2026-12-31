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

import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import java.time.Duration;
import java.time.InstantSource;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Decides whether a form can be started and what opens a saved record. The chart, the lists, direct links and the
 * administration report all ask here, so they cannot disagree. The catalogue is asked every time; only the comparison
 * with the live schema is remembered for a while.
 */
@Service
public class FormAvailability {
    private static final Duration SOUND_FOR = Duration.ofMinutes(10);
    private static final Duration FAULTY_FOR = Duration.ofSeconds(30);

    private final FormCatalog catalog;
    private final List<FormBackend> backends;
    private final InstantSource time;
    private final Map<String, Checked> checked = new ConcurrentHashMap<>();

    private record Checked(String generation, HandlerProblem problem, Instant until) { }

    /** @param mismatch what the storage found, null when there is no storage or the comparison itself failed */
    private record Fault(HandlerProblem problem, StorageMismatch mismatch) { }

    /**
     * What opens a form or record.
     *
     * @param plan definition concerned, null when none is known. With a problem it must not be used, but its access rules
     *             still apply
     * @param problem null when {@code plan} can be used
     */
    public record Handler(FormPlan plan, HandlerProblem problem) {
        public HandlerState state() {
            return problem == null ? HandlerState.AVAILABLE : problem.state();
        }
    }

    @Autowired
    public FormAvailability(FormCatalog catalog, List<FormBackend> backends) {
        this(catalog, backends, InstantSource.system());
    }

    public FormAvailability(FormCatalog catalog, List<FormBackend> backends, InstantSource time) {
        this.catalog = catalog;
        this.backends = List.copyOf(backends);
        this.time = time;
    }

    /** What captures a new record of this form. */
    public Handler toStart(String formId) {
        Optional<FormPlan> plan = catalog.active(formId);
        if (plan.isPresent()) return checked(plan.get());
        return new Handler(catalog.current(formId).orElse(null),
                catalog.problem(formId).orElseGet(() -> HandlerProblem.of(HandlerState.MISSING, formId, null, "no installed package")));
    }

    /**
     * What opens a saved record.
     *
     * @param formKey form that wrote it, null when unknown
     * @param manifest release that wrote it, null for a record that no release has pinned
     */
    public Handler toRead(RecordRef ref, String formKey, String manifest) {
        if (manifest == null) return toRead(ref.source(), formKey);
        Handler handler = toReadRelease(formKey, manifest);
        return ref.source().equals(formKey) ? handler : reads(handler, ref.source());
    }

    /** What opens the records that one release wrote. */
    public Handler toReadRelease(String formKey, String manifest) {
        return release(formKey, manifest, catalog.presenter(manifest).or(() -> catalog.release(manifest)));
    }

    /** A versioned response must name the release that captured it, even when another may present it. */
    public Handler asRecorded(RecordRef ref, String formKey, String manifest) {
        if (manifest == null) return toRead(ref.source(), formKey);
        Handler handler = release(formKey, manifest, catalog.release(manifest));
        return ref.source().equals(formKey) ? handler : reads(handler, ref.source());
    }

    private Handler release(String formKey, String manifest, Optional<FormPlan> plan) {
        if (plan.isPresent()) return checked(plan.get());
        HandlerProblem problem = catalog.releaseProblem(manifest).orElse(null);
        // The release itself is not installed. A fault of the whole form explains more than that.
        if (problem == null && formKey != null) problem = catalog.problem(formKey).orElse(null);
        if (problem == null || problem.state() == HandlerState.MISSING) {
            boolean otherRelease = formKey != null && catalog.active(formKey).isPresent();
            problem = HandlerProblem.of(otherRelease ? HandlerState.RELEASE_MISSING : HandlerState.MISSING, formKey,
                    problem == null ? null : problem.label(), "release " + manifest);
        }
        return new Handler(null, problem);
    }

    /** What opens the records of one source that no release has pinned. */
    public Handler toRead(String source, String formKey) {
        Optional<FormPlan> reader = catalog.reader(source);
        if (reader.isPresent()) return reads(checked(reader.get()), source);
        HandlerProblem problem = catalog.sourceProblem(source).or(() -> formKey == null ? Optional.empty() : catalog.problem(formKey))
                .orElseGet(() -> HandlerProblem.of(HandlerState.MISSING, formKey, null, "no installed package for source " + source));
        return new Handler(problem.formId() == null ? null : catalog.current(problem.formId()).orElse(null), problem);
    }

    /** A form can claim a source that none of its presentations stores in. Its records would open as "no such record". */
    private static Handler reads(Handler handler, String source) {
        FormPlan plan = handler.plan();
        if (handler.problem() != null || source.equals(plan.readerFor(source).numbering())) return handler;
        return new Handler(plan, HandlerProblem.of(HandlerState.INVALID, plan.id(), plan.title(), "no presentation reads the source " + source));
    }

    /** Failure of a source as the chart and the report show it. */
    public static HandlerProblem failure(StorageMismatch mismatch, String formId, String label, String source) {
        boolean unavailable = mismatch.reason() == StorageMismatch.Reason.UNAVAILABLE;
        return HandlerProblem.of(unavailable ? HandlerState.STORAGE_UNAVAILABLE : HandlerState.STORAGE_MISMATCH, formId, label,
                (source == null ? "" : source + ": ") + mismatch.reason() + " " + mismatch.getMessage());
    }

    /**
     * Whether a saved record can be changed with the presentation that shows it. {@link #toRead} compares only the first
     * presentation of a form with the database. With {@code STORAGE_MISMATCH} the record can still be shown when its answers were
     * read, but every save would be refused.
     *
     * @param shown {@code plan} or one of its alternates
     */
    public Handler toWrite(FormPlan plan, FormPlan shown) {
        if (plan.historical() != null && !plan.numbering().equals(shown.numbering())) {
            return new Handler(shown, HandlerProblem.of(HandlerState.STORAGE_MISMATCH, plan.id(), plan.title(),
                    "This installation writes shared revisions. Reconcile source " + shown.numbering() + " before editing its records."));
        }
        String key = shown.alternate() != null ? plan.manifest() + ' ' + shown.alternate()
                : plan.alternates().entrySet().stream().filter(older -> older.getValue() == shown).map(older -> plan.manifest() + ' ' + older.getKey())
                .findFirst().orElse(plan.manifest());
        return checked(shown, key);
    }

    /**
     * Older presentations that do not fit the database, for the administration report. New entries and all other records do not
     * need them, so the form itself stays available. The detail says whether the records of such a presentation cannot be opened,
     * or can be read and not changed. The latter has the state {@code AVAILABLE} when the site itself lets CARLOS only read the
     * source, because then nothing is wrong.
     */
    public List<HandlerProblem> olderPresentations(FormPlan plan) {
        var found = new ArrayList<HandlerProblem>();
        plan.alternates().forEach((key, older) -> {
            Fault fault = verify(older, FormBackend::verify);
            if (fault == null) return;
            Fault unreadable = fault.problem().state() == HandlerState.STORAGE_MISMATCH ? verify(older, FormBackend::verifyReadable) : fault;
            // What a site has to grant for reading is granted here, so only the right to save is missing.
            boolean chosen = unreadable == null && fault.mismatch().reason() == StorageMismatch.Reason.NOT_GRANTED;
            HandlerProblem problem = unreadable == null ? fault.problem() : unreadable.problem();
            found.add(HandlerProblem.of(chosen ? HandlerState.AVAILABLE : problem.state(), plan.id(), plan.title(), "the records of the presentation \"" + key + "\" "
                    + (unreadable == null ? "can be read, new versions cannot be saved: " : "cannot be opened: ") + (chosen ? fault.mismatch().getMessage() : problem.detail())));
        });
        return found;
    }

    private interface Check {
        void run(FormBackend backend, FormPlan plan) throws StorageMismatch;
    }

    private Handler checked(FormPlan plan) {
        return checked(plan, plan.manifest());
    }

    /** @param key tells the presentations of one release apart */
    private Handler checked(FormPlan plan, String key) {
        Instant now = time.instant();
        Checked last = checked.get(key);
        if (last == null || !last.until().isAfter(now) || !last.generation().equals(catalog.generation())) {
            Fault fault = verify(plan, FormBackend::verify);
            last = new Checked(catalog.generation(), fault == null ? null : fault.problem(), now.plus(fault == null ? SOUND_FOR : FAULTY_FOR));
            checked.values().removeIf(entry -> !entry.until().isAfter(now));
            checked.put(key, last);
        }
        return new Handler(plan, last.problem());
    }

    private Fault verify(FormPlan plan, Check check) {
        try {
            FormBackend backend = backends.stream().filter(candidate -> candidate.supports(plan)).findFirst().orElse(null);
            if (backend == null) return new Fault(HandlerProblem.of(HandlerState.UNSUPPORTED, plan.id(), plan.title(), "no storage for " + plan.storage().backend()), null);
            check.run(backend, plan);
            return null;
        } catch (StorageMismatch mismatch) {
            return new Fault(failure(mismatch, plan.id(), plan.title(), null), mismatch);
        } catch (RuntimeException failure) {
            // The cause can quote a statement; the class name is enough to look for it in the database log.
            return new Fault(HandlerProblem.of(HandlerState.STORAGE_UNAVAILABLE, plan.id(), plan.title(), failure.getClass().getSimpleName()), null);
        }
    }
}
