/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.summary;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.UUID;
import java.util.function.IntFunction;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Saved AI summaries of single documents: the one place that seals, opens, checks rights, audits and withdraws them.
 *
 * <p>A saved summary is shown only when it is current for its exact key (the document's present bytes and the
 * present pipeline), the viewer may read the document's patient, and the row still belongs to the document's present
 * owner; otherwise it reads as absent and the clinician makes a fresh one. Deleting or moving a document, a change to
 * its bytes, or the patient's opt-out hard-deletes the rows.</p>
 *
 * <p>Saving re-checks everything inside one transaction with the document's row and the patient's opt-out row
 * locked, so a save can never land after an opt-out, a move or a replacement that committed first. The audit trail
 * carries ids and counts, never summary text.</p>
 *
 * @since 2026-12-03
 */
@Service
public class SavedDocumentSummaryService {
    private static final Logger LOG = LogManager.getLogger(SavedDocumentSummaryService.class);
    /**
     * Saved summaries are off unless this is {@code true}: the Document Manager then neither reads nor saves them. The
     * patient opt-out is honoured either way ({@link #summariesRefused}). Turning it on also needs the keyring
     * ({@link SavedSummaryFileKeyringService#FILE_PROPERTY}) and the tables.
     */
    public static final String ENABLED_PROPERTY = "clinical_summary.saved.enabled";
    /** The provider recorded for a system action (a withdrawal the planner or a document event caused). */
    static final String SYSTEM_PROVIDER = "-1";
    static final String VIEW = "DocumentSummary.savedView";
    static final String APPROVE = "DocumentSummary.savedApprove";
    static final String WITHDRAW = "DocumentSummary.savedWithdraw";
    static final String OPT_OUT = "DocumentSummary.savedOptOut";
    static final String OPT_IN = "DocumentSummary.savedOptIn";

    private final SavedDocumentSummaryDao dao;
    private final SavedSummaryDocumentDao documents;
    private final SecurityInfoManager security;
    private final SavedSummaryKeyringService keyrings;
    /** Resolved when a withdrawal is announced, not at construction, so S3's listener beans need no start-up order. */
    private final Supplier<List<SavedSummaryWithdrawalListener>> listeners;
    private final Clock clock;
    /** The records merged with a record, itself included, ascending ({@link MergedRecordGroupResolver#group}). */
    private final IntFunction<SortedSet<Integer>> mergeGroup;

    @Autowired
    public SavedDocumentSummaryService(SavedDocumentSummaryDao dao, SavedSummaryDocumentDao documents,
            SecurityInfoManager security, SavedSummaryKeyringService keyrings,
            ObjectProvider<SavedSummaryWithdrawalListener> listeners, MergedRecordGroupResolver merged) {
        this(dao, documents, security, keyrings, () -> listeners.orderedStream().toList(), Clock.systemUTC(),
                merged::group);
    }

    SavedDocumentSummaryService(SavedDocumentSummaryDao dao, SavedSummaryDocumentDao documents, SecurityInfoManager security,
            SavedSummaryKeyringService keyrings, Supplier<List<SavedSummaryWithdrawalListener>> listeners, Clock clock,
            IntFunction<SortedSet<Integer>> mergeGroup) {
        this.dao = Objects.requireNonNull(dao);
        this.documents = Objects.requireNonNull(documents);
        this.security = Objects.requireNonNull(security);
        this.keyrings = Objects.requireNonNull(keyrings);
        this.listeners = Objects.requireNonNull(listeners);
        this.clock = Objects.requireNonNull(clock);
        this.mergeGroup = Objects.requireNonNull(mergeGroup);
    }

    /**
     * The saved summary current for {@code key}, opened, for a viewer who may read it; writes one view audit row when
     * one is shown.
     *
     * @return empty when there is none, it belongs to another patient than the document's present owner, the
     *     viewer may not read that patient's documents, or the patient opted out
     */
    @Transactional(readOnly = true)
    public Optional<SavedDocumentSummary> findCurrent(LoggedInInfo viewer, DocumentSummaryKey key) {
        return findCurrent(viewer, key, EnumSet.allOf(Origin.class));
    }

    /**
     * As {@link #findCurrent(LoggedInInfo, DocumentSummaryKey)}, showing only rows made by one of {@code shownOrigins}.
     * A route shows only what it could have made itself: the plain Document Manager page never shows a
     * {@link Origin#SCHEDULED} summary of a real patient, which only a reviewed route may present. A row of another
     * origin reads as empty, is not opened and writes no view audit row.
     */
    @Transactional(readOnly = true)
    public Optional<SavedDocumentSummary> findCurrent(LoggedInInfo viewer, DocumentSummaryKey key, Set<Origin> shownOrigins) {
        if (viewer == null || !security.hasPrivilege(viewer, "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        var stored = dao.findByKey(key);
        if (stored.isEmpty() || !shownOrigins.contains(stored.get().origin())) return Optional.empty();
        int patient = stored.get().demographicNo();
        if (!documents.currentOwner(key.documentNo()).map(owner -> owner == patient).orElse(false)
                || !security.hasPrivilege(viewer, "_edoc", "r", patient)
                || !security.isAllowedAccessToPatientRecord(viewer, patient)
                || summariesRefused(patient)) {
            return Optional.empty();
        }
        var opened = open(stored.get());
        LogAction.addLogSynchronous(viewer, VIEW, LogConst.CON_AI_DOCUMENT_SUMMARY, opened.id(), patient,
                "documentId=" + key.documentNo() + " approved=" + opened.approved());
        return Optional.of(opened);
    }

    /**
     * The key a summary of the document made now would be saved under: its present bytes, the patient's notice language
     * and the summarizer's own pipeline and model. Read before summarizing; {@link #saveDraft} re-checks it under lock.
     *
     * @return empty when the document is not the live document of {@code demographicNo}, or the summarizer's agent
     *     cannot name its model (the summary is then shown but not saved)
     */
    @Transactional(readOnly = true)
    public Optional<DocumentSummaryKey> currentKey(int documentNo, int demographicNo, DocumentSummaryService summarizer)
            throws java.io.IOException {
        var current = documents.read(documentNo);
        if (current.isEmpty() || current.get().demographicNo() != demographicNo) return Optional.empty();
        return summarizer.savedSummaryKey(documentNo, current.get().originalSha256(), current.get().noticeLanguage());
    }

    /**
     * A system check for the planner: which route made the row for exactly this key, empty when there is none. No text
     * is read and nothing is audited.
     */
    @Transactional(readOnly = true)
    public Optional<Origin> currentOrigin(DocumentSummaryKey key) {
        return dao.findByKey(key).map(row -> row.origin());
    }

    /**
     * Saves a draft summary of the document, once per key.
     *
     * @param key what it is current for; its source hash is the one the summary was made from
     * @param demographicNo the patient the caller saw the document under
     * @param origin who asked for it
     * @param requestedBy the clinician for {@link Origin#INTERACTIVE}, {@code null} for {@link Origin#SCHEDULED}
     * @return SAVED or EXISTING with the row, or a refusal when the patient opted out or the document changed
     * @throws IllegalArgumentException when the origin and requesting provider do not pair
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DocumentSummarySaveResult saveDraft(DocumentSummaryKey key, int demographicNo, Origin origin, String requestedBy,
            DraftPayload draft, TraceCounts traceCounts) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(origin, "origin").checkRequestedBy(requestedBy);
        Objects.requireNonNull(draft, "draft");
        Objects.requireNonNull(traceCounts, "traceCounts");
        // Lock order: the document, then the opt-out row; setOptedOut takes only the opt-out row, so no cycle.
        var current = documents.lockAndRead(key.documentNo());
        if (current.isEmpty() || current.get().demographicNo() != demographicNo
                || !current.get().originalSha256().equals(key.sourceSha256())) {
            return DocumentSummarySaveResult.refused(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED);
        }
        if (optedOutForUpdate(demographicNo)) {
            return DocumentSummarySaveResult.refused(DocumentSummarySaveResult.Outcome.REFUSED_OPTED_OUT);
        }
        var existing = dao.findByKey(key);
        if (existing.isPresent()) return existingResult(existing.get(), demographicNo);
        String id = UUID.randomUUID().toString();
        byte[] sealed = SavedSummaryEnvelope.seal(keyrings.keyring(), id, key, demographicNo,
                SavedSummaryEnvelope.Column.DRAFT, draft.bytes());
        var row = new SavedDocumentSummaryDao.StoredRow(id, key, demographicNo, origin, requestedBy, sealed, null, null, null,
                traceCounts.toJson(), clock.instant().getEpochSecond(), 0);
        if (!dao.insertIfAbsent(row)) {
            // A concurrent save of the same key committed first: it is the row, and this one was never written.
            return existingResult(dao.findByKey(key).orElseThrow(), demographicNo);
        }
        return DocumentSummarySaveResult.saved(open(row));
    }

    private DocumentSummarySaveResult existingResult(SavedDocumentSummaryDao.StoredRow row, int demographicNo) {
        // The key binds the exact bytes, and a move withdraws the rows, so another owner here means a withdrawal has
        // not yet run: never hand that row out.
        if (row.demographicNo() != demographicNo) {
            return DocumentSummarySaveResult.refused(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED);
        }
        return DocumentSummarySaveResult.existing(open(row));
    }

    /**
     * Records a clinician's approval of the reviewed text.
     *
     * @param expectedRowVersion the version the reviewer was shown
     * @return the approved row
     * @throws IllegalStateException when the row is gone, changed since it was shown, or no longer current for its
     *     document
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public SavedDocumentSummary approve(LoggedInInfo viewer, String summaryId, int expectedRowVersion, DraftPayload reviewed) {
        Objects.requireNonNull(reviewed, "reviewed");
        if (viewer == null || viewer.getLoggedInProviderNo() == null) throw new SecurityException("missing required sec object (_edoc)");
        var stored = dao.findById(summaryId).orElseThrow(() -> new IllegalStateException("The saved summary is gone"));
        int patient = stored.demographicNo();
        if (!security.hasPrivilege(viewer, "_edoc", "w", patient) || !security.isAllowedAccessToPatientRecord(viewer, patient)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        var current = documents.lockAndRead(stored.key().documentNo());
        if (current.isEmpty() || current.get().demographicNo() != patient
                || !current.get().originalSha256().equals(stored.key().sourceSha256())) {
            throw new IllegalStateException("The document changed since the summary was made");
        }
        long at = clock.instant().getEpochSecond();
        byte[] sealed = SavedSummaryEnvelope.seal(keyrings.keyring(), summaryId, stored.key(), patient,
                SavedSummaryEnvelope.Column.REVIEWED, reviewed.bytes());
        if (!dao.approve(summaryId, expectedRowVersion, sealed, viewer.getLoggedInProviderNo(), at)) {
            throw new IllegalStateException("The saved summary changed since it was shown");
        }
        LogAction.addLogSynchronous(viewer, APPROVE, LogConst.CON_AI_DOCUMENT_SUMMARY, summaryId, patient,
                "documentId=" + stored.key().documentNo());
        return open(dao.findById(summaryId).orElseThrow());
    }

    /** Hard-deletes every saved summary of the document. @return how many went */
    @Transactional
    public int withdrawForDocument(int documentNo, int demographicNo, SavedSummaryWithdrawalListener.Reason reason) {
        int removed = dao.deleteForDocument(documentNo);
        if (removed > 0) withdrawn(documentNo, demographicNo, reason, removed);
        return removed;
    }

    /** Ben's wording, shown wherever a summary route refuses an opted-out patient. */
    public static final String OPTED_OUT_MESSAGE = "AI summaries are turned off for this patient.";

    /** A route refusing an opted-out patient; pages show the localized opt-out wording for it, not "unavailable". */
    public static final class SummariesRefusedException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        public SummariesRefusedException() {
            super(OPTED_OUT_MESSAGE);
        }
    }

    /**
     * Whether every AI summary of this patient's documents must be refused: the plain and reviewed summary routes, and
     * chart-update proposals made from a document. Ben: the opt-out covers every summary. So it is read whether or not
     * {@link #ENABLED_PROPERTY} is on: switching saved summaries off must not summarise an opted-out patient again.
     *
     * <p>A record merged with others is refused when any record of its merge group opted out (Ben: either opt-out
     * wins); see {@link MergedRecordGroupResolver}.
     *
     * <p>Fails closed: before the migration nobody can have opted out ({@code false}); once the table exists, an
     * opt-out or a merge group that cannot be read counts as set. Never throws; logs the failure's class name only.
     */
    public boolean summariesRefused(int demographicNo) {
        try {
            return dao.optOutTableExists() && anyOptedOut(demographicNo);
        } catch (RuntimeException unreadable) {
            LOG.warn("The AI summary opt-out could not be read; refusing ({})", unreadable.getClass().getSimpleName());
            return true;
        }
    }

    /** @return {@code true} when {@link #ENABLED_PROPERTY} is {@code true} */
    public static boolean isEnabled() {
        return "true".equals(io.github.carlos_emr.CarlosProperties.getInstance().getProperty(ENABLED_PROPERTY, "false"));
    }

    /**
     * The hook the Document Manager calls when a document is deleted or moved to another patient: with the feature
     * off it touches nothing (the tables may not exist), otherwise as {@link #withdrawForDocument}. It joins the
     * caller's transaction, so a move and its withdrawal commit or roll back together.
     *
     * @param formerOwner the patient the document belonged to before the change
     * @return how many went
     */
    @Transactional
    public int withdrawDocumentIfEnabled(int documentNo, int formerOwner, SavedSummaryWithdrawalListener.Reason reason) {
        return isEnabled() ? withdrawForDocument(documentNo, formerOwner, reason) : 0;
    }

    /** Hard-deletes every saved summary of the patient. @return how many went */
    @Transactional
    public int withdrawForPatient(int demographicNo, SavedSummaryWithdrawalListener.Reason reason) {
        int removed = dao.deleteForPatient(demographicNo);
        if (removed > 0) withdrawn(null, demographicNo, reason, removed);
        return removed;
    }

    /** @return {@code true} when the patient, or a record merged with it, opted out of saved summaries */
    @Transactional(readOnly = true)
    public boolean optedOut(int demographicNo) {
        return anyOptedOut(demographicNo);
    }

    private boolean anyOptedOut(int demographicNo) {
        return mergeGroup.apply(demographicNo).stream().anyMatch(dao::optedOut);
    }

    /** Locks each record's opt-out row of the merge group, ascending, until the transaction ends. */
    private boolean optedOutForUpdate(int demographicNo) {
        boolean optedOut = false;
        // Every row is locked, not only up to the first opt-out, so the lock set does not depend on the data.
        for (int record : mergeGroup.apply(demographicNo)) optedOut |= dao.optedOutForUpdate(record);
        return optedOut;
    }

    /**
     * Sets or clears the patient's opt-out. Opting out deletes the patient's saved summaries in the same transaction;
     * one audit row records the change and how many rows went.
     *
     * <p>For a record merged with others the change is the merged record's (Ben: either opt-out wins): opting out
     * records it on this record and deletes the saved summaries of every record of the group; opting in clears every
     * record's opt-out, since one left on any of them would still refuse.
     *
     * <p>Ben's decisions (4 Dec 2026): the opt-out row is kept on the record it was set on only, so after an unmerge a
     * record no longer shares another record's opt-out; and the caller's access check on the record clicked covers the
     * deletes on every record of its group.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void setOptedOut(LoggedInInfo viewer, int demographicNo, boolean optOut) {
        if (viewer == null || viewer.getLoggedInProviderNo() == null
                || !security.hasPrivilege(viewer, "_demographic", "w", demographicNo)
                || !security.isAllowedAccessToPatientRecord(viewer, demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        var group = mergeGroup.apply(demographicNo);
        // One audit row per record of the group, each naming its own record (Ben, 4 Dec 2026): the change applies to
        // every one of them. `on` names the record the change was made on.
        String madeOn = " on=" + demographicNo;
        if (!optOut) {
            Map<Integer, Boolean> cleared = new LinkedHashMap<>();
            for (int record : group) cleared.put(record, dao.removeOptOut(record));
            if (cleared.containsValue(true)) {
                cleared.forEach((record, rowRemoved) -> LogAction.addLogSynchronous(viewer, OPT_IN,
                        LogConst.CON_AI_DOCUMENT_SUMMARY, null, record,
                        "optedOut=false cleared=" + (rowRemoved ? 1 : 0) + madeOn));
            }
            return;
        }
        dao.addOptOut(demographicNo, viewer.getLoggedInProviderNo(), clock.instant().getEpochSecond());
        // The opt-out row is now locked by this transaction, so a concurrent save of any record of the group, which
        // locks every group row (optedOutForUpdate), waits and then sees it.
        for (int record : group) {
            int gone = dao.deleteForPatient(record);
            if (gone > 0) notifyAfterCommit(null, record, SavedSummaryWithdrawalListener.Reason.PATIENT_OPTED_OUT);
            LogAction.addLogSynchronous(viewer, OPT_OUT, LogConst.CON_AI_DOCUMENT_SUMMARY, null, record,
                    "optedOut=true removed=" + gone + madeOn);
        }
    }

    private void withdrawn(Integer documentNo, int demographicNo, SavedSummaryWithdrawalListener.Reason reason, int removed) {
        // Asynchronous on purpose, unlike the clinician-driven rows (addLogSynchronous): a withdrawal is a system action
        // inside a document delete or move, and must not add an audit insert to that transaction or fail it.
        LogAction.addLog(SYSTEM_PROVIDER, WITHDRAW, LogConst.CON_AI_DOCUMENT_SUMMARY,
                documentNo == null ? null : Integer.toString(documentNo), null, Integer.toString(demographicNo),
                "reason=" + reason + " removed=" + removed);
        notifyAfterCommit(documentNo, demographicNo, reason);
    }

    private void notifyAfterCommit(Integer documentNo, int demographicNo, SavedSummaryWithdrawalListener.Reason reason) {
        Runnable notify = () -> {
            for (var listener : listeners.get()) {
                try {
                    listener.onWithdrawn(documentNo, demographicNo, reason);
                } catch (RuntimeException failure) {
                    LOG.warn("A saved-summary withdrawal listener failed ({})", failure.getClass().getSimpleName());
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    notify.run();
                }
            });
        } else {
            notify.run();
        }
    }

    private SavedDocumentSummary open(SavedDocumentSummaryDao.StoredRow row) {
        var keyring = keyrings.keyring();
        var key = row.key();
        // Every key field and the patient are bound into the tag, so a row whose clear columns were edited (to look
        // current under a new model, or to belong to another patient) fails here instead of being shown.
        var draft = new DraftPayload(new String(SavedSummaryEnvelope.open(keyring, row.summaryId(), key, row.demographicNo(),
                SavedSummaryEnvelope.Column.DRAFT, row.sealedDraft()), StandardCharsets.UTF_8));
        Optional<DraftPayload> reviewed = row.sealedReviewed() == null ? Optional.empty()
                : Optional.of(new DraftPayload(new String(SavedSummaryEnvelope.open(keyring, row.summaryId(), key,
                        row.demographicNo(), SavedSummaryEnvelope.Column.REVIEWED, row.sealedReviewed()), StandardCharsets.UTF_8)));
        return new SavedDocumentSummary(row.summaryId(), key, row.demographicNo(), row.origin(), row.requestedBy(), draft,
                reviewed, row.reviewedBy(), row.reviewedAtEpoch() == null ? null : Instant.ofEpochSecond(row.reviewedAtEpoch()),
                TraceCounts.fromJson(row.traceCounts()), Instant.ofEpochSecond(row.createdAtEpoch()), row.rowVersion());
    }
}
