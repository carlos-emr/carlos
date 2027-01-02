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
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.util.CollectionUtils;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

/**
 * Makes a prescription a favourite of the prescriber: a saved drug, or a card of the prescribing page.
 *
 * <p>Only what the prescriber has seen and what may be prescribed becomes a favourite. Everything else is refused with
 * 409 and the header that {@link RxSaveRefusals#askForReview} sets; the page explains it.</p>
 */
@Controller
public class RxAddFavoriteController {

    private final SecurityInfoManager securityInfoManager;
    private final DrugDao drugs;
    private final RxFavoriteService favorites;

    public RxAddFavoriteController(SecurityInfoManager securityInfoManager, DrugDao drugs,
            RxFavoriteService favorites) {
        this.securityInfoManager = securityInfoManager;
        this.drugs = drugs;
        this.favorites = favorites;
    }

    @PostMapping({"/rx/addFavorite", "/carlosrx/addFavorite"})
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public void add(@Valid @ModelAttribute RxAddFavoriteForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) {
        if (form.drugId() == null) {
            addCard(form, request, response);
        } else {
            addSavedDrug(form, user, response);
        }
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    /** A favourite copies the dose and the directions, so it needs the same right to the patient as the card does. */
    private void addSavedDrug(RxAddFavoriteForm form, LoggedInInfo user, HttpServletResponse response) {
        int drugId = form.drugId();
        Drug drug = drugs.find(drugId);
        if (drug == null || drug.getDemographicId() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, drug.getDemographicId(), "_rx",
                SecurityInfoManager.WRITE);
        requireUsable(drug, response);
        favorites.add(user.getLoggedInProviderNo(), form.favoriteName(), drug);
    }

    @SuppressWarnings("java:S2445") // The workspace of the patient is the lock of all its windows.
    private void addCard(RxAddFavoriteForm form, HttpServletRequest request, HttpServletResponse response) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx",
                SecurityInfoManager.WRITE);
        if (bean == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        // What is checked here is what is copied: no other window can change or close the card in between.
        synchronized (bean) {
            int index = form.randomId() == null ? -1 : bean.getIndexFromRx(form.randomId());
            if (index < 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            Prescription card = bean.getStashItem(index);
            requireShownCard(card, request, response);
            if (card.isCustomNote()) {
                throw noteRefused();
            }
            requireCurrentSource(card, bean.getDemographicNo(), response);
            requireFinishedDirections(card, request, response);
            favorites.add(bean.getProviderNo(), form.favoriteName(), withChoicesOfThePage(card, request, response));
        }
    }

    private static void requireShownCard(Prescription card, HttpServletRequest request, HttpServletResponse response) {
        if (card.getPendingSubmission() != null || card.getDraftRevision() == null
                || !card.getDraftRevision().equals(only(request, "draftRevision"))
                || !Integer.toString(card.getCalculationSequence()).equals(only(request, "calculationAck"))) {
            throw refused(response, "stale");
        }
    }

    /** The value of a field that the request names once, otherwise {@code null}. */
    private static String only(HttpServletRequest request, String field) {
        String[] values = request.getParameterValues(field);
        return values == null || values.length != 1 ? null : values[0];
    }

    /**
     * A card that prescribes a drug again keeps its revision when another window corrects that drug. The favourite no
     * longer names the drug, so the drug is checked now.
     */
    private void requireCurrentSource(Prescription card, int patient, HttpServletResponse response) {
        if (card.sourceDrugId() <= 0) {
            return;
        }
        Drug source = drugs.find(card.sourceDrugId());
        if (source == null || !Objects.equals(source.getDemographicId(), patient)) {
            throw refused(response, "stale");
        }
        requireUsable(source, response);
        if (!Objects.equals(source.getRowVersion(), card.getSourceRowVersion())) {
            throw refused(response, "stale");
        }
    }

    private static void requireUsable(Drug drug, HttpServletResponse response) {
        if (Boolean.TRUE.equals(drug.isCustomNote())) {
            throw noteRefused();
        }
        if (MedicationTimeline.isVoidedOrSuperseded(drug)) {
            throw refused(response, "voided-order");
        }
    }

    private static void requireFinishedDirections(Prescription card, HttpServletRequest request,
            HttpServletResponse response) {
        if (!CollectionUtils.isEmpty(card.getPolicyViolations())
                || !card.isUnchangedIssuedRenewal()
                    && !StagedSigNoticeFormatter.localizedPolicyViolations(card, request).isEmpty()) {
            throw refused(response, "policy");
        }
        if (card.getUnconfirmedDispenseUnit() != null) {
            throw refused(response, "dispensing");
        }
    }

    /**
     * The page sends these two choices only when it saves the prescription. They go into a copy, so that the
     * favourite has them and the card in the other windows stays as it is.
     */
    private static Prescription withChoicesOfThePage(Prescription card, HttpServletRequest request,
            HttpServletResponse response) {
        String[] noSubstitutions = request.getParameterValues("favoriteNoSubstitutions");
        String[] drugForms = request.getParameterValues("favoriteDrugForm");
        if (noSubstitutions == null && drugForms == null) {
            return card;
        }
        Prescription template = card.copyForCalculation();
        if (noSubstitutions != null) {
            String chosen = only(request, "favoriteNoSubstitutions");
            if (!"true".equals(chosen) && !"false".equals(chosen)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            template.setNosubs(Boolean.parseBoolean(chosen));
        }
        if (drugForms != null) {
            String chosen = StringUtils.strip(only(request, "favoriteDrugForm"));
            if (StringUtils.isEmpty(chosen) || !offeredForms(card).contains(chosen)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            template.setDrugForm(chosen);
            // "1 OD" means another thing for an eye drop than for a tablet, so the directions are read again.
            if (!chosen.equals(card.getDrugForm())
                    && StagedSigNoticeFormatter.saveBlockerMessage(template.editableDirections(), template, request) != null) {
                throw refused(response, "policy");
            }
        }
        return template;
    }

    private static List<String> offeredForms(Prescription card) {
        return Arrays.stream(StringUtils.split(StringUtils.defaultString(card.getDrugFormList()), ','))
                .map(String::strip).toList();
    }

    /** A favourite is always a medication, so a note would become one. */
    private static ResponseStatusException noteRefused() {
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }

    private static ResponseStatusException refused(HttpServletResponse response, String reason) {
        response.setHeader(RxSaveRefusals.REVIEW_HEADER, reason);
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @ExceptionHandler
    public void refuse(ConflictingInstructionsException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "dispensing", refusal.getMessage());
    }

    @ExceptionHandler
    public void refuse(CdsMedicationCompatibilityException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "cds-reconciliation", refusal.getMessage());
    }

    @ExceptionHandler
    public void refuse(Drug.InvalidDoseRangeException refusal, HttpServletResponse response) throws IOException {
        RxSaveRefusals.askForReview(response, "dose-range", refusal.getMessage());
    }
}
