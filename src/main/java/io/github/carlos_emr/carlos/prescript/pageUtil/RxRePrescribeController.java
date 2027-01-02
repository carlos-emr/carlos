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
 * Modifications made by CARLOS Contributors in 2026: preflight imported medication reconciliation.
 */

package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Prescribes saved drugs of a patient again. Each becomes a new card of the prescribing page, and the saved drug is noted
 * with the page: the save of its new prescription archives it.
 *
 * <p>Every request works on the page of the patient that it names ({@code demographicNo}), never on the one that was
 * opened last (#3875), and asks for {@code _rx} write for that patient. A drug of somebody else never becomes a card:
 * its directions and amounts could be saved for the wrong patient.</p>
 *
 * <p>All cards of a request are put on the page, or none of them. A drug that has to be reviewed first is answered with
 * 409 and the reason in the header {@value RxSaveRefusals#REVIEW_HEADER}, which the page shows in the user's language.</p>
 */
@Controller
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public class RxRePrescribeController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final CaseManagementManager caseManagementManager;
    private final RxPrescribeViewModelAssembler prescribeCards;

    RxRePrescribeController(SecurityInfoManager securityInfoManager, CaseManagementManager caseManagementManager,
            RxPrescribeViewModelAssembler prescribeCards) {
        this.securityInfoManager = securityInfoManager;
        this.caseManagementManager = caseManagementManager;
        this.prescribeCards = prescribeCards;
    }

    /** A voided or superseded order stays in the history. */
    private static final class VoidedOrderException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /**
     * The drugs that the prescriber has ticked become cards.
     *
     * @param drugIds their numbers, separated by commas. The page sends them along, so that a tick that is still on its
     *                way to the server is not missed; without them, the drugs count that are ticked in the session
     */
    @PostMapping("/rx/rePrescribeSelected")
    public String addSelected(@RequestParam(required = false) String drugIds, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!stageSelected(drugIds, user, request, response)) {
            return null;
        }
        populatePrescribeView(request, false);
        return "rx/prescribe";
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/rePrescribeSelected")
    public String addSelectedInCarlosRx(@RequestParam(required = false) String drugIds, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!stageSelected(drugIds, user, request, response)) {
            return null;
        }
        populatePrescribeView(request, true);
        return "carlosrx/prescribe";
    }

    private boolean stageSelected(String drugIds, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        RxSessionBean bean = openPage(request, response);
        if (bean == null) {
            return false;
        }
        List<Integer> ids = StringUtils.isBlank(drugIds)
                ? bean.getReRxDrugIdList().stream().map(Integer::valueOf).toList() : readIds(drugIds);
        RxPrescriptionData prescriptions = new RxPrescriptionData();
        Map<Integer, Prescription> found = prescriptions.getRenewalSelection(bean.getDemographicNo(), ids);
        List<Prescription> sources = new ArrayList<>();
        for (Integer id : ids) {
            Prescription source = found.get(id);
            if (isDrugOfPatient(source, bean)) {
                requireRenewable(source);
                sources.add(source);
            } else {
                logger.warn("Skipped re-prescribe of a missing drug or one not owned by the Rx window's patient");
            }
        }
        RxStagedCards.setRenderedCards(request, bean, stageCopies(prescriptions, bean, sources, user));
        return true;
    }

    private static List<Integer> readIds(String drugIds) {
        List<Integer> ids = new ArrayList<>();
        int malformed = 0;
        for (String id : StringUtils.split(drugIds, ", ")) {
            try {
                int number = Integer.parseInt(id);
                if (number > 0 && !ids.contains(number)) {
                    ids.add(number);
                }
            } catch (NumberFormatException _) {
                malformed++;
            }
        }
        if (malformed > 0) {
            logger.warn("Re-prescribe skipped {} malformed drug id(s)", malformed);
        }
        return ids;
    }

    /**
     * All drugs that the patient takes for a long time become cards.
     *
     * @param demoNo  the patient again, as the link of the page names him; it has to be the one of the page
     * @param showall {@code true} to look through every prescription of the patient, otherwise the current ones
     */
    @PostMapping("/rx/rePrescribeAllLongTerm")
    public String addAllLongTerm(@RequestParam int demoNo, @RequestParam(required = false) String showall,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!stageLongTerm(demoNo, Boolean.parseBoolean(showall), user, request, response)) {
            return null;
        }
        populatePrescribeView(request, false);
        return "rx/prescribe";
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/rePrescribeAllLongTerm")
    public String addAllLongTermInCarlosRx(@RequestParam int demoNo, @RequestParam(required = false) String showall,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!stageLongTerm(demoNo, Boolean.parseBoolean(showall), user, request, response)) {
            return null;
        }
        populatePrescribeView(request, true);
        return "carlosrx/prescribe";
    }

    private void populatePrescribeView(HttpServletRequest request, boolean carlosRx) {
        if (prescribeCards != null) {
            prescribeCards.populate(request, carlosRx);
        }
    }

    private boolean stageLongTerm(int demoNo, boolean showAll, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        RxSessionBean bean = openPage(request, response);
        if (bean == null) {
            return false;
        }
        if (demoNo != bean.getDemographicNo()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        List<Integer> ids = longTermDrugIds(user, demoNo, showAll);
        RxPrescriptionData prescriptions = new RxPrescriptionData();
        Map<Integer, Prescription> found = prescriptions.getRenewalSelection(demoNo, ids);
        List<Prescription> sources = new ArrayList<>();
        for (Integer id : ids) {
            Prescription source = found.get(id);
            requireDrugOfPatient(source, bean);
            requireRenewable(source);
            // The drug may have been stopped since the list was read.
            if (source.isLongTerm() && source.isCurrent()) {
                sources.add(source);
            }
        }
        RxStagedCards.setRenderedCards(request, bean, stageCopies(prescriptions, bean, sources, user));
        return true;
    }

    private List<Integer> longTermDrugIds(LoggedInInfo user, int demographicNo, boolean showAll) {
        List<Drug> drugs = showAll ? caseManagementManager.getPrescriptions(user, demographicNo, true)
                : caseManagementManager.getCurrentPrescriptions(demographicNo);
        // The list has the drugs of linked charts as well. Those are prescribed again in their own chart.
        return drugs.stream().filter(drug -> Integer.valueOf(demographicNo).equals(drug.getDemographicId())
                && drug.isLongTerm() && UniqueMedicationList.isActive(drug)).map(Drug::getId).toList();
    }

    /**
     * One saved drug becomes a card. The history of a drug asks for this and opens the prescribing page afterwards, so
     * the answer has no content.
     */
    @PostMapping({"/rx/rePrescribeDrugToStash", "/carlosrx/rePrescribeDrugToStash"})
    public void addDrug(@RequestParam int drugId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        RxSessionBean bean = openPage(request, response);
        if (bean == null) {
            return;
        }
        if (drugId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        RxPrescriptionData prescriptions = new RxPrescriptionData();
        Prescription source = prescriptions.getPrescriptionIfPresent(drugId);
        if (source == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        requireDrugOfPatient(source, bean);
        requireRenewable(source);
        stageCopies(prescriptions, bean, List.of(source), user);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    /**
     * The page of the patient that the request names, or {@code null} after a refusal: a script would follow a redirect
     * to an error page and take it for the cards (#3908).
     */
    private RxSessionBean openPage(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
        }
        return bean;
    }

    private static boolean isDrugOfPatient(Prescription source, RxSessionBean bean) {
        return source != null && bean.getDemographicNo() > 0 && source.getDemographicNo() == bean.getDemographicNo();
    }

    private static void requireDrugOfPatient(Prescription source, RxSessionBean bean) {
        if (!isDrugOfPatient(source, bean)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    private static void requireRenewable(Prescription source) {
        if (source.isVoidedOrSuperseded()) {
            throw new VoidedOrderException();
        }
        source.requireSafeImportedRenewal();
    }

    /**
     * Puts copies of these drugs on the page. All of them are filled before the first is staged, so a failure leaves the
     * cards of the patient as they were.
     *
     * @return the new cards. A drug that has a card already gets no second one
     */
    private static List<Prescription> stageCopies(RxPrescriptionData prescriptions, RxSessionBean bean,
            List<Prescription> sources, LoggedInInfo user) {
        List<Prescription> copies = sources.stream().map(source -> copyOf(prescriptions, bean, source)).toList();
        List<Prescription> cards = new ArrayList<>();
        for (Prescription copy : copies) {
            copy.setRandomId(RxStashIds.nextUnique(bean, RxStashIds.DEFAULT_BOUND));
            stageCopy(user, bean, copy, cards);
        }
        return cards;
    }

    /** The drug as it was prescribed, with the dates of today and without the parts of its text that have their own field. */
    private static Prescription copyOf(RxPrescriptionData prescriptions, RxSessionBean bean, Prescription source) {
        Prescription copy = prescriptions.newPrescription(bean.getProviderNo(), bean.getDemographicNo(), source);
        RxUtil.normalizeCarriedQuantity(copy, copy.getQuantity(), copy.getUnitName());
        copy.setSpecial(RxUtil.trimSpecial(copy));
        // The page asks before it goes on with a drug that was discontinued.
        copy.setDiscontinuedLatest(RxUtil.checkDiscontinuedBefore(copy));
        return copy;
    }

    /** Publishes the new card and its saved drug together to a save in another window. */
    @SuppressWarnings("java:S2445") // The workspace of the patient is the lock of all its windows.
    static void stageCopy(LoggedInInfo user, RxSessionBean bean, Prescription copy, List<Prescription> cards) {
        synchronized (bean) {
            // Noted first: addStashItem reads interactions after it has added the card, and may fail there. The save
            // archives a drug only if its new prescription was saved.
            String sourceId = String.valueOf(copy.getDrugReferenceId());
            if (!bean.getReRxDrugIdList().contains(sourceId)) {
                bean.addReRxDrugIdList(sourceId);
            }
            int stagedBefore = bean.getStashSize();
            bean.setStashIndex(bean.addStashItem(user, copy));
            // addStashItem decides what is the same card. A second rule here left cards in the draft that the page did
            // not show, and its save was refused then (#6915).
            if (bean.getStashSize() > stagedBefore) {
                cards.add(copy);
            }
        }
    }

    @ExceptionHandler
    public void refuse(VoidedOrderException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "voided-order", "A voided or superseded order cannot be renewed.");
    }

    @ExceptionHandler
    public void refuse(ConflictingInstructionsException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "dispensing", refusal.getMessage());
    }

    @ExceptionHandler
    public void refuse(Drug.InvalidDoseRangeException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "dose-range", refusal.getMessage());
    }

    @ExceptionHandler
    public void refuse(CdsMedicationCompatibilityException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "cds-reconciliation", refusal.getMessage());
    }
}
