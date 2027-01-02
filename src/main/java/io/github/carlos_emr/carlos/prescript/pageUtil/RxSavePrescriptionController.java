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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Saves the cards of the prescribing page as one prescription.
 *
 * <p>A save counts once: the revisions of its cards are a receipt that is stored with the prescription
 * ({@link RxSubmissionReceiptService}), and a repeated request gets the answer of the first one. All cards are checked
 * before any of them changes, and the prescription is stored in one transaction ({@link RxStashSaveService}).</p>
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public class RxSavePrescriptionController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final RxSubmissionReceiptService rxSubmissionReceiptService;
    private final RxSubmittedCardsValidator submittedCards;
    private final RxStashSaveService stashSaves;
    private final RxSearchDrugViewModelAssembler searchDrugViewAssembler;

    RxSavePrescriptionController(SecurityInfoManager securityInfoManager,
            RxSubmissionReceiptService rxSubmissionReceiptService, RxSubmittedCardsValidator submittedCards,
            RxStashSaveService stashSaves, RxSearchDrugViewModelAssembler searchDrugViewAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.rxSubmissionReceiptService = rxSubmissionReceiptService;
        this.submittedCards = submittedCards;
        this.stashSaves = stashSaves;
        this.searchDrugViewAssembler = searchDrugViewAssembler;
    }

    /**
     * Saves the staged prescription. The request must name the window's patient, whose bean is
     * saved (409 otherwise), and the caller needs {@code _rx} write globally and for that patient with record
     * access, checked before anything is changed or saved. A save that names no staged card is refused (400);
     * one omitting a current card is stale and refused (409), before changing any draft. Re-prescribed
     * sources are archived only when their replacement is saved.
     *
     * <p>The page asks for JSON and gets the number of the prescription and the new revisions of its cards. A plain
     * form gets the prescribing page.</p>
     */
    @PostMapping("/rx/writeScriptSaveAllDrugs")
    public String saveCards(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        return save(request, response, user) ? searchDrugViewAssembler.prepareView(user, request, false) : null;
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/writeScriptSaveAllDrugs")
    public String saveCardsInCarlosRx(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        return save(request, response, user) ? searchDrugViewAssembler.prepareView(user, request, true) : null;
    }

    /** @return {@code false} if the answer is written: a refusal, or the JSON that the page asked for */
    private boolean save(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        // A committed receipt remains authoritative after session expiry or a newer draft.
        // Authorize the explicitly submitted patient before looking up any durable result.
        int receiptPatient = RxSessionBeanResolver.requestedDemographicNo(request);
        String receiptToken = RxStashSaveService.submittedDraftToken(request);
        request.setAttribute("rxSubmittedReceiptToken", receiptToken);
        if (receiptPatient > 0 && receiptToken != null) {
            RxRequestedPatientAccess.requirePatient(securityInfoManager, user, receiptPatient, "_rx", "w");
            var saved = rxSubmissionReceiptService
                    .find(user.getLoggedInProviderNo(), receiptPatient, receiptToken);
            if (saved != null) {
                // The receipt names the rendered cards, not what was typed into them: only a
                // request carrying the fields that save stored is its replay.
                boolean sameContent = storedSubmittedContent(request,
                        user.getLoggedInProviderNo(), receiptPatient, saved, receiptToken);
                Map<String, String> acknowledged = null;
                if ("SAVED".equals(saved.outcome())) {
                    RxSessionBean savedBean = RxSessionBeanResolver.resolve(request);
                    if (savedBean != null && savedBean.getDemographicNo() == receiptPatient) {
                        savedBean.retirePendingCards(receiptToken);
                        if (sameContent) {
                            // The workspace is shared by every window of this session's patient.
                            synchronized (savedBean) {
                                acknowledged = acknowledgeSavedCards(request, savedBean, saved.scriptId());
                            }
                        }
                    }
                }
                RxSaveRefusals.reportReceipt(response, saved, sameContent, acknowledged);
                return false;
            }
        }
        RxSessionBean bean = RxSessionBeanResolver.resolve(request);
        // A save must name the patient of the window it came from, and that patient's bean must be
        // the one being saved (#3875). Never save on the no-patient fallback: with two charts open
        // it is whichever patient's Rx page was opened last.
        if (!RxSessionBeanResolver.isRequestForBeanPatient(request, bean)) {
            logger.warn("Refused prescription save: request does not name the prescribing window's patient");
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return false;
        }
        // Before changing or saving anything: patient-level _rx write and record access for the
        // patient being saved, not only the global _rx write checked above (#3908).
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user,
                bean.getDemographicNo(), "_rx", "w");
        RxReprintWorkspace.Entry previousReprint = RxReprintWorkspace.find(request.getSession(), bean.getDemographicNo());
        // Keep card-set validation, form updates and persistence together. A close from another
        // window must not shift a cached index onto another drug partway through this save.
        try {
            synchronized (bean) {
                RxSubmittedCards submitted = submittedCards.check(request, response, bean);
                if (submitted == null) {
                    return false;
                }
                submitted.apply();
                try {
                    request.setAttribute("scriptId", stashSaves.persistStash(request, user, bean));
                } catch (RuntimeException failure) {
                    submitted.restoreDirections();
                    throw failure;
                }
                Map<String, String> revisions = new HashMap<>();
                for (Prescription card : bean.getStash()) {
                    revisions.put(Long.toString(card.getRandomId()), card.getDraftRevision());
                }
                request.setAttribute("draftRevisions", revisions);
                if ("true".equals(request.getParameter("clearSaved"))) {
                    // Save-only cleanup is part of the save critical section. A later browser
                    // clear request could otherwise discard another window's new draft.
                    bean.clearStash();
                }
            }
        } catch (RxStashSaveService.PrescriptionSaveException e) {
            RxSaveRefusals.reportIncompleteSave(request, response);
            return false;
        }
        // Acquire the session mutex only after releasing the bean monitor: opening Rx takes
        // these locks in the opposite order while removing persisted drafts.
        RxReprintWorkspace.clearIfSame(request.getSession(), bean.getDemographicNo(), previousReprint);
        String accept = request.getHeader("Accept");
        if (accept != null && accept.contains("application/json")) {
            // The separate print request must carry the script saved by THIS request. Reading
            // the live stash or latest reprint afterward can select another window's script.
            JsonResponseWriter.write(response, Map.of("scriptId", request.getAttribute("scriptId"),
                    "draftRevisions", request.getAttribute("draftRevisions")));
            return false;
        }
        return true;
    }

    /** Whether the saved draft stored exactly the fields this request carries. */
    private boolean storedSubmittedContent(HttpServletRequest request, String provider, int patient,
            RxSubmissionReceiptService.Receipt receipt, String draftToken) {
        return "SAVED".equals(receipt.outcome())
                && rxSubmissionReceiptService
                        .storedContent(provider, patient, receipt,
                                RxStashSaveService.submittedContentToken(request, draftToken, false));
    }

    /**
     * Brings the workspace in line with a save whose reply was lost, once an exact replay shows
     * the browser still holds that save's cards. Save And Print keeps its saved cards staged under
     * new revisions, which the lost reply was carrying: without them every later save or removal
     * from that page is refused as stale. Save alone clears them, as its own cleanup would have.
     * Unless every submitted card is still staged exactly as this script saved it, nothing is
     * changed or returned and the page drops its spent cards instead.
     *
     * <p>The caller holds the workspace's monitor, as every other read and change of the stash in
     * the pages does.</p>
     *
     * @param bean     the requested patient's workspace, locked by the caller
     * @param scriptId the script the receipt names
     * @return the staged cards' current revisions by card key, or {@code null} when the page keeps none
     */
    private Map<String, String> acknowledgeSavedCards(HttpServletRequest request,
            RxSessionBean bean, Integer scriptId) {
        Map<String, String> revisions = new TreeMap<>();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (!name.startsWith("draftRevision_")) continue;
            String key = name.substring("draftRevision_".length());
            Prescription card = RxStagedCards.stagedCard(bean, key);
            if (card == null || card.getDrugId() <= 0 || card.getPendingSubmission() != null
                    || card.getCalculationSequence() != 0
                    || !String.valueOf(scriptId).equals(card.getScript_no())) {
                return null;
            }
            revisions.put(key, card.getDraftRevision());
        }
        if ("true".equals(request.getParameter("clearSaved"))) {
            // Another window's draft in the same workspace is not this save's to discard.
            if (revisions.size() == bean.getStashSize()) bean.clearStash();
            return null;
        }
        return revisions;
    }
}
