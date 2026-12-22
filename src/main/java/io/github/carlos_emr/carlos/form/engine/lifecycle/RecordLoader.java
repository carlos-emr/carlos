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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.availability.FormAvailability;
import io.github.carlos_emr.carlos.form.engine.availability.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.RecordSummary;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Finds saved records together with the exact definition that shows them, and answers who may see or change them. */
@Service
public class RecordLoader {
    private final FormCatalog catalog;
    private final FormAvailability availability;
    private final FormAccess access;
    private final FormHistory history;
    private final RecordDirectory directory;
    private final List<FormBackend> backends;
    private final SecurityInfoManager security;
    private final MessageComposer messages;

    public RecordLoader(FormCatalog catalog, FormAvailability availability, FormAccess access, FormHistory history, RecordDirectory directory,
                        List<FormBackend> backends, SecurityInfoManager security, MessageComposer messages) {
        this.catalog = catalog;
        this.availability = availability;
        this.access = access;
        this.history = history;
        this.directory = directory;
        this.backends = List.copyOf(backends);
        this.security = security;
        this.messages = messages;
    }

    /**
     * @param writable the user may save a new revision of it
     * @param problem sentence for the clinician when this release can only be read, null otherwise
     */
    record Loaded(FormPlan plan, StoredRecord record, boolean writable, String problem) { }

    /**
     * The rights that every request on a chart needs. A refused chart locks the session as everywhere in CARLOS.
     *
     * @throws SecurityException without them
     */
    void requireAccess(LoggedInInfo user, int demographicNo, String right) {
        Editors.account(user);
        if (demographicNo <= 0) throw new SecurityException("missing required sec object (_demographic)");
        String patient = Integer.toString(demographicNo);
        PatientRecordAccess.require(security, user, patient, "_demographic", SecurityInfoManager.READ);
        PatientRecordAccess.require(security, user, patient, "_form", SecurityInfoManager.READ);
        if (!SecurityInfoManager.READ.equals(right)) PatientRecordAccess.require(security, user, patient, "_form", right);
    }

    /** What captures a new record. */
    Loaded forNewRecord(LoggedInInfo user, int demographicNo, String formId) throws FormRefusal {
        FormPlan plan = usable(availability.toStart(formId), user);
        FormAccess.Chart rights = access.chart(user, demographicNo);
        if (!rights.mayList(plan.registration().access())) throw denied(user);
        return new Loaded(plan, null, rights.mayWrite(plan.registration().access(), null), null);
    }

    /** The newest record of this form that the user may see, empty when there is none. */
    Optional<HistoryEntry> latest(LoggedInInfo user, int demographicNo, String formId) throws FormRefusal {
        try {
            return history.records(user, demographicNo, formId).stream().findFirst();
        } catch (HistoryUnavailable unavailable) {
            throw refusal(unavailable.problem(), user);
        }
    }

    /**
     * One saved record.
     *
     * @param source source key, null for the numbering of the form itself
     * @throws FormRefusal {@code NOT_FOUND} also for a record of another patient or another form
     */
    Loaded load(LoggedInInfo user, int demographicNo, String formId, String source, int id) throws FormRefusal {
        RecordSummary summary = summary(demographicNo, formId, source, id, user);
        FormPlan plan = usable(availability.toRead(summary.ref(), summary.formKey(), summary.manifest()), user);
        if (!plan.id().equals(formId)) throw notFound(user);
        FormAccess.Chart rights = access.chart(user, demographicNo);
        Registration.Access rule = plan.registration().access();
        Optional<HistorySource> described = directory.source(summary.ref().source());
        StoredRecord record = read(plan, demographicNo, summary.ref(), user);
        if (!rights.mayRead(rule, record.author()) || described.isPresent() && !rights.mayRead(described.get().access(), record.author())) throw denied(user);
        FormPlan shown = presentation(plan, record, user);
        if (shown != plan) record = read(shown, demographicNo, summary.ref(), user);
        String problem = onlyReadable(plan, user).orElse(null);
        return new Loaded(shown, record, problem == null && rights.mayWrite(rule, record.author()), problem);
    }

    /**
     * Why nothing can be saved with a release although its records can be read. It was withdrawn, or the site has two
     * packages that claim the same records.
     */
    Optional<String> onlyReadable(FormPlan plan, LoggedInInfo user) {
        return catalog.releaseProblem(plan.manifest()).map(problem -> problem.in(user.getLocale(), plan.title()).clinical());
    }

    /** @throws FormRefusal when an editor that is still open belongs to a release with which nothing can be saved */
    void requireUsable(FormPlan plan, LoggedInInfo user, String language) throws FormRefusal {
        Optional<String> problem = onlyReadable(plan, user);
        if (problem.isPresent()) throw new FormRefusal(Code.UNAVAILABLE, messages.engine(language, "refusal.release") + " " + problem.get());
    }

    /** Checked again inside the transaction of a save, with the author of the locked record. */
    boolean mayWrite(LoggedInInfo user, int demographicNo, FormPlan plan, StoredRecord base) {
        FormAccess.Chart rights = access.chart(user, demographicNo);
        String author = base == null ? null : base.author();
        if (!rights.mayWrite(plan.registration().access(), author)) return false;
        return base == null || directory.source(base.ref().source()).map(source -> rights.mayRead(source.access(), author)).orElse(true);
    }

    FormBackend backend(FormPlan plan) {
        return backends.stream().filter(candidate -> candidate.supports(plan)).findFirst()
                .orElseThrow(() -> new IllegalStateException("No storage for form " + plan.id()));
    }

    /** Newest revision that a later save must not overlook, null when a new record has nothing to compare with. */
    RecordRef newest(FormPlan plan, int demographicNo, StoredRecord record) {
        if (record != null) return backend(plan).newest(plan, demographicNo, record.ref());
        return plan.registration().longitudinal() ? backend(plan).latest(plan, demographicNo).map(StoredRecord::ref).orElse(null) : null;
    }

    private RecordSummary summary(int demographicNo, String formId, String source, int id, LoggedInInfo user) throws FormRefusal {
        FormPlan active = availability.toStart(formId).plan();
        String key = source != null ? source : active != null && active.storage().source() != null ? active.storage().source() : formId;
        var ref = new RecordRef(key, id);
        // A record that the engine wrote also has a row in its source; only the engine knows the release.
        Optional<RecordSummary> engine = directory.engineRecords(demographicNo).stream().filter(record -> record.ref().equals(ref)).findFirst();
        if (engine.isPresent()) return engine.get();
        Optional<HistorySource> described = directory.source(key);
        if (described.isEmpty()) throw notFound(user);
        try {
            return directory.sourceRecords(described.get(), demographicNo).stream().filter(record -> record.ref().equals(ref)).findFirst()
                    .orElseThrow(() -> notFound(user));
        } catch (StorageMismatch mismatch) {
            throw refusal(FormAvailability.failure(mismatch, formId, described.get().label(), key), user);
        }
    }

    private StoredRecord read(FormPlan plan, int demographicNo, RecordRef ref, LoggedInInfo user) throws FormRefusal {
        return backend(plan).read(plan, demographicNo, ref).filter(record -> record.demographicNo() == demographicNo).orElseThrow(() -> notFound(user));
    }

    /** An alternate only for a verified origin that the package names; the primary definition otherwise. */
    private FormPlan presentation(FormPlan plan, StoredRecord record, LoggedInInfo user) {
        for (Registration.Presentation presentation : plan.registration().presentations()) {
            FormPlan alternate = plan.alternates().get(presentation.alternate());
            if (alternate == null || !presentation.origins().contains(record.origin())) continue;
            var known = new FormContext.Known(plan, record.answers(), Map.of(), Map.of(), Map.of(), FormContext.record(record, true, null), null,
                    ZoneId.systemDefault(), messages.language(plan, user.getLocale()), new WorkLimit());
            if (presentation.when() == null || Boolean.TRUE.equals(presentation.when().evaluate(new FormContext(known, new AnswerState(record.answers()))))) {
                return alternate;
            }
        }
        return plan;
    }

    private FormPlan usable(FormAvailability.Handler handler, LoggedInInfo user) throws FormRefusal {
        if (handler.problem() != null) throw refusal(handler.problem(), user);
        return handler.plan();
    }

    private static FormRefusal refusal(HandlerProblem problem, LoggedInInfo user) {
        return new FormRefusal(Code.UNAVAILABLE, problem.in(user.getLocale(), problem.label()).clinical());
    }

    FormRefusal notFound(LoggedInInfo user) {
        return new FormRefusal(Code.NOT_FOUND, messages.engine(language(user), "refusal.notFound"));
    }

    FormRefusal denied(LoggedInInfo user) {
        return new FormRefusal(Code.DENIED, messages.engine(language(user), "refusal.denied"));
    }

    static String language(LoggedInInfo user) {
        return user.getLocale() == null ? "en" : user.getLocale().toLanguageTag();
    }
}
