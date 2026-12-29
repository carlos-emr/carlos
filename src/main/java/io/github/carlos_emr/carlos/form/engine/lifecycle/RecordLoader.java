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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.availability.FormAvailability;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
    private final ProviderDao providers;
    private final MessageComposer messages;

    public RecordLoader(FormCatalog catalog, FormAvailability availability, FormAccess access, FormHistory history, RecordDirectory directory,
                        List<FormBackend> backends, SecurityInfoManager security, ProviderDao providers, MessageComposer messages) {
        this.catalog = catalog;
        this.availability = availability;
        this.access = access;
        this.history = history;
        this.directory = directory;
        this.backends = List.copyOf(backends);
        this.security = security;
        this.providers = providers;
        this.messages = messages;
    }

    /**
     * @param writable the user may save a new revision of it
     * @param problem sentence for the clinician when the record can only be read because of its release or its storage, null otherwise
     */
    record Loaded(FormPlan plan, StoredRecord record, boolean writable, String problem) { }

    /**
     * The record that a reader would find first, when that is another one than the opened one.
     *
     * @param date null together with {@code author} and {@code url} when the user may not see that record
     */
    record Newer(RecordRef ref, LocalDate date, String author, String url) {
        String sentence(MessageComposer messages, String language, String key) {
            if (date == null) return messages.engine(language, key + "Hidden");
            return messages.engine(language, key, date, author == null ? messages.engine(language, "value.unknownPerson") : author);
        }
    }

    /** @param merged newest record of a chart that was merged with this one, when it is newer than {@code own}; null otherwise */
    record Latest(HistoryEntry own, HistoryEntry merged) { }

    /**
     * The rights that every request on a chart needs. A refused chart locks the session as everywhere in CARLOS.
     *
     * @param object security object that opens the form
     * @throws SecurityException without them
     */
    void requireAccess(LoggedInInfo user, int demographicNo, String object, String right) {
        Editors.account(user);
        if (demographicNo <= 0) throw new SecurityException("missing required sec object (_demographic)");
        String patient = Integer.toString(demographicNo);
        PatientRecordAccess.require(security, user, patient, "_demographic", SecurityInfoManager.READ);
        PatientRecordAccess.require(security, user, patient, object, SecurityInfoManager.READ);
        if (!SecurityInfoManager.READ.equals(right)) PatientRecordAccess.require(security, user, patient, object, right);
    }

    /** Security object that opens a form before its record is known. The release that shows the record is asked again. */
    String right(String formId) {
        return catalog.current(formId).map(FormPlan::right).orElse(Registration.FORM);
    }

    /** What captures a new record. */
    Loaded forNewRecord(LoggedInInfo user, int demographicNo, String formId) throws FormRefusal {
        FormAvailability.Handler handler = availability.toStart(formId);
        FormAccess.Chart rights = access.chart(user, demographicNo);
        // Before the state of the package: who may not know the form does not need to know what is wrong with it.
        if (handler.plan() != null && !mayList(rights, handler.plan())) throw hidden(user);
        if (handler.problem() != null && handler.problem().state() == HandlerState.MISSING) throw notFound(user);
        FormPlan plan = usable(handler, user);
        return new Loaded(plan, null, rights.mayWrite(plan, null), null);
    }

    private boolean mayList(FormAccess.Chart rights, FormPlan plan) {
        return rights.mayList(plan) && rights.mayList(sourceRule(plan.numbering()), plan.right());
    }

    /** Restrictions of the site for the records of one source, null when it has none. */
    private HistorySource.Access sourceRule(String source) {
        return directory.source(source).map(HistorySource::access).orElse(null);
    }

    /** The newest record of this form in this chart that the user may see, and a newer one of a merged chart. */
    Latest latest(LoggedInInfo user, int demographicNo, String formId) throws FormRefusal {
        try {
            List<HistoryEntry> entries = history.records(user, demographicNo, formId);
            HistoryEntry own = entries.stream().filter(entry -> entry.demographicNo() == demographicNo).findFirst().orElse(null);
            HistoryEntry merged = entries.stream().filter(entry -> entry.demographicNo() != demographicNo).findFirst().orElse(null);
            boolean newer = merged != null && (own == null || merged.edited() != null && (own.edited() == null || merged.edited().isAfter(own.edited())));
            return new Latest(own, newer ? merged : null);
        } catch (HistoryUnavailable unavailable) {
            throw refusal(unavailable.problem(), user);
        }
    }

    /**
     * One saved record.
     *
     * @param source source key, null for the numbering of the form itself
     * @throws FormRefusal {@code NOT_FOUND} also for a record of another patient or another form, and for one that a rule hides
     */
    Loaded load(LoggedInInfo user, int demographicNo, String formId, String source, int id) throws FormRefusal {
        return load(user, demographicNo, formId, summary(demographicNo, formId, source, id, user), false);
    }

    /** Preserve the writing release even if the operator approved another release to present these records. */
    Loaded asRecorded(LoggedInInfo user, int demographicNo, String formId, String source, int id) throws FormRefusal {
        return load(user, demographicNo, formId, summary(demographicNo, formId, source, id, user), true);
    }

    private Loaded load(LoggedInInfo user, int demographicNo, String formId, RecordSummary summary, boolean asRecorded) throws FormRefusal {
        FormAvailability.Handler handler = asRecorded ? availability.asRecorded(summary.ref(), summary.formKey(), summary.manifest())
                : availability.toRead(summary.ref(), summary.formKey(), summary.manifest());
        FormAccess.Chart rights = access.chart(user, demographicNo);
        HistorySource.Access site = sourceRule(summary.ref().source());
        String right = handler.plan() == null ? Registration.FORM : handler.plan().right();
        if (!rights.mayRead(site, right, summary.author()) || handler.plan() != null && !rights.mayRead(handler.plan(), summary.author())) throw hidden(user);
        FormPlan plan = usable(handler, user);
        if (!plan.id().equals(formId)) throw notFound(user);
        FormPlan reader = FormPlan.readerFor(plan, summary.ref().source());
        StoredRecord record = read(reader, demographicNo, summary.ref(), user);
        if (!rights.mayRead(plan, record.author()) || !rights.mayRead(site, right, record.author())) throw hidden(user);
        FormPlan shown = presentation(plan, reader, record, user);
        if (shown != reader) record = read(shown, demographicNo, summary.ref(), user);
        if (asRecorded && summary.manifest() != null && !summary.manifest().equals(record.manifest())) throw notFound(user);
        FormAvailability.Handler saving = availability.toWrite(plan, shown);
        // Whoever corrected the record would only learn at the save that nothing can be saved.
        boolean isFixed = saving.state() == HandlerState.STORAGE_MISMATCH;
        if (!isFixed) usable(saving, user);
        String problem = onlyReadable(plan, user).orElseGet(() -> isFixed ? messages.engine(messages.language(shown, user.getLocale()), "notice.storedReadOnly") : null);
        return new Loaded(shown, record, problem == null && rights.mayWrite(plan, record.author()), problem);
    }

    /**
     * The record that comes after this one: a later revision of the same record, or in a mapped source the newest record of
     * the patient. There, nobody can tell whether a row corrects an earlier one or is about another day.
     */
    Optional<Newer> newer(LoggedInInfo user, FormPlan plan, int demographicNo, StoredRecord record) {
        if (record == null) return Optional.empty();
        FormBackend backend = backend(plan);
        RecordRef ref = isMapped(plan) ? backend.latestRef(plan, demographicNo).orElse(record.ref())
                : backend.newest(plan, demographicNo, record.ref());
        return ref.equals(record.ref()) ? Optional.empty() : Optional.of(about(user, plan, demographicNo, ref));
    }

    /** The digest from the page is a precondition. The site policy alone selects the report, again at print time. */
    FormPlan correction(LoggedInInfo user, Loaded original, String digest) throws FormRefusal {
        StoredRecord record = original.record();
        if (record.manifest() == null || !original.plan().manifest().equals(record.manifest()) || record.edited() == null) throw notFound(user);
        FormPlan target = catalog.printCorrection(record.manifest()).filter(plan -> plan.manifest().equals(digest))
                .orElseThrow(() -> new FormRefusal(Code.STALE, messages.engine(language(user), "refusal.correction")));
        if (!mayRead(user, record.demographicNo(), target, record)) throw hidden(user);
        return target;
    }

    /** A record that somebody has saved since a new one was opened. The new one does not contain it, and would hide it from who opens the newest. */
    Optional<Newer> since(LoggedInInfo user, FormPlan plan, int demographicNo, RecordRef newest) {
        RecordRef now = newest(plan, demographicNo, null);
        return now == null || now.equals(newest) ? Optional.empty() : Optional.of(about(user, plan, demographicNo, now));
    }

    private Newer about(LoggedInInfo user, FormPlan plan, int demographicNo, RecordRef ref) {
        StoredRecord found = backend(plan).read(plan, demographicNo, ref).orElse(null);
        if (found == null || !mayRead(user, demographicNo, plan, found)) return new Newer(ref, null, null, null);
        LocalDateTime edited = found.edited() == null ? found.created() : found.edited();
        String author = found.author() == null || found.author().isBlank() ? null : providers.getProviderName(found.author());
        return new Newer(ref, edited == null ? null : edited.toLocalDate(), author == null || author.isBlank() ? null : author,
                address(user, demographicNo, plan.id(), ref));
    }

    /** Address with which the chart opens a record, null when it is not in the list. */
    private String address(LoggedInInfo user, int demographicNo, String formId, RecordRef ref) {
        try {
            return history.records(user, demographicNo, formId).stream().filter(entry -> entry.ref().equals(ref)).map(HistoryEntry::url).findFirst().orElse(null);
        } catch (HistoryUnavailable _) {
            return null;
        }
    }

    static boolean isMapped(FormPlan plan) {
        return plan.storage().backend() == Storage.Backend.MAPPED;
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

    /** The restrictions of the package and of the site for a record, or for a new one when it is null. */
    boolean mayRead(LoggedInInfo user, int demographicNo, FormPlan plan, StoredRecord record) {
        FormAccess.Chart rights = access.chart(user, demographicNo);
        if (record == null) return mayList(rights, plan);
        return rights.mayRead(plan, record.author()) && rights.mayRead(sourceRule(record.ref().source()), plan.right(), record.author());
    }

    /** Checked again inside the transaction of a save, with the author of the locked record. */
    boolean mayWrite(LoggedInInfo user, int demographicNo, FormPlan plan, StoredRecord base) {
        return access.chart(user, demographicNo).mayWrite(plan, base == null ? null : base.author())
                && mayRead(user, demographicNo, plan, base);
    }

    FormBackend backend(FormPlan plan) {
        return backends.stream().filter(candidate -> candidate.supports(plan)).findFirst()
                .orElseThrow(() -> new IllegalStateException("No storage for form " + plan.id()));
    }

    /** Newest revision that a later save must not overlook. For a new record it is the newest record of the form, null when there is none. */
    RecordRef newest(FormPlan plan, int demographicNo, StoredRecord record) {
        return record != null ? backend(plan).newest(plan, demographicNo, record.ref()) : backend(plan).latestRef(plan, demographicNo).orElse(null);
    }

    private RecordSummary summary(int demographicNo, String formId, String source, int id, LoggedInInfo user) throws FormRefusal {
        FormPlan active = availability.toStart(formId).plan();
        String key = source != null ? source : active != null ? active.numbering() : formId;
        var ref = new RecordRef(key, id);
        // A record that the engine wrote also has a row in its source; only the engine knows the release.
        Optional<RecordSummary> engine = directory.engineRecord(demographicNo, ref);
        if (engine.isPresent()) return engine.get();
        Optional<HistorySource> described = directory.source(key);
        if (described.isEmpty()) throw notFound(user);
        if (!access.chart(user, demographicNo).mayList(described.get().access(), active == null ? Registration.FORM : active.right())) throw hidden(user);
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
    private FormPlan presentation(FormPlan plan, FormPlan reader, StoredRecord record, LoggedInInfo user) {
        for (Registration.Presentation presentation : plan.registration().presentations()) {
            FormPlan alternate = plan.alternates().get(presentation.alternate());
            if (alternate == null || !presentation.origins().contains(record.origin()) || !alternate.numbering().equals(reader.numbering())) continue;
            var known = new FormContext.Known(plan, record.answers(), Map.of(), Map.of(), Map.of(), FormContext.record(plan, record, true, null), null,
                    ZoneId.systemDefault(), messages.language(plan, user.getLocale()), Set.of(), new WorkLimit());
            if (presentation.when() == null || Boolean.TRUE.equals(presentation.when().evaluate(new FormContext(known, new AnswerState(record.answers()))))) {
                return alternate;
            }
        }
        return reader;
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

    private FormRefusal hidden(LoggedInInfo user) {
        return FormRefusal.hidden(messages.engine(language(user), "refusal.notFound"));
    }

    FormRefusal denied(LoggedInInfo user) {
        return new FormRefusal(Code.DENIED, messages.engine(language(user), "refusal.denied"));
    }

    static String language(LoggedInInfo user) {
        return user.getLocale() == null ? "en" : user.getLocale().toLanguageTag();
    }
}
