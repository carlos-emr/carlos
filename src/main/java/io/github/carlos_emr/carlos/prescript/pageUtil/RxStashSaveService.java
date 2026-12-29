/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Checks the cards staged in a prescribing window against the page that asks to save them, and saves them
 * as one prescription. {@link RxWriteScriptController} and {@link RxViewScriptController} both save with it.
 */
@Service
class RxStashSaveService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Request fields that may differ between two posts of an unchanged form: cache busting, the
     * session's CSRF token, the Save / Save And Print cleanup flag and the drug search box. None
     * is stored by a save, so none belongs to the evidence of what a save stored.
     */
    private static final Set<String> RECEIPT_TRANSPORT_FIELDS = Set.of("rand", "CSRF-TOKEN", "clearSaved", "searchString");
    /**
     * SearchDrug3's search-filter radios, posted with its cards but never read by its save. The
     * legacy form's {@code method} is the drug's own method, so there it stays part of the content.
     */
    private static final Set<String> SEARCH_FILTER_FIELDS = Set.of("method", "wildcard");
    /** Medication audit-log content prefix, followed by the drug id. */
    private static final String AUDIT_DRUG_ID = "drugid=";

    private final RxManager rxManager;
    private final RxSubmissionReceiptService rxSubmissionReceiptService;
    private final PlatformTransactionManager platformTransactionManager;
    private final RxSourceVersionValidator rxSourceVersionValidator;
    private final DrugDao drugDao;
    private final PartialDateDao partialDateDao;
    private final DrugReasonDao drugReasonDao;

    RxStashSaveService(RxManager rxManager, RxSubmissionReceiptService rxSubmissionReceiptService,
            PlatformTransactionManager platformTransactionManager, RxSourceVersionValidator rxSourceVersionValidator,
            DrugDao drugDao, PartialDateDao partialDateDao, DrugReasonDao drugReasonDao) {
        this.rxManager = rxManager;
        this.rxSubmissionReceiptService = rxSubmissionReceiptService;
        this.platformTransactionManager = platformTransactionManager;
        this.rxSourceVersionValidator = rxSourceVersionValidator;
        this.drugDao = drugDao;
        this.partialDateDao = partialDateDao;
        this.drugReasonDao = drugReasonDao;
    }

    /**
     * Evidence of what this request asks to store, for the draft it names.
     * The receipt token identifies the rendered cards only: a card edited after a lost
     * reply is posted with the same revisions as the save that consumed them, and must not be
     * answered as a replay of that save.
     *
     * @param draftToken the submitted draft's receipt token, possibly {@code null}
     * @param legacyForm whether the full-page form posted the draft, not the cards of SearchDrug3
     * @return the content token, or {@code null} without a draft token
     */
    static String submittedContentToken(HttpServletRequest request, String draftToken, boolean legacyForm) {
        if (draftToken == null) return null;
        Map<String, String[]> fields = new TreeMap<>();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (RECEIPT_TRANSPORT_FIELDS.contains(name) || !legacyForm && SEARCH_FILTER_FIELDS.contains(name)) continue;
            fields.put(name, request.getParameterValues(name));
        }
        return RxSubmissionReceiptService.contentFingerprint(draftToken, fields);
    }

    /** Validates the complete workspace rendered by a legacy save or preview form. Call under its lock. */
    boolean validateRenderedStash(HttpServletRequest request, HttpServletResponse response, RxSessionBean bean,
            boolean legacyForm) throws IOException {
        List<String> keys = renderedDraftKeys(request);
        if (keys.isEmpty()) {
            RxSaveRefusals.refuseStaleStash(response);
            return false;
        }
        return validateSubmittedStash(request, response, bean, keys, keys.size(), legacyForm);
    }

    /** The staged cards the submitted page showed, by the revision field each of them carries. */
    static List<String> renderedDraftKeys(HttpServletRequest request) {
        List<String> keys = new ArrayList<>();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (name.startsWith("draftRevision_")) {
                keys.add(name.substring("draftRevision_".length()));
            }
        }
        return keys;
    }

    /**
     * Validates both workspace revision/acknowledgement and clinical direction save blockers
     * before direct persistence paths ({@link RxViewScriptController} and
     * {@link RxWriteScriptController#saveDrug}) write the staged cards without re-parsing submitted form text,
     * formatting direction blocker refusals as HTML alerts for browser page views or JSON for AJAX callers.
     *
     * @param bean         RxSessionBean the locked patient workspace
     * @param legacyForm   whether the full-page form asked, not the cards of SearchDrug3
     * @param htmlResponse boolean {@code true} for HTML page/form responses, {@code false} for JSON responses
     * @return boolean {@code true} when every staged card is safe to persist
     * @throws IOException if writing an error response fails
     */
    boolean validateStashForDirectPersist(HttpServletRequest request, HttpServletResponse response, RxSessionBean bean,
            boolean legacyForm, boolean htmlResponse) throws IOException {
        if (!validateRenderedStash(request, response, bean, legacyForm)) return false;
        for (int i = 0; i < bean.getStashSize(); i++) {
            RxPrescriptionData.Prescription card = bean.getStashItem(i);
            if (card == null || card.isCustomNote()) continue;
            try {
                card.requireOrderedDose();
                PrescriptionDispensingFooter.requireConsistentDispensing(card.getSpecial(), card.getRecordedQuantity(),
                        card.getRecordedUnitName(), card.getRecordedRepeat());
            } catch (PrescriptionDispensingFooter.ConflictingInstructionsException conflict) {
                RxSaveRefusals.reportDispensingConflict(response, conflict);
                return false;
            } catch (Drug.InvalidDoseRangeException invalid) {
                RxSaveRefusals.reportInvalidDoseRange(request, response, htmlResponse);
                return false;
            }
            if (card.isUnchangedIssuedRenewal()) continue;
            String blocker = StagedSigNoticeFormatter.saveBlockerMessage(RxUtil.trimSpecial(card), card, request);
            if (blocker != null) {
                if (htmlResponse) {
                    RxSaveRefusals.reportLegacyHtmlError(request, response, HttpServletResponse.SC_BAD_REQUEST, blocker);
                } else {
                    RxSaveRefusals.reportDirectionClarification(response, blocker);
                }
                return false;
            }
        }
        return true;
    }

    /**
     * Checks the whole submitted card set before any draft is changed. A missing form field is
     * not a close: another window may have staged that card after this form was rendered.
     * Explicit close requests remove cards from the shared stash before acknowledging the UI.
     * Called while holding the bean monitor, together with the subsequent updates and save.
     */
    boolean validateSubmittedStash(HttpServletRequest request, HttpServletResponse response, RxSessionBean bean,
            List<String> submittedKeys, int renderedCount, boolean legacyForm) throws IOException {
        for (var card : bean.getStash()) {
            String pending = card.getPendingSubmission();
            if (pending == null) continue;
            LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (info == null) throw new SecurityException("missing required sec object (_rx)");
            var receipt = rxSubmissionReceiptService
                    .find(info.getLoggedInProviderNo(), bean.getDemographicNo(), pending);
            if (receipt != null && "SAVED".equals(receipt.outcome())) {
                // Retire consumed cards permanently, preserving another window's new drafts.
                bean.retirePendingCards(pending);
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                if (legacyForm) {
                    RxSaveRefusals.reportLegacyRecovery(request, response, "oscarRx.draftReviewRequired");
                    return false;
                }
                response.setContentType("application/json");
                OBJECT_MAPPER.writeValue(response.getWriter(), Map.of("error", "RX_DRAFT_REVIEW_REQUIRED"));
                return false;
            }
            // It waits on a save whose outcome is not yet known.
            RxSaveRefusals.reportReceipt(request, response, legacyForm,
                    receipt == null ? new RxSubmissionReceiptService.Receipt(null, "PENDING") : receipt, false, null);
            return false;
        }
        Set<Integer> submittedIndexes = new HashSet<>();
        for (String key : submittedKeys) {
            try {
                int index = bean.getIndexFromRx(Integer.parseInt(key));
                if (index >= 0) {
                    RxPrescriptionData.Prescription card = bean.getStashItem(index);
                    String[] revisions = request.getParameterValues("draftRevision_" + key);
                    if (revisions == null || revisions.length != 1
                            || !card.getDraftRevision().equals(revisions[0])) {
                        RxSaveRefusals.refuseStaleStash(response);
                        return false;
                    }
                    if (!matchesCalculationAcknowledgement(request, card, key)) {
                        RxSaveRefusals.refuseStaleStash(response);
                        return false;
                    }
                    submittedIndexes.add(index);
                }
            } catch (NumberFormatException _) {
                // A closed or malformed drug-name key does not name a current staged card.
                // The original request token is retained for the exact replay identity.
            }
        }
        if (submittedIndexes.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        // Each match above consumed one distinct draftRevision field. Check both directions:
        // a card closed in another tab still appears in the submitting tab's rendered set.
        // Legacy forms can also include leftover drugName fields without a card revision.
        if (submittedIndexes.size() != bean.getStashSize() || submittedIndexes.size() != renderedCount) {
            RxSaveRefusals.refuseStaleStash(response);
            return false;
        }
        return true;
    }

    /** Whether the page showed the result of the card's latest calculation. */
    static boolean matchesCalculationAcknowledgement(HttpServletRequest request,
            RxPrescriptionData.Prescription card, String key) {
        String[] acknowledgements = request.getParameterValues("calculationAck_" + key);
        int sequence = card.getCalculationSequence();
        return acknowledgements == null ? sequence == 0
                : acknowledgements.length == 1 && Integer.toString(sequence).equals(acknowledgements[0]);
    }

    /** A save that wrote nothing that counts, or whose outcome is not known. */
    static final class PrescriptionSaveException extends RuntimeException {
        PrescriptionSaveException(Throwable cause) {
            super("Prescription save did not complete; review the chart before retrying", cause);
        }
    }

    /**
     * Persists the stash as one prescription and settles its re-prescriptions: every staged item
     * is written under the new script, the sources whose replacement was just written are
     * archived as REPRESCRIBED, and the ReRx list is cleared so a later save cannot archive them
     * again. Every path that writes the stash (updateSaveAllDrugs, updateAndPrint and the
     * write-script fallback in RxViewScriptController) goes through here, so the ReRx invariant -- a
     * source is archived exactly when its replacement is saved -- holds on all of them (#3908).
     * Runs under the bean's monitor: a card closed from another window of the same patient
     * mid-save can neither shift the indexes being written nor be half-saved.
     *
     * @param request      the save; it receives {@code scriptId}, or what is known about a failed save
     * @param loggedInInfo the prescriber
     * @param bean         the patient's Rx bean, already authorised for write and non-empty
     * @param legacyForm   whether the full-page form asked, not the cards of SearchDrug3
     * @return the new script id, or null when no staged cards remain
     */
    // The shared session bean is the lock used by all synchronized stash accessors. A separate
    // action-local monitor would not serialize operations from two windows of the same patient.
    @SuppressWarnings("java:S2445")
    String persistStash(HttpServletRequest request, LoggedInInfo loggedInInfo, RxSessionBean bean, boolean legacyForm) {
        synchronized (bean) {
            if (bean.getStashSize() == 0) {
                return null;
            }
            try {
                return persistStashTransaction(request, loggedInInfo, bean, legacyForm);
            } catch (RuntimeException e) {
                logger.error("Prescription save did not complete ({})", e.getClass().getSimpleName());
                throw new PrescriptionSaveException(e);
            }
        }
    }

    /** Every save, its reasons/dates and archival must commit together, including the staged identities. */
    private String persistStashTransaction(HttpServletRequest request, LoggedInInfo loggedInInfo, RxSessionBean bean,
            boolean legacyForm) {
        record PreviousIdentity(RxPrescriptionData.Prescription card, int drugId, String scriptNo, String revision,
                int calculationSequence, Long sourceVersion, String pendingSubmission) {
            void restore() {
                card.restoreSavedIdentity(drugId, scriptNo, revision, calculationSequence);
                card.setSourceRowVersion(sourceVersion);
                card.setPendingSubmission(pendingSubmission);
            }
        }
        List<PreviousIdentity> previous = Arrays.stream(bean.getStash())
                .map(card -> new PreviousIdentity(card, card.getDrugId(), card.getScript_no(), card.getDraftRevision(),
                        card.getCalculationSequence(), card.getSourceRowVersion(), card.getPendingSubmission())).toList();
        if (previous.stream().anyMatch(old -> old.pendingSubmission() != null)) {
            request.setAttribute("RX_SAVE_OUTCOME_UNKNOWN", Boolean.TRUE);
            throw new IllegalStateException("Prescription submission requires reconciliation");
        }
        Map<String, String> receiptVersions = new TreeMap<>();
        for (var old : previous) receiptVersions.put(Long.toString(old.card().getRandomId()), old.revision());
        String receiptToken = request.getAttribute("rxSubmittedReceiptToken") instanceof String submittedToken
                ? submittedToken : RxSubmissionReceiptService.fingerprint(receiptVersions);
        // What this request stores, so the same draft posted later with other fields is not
        // mistaken for a replay of this save.
        String contentToken = submittedContentToken(request, receiptToken, legacyForm);
        String attempt = UUID.randomUUID().toString();
        HashMap previousPairs = new HashMap(bean.getRandomIdDrugIdPair());
        var previousReRx = new CopyOnWriteArrayList<>(bean.getReRxDrugIdList());
        var completion = new AtomicInteger(TransactionSynchronization.STATUS_UNKNOWN);
        var callbackStarted = new AtomicBoolean();
        var callbackCompleted = new AtomicBoolean();
        try {
            if (!rxSubmissionReceiptService.start(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), receiptToken, attempt, loggedInInfo.getIp())) {
                request.setAttribute("RX_SAVE_OUTCOME_UNKNOWN", Boolean.TRUE);
                for (var card : bean.getStash()) card.setPendingSubmission(receiptToken);
                throw new IllegalStateException("Prescription submission already in progress or saved");
            }
        } catch (RuntimeException intentFailure) {
            // This invocation has not begun a clinical transaction. Release only its own
            // intent; never release an identical request currently owned by another process.
            if (!Boolean.TRUE.equals(request.getAttribute("RX_SAVE_OUTCOME_UNKNOWN"))) {
                try { rxSubmissionReceiptService.failed(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), receiptToken, attempt); }
                catch (RuntimeException releaseFailure) { intentFailure.addSuppressed(releaseFailure); }
            }
            throw intentFailure;
        }
        try {
            var transaction = new TransactionTemplate(platformTransactionManager);
            transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            String result = transaction.execute(status -> {
                callbackStarted.set(true);
                TransactionSynchronizationManager.registerSynchronization(
                        new TransactionSynchronization() {
                            @Override
                            public void afterCompletion(int outcome) {
                                completion.set(outcome);
                            }
                        });
                Map<Integer, Long> sourceVersions = new TreeMap<>();
                for (var card : bean.getStash()) {
                    int source = card.sourceDrugId();
                    if (source > 0 && card.getSourceRowVersion() != null) {
                        Long earlier = sourceVersions.putIfAbsent(source, card.getSourceRowVersion());
                        if (earlier != null && !earlier.equals(card.getSourceRowVersion())) {
                            request.setAttribute("RX_SOURCE_CHANGED", Boolean.TRUE);
                            throw new RxSourceVersionValidator.Conflict();
                        }
                    }
                }
                if (!sourceVersions.isEmpty()) {
                    try {
                        rxSourceVersionValidator.checkSources(bean.getDemographicNo(), sourceVersions);
                    } catch (RxSourceVersionValidator.Conflict conflict) {
                        request.setAttribute("RX_SOURCE_CHANGED", Boolean.TRUE);
                        throw conflict;
                    }
                }
                String savedScript = persistStashLocked(request, loggedInInfo, bean);
                rxSubmissionReceiptService.record(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), receiptToken,
                                Integer.parseInt(savedScript));
                if (contentToken != null) {
                    rxSubmissionReceiptService.recordContent(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), contentToken,
                            Integer.parseInt(savedScript));
                }
                // Flush errors are definite failures before COMMIT. A later exception may
                // be a durable commit whose JDBC acknowledgement was lost.
                status.flush();
                callbackCompleted.set(true);
                return savedScript;
            });
            for (var card : bean.getStash()) card.setPendingSubmission(null);
            return result;
        } catch (RuntimeException e) {
            request.setAttribute("RX_SAVE_OUTCOME_UNKNOWN", Boolean.TRUE);
            if (!callbackStarted.get() || e instanceof UnexpectedRollbackException
                    || !callbackCompleted.get()
                    && completion.get() == TransactionSynchronization.STATUS_ROLLED_BACK) {
                // Only a confirmed rollback makes the old rendered version safe to retry. JPA does not
                // restore these session objects, so restore their IDs and revisions along with its rows.
                previous.forEach(PreviousIdentity::restore);
                bean.setRandomIdDrugIdPair(previousPairs);
                bean.setReRxDrugIdList(previousReRx);
                try {
                    rxSubmissionReceiptService.failed(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), receiptToken, attempt);
                    request.removeAttribute("RX_SAVE_OUTCOME_UNKNOWN");
                } catch (RuntimeException receiptFailure) {
                    // The clinical rollback is known, but the durable intent cannot safely be released.
                    request.setAttribute("RX_SAVE_OUTCOME_UNKNOWN", Boolean.TRUE);
                    e.addSuppressed(receiptFailure);
                }
            }
            if (callbackCompleted.get() && !(e instanceof UnexpectedRollbackException)) {
                request.setAttribute("RX_SAVE_OUTCOME_UNKNOWN", Boolean.TRUE);
            }
            if (Boolean.TRUE.equals(request.getAttribute("RX_SAVE_OUTCOME_UNKNOWN"))) {
                for (var card : bean.getStash()) card.setPendingSubmission(receiptToken);
            }
            // An uncertain commit keeps both its consumed revision and its original pending identity.
            // Reopening must not discard this draft or turn its advanced revision into a fresh save.
            request.removeAttribute("scriptId");
            throw e;
        }
    }

    private String persistStashLocked(HttpServletRequest request, LoggedInInfo loggedInInfo, RxSessionBean bean) {
        // Consume every rendered card version before any database write. Committed or uncertain
        // saves cannot be replayed; persistStashTransaction restores these only on confirmed rollback.
        for (RxPrescriptionData.Prescription card : bean.getStash()) {
            card.advanceDraftRevision();
        }
        RxPrescriptionData.Prescription rx = null;
        RxPrescriptionData prescription = new RxPrescriptionData();
        String scriptId = prescription.saveScript(loggedInInfo, bean);
        if (scriptId == null || !scriptId.matches("[1-9][0-9]{0,9}")) {
            throw new IllegalStateException("Prescription header write did not return an identifier");
        }
        // What the audit rows of this save carry in `data`: the ids of the medication rows written,
        // never the drug names or instructions (clinical text; the rows themselves hold it).
        StringBuilder auditStr = new StringBuilder("drugIds=");
        // Source drug ids actually re-prescribed by this save. A staged re-prescription carries
        // its source drug id in drugReferenceId, set by the re-prescribe newPrescription overload,
        // and only those sources may be archived as REPRESCRIBED.
        Set<Integer> represcribedSourceIds = new HashSet<>();
        // Each replaced row is archived at its replacement's create_date, so CDS renewal history
        // can pair them by second however long the rest of the batch takes (#6480).
        Map<Integer, Date> replacedAt = new HashMap<>();
        // Rows an earlier save of these same cards wrote. Save And Print keeps its acknowledged
        // cards staged so the prescriber can correct them; saving a corrected card again writes a
        // new row, and the row it replaces must stop being an active medication (#5005).
        Set<Integer> supersededDrugIds = new LinkedHashSet<>();
        for (int i = 0; i < bean.getStashSize(); i++) {
            try {
                rx = bean.getStashItem(i);
                // drugId is 0 until Prescription.Save writes the card's row (see
                // RxSessionBean#removePersistedStashItems), so > 0 means "saved before".
                int earlierSave = rx.getDrugId();
                if (!rx.Save(scriptId)) {
                    throw new IllegalStateException("Prescription drug write was refused");
                } // new drug id available after this line
                rx.setScript_no(scriptId);
                Date created = rx.getSavedCreateDate();
                if (earlierSave > 0 && earlierSave != rx.getDrugId()) {
                    supersededDrugIds.add(earlierSave);
                    if (created != null) replacedAt.put(earlierSave, created);
                }
                if (rx.getDrugReferenceId() > 0) {
                    represcribedSourceIds.add(rx.getDrugReferenceId());
                    if (created != null) replacedAt.putIfAbsent(rx.getDrugReferenceId(), created);
                }
                bean.addRandomIdDrugIdPair(rx.getRandomId(), rx.getDrugId());
                auditStr.append(i == 0 ? "" : ",").append(rx.getDrugId());

                // save drug reason. Method borrowed from
                // RxReasonController.
                int reasonSource = earlierSave > 0 ? earlierSave : rx.getDrugReferenceId();
                if (reasonSource > 0) {
                    drugDao.copyVersionDetails(reasonSource, rx.getDrugId(), false, false);
                }
                if (!StringUtils.isNullOrEmpty(rx.getDrugReasonCode())) {
                    addDrugReason(rx.getDrugReasonCodeSystem(),
                            "false", "", rx.getDrugReasonCode(),
                            rx.getDrugId() + "", rx.getDemographicNo() + "",
                            rx.getProviderNo(), request);
                }

                //write partial date
                if (StringUtils.filled(rx.getWrittenDateFormat()))
                    partialDateDao.setPartialDate(PartialDate.DRUGS, rx.getDrugId(), PartialDate.DRUGS_WRITTENDATE, rx.getWrittenDateFormat());

                if (StringUtils.filled(rx.getRxDateFormat()))
                    partialDateDao.setPartialDate(PartialDate.DRUGS, rx.getDrugId(), PartialDate.DRUGS_STARTDATE, rx.getRxDateFormat());
            } catch (Exception e) {
                // Abort the entire batch, including its header and any earlier medications.
                // Never print or clear an unsuccessful prescription.
                throw new PrescriptionSaveException(e);
            }

            rx = null;
        }

        String ip = request.getRemoteAddr();
        request.setAttribute("scriptId", scriptId);

        // The stamp is NOT applied here. saveDrug is a separate AJAX request whose response is JSON,
        // so the RX_STAMP_SIGNATURE_APPLIED signal it would set could not reach the ViewScript2
        // render that follows (opened by popForm2 -> RxViewScriptController), and the pad would be
        // hidden. The stamp is applied by the CSRF-protected POST to RxViewScriptController,
        // which reuses this same script row and renders the page — keeping the pad available
        // to override the stamp. Ordinary GET/HEAD preview navigation never stamps or saves.

        // The rows of the medications this save replaces name the script that replaced them.
        String replacedBy = "scriptNo=" + scriptId;
        if (!archiveReRxDrugs(loggedInInfo, bean, represcribedSourceIds, replacedAt, ip, replacedBy)) {
            throw new PrescriptionSaveException(null);
        }
        // The sources are settled: a later save from this window (Edit Rx after Save & Print)
        // must not archive them again with a second audit trail.
        bean.clearReRxDrugIdList();
        if (!archiveSupersededSaves(loggedInInfo, bean, supersededDrugIds, replacedAt, ip, replacedBy)) {
            throw new PrescriptionSaveException(null);
        }

        LogAction.addLogStrict(loggedInInfo.getLoggedInProviderNo(), LogConst.ADD,
                LogConst.CON_PRESCRIPTION, scriptId, ip, "" + bean.getDemographicNo(), auditStr.toString());

        return scriptId;
    }

    /**
     * Archives the source drugs of the re-prescriptions this save actually wrote. More than one
     * entry point appends to the staged list, so ownership is re-checked here rather than trusted
     * from staging time.
     *
     * <p>A staged re-Rx id is archived only when a saved stash item was re-prescribed from it
     * ({@code savedSourceIds}). Ticking a ReRx box records the id before any card is staged, and
     * the card can then be closed or never staged at all; archiving on the staged id alone
     * removed the patient's active medication with nothing written to replace it (#3869).</p>
     *
     * <p>Each source is checked independently, including unchecked failures from
     * {@link RxManager#archiveDrug}. A malformed, refused or failed source makes this method
     * return false, so the enclosing stash transaction rolls back the entire prescription.</p>
     *
     * <p>A source with no saved replacement is left active. One bad entry does not prevent
     * checking the remaining staged sources before reporting the batch outcome.</p>
     *
     * <p>Package-private for the re-prescribe regression tests.</p>
     *
     * @param loggedInInfo   the provider performing the re-prescribe, used for the archival
     *                       authorization check and the audit entries
     * @param bean           the Rx session supplying both the staged drug ids and the demographic
     *                       they are validated against
     * @param savedSourceIds source drug ids of the re-prescriptions persisted by this save
     * @param replacedAt     each source's replacement {@code create_date}, used as its archive
     *                       time; a source without one is archived at the current time
     * @param ip             caller address recorded on the re-prescribe audit entry
     * @param auditStr       audit detail string shared with the enclosing save
     * @since 2026-08-16
     */
    boolean archiveReRxDrugs(LoggedInInfo loggedInInfo, RxSessionBean bean, Set<Integer> savedSourceIds,
                          Map<Integer, Date> replacedAt, String ip, String auditStr) {
        // Drug ids and demographic numbers correlate to patient records (CLAUDE.md PHI policy), so
        // skipped entries are only counted by reason and summarised once below.
        int malformed = 0;
        int notReprescribed = 0;
        int failed = 0;
        int refused = 0;
        for (String item : bean.getReRxDrugIdList()) {
            switch (archiveReRxSource(item, loggedInInfo, bean, savedSourceIds, replacedAt, ip, auditStr)) {
                case MALFORMED -> malformed++;
                case NOT_REPRESCRIBED -> notReprescribed++;
                case FAILED -> failed++;
                case REFUSED -> refused++;
                default -> { /* ARCHIVED: nothing to count */ }
            }
        }
        if (malformed + failed + refused > 0) {
            logger.warn("Skipped re-Rx archival: {} malformed staged id(s), {} archive failure(s), "
                    + "{} not found or not owned by the Rx patient", malformed, failed, refused);
        }
        if (notReprescribed > 0) {
            logger.info("Skipped re-Rx archival: {} staged source(s) not re-prescribed in this save", notReprescribed);
        }
        return malformed + failed + refused == 0;
    }

    /**
     * Archives, as {@link Drug#REPRESCRIBED}, the rows that an earlier save of the same staged
     * cards wrote and that this save has just replaced (#5005). Save And Print leaves its cards
     * staged; correcting one and saving again used to leave the original and the corrected
     * medication both active. The original stays in the history, archived like any other
     * replaced prescription, and a separately staged new prescription is unaffected because its
     * card has never been saved.
     *
     * <p>A row that is gone, or that was already archived (deleted or discontinued from the
     * profile in the meantime), is left as it is: its own archive reason stands.</p>
     *
     * @return {@code false} when a row could not be archived, so the caller reports the save as
     *         incomplete instead of leaving two active copies silently
     */
    boolean archiveSupersededSaves(LoggedInInfo loggedInInfo, RxSessionBean bean, Set<Integer> supersededDrugIds,
                                   Map<Integer, Date> replacedAt, String ip, String auditStr) {
        if (supersededDrugIds.isEmpty()) {
            return true;
        }
        int failed = 0;
        for (int earlierId : supersededDrugIds) {
            // The primitive selects AbstractDao#find(int), the overload the other Rx actions use.
            Drug earlier = drugDao.find(earlierId);
            if (earlier != null && !earlier.isArchived()) {
                if (archiveReplacedRow(loggedInInfo, bean, earlierId, replacedAt.get(earlierId))) {
                    LogAction.addLogStrict(loggedInInfo.getLoggedInProviderNo(), LogConst.REPRESCRIBE,
                            LogConst.CON_MEDICATION, AUDIT_DRUG_ID + earlierId, ip, "" + bean.getDemographicNo(), auditStr);
                } else {
                    failed++;
                }
            }
        }
        if (failed > 0) {
            // Drug ids correlate to patient records: count only.
            logger.warn("Could not archive {} medication(s) replaced by a corrected save", failed);
        }
        return failed == 0;
    }

    /** Archives one replaced row; {@code false} when it was refused or the archive failed. */
    private boolean archiveReplacedRow(LoggedInInfo loggedInInfo, RxSessionBean bean, int earlierId, Date replacedAt) {
        try {
            return rxManager.archiveDrug(loggedInInfo, earlierId, bean.getDemographicNo(), Drug.REPRESCRIBED, replacedAt);
        } catch (RuntimeException _) {
            return false;
        }
    }

    /** Why one staged re-Rx source was, or was not, archived by {@link #archiveReRxDrugs}. */
    private enum ArchiveOutcome { ARCHIVED, ALREADY_ARCHIVED, MALFORMED, NOT_REPRESCRIBED, FAILED, REFUSED }

    /**
     * Archives one staged re-Rx source as REPRESCRIBED and writes its audit entries, or says why
     * it was left alone. The caller counts the outcomes: ids correlate to patient records, so they
     * are not logged individually.
     */
    private ArchiveOutcome archiveReRxSource(String item, LoggedInInfo loggedInInfo, RxSessionBean bean,
                                             Set<Integer> savedSourceIds, Map<Integer, Date> replacedAt,
                                             String ip, String auditStr) {
        // The list permits nulls; classify them so every staged source is checked and the
        // enclosing transaction receives the failed batch outcome.
        if (item == null) {
            return ArchiveOutcome.MALFORMED;
        }
        int sourceId;
        try {
            sourceId = Integer.parseInt(item.trim());
        } catch (NumberFormatException _) {
            return ArchiveOutcome.MALFORMED;
        }
        if (!savedSourceIds.contains(sourceId)) {
            // Ticked but never staged (or its card was closed): the source medication stays
            // active because no replacement was written.
            return ArchiveOutcome.NOT_REPRESCRIBED;
        }
        boolean archived;
        try {
            archived = rxManager.archiveDrug(loggedInInfo, sourceId, bean.getDemographicNo(), Drug.REPRESCRIBED,
                    replacedAt.get(sourceId));
        } catch (RuntimeException _) {
            return ArchiveOutcome.FAILED;
        }
        if (!archived) {
            Drug source = drugDao.find(sourceId);
            if (source != null && Integer.valueOf(bean.getDemographicNo()).equals(source.getDemographicId())
                    && source.isArchived()) {
                // Already-archived source (e.g., renewed from history): keep its original archive
                // reason and date, record the renewal link, and let the save succeed.
                LogAction.addLogStrict(loggedInInfo.getLoggedInProviderNo(), LogConst.REPRESCRIBE,
                        LogConst.CON_MEDICATION, AUDIT_DRUG_ID + sourceId, ip, "" + bean.getDemographicNo(), auditStr);
                return ArchiveOutcome.ALREADY_ARCHIVED;
            }
            // Missing row, cross-patient drug id, or active row whose archival was refused.
            return ArchiveOutcome.REFUSED;
        }
        //log that this med is being re-prescribed
        LogAction.addLogStrict(loggedInInfo.getLoggedInProviderNo(), LogConst.REPRESCRIBE,
                LogConst.CON_MEDICATION, AUDIT_DRUG_ID + sourceId, ip, "" + bean.getDemographicNo(), auditStr);
        //log that the med is being discontinued buy the system
        LogAction.addLogStrict("-1", LogConst.DISCONTINUE, LogConst.CON_MEDICATION,
                AUDIT_DRUG_ID + sourceId, "", "" + bean.getDemographicNo(), auditStr);
        return ArchiveOutcome.ARCHIVED;
    }

    private void addDrugReason(String codingSystem,
                               String primaryReasonFlagStr, String comments,
                               String code, String drugIdStr, String demographicNo,
                               String providerNo, HttpServletRequest request) {
        Integer drugId = Integer.parseInt(drugIdStr);

        CodingSystemManager codingSystemManager = new CodingSystemManager();

        if (!codingSystemManager.isCodeAvailable(codingSystem, code)) {
            // Recheck after validation: the code catalogue may have changed during the save.
            // A request-only message would be invisible to the AJAX client and omit the reason.
            throw new IllegalArgumentException("Prescription reason code is unavailable");
        }

        if (drugReasonDao.hasReason(drugId, codingSystem, code, true)) {
            request.setAttribute("message", LocaleUtils.getMessage(request, "SelectReason.error.duplicateCode"));
            return;
        }

        boolean primaryReasonFlag = true;
        if (!"true".equals(primaryReasonFlagStr)) {
            primaryReasonFlag = false;
        }

        DrugReason dr = new DrugReason();

        dr.setDrugId(drugId);
        dr.setProviderNo(providerNo);
        dr.setDemographicNo(Integer.parseInt(demographicNo));

        dr.setCodingSystem(codingSystem);
        dr.setCode(code);
        dr.setComments(comments);
        dr.setPrimaryReasonFlag(primaryReasonFlag);
        dr.setArchivedFlag(false);
        dr.setDateCoded(new Date());

        if (!drugReasonDao.addNewDrugReason(dr)) {
            throw new IllegalStateException("Prescription reason write was refused");
        }

        String ip = request.getRemoteAddr();
        LogAction.addLogStrict(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(),
                LogConst.ADD, LogConst.CON_DRUGREASON, "" + dr.getId(), ip, demographicNo, "drugId=" + dr.getDrugId());

    }
}
